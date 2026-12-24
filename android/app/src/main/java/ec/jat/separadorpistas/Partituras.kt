package ec.jat.separadorpistas

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.nio.FloatBuffer
import java.util.zip.ZipInputStream

/** Las partituras de cada canción: archivos MXL o XML en Descargas/SeparadorJAT/Partituras (quedan aunque se desinstale la app). */
object Partituras {
    const val CARPETA = "Download/SeparadorJAT/Partituras/"
    class Hoja(val uri: Uri, val nombre: String, val huella: String)

    fun leer(ctx: Context): List<Hoja> {
        val l = ArrayList<Hoja>(); if (Build.VERSION.SDK_INT < 29) return l
        try {
            val base = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            ctx.contentResolver.query(base, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME), "${MediaStore.MediaColumns.RELATIVE_PATH} = ?", arrayOf(CARPETA), MediaStore.MediaColumns.DATE_ADDED)?.use { c ->
                while (c.moveToNext()) Regex("^Partitura ([0-9a-f]{12}) - (.*)$").find(c.getString(1) ?: "")?.let { l.add(Hoja(ContentUris.withAppendedId(base, c.getLong(0)), it.groupValues[2], it.groupValues[1])) }
            }
        } catch (e: Exception) { android.util.Log.w("SEPJAT", "Partituras", e) }
        return l
    }

    private fun guardar(ctx: Context, huella: String, nombre: String, datos: ByteArray) {
        val limpio = nombre.replace(Regex("[^\\p{L}\\p{N}() ._-]"), " ").replace(Regex("\\s+"), " ").trim()
        val cr = ctx.contentResolver
        val u = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "Partitura $huella - $limpio"); put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream"); put(MediaStore.MediaColumns.RELATIVE_PATH, CARPETA)
        }) ?: throw java.io.IOException("no se pudo crear el archivo")
        cr.openOutputStream(u, "w")!!.use { it.write(datos) }
    }

    /** Escucha el bajo, la voz y la batería de la canción separada y escribe la partitura. Tarda un poco: en un hilo aparte. */
    fun crear(ctx: Context, s: MainActivity.Cancion, decir: (String) -> Unit) {
        val h = Pistas.leer(ctx)[s.huella] ?: throw Exception("Primero separa la canción.")
        decir("Leyendo la voz y el bajo…")
        val (voz, bajo) = par(ctx, h.uri, 0, true)
        decir("Buscando el ritmo en la batería…")
        val pulso = Notas.pulso(par(ctx, h.uri, 1, false).first)
        decir("Escuchando el bajo…")
        val nb = Notas.escuchar(Notas.mitad(Notas.mitad(bajo!!)), 5512, 30.0, 400.0, .08)
        decir("Escuchando la voz…")
        val nv = Notas.escuchar(voz, 22050, 75.0, 1000.0, .09)
        if (nb.size + nv.size < 8) throw Exception("Casi no encontré notas de voz ni de bajo en esta canción.")
        decir("Escribiendo la partitura…")
        val i = Notas.primero(nb, nv, pulso); val partes = ArrayList<Notas.Parte>()
        if (nv.size >= 4) partes.add(Notas.Parte("Voz", false, Notas.escribir(nv, pulso, i, true)))
        if (nb.size >= 4) partes.add(Notas.Parte("Bajo", true, Notas.escribir(nb, pulso, i, false)))
        val n = leer(ctx).count { it.huella == s.huella && "(voz y bajo" in it.nombre }
        guardar(ctx, s.huella, s.titulo.take(50) + " (voz y bajo${if (n > 0) " ${n + 1}" else ""}).mxl", Notas.mxl(Notas.xml(s.titulo, Notas.velocidad(pulso), partes)))
        android.util.Log.i("SEPJAT", "PARTITURA ${s.titulo}: ${nv.size} notas de voz, ${nb.size} de bajo, ${Math.round(Notas.velocidad(pulso))} por minuto")
    }

    /**
     * Guitarra o piano: varias notas a la vez, con el modelo Basic Pitch (Spotify, Apache 2.0; va dentro de la app, 230 KB).
     * El piano reúne teclado, guitarra y otros: el separador suele repartir el piano entre esas tres pistas.
     */
    fun crearVarias(ctx: Context, s: MainActivity.Cancion, guitarra: Boolean, decir: (String) -> Unit) {
        val h = Pistas.leer(ctx)[s.huella] ?: throw Exception("Primero separa la canción."); val que = if (guitarra) "la guitarra" else "el piano"; val t0 = System.currentTimeMillis()
        decir("Buscando el ritmo en la batería…")
        val (bat, tec) = par(ctx, h.uri, 1, !guitarra); val pulso = Notas.pulso(bat)
        val nb = Notas.escuchar(Notas.mitad(Notas.mitad(par(ctx, h.uri, 0, true).second!!)), 5512, 30.0, 400.0, .08)
        decir("Escuchando $que…")
        val (g, otros) = par(ctx, h.uri, 2, !guitarra); if (!guitarra) for (i in g.indices) g[i] += otros!![i] + (if (i < tec!!.size) tec[i] else 0f)
        val env = OrtEnvironment.getEnvironment(); var ult = 0
        val r = env.createSession(ctx.assets.open("notas.onnx").use { it.readBytes() }, OrtSession.SessionOptions().apply { setIntraOpNumThreads(2) }).use { ses ->
            val nota = ses.outputNames.first { it.endsWith(":1") }; val golpe = ses.outputNames.first { it.endsWith(":2") }; val y = FloatArray(Varias.CUADROS * Varias.TECLAS)
            Varias.mirar(g, { x, a, b ->
                OnnxTensor.createTensor(env, FloatBuffer.wrap(x), longArrayOf(1, Varias.VENTANA.toLong(), 1)).use { t -> ses.run(mapOf(ses.inputNames.first() to t), setOf(nota, golpe)).use { o ->
                    for ((n, d) in listOf(nota to a, golpe to b)) { (o.get(n).get() as OnnxTensor).floatBuffer.get(y); for (i in d.indices) System.arraycopy(y, i * Varias.TECLAS, d[i], 0, Varias.TECLAS) } } }
            }, { p -> val v = (p * 10).toInt() * 10; if (v != ult) { ult = v; decir("Escuchando $que: $v %") } })
        }
        val l = if (guitarra) Varias.guitarra(r) else Varias.piano(r)
        if (l.size < 12) throw Exception("Casi no encontré $que en esta canción.")
        decir("Escribiendo la partitura…")
        val i = Notas.primero(nb, l, pulso); val ac = Notas.acordes(l, nb, pulso, i)
        val parte = if (guitarra) Varias.parteGuitarra(l, ac, pulso, i) else Varias.partePiano(l, ac, pulso, i); val nom = if (guitarra) "guitarra" else "piano"
        val n = leer(ctx).count { it.huella == s.huella && "($nom" in it.nombre }
        guardar(ctx, s.huella, s.titulo.take(50) + " ($nom${if (n > 0) " ${n + 1}" else ""}).mxl", Notas.mxl(Notas.xml(s.titulo, Notas.velocidad(pulso), listOf(parte))))
        android.util.Log.i("SEPJAT", "PARTITURA ($nom) ${s.titulo}: ${l.size} notas, ${ac.count { it.isNotEmpty() }} cambios de acorde, ${Math.round(Notas.velocidad(pulso))} por minuto, en ${(System.currentTimeMillis() - t0) / 1000} s")
    }

    /** Un par de pistas a 22050 muestras por segundo. */
    private fun par(ctx: Context, u: Uri, i: Int, dos: Boolean): Pair<FloatArray, FloatArray?> {
        val p = Pistas.Par(ctx, u, i)
        try {
            p.ir(0); val n = p.cuadros.toInt(); val M = 1024; val x = ShortArray(M * 6); var a = FloatArray(n); val b = if (dos) FloatArray(n) else null; var k = 0
            while (k < n) { p.leer(x, 0, M); val c = minOf(M, n - k); for (j in 0 until c) { a[k + j] = x[j * 6] / 32768f; b?.set(k + j, x[j * 6 + 1] / 32768f) }; k += c }
            a = Notas.mitad(a); return a to b?.let { Notas.mitad(it) }
        } finally { p.cerrar() }
    }

    /** El XML de adentro, sea .mxl (comprimido) o .xml/.musicxml. */
    fun xml(ctx: Context, u: Uri): String {
        val d = ctx.contentResolver.openInputStream(u)!!.use { it.readBytes() }
        if (d.size > 2 && d[0] == 'P'.code.toByte() && d[1] == 'K'.code.toByte()) {
            var mejor: ByteArray? = null
            ZipInputStream(d.inputStream()).use { z -> while (true) { val e = z.nextEntry ?: break; if (!e.name.startsWith("META-INF") && (e.name.endsWith(".xml", true) || e.name.endsWith(".musicxml", true)) && mejor == null) mejor = z.readBytes() } }
            return texto(mejor ?: throw Exception("El archivo no trae una partitura."))
        }
        return texto(d)
    }
    private fun texto(b: ByteArray): String {
        val t = if (b.size > 2 && (b[0] == 0xFF.toByte() || b[0] == 0xFE.toByte())) String(b, Charsets.UTF_16) else String(b, Charsets.UTF_8).removePrefix("\uFEFF")
        if (!t.contains("<score-partwise") && !t.contains("<score-timewise")) throw Exception("Ese archivo no es una partitura MusicXML."); return t
    }

    /** Agrega a la canción una partitura que ya tenías (por ejemplo, de MuseScore). */
    fun agregar(ctx: Context, s: MainActivity.Cancion, u: Uri) {
        xml(ctx, u)          // comprueba que sí sea una partitura
        var n = ctx.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "${s.titulo}.mxl"
        if (!Regex("\\.(mxl|xml|musicxml)$", RegexOption.IGNORE_CASE).containsMatchIn(n)) n += ".mxl"
        guardar(ctx, s.huella, n.replace(Regex("^Partitura [0-9a-f]{12} - "), ""), ctx.contentResolver.openInputStream(u)!!.use { it.readBytes() })
    }
}
