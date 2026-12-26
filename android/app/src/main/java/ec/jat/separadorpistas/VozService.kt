package ec.jat.separadorpistas

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.Process
import android.provider.MediaStore
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.channels.FileChannel
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue

/**
 * 🎤 Solo voz: separa la voz del artista de cada canción (una sola vez por canción) y la guarda
 * en Descargas/ReproductorJAT/Voces como .m4a (queda aunque se desinstale la app: respaldo).
 * Trabaja en segundo plano con una notificación de avance.
 * JanOceans · JAT – Jorge Andrés Toledo · Cuenca, Ecuador · Dic 2026
 */
class VozService : Service() {

    data class Pedido(val mid: Long, val clave: String, val titulo: String, val cancion: MainActivity.Cancion? = null)

    companion object {
        private const val CANAL = "voz"
        private const val NOTIF = 77
        const val CARPETA = "Download/ReproductorJAT/Voces/"
        const val CARPETA_G = "Download/ReproductorJAT/Guitarras/"

        /** Las claves de guitarra son "g" + la clave de la canción (las de voz son 8 letras hexadecimales). */
        fun esGuitarra(clave: String) = clave.length == 9 && clave[0] == 'g'


        /** Dos filas que trabajan a la vez: las seis pistas (lento) y el punteo/rasgueo (corto), para que uno no espere al otro. */
        private class Fila { val cola = LinkedBlockingQueue<Pedido>(); var vivo = false; @Volatile var haciendo = "" }
        private val filas = arrayOf(Fila(), Fila())
        private fun fila(clave: String) = filas[if (PunteoRasgueo.esPunteo(clave)) 1 else 0]
        /** clave → {p: 0..1, txt: "…"} mientras está en cola o trabajando. */
        val estados = ConcurrentHashMap<String, JSONObject>()
        private val cancelados: MutableSet<String> = ConcurrentHashMap.newKeySet()

        /** Si todavía espera su turno, lo dice (y detrás de cuál); si ya trabaja, null. */
        fun espera(clave: String): String? {
            val f = fila(clave); val i = f.cola.indexOfFirst { it.clave == clave }
            return if (i < 0) null else if (f.haciendo.isEmpty()) "Empezando…" else if (i == 0) "En espera: sigue después de \"${f.haciendo}\"" else "En espera: hay ${i + 1} canciones antes"
        }
        fun texto(clave: String) = espera(clave) ?: estados[clave]?.let { val p = (it.optDouble("p", 0.0) * 100).toInt(); it.optString("txt").let { t -> if ('%' in t || p == 0) t else "$t $p %" } } ?: ""

        // ---- 📋 la lista de espera queda guardada: si Android cierra la app, sigue donde quedó
        private fun pc(ctx: Context) = ctx.getSharedPreferences("cola", Context.MODE_PRIVATE)
        /** Las que esperan: "cola" = separar en seis; "colav" = trompetas y violines. */
        @Synchronized fun cola(ctx: Context, cual: String = "cola"): List<MainActivity.Cancion> = try { org.json.JSONArray(pc(ctx).getString(cual, "[]")).let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { MainActivity.Cancion(it.getLong("i"), it.getString("t"), it.getString("a"), it.getString("c"), it.getString("h")) } } } catch (e: Exception) { emptyList() }
        @Synchronized private fun guardarCola(ctx: Context, l: List<MainActivity.Cancion>, cual: String = "cola") {
            val a = org.json.JSONArray(); l.forEach { a.put(JSONObject().put("i", it.id).put("t", it.titulo).put("a", it.artista).put("c", it.clave).put("h", it.huella)) }
            pc(ctx).edit().putString(cual, a.toString()).commit(); Noche.vigilar(ctx, hayCola(ctx))
        }
        fun hayCola(ctx: Context) = cola(ctx).isNotEmpty() || cola(ctx, "colav").isNotEmpty()
        @Synchronized fun quitar(ctx: Context, huella: String, cual: String = "cola") = guardarCola(ctx, cola(ctx, cual).filter { it.huella != huella }, cual)
        /** Cuántas se pidieron en esta tanda (para decir "3 de 20"). */
        fun total(ctx: Context) = pc(ctx).getInt("total", 0)
        /** Por qué no se pudo separar esa canción (o null). */
        fun motivo(ctx: Context, huella: String): String? = pc(ctx).getString("mal_$huella", null)
        private fun anotar(ctx: Context, huella: String, m: String?) = pc(ctx).edit().apply { if (m == null) remove("mal_$huella") else putString("mal_$huella", m) }.apply()

        fun pedirVarias(ctx: Context, cs: List<MainActivity.Cancion>) {
            val antes = cola(ctx); val nuevas = cs.filter { c -> antes.none { it.huella == c.huella } }
            pc(ctx).edit().putInt("total", (if (antes.isEmpty()) 0 else total(ctx)) + nuevas.size).remove("intento").apply()
            nuevas.forEach { anotar(ctx, it.huella, null) }
            guardarCola(ctx, antes + nuevas); retomar(ctx)
        }
        /** Sigue con lo que quedó pendiente. */
        fun retomar(ctx: Context) {
            if (encolarGuardadas(ctx)) arrancar(ctx)
        }
        private fun encolarGuardadas(ctx: Context): Boolean {
            val l = (cola(ctx).map { "s" to it } + cola(ctx, "colav").map { "v" to it }).filter { (k, c) -> !estados.containsKey(k + c.huella) }
            l.forEach { (k, c) -> encolar(Pedido(c.id, k + c.huella, c.completo, c)) }; return l.isNotEmpty()
        }
        /** 🎺 Trompetas y violines, a partir de la pista «Otros». */
        fun pedirVientos(ctx: Context, c: MainActivity.Cancion) {
            anotar(ctx, "v" + c.huella, null); if (cola(ctx, "colav").none { it.huella == c.huella }) guardarCola(ctx, cola(ctx, "colav") + c, "colav"); retomar(ctx)
        }
        private fun vientos(ctx: VozService, p: Pedido) {
            val c = p.cancion!!; var mal: String? = null; var hecho = false
            try {
                while (Seis.trabajando) { if (p.clave in cancelados) return; Thread.sleep(1000) }
                val k = "v" + c.huella; val van = pc(ctx).getInt("van_$k", 0) + 1; if (van > 6) throw Exception("Android cerró la app varias veces con esta canción. Cierra otras apps e intenta otra vez.")
                pc(ctx).edit().putInt("van_$k", van).commit(); var i = 0; var ult = ""
                hecho = Vientos.separar(ctx, c, if (Mezcla.sonando) 2 else 4, { if (++i % 20 == 0) ctx.descansar(p); p.clave !in cancelados }) { v, t -> if (t != ult) { ult = t; estados[p.clave]?.put("p", v)?.put("txt", t); avisar(JSONObject().put("clave", p.clave).put("p", v).put("txt", t)); ctx.notificar(p.titulo, t, v) } }
            } catch (e: Throwable) { android.util.Log.w("SEPJAT", "Vientos ${p.titulo}", e)
                mal = when (e) { is OutOfMemoryError -> "Faltó memoria. Cierra otras apps e intenta otra vez."; is java.net.UnknownHostException, is java.net.SocketException, is java.net.SocketTimeoutException -> "Se cortó el internet al bajar el motor. Conéctate y toca el botón otra vez: sigue desde donde iba."; is ai.onnxruntime.OrtException -> "El motor no pudo trabajar, casi siempre por falta de memoria. Cierra otras apps e intenta otra vez."; else -> e.message ?: "No se pudo" } }
            if (p.clave in cancelados) return
            pc(ctx).edit().remove("van_v" + c.huella).apply(); quitar(ctx, c.huella, "colav"); if (mal != null) anotar(ctx, "v" + c.huella, mal)
            estados.remove(p.clave); if (hecho) mandarLuego(c)
            avisar(JSONObject().put("clave", p.clave).apply { if (mal != null) put("error", mal) else put("listo", true) })
            ctx.aviso(if (mal != null) "⚠ No se pudieron separar las trompetas" else "🎺 Trompetas y violines listos", p.titulo + (mal?.let { ": $it" } ?: ""))
        }
        fun olvidar() { synchronized(filas) { filas[0].cola.clear() }; estados.keys.filter { it[0] == 's' || it[0] == 't' || it[0] == 'v' }.forEach { estados.remove(it) } }
        fun detenerTodo(ctx: Context) { cola(ctx).reversed().forEach { cancelarClave(ctx, "s" + it.huella) } }

        // ---- 🎸 lo separado se manda solo a Tablaturas JAT, después de separar todo lo que espera ("t" + huella)
        private const val NO = "nohoja1_"      // no tenía notas o falló: no se intenta cada vez que se abre la app
        private val hoyNo: MutableSet<String> = ConcurrentHashMap.newKeySet()      // le faltó memoria: otro día
        private fun mandarLuego(c: MainActivity.Cancion) { if (!estados.containsKey("t" + c.huella)) encolar(Pedido(c.id, "t" + c.huella, c.completo, c)) }
        /** Las que ya estaban separadas y todavía no están en Tablaturas JAT. */
        fun mandarPendientes(ctx: Context, cs: List<MainActivity.Cancion>) {
            val l = cs.filter { c -> !estados.containsKey("t" + c.huella) && !estados.containsKey("s" + c.huella) && c.huella !in hoyNo && !pc(ctx).contains(NO + c.huella) && buscar(ctx, "g" + c.clave).let { it == null || !Partituras.enTablaturas(ctx, it) } }
            if (l.isEmpty()) return; l.forEach { mandarLuego(it) }
            try { arrancar(ctx) } catch (e: Exception) { l.forEach { c -> fila("t").cola.removeAll { it.clave == "t" + c.huella }; estados.remove("t" + c.huella) } }      // la app ya no está al frente: será la próxima vez
        }
        private fun mandar(ctx: VozService, p: Pedido) {
            val c = p.cancion!!
            try { ctx.descansar(p); Partituras.mandar(ctx, c) { t -> estados[p.clave]?.put("txt", t); ctx.notificar(p.titulo, "Para Tablaturas JAT: $t", -1.0) } }
            catch (e: Throwable) { android.util.Log.w("SEPJAT", "Mandar ${p.titulo}", e); if (e is OutOfMemoryError) hoyNo.add(c.huella) else pc(ctx).edit().putBoolean(NO + c.huella, true).apply() }
            estados.remove(p.clave); avisar(JSONObject().put("clave", p.clave).put("listo", true))
        }

        fun pedir(ctx: Context, p: Pedido) { if (estados.containsKey(p.clave)) return; encolar(p); arrancar(ctx) }
        private fun encolar(p: Pedido) {
            estados[p.clave] = JSONObject().put("p", 0.0).put("txt", "En espera…").put("titulo", p.titulo)
            synchronized(filas) { fila(p.clave).cola.add(p) }
        }
        private fun arrancar(ctx: Context) {
            val i = Intent(ctx, VozService::class.java)
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        }

        fun cancelarClave(ctx: Context, clave: String) {
            if (clave[0] == 's') quitar(ctx, clave.drop(1)); if (clave[0] == 'v') { quitar(ctx, clave.drop(1), "colav"); pc(ctx).edit().remove("van_$clave").apply() }
            fila(clave).cola.removeAll { it.clave == clave }
            cancelados.add(clave)
            if (estados.remove(clave) != null) avisar(JSONObject().put("clave", clave).put("cancelado", true))
        }

        /** Estado para la página: listo / trabajando (p, txt) / nada. */
        fun estado(ctx: Context, clave: String): String {
            estados[clave]?.let { return JSONObject(it.toString()).put("trabajando", true).toString() }
            return JSONObject().put("listo", buscar(ctx, clave) != null).toString()
        }

        private fun prefs(ctx: Context) = ctx.getSharedPreferences("voces", Context.MODE_PRIVATE)

        /** Archivo de voz (o de guitarra, si la clave empieza con g) ya separado de esa canción (o null). */
        fun buscar(ctx: Context, clave: String): Uri? {
            val g = esGuitarra(clave)
            // p = punteo, r = rasgueo (🎼 Punteo / Rasgueo)
            val pr = clave.length == 9 && (clave[0] == 'p' || clave[0] == 'r')
            val carpeta = when {
                g -> CARPETA_G
                pr && clave[0] == 'p' -> PunteoRasgueo.CARPETA_P
                pr -> PunteoRasgueo.CARPETA_R
                else -> CARPETA
            }
            val patron = when {
                g -> "Guitarra ${clave.substring(1)} %"
                pr && clave[0] == 'p' -> "Punteo ${clave.substring(1)} %"
                pr -> "Rasgueo ${clave.substring(1)} %"
                else -> "Voz $clave %"
            }
            prefs(ctx).getString(clave, null)?.let { s ->
                val u = Uri.parse(s)
                try { ctx.contentResolver.openFileDescriptor(u, "r")?.use { return u } } catch (e: Exception) {}
                prefs(ctx).edit().remove(clave).apply()
            }
            if (Build.VERSION.SDK_INT < 29) return null
            // después de reinstalar: se busca en Descargas/ReproductorJAT/Voces por el nombre
            for (base in listOf(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, MediaStore.Downloads.EXTERNAL_CONTENT_URI)) {
                try {
                    ctx.contentResolver.query(
                        base, arrayOf(MediaStore.MediaColumns._ID),
                        "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?",
                        arrayOf(carpeta, patron), null
                    )?.use { c ->
                        if (c.moveToFirst()) {
                            val u = ContentUris.withAppendedId(base, c.getLong(0))
                            prefs(ctx).edit().putString(clave, u.toString()).apply()
                            return u
                        }
                    }
                } catch (e: Exception) {}
            }
            return null
        }

        fun avisar(o: JSONObject) = MainActivity.avisoVoz(o.toString())
    }

    private var wl: PowerManager.WakeLock? = null
    @Volatile private var ultimo = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        crearCanal()
        val n = notif("Separando la canción…", -1.0)
        ultimo = startId
        try { if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIF, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(NOTIF, n) }
        catch (e: Exception) { android.util.Log.w("SEPJAT", "Servicio", e); stopSelf(startId); return START_NOT_STICKY }      // Android no lo dejó: sigue el vigilante (Noche)
        if (intent == null) encolarGuardadas(this)      // Android la cerró y la volvió a abrir
        if (wl == null) wl = (getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "jat:voz").apply { setReferenceCounted(false) }
        val nada = synchronized(filas) {
            for (f in filas) if (!f.vivo && f.cola.isNotEmpty()) { f.vivo = true; Thread({ trabajar(f) }, "voz").start() }
            filas.none { it.vivo }
        }
        if (nada) terminar()
        return START_STICKY
    }

    override fun onDestroy() {
        try { wl?.release() } catch (e: Exception) {}
        super.onDestroy()
    }

    private fun terminar() { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(ultimo) }

    private fun trabajar(f: Fila) {
        if (f !== filas[1]) Process.setThreadPriority(5)
        val otraVez = HashSet<String>()
        while (true) {
            val p = f.cola.poll()
            if (p == null) {
                f.haciendo = ""
                var sigue = false; var fin = false
                synchronized(filas) { if (f.cola.isEmpty()) { f.vivo = false; fin = filas.none { it.vivo } } else sigue = true }
                if (sigue) continue
                if (fin) { try { wl?.release() } catch (e: Exception) {}; terminar() }
                return
            }
            if (!estados.containsKey(p.clave)) continue
            cancelados.remove(p.clave); f.haciendo = p.titulo; wl?.acquire(3 * 3600_000L)
            if (p.clave[0] == 't') { mandar(this, p); continue }
            if (p.clave[0] == 'v') { vientos(this, p); continue }
            val t0 = System.currentTimeMillis()
            try {
                separar(p)
                android.util.Log.i("SEPJAT", "LISTO ${p.clave[0]} ${p.titulo} en ${(System.currentTimeMillis() - t0) / 1000} s")
                p.cancion?.let { quitar(this, it.huella); pc(this).edit().remove(NO + it.huella).apply(); mandarLuego(it) }
                estados.remove(p.clave)
                avisar(JSONObject().put("clave", p.clave).put("listo", true))
                if (PunteoRasgueo.esPunteo(p.clave)) aviso("🎼 Punteo y rasgueo listos: ${p.titulo}", "Toca la canción en la app para escucharlos y revisar")
                else { val q = cola(this).size; aviso("✔ Seis pistas listas: ${p.titulo}", if (q > 0) "Van ${total(this) - q} de ${total(this)}. Faltan $q." else "Toca la canción en la app para oírlas") }
            } catch (e: Throwable) {
                if (p.clave in cancelados) continue                       // lo detuvo Jorge (y quizá ya lo pidió otra vez)
                android.util.Log.w("SEPJAT", "FALLO ${p.titulo}", e)
                val txt = when (e) {
                    is OutOfMemoryError -> "El celular se quedó sin memoria."
                    is java.io.IOException -> "No se pudo descargar o guardar (${e.message ?: "revisa el internet"})."
                    else -> e.message ?: e.javaClass.simpleName
                }
                val c = p.cancion
                if (c != null && "espacio" !in txt && "veces" !in txt && otraVez.add(p.clave)) { estados.remove(p.clave); encolar(p); continue }      // una segunda oportunidad, al final de la fila
                if (c != null) { quitar(this, c.huella); anotar(this, c.huella, txt) }
                estados.remove(p.clave); avisar(JSONObject().put("clave", p.clave).put("error", txt))
                aviso("⚠ No se pudo separar", p.titulo + ": " + txt)
            }
        }
    }

    // ---------- Pasos ----------

    private fun separar(p: Pedido) {
        if (PunteoRasgueo.esPunteo(p.clave)) {
            PunteoRasgueo(this).separar(p, { v, txt ->
                estados[p.clave]?.put("p", v)?.put("txt", txt)
                avisar(JSONObject().put("clave", p.clave).put("p", v).put("txt", txt))
                notificar(p.titulo, txt, v)
            }, { p.clave in cancelados })
            return
        }
        val c = p.cancion ?: throw Exception("canción")
        while (Seis.trabajando) { if (p.clave in cancelados) throw Exception("detenida"); Thread.sleep(1000) }      // la separación nocturna le cede el turno
        // si Android cierra la app siempre en el mismo punto, no se queda trabada: pasa a la siguiente
        val aqui = "${c.huella}|${Seis.pedazo(this, c.huella)}|"; val van = (pc(this).getString("intento", "")!!.takeIf { it.startsWith(aqui) }?.substringAfterLast('|')?.toIntOrNull() ?: 0) + 1
        if (van > 3) { pc(this).edit().remove("intento").apply(); throw Exception("Android cerró la app 3 veces en el mismo punto de esta canción.") }
        pc(this).edit().putString("intento", aqui + van).commit()
        Seis.alAvanzar = { v, txt ->
            estados[p.clave]?.put("p", v)?.put("txt", txt)
            avisar(JSONObject().put("clave", p.clave).put("p", v).put("txt", txt))
            notificar(p.titulo, txt, v)
        }
        try { if (!Seis.separar(this, c, if (Mezcla.sonando) 2 else 4) { descansar(p); p.clave !in cancelados }) throw Exception(Seis.estado.ifEmpty { "ya hay otra separándose" }) } finally { Seis.alAvanzar = null }
    }


    /** Si el celular se calienta, espera a que se enfríe. */
    private fun descansar(p: Pedido) {
        if (!Noche.caliente(this)) return
        val txt = "El celular está caliente: descansa un momento y sigue solo"; estados[p.clave]?.put("txt", txt); getSystemService(NotificationManager::class.java).notify(NOTIF, notif(txt, -1.0, p.titulo))
        while (Noche.caliente(this, 410) && p.clave !in cancelados) Thread.sleep(5000)
    }

    // ---------- Notificaciones ----------

    private fun crearCanal() {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CANAL) == null)
                nm.createNotificationChannel(NotificationChannel(CANAL, "Separar canciones", NotificationManager.IMPORTANCE_LOW))
        }
    }

    private fun abrir(): PendingIntent = PendingIntent.getActivity(
        this, 7, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun notif(txt: String, p: Double, titulo: String = "Separador de Pistas"): Notification {
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CANAL) else @Suppress("DEPRECATION") Notification.Builder(this)
        b.setSmallIcon(R.drawable.ic_nota).setContentTitle(titulo).setContentText(txt)
            .setStyle(Notification.BigTextStyle().bigText(txt))
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(abrir())
        if (p >= 0) b.setProgress(1000, (p * 1000).toInt(), false) else b.setProgress(0, 0, true)
        return b.build()
    }

    private var ultNotif = 0L
    private fun notificar(titulo: String, txt: String, p: Double) {
        val ahora = System.currentTimeMillis()
        if (ahora - ultNotif < 1500) return
        ultNotif = ahora
        getSystemService(NotificationManager::class.java).notify(NOTIF, notif(txt, p, titulo))
    }

    private fun aviso(t: String, txt: String) {
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CANAL) else @Suppress("DEPRECATION") Notification.Builder(this)
        b.setSmallIcon(R.drawable.ic_nota).setContentTitle(t).setContentText(txt).setAutoCancel(true).setContentIntent(abrir())
        getSystemService(NotificationManager::class.java).notify(NOTIF + 1, b.build())
    }

}
