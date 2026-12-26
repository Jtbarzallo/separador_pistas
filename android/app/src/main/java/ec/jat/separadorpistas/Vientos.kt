package ec.jat.separadorpistas

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.nio.FloatBuffer

/**
 * 🎺 Parte la pista «Otros» en dos: trompetas (y demás vientos) y lo que queda (violines…). Modelo de Ultimate Vocal Remover (Anjok07 y aufr33, MIT).
 * El resultado va en un archivo aparte, junto a las seis pistas: canal izquierdo trompetas, derecho violines. Las seis pistas no se tocan (las usan JAT 8D y Tablaturas JAT).
 */
object Vientos {
    private const val URL_MOTOR = "https://raw.githubusercontent.com/Jtbarzallo/separador_pistas/main/modelos/vientos.onnx"
    private const val TAM = 57730406L; private const val SHA = "8efcfcbe8368849cbe9c13f1486b38dd83e7d8d12d4886ecb7375dbafb5d595b"
    const val MB = 58
    @Volatile var trabajando = false; private set
    private fun motor(ctx: Context) = File(File(ctx.filesDir, "motor_vientos").apply { mkdirs() }, "vientos1.onnx")
    fun listo(ctx: Context) = motor(ctx).length() == TAM

    /** huella → archivo de trompetas y violines ya hecho. */
    fun leer(ctx: Context): Map<String, Uri> {
        val m = HashMap<String, Uri>(); if (Build.VERSION.SDK_INT < 29) return m
        try { val base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            ctx.contentResolver.query(base, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME), "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?", arrayOf("${Pistas.CARPETA}%"), null)?.use { c ->
                while (c.moveToNext()) Regex("^Vientos ([0-9a-f]{12})").find(c.getString(1) ?: "")?.let { m[it.groupValues[1]] = ContentUris.withAppendedId(base, c.getLong(0)) } }
        } catch (e: Exception) { android.util.Log.w("SEPJAT", "Vientos", e) }
        return m
    }
    private fun pc(ctx: Context) = ctx.getSharedPreferences("vientos", Context.MODE_PRIVATE)
    /** Qué parte de «Otros» son trompetas, de 0 a 100 (-1: no se sabe). */
    fun cuanto(ctx: Context, huella: String) = pc(ctx).getInt(huella, -1)

    /** Baja el motor una sola vez; si se corta, sigue desde donde iba. */
    private fun bajar(ctx: Context, sigue: () -> Boolean, decir: (Double, String) -> Unit): Boolean {
        val f = motor(ctx); if (f.length() == TAM) return true; val t = File(f.path + ".tmp"); if (t.length() > TAM) t.delete()
        val c = URL(URL_MOTOR).openConnection() as HttpURLConnection; c.connectTimeout = 20000; c.readTimeout = 30000; c.setRequestProperty("Accept-Encoding", "identity")
        if (t.length() in 1 until TAM) c.setRequestProperty("Range", "bytes=${t.length()}-")
        if (t.length() < TAM) try {
            val r = c.responseCode; if (r != 200 && r != 206) throw java.io.IOException("el servidor respondió $r"); var va = if (r == 206) t.length() else 0L; val b = ByteArray(1 shl 16)
            c.inputStream.use { e -> FileOutputStream(t, r == 206).use { o -> while (true) { val n = e.read(b); if (n < 0) break; if (!sigue()) return false; o.write(b, 0, n); va += n; if ((va shr 20) != ((va - n) shr 20)) decir(0.0, "Bajando el motor de trompetas: ${va shr 20} de $MB MB (solo esta vez)") } } }
        } finally { c.disconnect() }
        decir(0.0, "Revisando el motor…"); val d = java.security.MessageDigest.getInstance("SHA-256"); val b = ByteArray(1 shl 16); t.inputStream().use { while (true) { val n = it.read(b); if (n < 0) break; d.update(b, 0, n) } }
        if (d.digest().joinToString("") { "%02x".format(it) } != SHA) { t.delete(); throw java.io.IOException("el motor llegó dañado; intenta otra vez") }
        if (!t.renameTo(f)) throw java.io.IOException("no se pudo guardar el motor"); return true
    }

    /** Devuelve true si terminó. Anota cada pedazo: si se interrumpe, sigue desde ahí. Se llama desde un hilo propio. */
    fun separar(ctx: Context, s: MainActivity.Cancion, hilos: Int, sigue: () -> Boolean, decir: (Double, String) -> Unit): Boolean {
        trabajando = true; Process.setThreadPriority(5); var ses: OrtSession? = null; val dir = File(ctx.noBackupFilesDir, "vientos").apply { mkdirs() }
        try {
            if (!bajar(ctx, sigue, decir)) return false
            val h = Pistas.leer(ctx)[s.huella] ?: throw Exception("Primero separa la canción en seis pistas.")
            decir(0.0, "Leyendo la pista «Otros»…")
            val p = Pistas.Par(ctx, h.uri, 2); val x: ShortArray
            try { p.ir(0); val n = p.cuadros.toInt(); x = ShortArray(n); val M = 1024; val b = ShortArray(M * 2); var k = 0; while (k < n) { p.leer(b, 0, M, 2); val c = minOf(M, n - k); for (j in 0 until c) x[k + j] = b[2 * j + 1]; k += c } } finally { p.cerrar() }
            if (x.none { it > 300 || it < -300 }) throw Exception("En esta canción la pista «Otros» está casi en silencio: no hay trompetas ni violines que separar.")
            val b = Bandas(x); val V = Bandas.V; val U = Bandas.UTIL; val B = Bandas.BINS; val n = (b.cuadros + U - 1) / U; val y = FloatArray(B * V)
            var max = 0f; for (t in 0 until b.cuadros step V) { if (!sigue()) return false; max = maxOf(max, b.mirar(t, V, y)) }
            val f = File(dir, "${s.huella}.u8"); dir.listFiles()?.forEach { if (it != f) it.delete() }
            RandomAccessFile(f, "rw").use { m ->
                val pasos = U * B; var i = (f.length() / pasos).toInt().coerceAtMost(n); m.setLength(i.toLong() * pasos); m.seek(i.toLong() * pasos)
                val env = OrtEnvironment.getEnvironment(); val e = FloatArray(2 * B * V); val r = FloatArray(2 * B * U); val q = ByteArray(pasos); var ms = 0L; var van = 0
                while (i < n) {
                    if (!sigue()) return false
                    val falta = if (van > 2) Math.ceil(ms / 60000.0 / van * (n - i)).toInt().let { if (it <= 1) " · falta 1 min o menos" else " · faltan unos $it min" } else ""
                    decir(i.toDouble() / n, "Separando trompetas y violines: ${i * 100 / n} %$falta")
                    val t0 = System.currentTimeMillis(); val alto = b.mirar(i * U - Bandas.O, V, y)
                    if (alto < max * .002f) q.fill(-1)                     // silencio: no se gasta batería
                    else {
                        if (ses == null) ses = env.createSession(motor(ctx).path, OrtSession.SessionOptions().apply { setIntraOpNumThreads(hilos); setOptimizationLevel(OrtSession.SessionOptions.OptLevel.NO_OPT); setCPUArenaAllocator(false); setMemoryPatternOptimization(false) })
                        for (j in y.indices) { e[j] = y[j] / max; e[j + y.size] = e[j] }
                        OnnxTensor.createTensor(env, FloatBuffer.wrap(e), longArrayOf(1, 2, B.toLong(), V.toLong())).use { t -> ses!!.run(mapOf("x" to t)).use { o -> (o[0] as OnnxTensor).floatBuffer.get(r) } }
                        for (c in 0 until U) for (k in 0 until B) q[c * B + k] = ((r[k * U + c] + r[(B + k) * U + c]) * 127.5f + .5f).toInt().coerceIn(0, 255).toByte()
                        ms += System.currentTimeMillis() - t0; van++
                    }
                    m.write(q); i++
                }
                try { ses?.close() } catch (e: Exception) {}; ses = null; decir(1.0, "Guardando…")
                val sal = File(dir, "listo.m4a"); val enc = Separador.CodificadorAac(sal); var ev = 0.0; var er = 0.0; var lee = ByteArray(0); var desde = -1
                try { b.repartir({ t, d -> val z = t / U; if (z != desde) { if (lee.isEmpty()) lee = ByteArray(pasos); m.seek(z.toLong() * pasos); m.readFully(lee); desde = z }; System.arraycopy(lee, t % U * B, d, 0, B) }, { v, o, k -> for (j in 0 until k) { ev += v[j] * v[j]; er += o[j] * o[j] }; enc.escribir(v, o, k) }) } finally { enc.cerrar() }
                guardar(ctx, s, sal); pc(ctx).edit().putInt(s.huella, (100 * ev / (ev + er + 1e-9)).toInt()).apply()
                android.util.Log.i("SEPJAT", "VIENTOS ${s.titulo}: ${x.size / Pistas.SR} s de música en ${ms / 1000} s, trompetas ${cuanto(ctx, s.huella)} %")
            }
            dir.listFiles()?.forEach { it.delete() }; return true
        } finally { try { ses?.close() } catch (e: Exception) {}; trabajando = false }
    }
    private fun guardar(ctx: Context, s: MainActivity.Cancion, tmp: File) {
        val limpio = s.titulo.replace(Regex("[^\\p{L}\\p{N} ._-]"), " ").replace(Regex("\\s+"), " ").trim().take(60); val cr = ctx.contentResolver
        val u = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, "Vientos ${s.huella} - $limpio.m4a"); put(MediaStore.MediaColumns.MIME_TYPE, "audio/mp4"); put(MediaStore.MediaColumns.RELATIVE_PATH, Pistas.CARPETA); put(MediaStore.MediaColumns.IS_PENDING, 1) }) ?: throw java.io.IOException("no se pudo crear el archivo")
        try { cr.openOutputStream(u, "w")!!.use { o -> tmp.inputStream().use { it.copyTo(o) } } } catch (e: Exception) { cr.delete(u, null, null); throw e }
        cr.update(u, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
    }
}
