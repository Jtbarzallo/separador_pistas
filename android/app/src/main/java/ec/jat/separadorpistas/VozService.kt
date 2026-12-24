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


        private val cola = LinkedBlockingQueue<Pedido>()
        /** clave → {p: 0..1, txt: "…"} mientras está en cola o trabajando. */
        val estados = ConcurrentHashMap<String, JSONObject>()
        @Volatile var cancelar: String? = null
        @Volatile var vivo = false

        fun pedir(ctx: Context, p: Pedido) {
            if (estados.containsKey(p.clave)) return
            estados[p.clave] = JSONObject().put("p", 0.0).put("txt", "En espera…").put("titulo", p.titulo)
            synchronized(cola) { cola.add(p) }
            val i = Intent(ctx, VozService::class.java)
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        }

        fun cancelarClave(clave: String) {
            cola.removeAll { it.clave == clave }
            cancelar = clave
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
    private var hilo: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        crearCanal()
        val n = notif("Separando la canción…", -1.0)
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIF, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(NOTIF, n)
        if (!vivo) {
            vivo = true
            wl = (getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "jat:voz").apply { acquire(3 * 60 * 60 * 1000L) }
            hilo = Thread({ trabajar() }, "voz").also { it.start() }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        try { wl?.release() } catch (e: Exception) {}
        super.onDestroy()
    }

    private fun trabajar() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
        while (true) {
            val p = cola.poll()
            if (p == null) {
                val vacia = synchronized(cola) { cola.isEmpty().also { if (it) vivo = false } }
                if (vacia) break
                continue
            }
            if (!estados.containsKey(p.clave)) continue
            cancelar = null
            try {
                separar(p)
                estados.remove(p.clave)
                avisar(JSONObject().put("clave", p.clave).put("listo", true))
                if (PunteoRasgueo.esPunteo(p.clave)) aviso("🎼 Punteo y rasgueo listos: ${p.titulo}", "Toca la canción en la app para escucharlos y revisar")
                else aviso("✔ Seis pistas listas: ${p.titulo}", "Toca la canción en la app para oírlas")
            } catch (e: Throwable) {
                estados.remove(p.clave)
                if (cancelar == p.clave) continue
                val txt = when (e) {
                    is OutOfMemoryError -> "El celular se quedó sin memoria."
                    is java.io.IOException -> "No se pudo descargar o guardar (${e.message ?: "revisa el internet"})."
                    else -> e.message ?: e.javaClass.simpleName
                }
                avisar(JSONObject().put("clave", p.clave).put("error", txt))
                aviso("⚠ No se pudo separar", p.titulo + ": " + txt)
            }
        }
        try { wl?.release() } catch (e: Exception) {}
        wl = null
        stopForeground(STOP_FOREGROUND_DETACH)
        stopSelf()
    }

    // ---------- Pasos ----------

    private fun separar(p: Pedido) {
        if (PunteoRasgueo.esPunteo(p.clave)) {
            PunteoRasgueo(this).separar(p, { v, txt ->
                estados[p.clave]?.put("p", v)?.put("txt", txt)
                avisar(JSONObject().put("clave", p.clave).put("p", v).put("txt", txt))
                notificar(p.titulo, txt, v)
            }, { cancelar == p.clave })
            return
        }
        val c = p.cancion ?: throw Exception("canción")
        Seis.alAvanzar = { v, txt ->
            estados[p.clave]?.put("p", v)?.put("txt", txt)
            avisar(JSONObject().put("clave", p.clave).put("p", v).put("txt", txt))
            notificar(p.titulo, txt, v)
        }
        try { if (!Seis.separar(this, c, if (Mezcla.sonando) 2 else 4) { cancelar != p.clave } && cancelar != p.clave) throw Exception(Seis.estado.ifEmpty { "ya hay otra separándose" }) } finally { Seis.alAvanzar = null }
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
