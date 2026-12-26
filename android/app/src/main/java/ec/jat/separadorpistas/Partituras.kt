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

    private fun guardar(ctx: Context, huella: String, nombre: String, datos: ByteArray): Uri {
        val limpio = nombre.replace(Regex("[^\\p{L}\\p{N}() ._-]"), " ").replace(Regex("\\s+"), " ").trim()
        val cr = ctx.contentResolver
        val u = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "Partitura $huella - $limpio"); put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream"); put(MediaStore.MediaColumns.RELATIVE_PATH, CARPETA)
        }) ?: throw java.io.IOException("no se pudo crear el archivo")
        cr.openOutputStream(u, "w")!!.use { it.write(datos) }; return u
    }

    /** Lo que se puede escribir. El orden de los seis primeros es el de las pistas. */
    val QUE = arrayOf("voz", "bajo", "batería", "teclado", "guitarra", "otros", "voz y bajo", "piano", "trompetas", "violines")
    private fun nombre(ctx: Context, s: MainActivity.Cancion, que: String): String {
        val n = leer(ctx).count { it.huella == s.huella && Regex("\\($que( \\d+)?\\)\\.mxl$").containsMatchIn(it.nombre) }
        return s.titulo.take(50) + " ($que${if (n > 0) " ${n + 1}" else ""}).mxl"
    }
    fun escribir(ctx: Context, s: MainActivity.Cancion, que: Int, decir: (String) -> Unit) = when (que) { 0, 1, 6 -> crear(ctx, s, que, decir); 2 -> crearBateria(ctx, s, decir); else -> crearVarias(ctx, s, que, decir) }

    private fun crearBateria(ctx: Context, s: MainActivity.Cancion, decir: (String) -> Unit) {
        val h = Pistas.leer(ctx)[s.huella] ?: throw Exception("Primero separa la canción.")
        decir("Escuchando la batería…")
        val bat = par(ctx, h.uri, 1, false).first; val l = Bateria.escuchar(bat); if (l.size < 12) throw Exception("Casi no encontré golpes de batería en esta canción.")
        decir("Buscando el ritmo…")
        val pulso = Notas.pulso(bat); val nb = Notas.escuchar(Notas.mitad(Notas.mitad(par(ctx, h.uri, 0, true).second!!)), 5512, 30.0, 400.0, .08)
        val parte = Bateria.parte(l, pulso, Notas.primero(nb, l, pulso))
        guardar(ctx, s.huella, nombre(ctx, s, "batería"), Notas.mxl(Notas.xml(s.titulo, Notas.velocidad(pulso), listOf(parte))))
        android.util.Log.i("SEPJAT", "PARTITURA (batería) ${s.titulo}: ${l.size} golpes, ${Math.round(Notas.velocidad(pulso))} por minuto")
    }

    /** Escucha el bajo, la voz y la batería de la canción separada y escribe la partitura. Tarda un poco: en un hilo aparte. */
    private fun crear(ctx: Context, s: MainActivity.Cancion, que: Int, decir: (String) -> Unit) {
        val h = Pistas.leer(ctx)[s.huella] ?: throw Exception("Primero separa la canción.")
        decir("Leyendo la voz y el bajo…")
        val (voz, bajo) = par(ctx, h.uri, 0, true)
        decir("Buscando el ritmo en la batería…")
        val pulso = Notas.pulso(par(ctx, h.uri, 1, false).first)
        decir("Escuchando el bajo…")
        val nb = Notas.escuchar(Notas.mitad(Notas.mitad(bajo!!)), 5512, 30.0, 400.0, .08)
        decir("Escuchando la voz…")
        val nv = Notas.escuchar(voz, 22050, 75.0, 1000.0, .09)
        if (que == 0 && nv.size < 8 || que == 1 && nb.size < 8 || nb.size + nv.size < 8) throw Exception("Casi no encontré notas de ${QUE[que]} en esta canción.")
        decir("Escribiendo la partitura…")
        val i = Notas.primero(nb, nv, pulso); val partes = ArrayList<Notas.Parte>()
        if (que != 1 && nv.size >= 4) partes.add(Notas.Parte("Voz", false, Notas.escribir(nv, pulso, i, true)))
        if (que != 0 && nb.size >= 4) partes.add(Notas.Parte("Bajo", true, Notas.escribir(nb, pulso, i, false)))
        guardar(ctx, s.huella, nombre(ctx, s, QUE[que]), Notas.mxl(Notas.xml(s.titulo, Notas.velocidad(pulso), partes)))
        android.util.Log.i("SEPJAT", "PARTITURA ${s.titulo}: ${nv.size} notas de voz, ${nb.size} de bajo, ${Math.round(Notas.velocidad(pulso))} por minuto")
    }

    /**
     * Guitarra o piano: varias notas a la vez, con el modelo Basic Pitch (Spotify, Apache 2.0; va dentro de la app, 230 KB).
     * El piano reúne teclado, guitarra y otros: el separador suele repartir el piano entre esas tres pistas.
     */
    private fun crearVarias(ctx: Context, s: MainActivity.Cancion, q: Int, decir: (String) -> Unit) {
        val guitarra = q == 4
        val h = Pistas.leer(ctx)[s.huella] ?: throw Exception("Primero separa la canción."); val que = como(q); val t0 = System.currentTimeMillis()
        decir("Buscando el ritmo en la batería…")
        val (bat, tec) = par(ctx, h.uri, 1, !guitarra); val pulso = Notas.pulso(bat)
        val nb = Notas.escuchar(Notas.mitad(Notas.mitad(par(ctx, h.uri, 0, true).second!!)), 5512, 30.0, 400.0, .08)
        val l = escucharVarias(ctx, de(ctx, s, h, q), q, tec, decir)
        if (l.size < 12) throw Exception("Casi no encontré $que en esta canción.")
        decir("Escribiendo la partitura…")
        val i = Notas.primero(nb, l, pulso); val ac = Notas.acordes(l, nb, pulso, i)
        val parte = if (guitarra) Varias.parteGuitarra(l, ac, pulso, i) else Varias.partePiano(l, ac, pulso, i); val nom = QUE[q]; if (!guitarra && q != 7) parte.con(rotulo(q))
        guardar(ctx, s.huella, nombre(ctx, s, nom), Notas.mxl(Notas.xml(s.titulo, Notas.velocidad(pulso), listOf(parte))))
        android.util.Log.i("SEPJAT", "PARTITURA ($nom) ${s.titulo}: ${l.size} notas, ${ac.count { it.isNotEmpty() }} cambios de acorde, ${Math.round(Notas.velocidad(pulso))} por minuto, en ${(System.currentTimeMillis() - t0) / 1000} s")
    }

    private fun como(q: Int) = when (q) { 4 -> "la guitarra"; 3 -> "el teclado"; 5 -> "los otros instrumentos"; 8 -> "las trompetas"; 9 -> "los violines"; else -> "el piano" }
    private fun rotulo(q: Int) = when (q) { 3 -> "Teclado"; 8 -> "Trompetas"; 9 -> "Violines"; else -> "Otros" }
    /** Las notas de guitarra (4), teclado (3), otros (5) o piano (7). [tec]: el teclado ya leído (3 y 7). */
    private fun escucharVarias(ctx: Context, uri: Uri, q: Int, tec: FloatArray?, decir: (String) -> Unit): List<Notas.Nota> {
        val guitarra = q == 4; val que = como(q)
        decir("Escuchando $que…")
        val (gui, otros) = if (q >= 8) par(ctx, uri, 0, true) else par(ctx, uri, 2, !guitarra); val g = when (q) { 3 -> tec!!; 5, 9 -> otros!!; else -> gui }; if (q == 7) for (i in g.indices) g[i] += otros!![i] + (if (i < tec!!.size) tec[i] else 0f)
        val env = OrtEnvironment.getEnvironment(); var ult = 0
        val r = env.createSession(ctx.assets.open("notas.onnx").use { it.readBytes() }, OrtSession.SessionOptions().apply { setIntraOpNumThreads(2) }).use { ses ->
            val nota = ses.outputNames.first { it.endsWith(":1") }; val golpe = ses.outputNames.first { it.endsWith(":2") }; val y = FloatArray(Varias.CUADROS * Varias.TECLAS)
            Varias.mirar(g, { x, a, b ->
                OnnxTensor.createTensor(env, FloatBuffer.wrap(x), longArrayOf(1, Varias.VENTANA.toLong(), 1)).use { t -> ses.run(mapOf(ses.inputNames.first() to t), setOf(nota, golpe)).use { o ->
                    for ((n, d) in listOf(nota to a, golpe to b)) { (o.get(n).get() as OnnxTensor).floatBuffer.get(y); for (i in d.indices) System.arraycopy(y, i * Varias.TECLAS, d[i], 0, Varias.TECLAS) } } }
            }, { p -> val v = (p * 10).toInt() * 10; if (v != ult) { ult = v; decir("Escuchando $que: $v %") } })
        }
        return if (guitarra) Varias.guitarra(r) else Varias.piano(r)
    }

    // ---------------- varios instrumentos en una sola partitura ----------------
    /** «voz y guitarra»: el nombre de lo elegido (la batería no tiene notas para tocar). */
    fun combo(cuales: List<Int>) = cuales.filter { it != 2 }.sorted().joinToString(" y ") { QUE[it] }
    fun hecha(hojas: List<Hoja>, huella: String, cuales: List<Int>) = hojas.lastOrNull { it.huella == huella && it.nombre.endsWith(" (${combo(cuales)}).mxl") }

    /** Lo que ya se escuchó queda guardado un tiempo: probar otra combinación es rápido. No lleva respaldo: vuelve a salir de las pistas. */
    private fun recordar(ctx: Context, huella: String, que: String, oir: () -> List<DoubleArray>): List<DoubleArray> {
        val f = java.io.File(java.io.File(ctx.cacheDir, "oido1").apply { mkdirs() }, "$huella-$que.txt")
        try { if (f.exists()) return f.readLines().filter { it.isNotEmpty() }.map { l -> l.split(' ').map { it.toDouble() }.toDoubleArray() } } catch (e: Exception) {}
        val r = oir(); try { val t = java.io.File(f.path + ".t"); t.writeText(r.joinToString("\n") { it.joinToString(" ") }); t.renameTo(f) } catch (e: Exception) {}
        return r
    }
    private fun List<Notas.Nota>.filas() = map { doubleArrayOf(it.ini, it.fin, it.midi.toDouble()) }
    private fun List<DoubleArray>.notas() = map { Notas.Nota(it[0], it[1], it[2].toInt()) }

    /** Una sola hoja con los instrumentos elegidos, guardada en Descargas. Devuelve el archivo y los que casi no tenían notas. */
    fun juntas(ctx: Context, s: MainActivity.Cancion, cuales: List<Int>, decir: (String) -> Unit): Pair<Uri, List<String>> {
        val (x, no) = hoja(ctx, s, cuales, decir); android.util.Log.i("SEPJAT", "JUNTAS (${combo(cuales)}) ${s.titulo}")
        return guardar(ctx, s.huella, s.titulo.take(50) + " (${combo(cuales)}).mxl", x) to no
    }

    // Tablaturas JAT ya lee el archivo de la guitarra: ahí adentro, al final, van las notas de todos los instrumentos.
    // Caja «free» de MP4 (los reproductores la saltan): [largo]free JATHOJA1 <mxl> [largo del mxl] JATFINH1
    private const val FIN = "JATFINH1"
    fun enTablaturas(ctx: Context, g: Uri): Boolean = try { ctx.contentResolver.openFileDescriptor(g, "r")!!.use { d -> java.io.FileInputStream(d.fileDescriptor).use { f ->
        val n = d.statSize; if (n < 40) false else { f.channel.position(n - 8); val b = ByteArray(8); java.io.DataInputStream(f).readFully(b); String(b, Charsets.ISO_8859_1) == FIN } } } } catch (e: Exception) { false }
    private fun quitarHoja(ctx: Context, g: Uri) = ctx.contentResolver.openFileDescriptor(g, "rw")!!.use { d -> java.io.FileInputStream(d.fileDescriptor).use { f -> java.io.FileOutputStream(d.fileDescriptor).use { o ->
        val n = d.statSize; f.channel.position(n - 12); val b = ByteArray(4); java.io.DataInputStream(f).readFully(b); val k = java.nio.ByteBuffer.wrap(b).int; if (k in 1..5_000_000 && k + 28 < n) o.channel.truncate(n - k - 28) } } }
    /** De qué archivo sale cada instrumento: trompetas y violines tienen el suyo. */
    private fun de(ctx: Context, s: MainActivity.Cancion, h: Pistas.Hecha, q: Int) = if (q < 8) h.uri else Vientos.leer(ctx)[s.huella] ?: throw Exception("Primero separa las trompetas y los violines.")
    fun mandar(ctx: Context, s: MainActivity.Cancion, decir: (String) -> Unit) {
        var g = VozService.buscar(ctx, "g" + s.clave)
        if (g == null) { decir("Preparando la guitarra…"); Seis.prepararGuitarra(ctx, s); g = VozService.buscar(ctx, "g" + s.clave) ?: throw Exception("No encontré la guitarra.") }
        val con = s.huella in Vientos.leer(ctx); val pc = ctx.getSharedPreferences("vientos", Context.MODE_PRIVATE); val ya = enTablaturas(ctx, g); if (ya && (!con || pc.getBoolean("en_" + s.huella, false))) return
        val x = hoja(ctx, s, listOf(0, 1, 3, 4) + (if (con) listOf(8, 9) else listOf(5)), decir).first
        if (ya) quitarHoja(ctx, g)          // la hoja de antes no tenía trompetas y violines por separado
        val b = java.nio.ByteBuffer.allocate(x.size + 28).putInt(x.size + 28).put("freeJATHOJA1".toByteArray()).put(x).putInt(x.size).put(FIN.toByteArray())
        ctx.contentResolver.openOutputStream(g, "wa")!!.use { it.write(b.array()) }
        if (con) pc.edit().putBoolean("en_" + s.huella, true).apply()
        android.util.Log.i("SEPJAT", "MANDADA ${s.titulo}: ${x.size / 1024} KB")
    }

    /** Escribe en una hoja los instrumentos elegidos, todos desde el mismo compás. De a una: así no se llena la memoria. */
    @Synchronized private fun hoja(ctx: Context, s: MainActivity.Cancion, cuales: List<Int>, decir: (String) -> Unit): Pair<ByteArray, List<String>> {
        val h = Pistas.leer(ctx)[s.huella] ?: throw Exception("Primero separa la canción."); val t0 = System.currentTimeMillis(); val van = cuales.filter { it != 2 }.sorted()
        decir("Buscando el ritmo…")
        val pulso = recordar(ctx, s.huella, "pulso") { listOf(Notas.pulso(par(ctx, h.uri, 1, false).first)) }[0]
        val nb = recordar(ctx, s.huella, "bajo") { Notas.escuchar(Notas.mitad(Notas.mitad(par(ctx, h.uri, 0, true).second!!)), 5512, 30.0, 400.0, .08).filas() }.notas()
        val oido = van.mapIndexed { k, q ->
            val d = { t: String -> decir(if (van.size > 1) "Instrumento ${k + 1} de ${van.size}. $t" else t) }
            q to when (q) {
                0 -> { d("Escuchando la voz…"); recordar(ctx, s.huella, QUE[0]) { Notas.escuchar(par(ctx, h.uri, 0, false).first, 22050, 75.0, 1000.0, .09).filas() }.notas() }
                1 -> nb
                else -> recordar(ctx, s.huella, QUE[q]) { escucharVarias(ctx, de(ctx, s, h, q), q, if (q == 3) par(ctx, h.uri, 1, true).second else null, d).filas() }.notas()
            }
        }
        val (si, no) = oido.partition { it.second.size >= 8 }
        if (si.isEmpty()) throw Exception("En esta canción casi no hay notas de ${combo(van)}. Elige otro instrumento.")
        decir("Escribiendo las notas…")
        val i = Notas.primero(nb, si.flatMap { it.second }.sortedBy { it.ini }, pulso); val sin = emptyArray<String>()
        val partes = si.map { (q, l) -> when (q) {
            0 -> Notas.Parte("Voz", false, Notas.escribir(l, pulso, i, true)); 1 -> Notas.Parte("Bajo", true, Notas.escribir(l, pulso, i, false))
            4 -> Varias.parteGuitarra(l, sin, pulso, i); else -> Varias.partePiano(l, sin, pulso, i).con(rotulo(q)) } }
        android.util.Log.i("SEPJAT", "HOJA (${combo(van)}) ${s.titulo}: ${si.joinToString { "${QUE[it.first]} ${it.second.size}" }}, en ${(System.currentTimeMillis() - t0) / 1000} s")
        return Notas.mxl(Notas.xml(s.titulo, Notas.velocidad(pulso), partes)) to no.map { QUE[it.first] }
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
