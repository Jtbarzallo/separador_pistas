package ec.jat.separadorpistas

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 🎼 Punteo / Rasgueo: parte la guitarra ya separada en dos pistas.
 *
 * Cómo funciona (lo mismo que se probó con "No te vayas nunca"):
 *  1. Busca solo los tramos donde los agudos (430–1500 Hz) resaltan sobre los graves (100–430 Hz):
 *     ahí está el punteo. El rasgueo vive en las notas graves y medias.
 *  2. Aprende cómo suena "solo rasgueo" (los tramos sin punteo) y, en los tramos con punteo,
 *     le quita ese sonido de rasgueo: lo que sobra encima es el punteo (con su golpe de cuerda).
 *  3. 📌 Ejemplo: si Jorge marcó un tramo donde se oye claro el punteo, aprende de ahí el umbral
 *     y desde qué nota empieza el punteo.
 *  4. ↔ Lados: si cada guitarra está grabada a un lado, separa por lados (más limpio).
 *  5. ⚠ Fallos: los segundos que Jorge marcó se corrigen (quitar rasgueo, sin punteo, falta punteo).
 *
 * Los ajustes se guardan en la app y DENTRO de las mismas pistas (caja "free" del .m4a):
 * así sobreviven aunque se desinstale la app (respaldo).
 * JanOceans · JAT – Jorge Andrés Toledo · Cuenca, Ecuador · Dic 2026
 */
class PunteoRasgueo(private val ctx: Context) {

    companion object {
        const val CARPETA_P = "Download/ReproductorJAT/Punteos/"
        const val CARPETA_R = "Download/ReproductorJAT/Rasgueos/"
        private const val N = 4096            // tamaño de cada ventana (93 ms)
        private const val H = 512             // salto entre ventanas (12 ms)
        private const val B = N / 2 + 1
        private const val MARCA = "JATAJUSTES"

        /** Claves: "p" + clave de la canción = trabajo de punteo/rasgueo; "r" + clave = archivo de rasgueo. */
        fun esPunteo(clave: String) = clave.length == 9 && clave[0] == 'p'

        private fun prefs(ctx: Context) = ctx.getSharedPreferences("punteo", Context.MODE_PRIVATE)

        /** Ajustes de una canción: {ejemplo: segundos o -1, fallos: [{t, tipo}], metodo, umbral, corte}. */
        fun ajustes(ctx: Context, base: String): JSONObject {
            prefs(ctx).getString(base, null)?.let { try { return JSONObject(it) } catch (e: Exception) {} }
            // después de reinstalar: se leen de las pistas ya guardadas (respaldo)
            for (k in listOf("r$base", "p$base")) {
                val u = VozService.buscar(ctx, k) ?: continue
                leerDeArchivo(ctx, u)?.let { guardarAjustes(ctx, base, it); return it }
            }
            return JSONObject().put("ejemplo", -1.0).put("fallos", JSONArray())
        }

        fun guardarAjustes(ctx: Context, base: String, a: JSONObject) {
            prefs(ctx).edit().putString(base, a.toString()).apply()
        }

        /** Marcas de Jorge: partes donde se oye claro el punteo ("") y partes que fallaron, en orden. Entiende las marcas de antes (una sola). */
        fun marcas(a: JSONObject): List<Marca> {
            val l = ArrayList<Marca>()
            a.optDouble("ejemplo", -1.0).let { if (it >= 0) l.add(Marca(it, 4.0, "")) }
            a.optJSONArray("ejemplos")?.let { for (i in 0 until it.length()) it.optJSONArray(i)?.let { e -> l.add(Marca(e.optDouble(0), e.optDouble(1, 4.0), "")) } }
            a.optJSONArray("fallos")?.let { for (i in 0 until it.length()) it.optJSONObject(i)?.let { e -> val t = e.optDouble("t"); if (e.has("l")) l.add(Marca(t, e.optDouble("l"), e.optString("tipo"))) else l.add(Marca(maxOf(0.0, t - 1.5), 3.0, e.optString("tipo"))) } }
            return l.sortedBy { it.t }
        }
        fun ponerMarcas(a: JSONObject, l: List<Marca>) {
            a.put("ejemplo", -1.0)
            a.put("ejemplos", JSONArray().apply { l.filter { it.tipo.isEmpty() }.forEach { put(JSONArray().put(it.t).put(it.l)) } })
            a.put("fallos", JSONArray().apply { l.filter { it.tipo.isNotEmpty() }.forEach { put(JSONObject().put("t", it.t).put("l", it.l).put("tipo", it.tipo)) } })
        }

        /** Respaldo: cambia los ajustes que van al final de las pistas ya guardadas, sin esperar a separar otra vez. */
        fun respaldar(ctx: Context, base: String, a: JSONObject) {
            val datos = (MARCA + a.toString()).toByteArray(Charsets.UTF_8)
            for (k in listOf("r$base", "p$base")) try {
                val u = VozService.buscar(ctx, k) ?: continue
                ctx.contentResolver.openFileDescriptor(u, "rw")?.use { pfd ->
                    val r = java.io.FileInputStream(pfd.fileDescriptor).channel; val tam = r.size(); val lee = minOf(tam, 200_000L).toInt()
                    val b = ByteBuffer.allocate(lee); r.position(tam - lee); while (b.hasRemaining() && r.read(b) > 0) {}
                    val i = String(b.array(), Charsets.ISO_8859_1).lastIndexOf("free$MARCA"); if (i < 4) return@use
                    val w = FileOutputStream(pfd.fileDescriptor).channel; w.truncate(tam - lee + i - 4); w.position(tam - lee + i - 4)
                    w.write(ByteBuffer.allocate(8 + datos.size).order(ByteOrder.BIG_ENDIAN).putInt(8 + datos.size).put("free".toByteArray(Charsets.US_ASCII)).put(datos).also { it.flip() })
                }
            } catch (e: Exception) { android.util.Log.w("SEPJAT", "Respaldo de marcas", e) }
        }

        /** Lee los ajustes escondidos en la caja "free" del .m4a. */
        fun leerDeArchivo(ctx: Context, u: Uri): JSONObject? = try {
            ctx.contentResolver.openInputStream(u)?.use { s ->
                val d = DataInputStream(s.buffered())
                var res: JSONObject? = null
                while (res == null) {
                    var tam = d.readInt().toLong() and 0xffffffffL
                    val tipo = ByteArray(4).also { d.readFully(it) }.toString(Charsets.US_ASCII)
                    var cab = 8L
                    if (tam == 1L) { tam = d.readLong(); cab = 16L }
                    if (tam == 0L) break
                    val resto = tam - cab
                    if (tipo == "free" && resto in 11L..200_000L) {
                        val b = ByteArray(resto.toInt()); d.readFully(b)
                        val t = b.toString(Charsets.UTF_8)
                        if (t.startsWith(MARCA)) res = JSONObject(t.substring(MARCA.length))
                    } else {
                        var falta = resto
                        while (falta > 0) { val k = d.skip(falta); if (k <= 0) { d.readByte(); falta-- } else falta -= k }
                    }
                }
                res
            }
        } catch (e: Exception) { null }
    }

    // ---------------- FFT (radix 2) ----------------

    private val cosT = FloatArray(N / 2) { cos(2 * PI * it / N).toFloat() }
    private val sinT = FloatArray(N / 2) { sin(2 * PI * it / N).toFloat() }
    private val inv = IntArray(N).also { r ->
        var j = 0
        for (i in 0 until N) {
            r[i] = j
            var bit = N shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j or bit
        }
    }
    private val ven = FloatArray(N) { (0.5 - 0.5 * cos(2 * PI * it / N)).toFloat() }   // Hann

    private fun fft(re: FloatArray, im: FloatArray, inversa: Boolean) {
        for (i in 0 until N) { val j = inv[i]; if (j > i) { var t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t } }
        var largo = 2
        while (largo <= N) {
            val mitad = largo / 2; val paso = N / largo
            var i = 0
            while (i < N) {
                for (k in 0 until mitad) {
                    val c = cosT[k * paso]; val s = if (inversa) sinT[k * paso] else -sinT[k * paso]
                    val a = i + k; val b = a + mitad
                    val tr = re[b] * c - im[b] * s; val ti = re[b] * s + im[b] * c
                    re[b] = re[a] - tr; im[b] = im[a] - ti; re[a] += tr; im[a] += ti
                }
                i += largo
            }
            largo *= 2
        }
        if (inversa) for (i in 0 until N) { re[i] /= N; im[i] /= N }
    }

    // ---------------- Separar ----------------

    fun separar(p: VozService.Pedido, avance: (Double, String) -> Unit, cancelado: () -> Boolean) {
        fun paso(v: Double, t: String) { if (cancelado()) throw InterruptedException("cancelado"); avance(v, t) }
        val base = p.clave.substring(1)
        val uriG = VozService.buscar(ctx, "g$base") ?: throw Exception("Primero separa la guitarra de esta canción.")
        val aj = ajustes(ctx, base)
        val marcas = marcas(aj); val ejemplos = marcas.filter { it.tipo.isEmpty() }

        paso(0.01, "Leyendo la guitarra…")
        val crudo = File(ctx.cacheDir, "pr_crudo_$base.f32")
        val sep = Separador(ctx)
        val (frames, sr) = sep.decodificar(uriG, crudo)
        if (frames < 10000) throw Exception("La pista de guitarra está vacía.")
        val raf = RandomAccessFile(crudo, "r")
        val salP = File(ctx.cacheDir, "pr_p_$base.f32"); val salR = File(ctx.cacheDir, "pr_r_$base.f32")
        val tmpP = File(ctx.cacheDir, "pr_p_$base.m4a"); val tmpR = File(ctx.cacheDir, "pr_r_$base.m4a")
        try {
            val mapa = raf.channel.map(FileChannel.MapMode.READ_ONLY, 0, crudo.length()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
            val n = if (sr == Separador.SR) frames else frames * Separador.SR / sr
            fun muestra(k: Long, c: Int): Float {
                if (k < 0 || k >= n) return 0f
                if (sr == Separador.SR) return mapa.get((2 * k + c).toInt())
                val pos = k.toDouble() * sr / Separador.SR
                val a = pos.toLong().coerceAtMost(frames - 1); val b = (a + 1).coerceAtMost(frames - 1); val f = (pos - a).toFloat()
                return mapa.get((2 * a + c).toInt()) * (1 - f) + mapa.get((2 * b + c).toInt()) * f
            }
            val hz = Separador.SR.toFloat() / N
            val k100 = (100 / hz).toInt(); val k430 = (430 / hz).toInt(); val k1500 = (1500 / hz).toInt()
            val nF = (n / H).toInt() + N / H / 2 + 1   // cubre hasta el final con ventanas completas
            val seg = H.toDouble() / Separador.SR      // segundos por ventana
            val reL = FloatArray(N); val imL = FloatArray(N); val reR = FloatArray(N); val imR = FloatArray(N)
            val mag = FloatArray(B)
            fun cargar(j: Int) {
                val ini = j.toLong() * H - N / 2
                for (i in 0 until N) {
                    reL[i] = muestra(ini + i, 0) * ven[i]; reR[i] = muestra(ini + i, 1) * ven[i]
                    imL[i] = 0f; imR[i] = 0f
                }
                fft(reL, imL, false); fft(reR, imR, false)
            }

            // ---- 1ª pasada: medir agudos/graves en cada ventana ----
            val graves = FloatArray(nF); val razon = FloatArray(nF); val razL = FloatArray(nF); val razR = FloatArray(nF)
            val salto = maxOf(8, nF / 3000)
            val nM = (nF + salto - 1) / salto
            val muestras = FloatArray(nM * B)            // espectros de muestra para aprender el rasgueo
            val ejSum = DoubleArray(B); var ejCuenta = 0
            val enEj = BooleanArray(nF)
            for (e in ejemplos) for (j in (e.t / seg).toInt() until minOf(nF, ((e.t + e.l) / seg).toInt())) enEj[j] = true
            for (j in 0 until nF) {
                cargar(j)
                var lo = 0.0; var hi = 0.0; var loL = 0.0; var hiL = 0.0; var loR = 0.0; var hiR = 0.0
                for (k in 0 until B) {
                    val a = sqrt(reL[k] * reL[k] + imL[k] * imL[k]); val b = sqrt(reR[k] * reR[k] + imR[k] * imR[k])
                    mag[k] = a + b
                    if (k in k100 until k430) { lo += a + b; loL += a; loR += b }
                    else if (k in k430..k1500) { hi += a + b; hiL += a; hiR += b }
                }
                graves[j] = lo.toFloat()
                razon[j] = (hi / (lo + 1e-6)).toFloat()
                razL[j] = (hiL / (loL + 1e-6)).toFloat(); razR[j] = (hiR / (loR + 1e-6)).toFloat()
                if (j % salto == 0) { val o = (j / salto) * B; val gg = (lo + 1e-6).toFloat(); for (k in 0 until B) muestras[o + k] = mag[k] / gg }
                if (enEj[j]) { val gg = lo + 1e-6; for (k in 0 until B) ejSum[k] += mag[k] / gg; ejCuenta++ }
                if (j % 400 == 0) paso(0.05 + 0.40 * j / nF, "Buscando dónde está el punteo: ${100 * j / nF} %")
            }

            // ---- decidir dónde hay punteo ----
            val rs = promedio(razon, 25)
            val mediana = rs.copyOf().also { it.sort() }[rs.size / 2]
            var umbral = maxOf(0.6f, mediana * 1.8f)
            var notaEj = ""
            if (ejCuenta > 20) {
                // cada parte cuenta por separado: el umbral se ajusta a la más suave, para no perder los punteos suaves
                val medias = ejemplos.mapNotNull { e -> val a = (e.t / seg).toInt(); val b = minOf(nF, ((e.t + e.l) / seg).toInt()); if (b - a < 5) null else { var x = 0.0; for (j in a until b) x += rs[j]; x / (b - a) } }
                if (medias.any { it > mediana * 1.25 }) { umbral = (mediana + 0.5 * (medias.minOf { maxOf(it, mediana * 1.25) } - mediana)).toFloat(); notaEj = if (medias.size == 1) "aprendido de 1 parte" else "aprendido de ${medias.size} partes" }
                else notaEj = "el ejemplo no se distingue del rasgueo; usé lo automático"
            }
            val hay = BooleanArray(nF) { rs[it] > umbral }
            var puerta = mayoria(hay, 81)
            for (j in 0 until nF) if (enEj[j]) puerta[j] = true          // lo que marcó Jorge ES punteo
            // fallos que marcó Jorge: falta punteo / aquí no hay punteo
            val fuerza = FloatArray(nF) { 1.3f }
            for (f in marcas) {
                val a = maxOf(0, (f.t / seg).toInt()); val b = minOf(nF, ((f.t + f.l) / seg).toInt())
                when (f.tipo) {
                    "falta" -> for (j in a until b) puerta[j] = true
                    "nohay" -> for (j in a until b) puerta[j] = false
                    "rasgueo" -> for (j in a until b) fuerza[j] = 2.2f
                }
            }
            val g = promedio(dilatar(puerta, 9), 9)

            // ---- ↔ ¿cada guitarra a un lado? ----
            val sL = promedio(razL, 25); val sR = promedio(razR, 25)
            var d = 0.0; var cuenta = 0
            for (j in 0 until nF) if (puerta[j]) { d += ln((sL[j] + 1e-4) / (sR[j] + 1e-4)); cuenta++ }
            if (cuenta > 0) d /= cuenta
            val porLados = cuenta * seg > 2 && abs(d) > 0.4
            val ladoP = if (d > 0) 0 else 1           // 0 = izquierda tiene el punteo

            // ---- aprender el sonido del rasgueo (tramos sin punteo) ----
            paso(0.46, "Aprendiendo cómo suena el rasgueo…")
            val plantilla = FloatArray(B)
            val col = FloatArray(nM);
            for (k in 0 until B) {
                var c = 0
                for (s in 0 until nM) if (!puerta[minOf(nF - 1, s * salto)]) col[c++] = muestras[s * B + k]
                if (c == 0) for (s in 0 until nM) col[c++] = muestras[s * B + k]
                java.util.Arrays.sort(col, 0, c); plantilla[k] = col[c / 2]
            }
            // desde qué frecuencia empieza el punteo (con ejemplo se aprende; si no, 380 Hz)
            var corte = 380f
            if (ejCuenta > 20 && notaEj.startsWith("aprendido")) {
                val k200 = (200 / hz).toInt(); val k600 = (600 / hz).toInt()
                for (k in k200..k600) {
                    var r = 0.0; for (q in k - 2..k + 2) r += ejSum[q] / ejCuenta / (plantilla[q] + 1e-6); r /= 5
                    if (r > 1.6) { corte = maxOf(250f, k * hz); break }
                }
            }
            val kCorte = (corte / hz).toInt()

            // ---- 2ª pasada: separar ----
            val outP = BufferedOutputStream(FileOutputStream(salP), 1 shl 20); val outR = BufferedOutputStream(FileOutputStream(salR), 1 shl 20)
            val bb = ByteBuffer.allocate(16 * H).order(ByteOrder.LITTLE_ENDIAN)
            var picoP = 1e-6f; var picoR = 1e-6f
            try {
                if (porLados) {
                    var k = 0L
                    while (k < n) {
                        val m = minOf(H.toLong(), n - k).toInt()
                        bb.clear(); for (i in 0 until m) { val v = muestra(k + i, ladoP); bb.putFloat(v); bb.putFloat(v); picoP = maxOf(picoP, abs(v)) }
                        outP.write(bb.array(), 0, bb.position())
                        bb.clear(); for (i in 0 until m) { val v = muestra(k + i, 1 - ladoP); bb.putFloat(v); bb.putFloat(v); picoR = maxOf(picoR, abs(v)) }
                        outR.write(bb.array(), 0, bb.position())
                        k += m
                        if ((k / H) % 400 == 0L) paso(0.47 + 0.38 * k / n, "Separando por lados: ${100 * k / n} %")
                    }
                } else {
                    val pRe = FloatArray(N); val pIm = FloatArray(N); val qRe = FloatArray(N); val qIm = FloatArray(N)
                    val acPL = FloatArray(N); val acPR = FloatArray(N); val acRL = FloatArray(N); val acRR = FloatArray(N)
                    val mascara = FloatArray(B)
                    val bR = ByteBuffer.allocate(16 * H).order(ByteOrder.LITTLE_ENDIAN)
                    var escritas = 0L
                    for (j in 0 until nF) {
                        cargar(j)
                        val gj = g[j]
                        val est = graves[j] * fuerza[j]
                        for (k in 0 until B) {
                            if (gj <= 0f || k < kCorte) { mascara[k] = 0f; continue }
                            val a = sqrt(reL[k] * reL[k] + imL[k] * imL[k]) + sqrt(reR[k] * reR[k] + imR[k] * imR[k])
                            val m = (1f - plantilla[k] * est / (a + 1e-9f)).coerceIn(0f, 1f)
                            mascara[k] = m.toDouble().pow(1.5).toFloat() * gj
                        }
                        // canal izquierdo y derecho: punteo = S·máscara ; rasgueo = S − punteo
                        for (c in 0..1) {
                            val re = if (c == 0) reL else reR; val im = if (c == 0) imL else imR
                            for (k in 0 until N) {
                                val kk = if (k <= N / 2) k else N - k
                                val m = mascara[kk]
                                pRe[k] = re[k] * m; pIm[k] = im[k] * m
                                qRe[k] = re[k] - pRe[k]; qIm[k] = im[k] - pIm[k]
                            }
                            fft(pRe, pIm, true); fft(qRe, qIm, true)
                            val ap = if (c == 0) acPL else acPR; val ar = if (c == 0) acRL else acRR
                            for (i in 0 until N) { ap[i] += pRe[i] * ven[i] / 3f; ar[i] += qRe[i] * ven[i] / 3f }
                        }
                        // las primeras H muestras ya están completas: se escriben (sin el relleno inicial de N/2)
                        val desde = j.toLong() * H - N / 2
                        bb.clear(); bR.clear()
                        for (i in 0 until H) {
                            val pos = desde + i
                            if (pos < 0 || pos >= n) continue
                            bb.putFloat(acPL[i]); bb.putFloat(acPR[i]); bR.putFloat(acRL[i]); bR.putFloat(acRR[i])
                            picoP = maxOf(picoP, abs(acPL[i]), abs(acPR[i])); picoR = maxOf(picoR, abs(acRL[i]), abs(acRR[i]))
                            escritas++
                        }
                        outP.write(bb.array(), 0, bb.position()); outR.write(bR.array(), 0, bR.position())
                        for (arr in arrayOf(acPL, acPR, acRL, acRR)) { System.arraycopy(arr, H, arr, 0, N - H); java.util.Arrays.fill(arr, N - H, N, 0f) }
                        if (j % 400 == 0) paso(0.47 + 0.38 * j / nF, "Separando punteo y rasgueo: ${100 * j / nF} %")
                    }
                    // lo que queda al final
                    val falta = (n - escritas).toInt().coerceIn(0, N)
                    val b1 = ByteBuffer.allocate(16 * N).order(ByteOrder.LITTLE_ENDIAN); val b2 = ByteBuffer.allocate(16 * N).order(ByteOrder.LITTLE_ENDIAN)
                    for (i in 0 until falta) { b1.putFloat(acPL[i]); b1.putFloat(acPR[i]); b2.putFloat(acRL[i]); b2.putFloat(acRR[i]) }
                    outP.write(b1.array(), 0, b1.position()); outR.write(b2.array(), 0, b2.position())
                }
            } finally { outP.close(); outR.close() }

            // ---- guardar ajustes y pistas ----
            val tramos = JSONArray()
            run {
                var j = 0
                while (j < nF) {
                    if (puerta[j]) { val a = j; while (j < nF && puerta[j]) j++; tramos.put(JSONArray().put(Math.round(a * seg * 10) / 10.0).put(Math.round(j * seg * 10) / 10.0)) } else j++
                }
            }
            aj.put("metodo", if (porLados) "lados" else "mezcla").put("umbral", umbral.toDouble()).put("corte", corte.toDouble())
                .put("nota", notaEj).put("tramos", tramos).put("fecha", System.currentTimeMillis())
            guardarAjustes(ctx, base, aj); android.util.Log.i("SEPJAT", "PUNTEO en ${tramos.length()} tramos · $notaEj")
            paso(0.86, "Guardando el punteo…")
            codificar(salP, tmpP, minOf(4f, 0.95f / picoP), aj)
            paso(0.93, "Guardando el rasgueo…")
            codificar(salR, tmpR, minOf(1.5f, 0.95f / picoR), aj)
            paso(0.98, "Guardando en Descargas/ReproductorJAT/Punteos y /Rasgueos…")
            guardar("p$base", "Punteo $base - ", CARPETA_P, p.titulo, tmpP)
            guardar("r$base", "Rasgueo $base - ", CARPETA_R, p.titulo, tmpR)
        } finally {
            try { raf.close() } catch (e: Exception) {}
            crudo.delete(); salP.delete(); salR.delete(); tmpP.delete(); tmpR.delete()
        }
    }

    /** Pasa las muestras (con ganancia) a .m4a y le pega los ajustes como caja "free" (respaldo). */
    private fun codificar(crudo: File, m4a: File, ganancia: Float, aj: JSONObject) {
        val enc = Separador.CodificadorAac(m4a)
        try {
            RandomAccessFile(crudo, "r").use { r ->
                val total = crudo.length() / 8
                if (total > 0) {
                    val fb = r.channel.map(FileChannel.MapMode.READ_ONLY, 0, crudo.length()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                    val l = FloatArray(8192); val rr = FloatArray(8192)
                    var k = 0L
                    while (k < total) {
                        val m = minOf(8192L, total - k).toInt()
                        for (i in 0 until m) { l[i] = fb.get((2 * (k + i)).toInt()) * ganancia; rr[i] = fb.get((2 * (k + i) + 1).toInt()) * ganancia }
                        enc.escribir(l, rr, m); k += m
                    }
                }
            }
        } finally { enc.cerrar() }
        val datos = (MARCA + aj.toString()).toByteArray(Charsets.UTF_8)
        FileOutputStream(m4a, true).use { o ->
            val cab = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putInt(8 + datos.size).put("free".toByteArray(Charsets.US_ASCII))
            o.write(cab.array()); o.write(datos)
        }
    }

    /** Copia a Descargas/ReproductorJAT/… (queda aunque se desinstale la app). */
    private fun guardar(clave: String, prefijo: String, carpeta: String, titulo: String, tmp: File) {
        val limpio = titulo.replace(Regex("[^\\p{L}\\p{N} ._-]"), " ").replace(Regex("\\s+"), " ").trim().take(60)
        val nombre = "$prefijo$limpio.m4a"
        val uri: Uri
        if (Build.VERSION.SDK_INT >= 29) {
            VozService.buscar(ctx, clave)?.let { try { ctx.contentResolver.delete(it, null, null) } catch (e: Exception) {} }
            val v = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, nombre)
                put(MediaStore.Downloads.MIME_TYPE, "audio/mp4")
                put(MediaStore.Downloads.RELATIVE_PATH, carpeta)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: throw java.io.IOException("no se pudo crear el archivo")
            ctx.contentResolver.openOutputStream(uri, "w")!!.use { o -> tmp.inputStream().use { it.copyTo(o) } }
            ctx.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        } else {
            val dir = File(ctx.getExternalFilesDir(null), carpeta.trimEnd('/').substringAfterLast('/')).apply { mkdirs() }
            val f = File(dir, nombre); tmp.copyTo(f, true); uri = Uri.fromFile(f)
        }
        ctx.getSharedPreferences("voces", Context.MODE_PRIVATE).edit().putString(clave, uri.toString()).apply()
    }

    // ---------------- ayudas ----------------

    /** Promedio móvil centrado. */
    private fun promedio(x: FloatArray, ancho: Int): FloatArray {
        val s = DoubleArray(x.size + 1); for (i in x.indices) s[i + 1] = s[i] + x[i]
        val h = ancho / 2
        return FloatArray(x.size) { i -> val a = maxOf(0, i - h); val b = minOf(x.size, i + h + 1); ((s[b] - s[a]) / (b - a)).toFloat() }
    }
    private fun promedio(x: BooleanArray, ancho: Int) = promedio(FloatArray(x.size) { if (x[it]) 1f else 0f }, ancho)

    /** Mayoría en una ventana: quita parpadeos cortos. */
    private fun mayoria(x: BooleanArray, ancho: Int): BooleanArray {
        val f = promedio(FloatArray(x.size) { if (x[it]) 1f else 0f }, ancho)
        return BooleanArray(x.size) { f[it] > 0.5f }
    }

    /** Agranda los tramos un poco (para no cortar el golpe de la cuerda). */
    private fun dilatar(x: BooleanArray, ancho: Int): BooleanArray {
        val f = promedio(FloatArray(x.size) { if (x[it]) 1f else 0f }, ancho)
        return BooleanArray(x.size) { f[it] > 0f || x[it] }
    }
}
