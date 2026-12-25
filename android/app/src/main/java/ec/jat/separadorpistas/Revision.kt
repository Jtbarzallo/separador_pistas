package ec.jat.separadorpistas

import android.animation.ValueAnimator
import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.math.abs

/**
 * 🎼 Pantalla de revisión del punteo / rasgueo de una canción.
 *  - Escuchar Guitarra · Punteo · Rasgueo.
 *  - 🌊 Onda ampliada: se arrastra con el dedo, suena al arrastrar y el imán la pega al inicio de la nota.
 *  - 📌 Marcar todas las partes donde se oye claro el punteo: la app aprende de todas juntas.
 *  - ⚠ "Aquí falló": se coló rasgueo · aquí no hay punteo · falta punteo.
 *  - 🔄 Volver a separar con esas marcas.
 * JanOceans · JAT – Jorge Andrés Toledo · Cuenca, Ecuador · Dic 2026
 */
class Revision(private val a: MainActivity, private val c: MainActivity.Cancion) {

    private class Pista(val datos: java.nio.ShortBuffer, val n: Long, val sr: Int, val onda: FloatArray) { @Volatile var golpes = FloatArray(0) }

    private val dlg = Dialog(a, android.R.style.Theme_Material_Light_NoActionBar)
    private val main = Handler(Looper.getMainLooper())
    private val aj = PunteoRasgueo.ajustes(a, c.clave)
    private val marcas = ArrayList(PunteoRasgueo.marcas(aj))
    private val tramos = ArrayList<DoubleArray>()
    private val pistas = HashMap<String, Pista>(); private val leyendo = HashSet<String>()
    private var pista = "g"                         // g = guitarra, p = punteo, r = rasgueo
    private var pos = 0.0; private var iman = true; private var cambios = false; private var abierta = true
    private var anima: ValueAnimator? = null

    private val TEXTO = Color.parseColor("#1F2328"); private val GRIS = Color.parseColor("#5F6670"); private val MORADO = Color.parseColor("#534AB7")
    private val SUAVE = Color.parseColor("#E1F5EE"); private val OSCURO = Color.parseColor("#085041"); private val VERDE = Color.parseColor("#1B9E5A"); private val NARANJA = Color.parseColor("#B26A00")

    private val tocador = Tocador(a) { main.post { pintarPlay() } }
    private val onda = Onda(a, { t -> anima?.cancel(); if (tocador.tocando) tocador.parar(); mover(t); tocador.arrastrar(t) }, { soltarDedo() })
    private val mapa = Mapa(a) { t, toque -> if (tocador.tocando && tocador.repite) tocador.parar(); if (toque) ir(t) else { anima?.cancel(); mover(t); tocador.ir(t) } }
    private lateinit var txtTiempo: TextView; private lateinit var txtMetodo: TextView; private lateinit var txtAviso: TextView; private lateinit var txtCuantas: TextView
    private lateinit var btnPlay: Button; private lateinit var btnRepite: Button; private lateinit var btnIman: Button; private lateinit var btnOtraVez: Button
    private lateinit var cajaMarcas: LinearLayout
    private val botonesPista = mutableMapOf<String, Button>()

    private val tic = object : Runnable { override fun run() { if (tocador.tocando) mover(tocador.donde()); main.postDelayed(this, 33) } }

    fun mostrar() {
        aj.optJSONArray("tramos")?.let { for (i in 0 until it.length()) it.optJSONArray(i)?.let { r -> tramos.add(doubleArrayOf(r.optDouble(0), r.optDouble(1))) } }
        onda.tramos = tramos; mapa.tramos = tramos
        val raiz = columna().apply { setPadding(a.dp(14), a.dp(10), a.dp(14), a.dp(8)); setBackgroundColor(Color.parseColor("#FBFBFC")) }
        raiz.addView(texto("🎼 ${c.titulo}", 20f, TEXTO, true).apply { setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END })
        for ((k, nom) in listOf("g" to "Guitarra", "p" to "Punteo", "r" to "Rasgueo")) botonesPista[k] = a.boton(nom, Color.WHITE, TEXTO).apply { setOnClickListener { cambiarPista(k) } }
        raiz.addView(fila(*botonesPista.values.toTypedArray()), arriba(6))
        txtTiempo = texto("Leyendo el sonido…", 30f, TEXTO, true).apply { gravity = Gravity.CENTER }; raiz.addView(txtTiempo, arriba(4))
        raiz.addView(onda, LinearLayout.LayoutParams(-1, a.dp(150)).apply { topMargin = a.dp(2) })
        raiz.addView(mapa, LinearLayout.LayoutParams(-1, a.dp(40)).apply { topMargin = a.dp(6) })
        btnPlay = a.boton("▶", VERDE).apply { textSize = 22f; contentDescription = "Tocar"; setOnClickListener { if (tocador.tocando) tocador.parar() else { alPunto(); tocador.tocar() }; pintarPlay() } }
        raiz.addView(fila(suave("⏮ Nota", "Nota anterior") { nota(-1) }, btnPlay, suave("Nota ⏭", "Nota siguiente") { nota(1) }), arriba(8))

        val cu = columna(); val scroll = ScrollView(a).apply { addView(cu) }
        btnRepite = suave("🔁 Repetir 4 s", "Repetir 4 segundos") { if (tocador.repite) tocador.parar() else { if (tocador.tocando) tocador.parar(); alPunto(); tocador.tocar(4.0) }; pintarPlay() }
        cu.addView(fila(suave("− 0,1 s", "Una décima antes") { paso(-.1) }, suave("+ 0,1 s", "Una décima después") { paso(.1) }, btnRepite), arriba(8))
        cu.addView(a.boton("📌 Marcar punteo aquí", MORADO).apply { setOnClickListener { marcar("") } }, arriba(8))
        txtAviso = texto("Arrastra la onda hasta donde empieza el punteo y márcalo. Puedes marcar todas las partes que quieras.", 16f, GRIS); cu.addView(txtAviso, arriba(6))
        txtCuantas = texto("", 20f, TEXTO, true); cu.addView(txtCuantas, arriba(10))
        cajaMarcas = columna(); cu.addView(cajaMarcas, arriba(2))
        btnOtraVez = a.boton("🔄 Volver a separar con estas marcas", VERDE).apply { setOnClickListener { guardar(); a.pedirPunteo(c); dlg.dismiss() } }; cu.addView(btnOtraVez, arriba(10))

        cu.addView(texto("⚠ Aquí falló", 20f, TEXTO, true), arriba(16))
        cu.addView(texto("Pon el Punteo, lleva la línea al inicio de lo que falló y toca lo que pasa:", 16f, GRIS))
        for ((t, k) in listOf("Se coló rasgueo en el punteo" to "rasgueo", "Aquí no hay punteo" to "nohay", "Falta punteo aquí" to "falta")) cu.addView(a.boton(t, NARANJA).apply { setOnClickListener { marcar(k) } }, arriba(6))
        btnIman = suave("", "Imán") { iman = !iman; pintarIman() }; pintarIman()
        cu.addView(fila(suave("🔍 Alejar", "Alejar") { onda.ver *= 1.6 }, suave("🔍 Acercar", "Acercar") { onda.ver /= 1.6 }, btnIman), arriba(14))
        txtMetodo = texto("", 15f, GRIS); cu.addView(txtMetodo, arriba(12))
        cu.addView(a.boton("Cerrar", Color.parseColor("#E3E5E8"), TEXTO).apply { setOnClickListener { dlg.dismiss() } }, arriba(10))
        raiz.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        dlg.setContentView(raiz); dlg.setOnDismissListener { soltar() }
        pintarMetodo(); pintarMarcas(); cambiarPista("g"); main.post(tic); dlg.show()
    }

    // ---------- leer el sonido ----------

    private fun cambiarPista(k: String) {
        val u = VozService.buscar(a, k + c.clave) ?: run { a.toast("Esa pista todavía no existe"); return }
        val sonaba = tocador.tocando && !tocador.repite; if (tocador.tocando) mover(tocador.donde())
        pista = k; tocador.quitar(); pintarPlay()
        for ((kk, b) in botonesPista) { (b.background as? GradientDrawable)?.setColor(if (kk == k) MORADO else Color.WHITE); b.setTextColor(if (kk == k) Color.WHITE else TEXTO) }
        pistas[k]?.let { poner(it); if (sonaba) { tocador.tocar(); pintarPlay() }; return }
        onda.picos = FloatArray(0); onda.invalidate(); txtTiempo.text = "Leyendo el sonido…"
        if (!leyendo.add(k)) return
        val app = a.applicationContext; val f = File(app.cacheDir, "rev_$k.s16")
        Thread {
            try {
                val sep = Separador(app).apply { cancelado = { !abierta } }; val (n, sr) = sep.decodificar(u, f, true)
                val d = RandomAccessFile(f, "r").use { it.channel.map(FileChannel.MapMode.READ_ONLY, 0, f.length()) }.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer(); f.delete()      // queda abierto por dentro y se borra solo
                val s = Golpes.Sonido { i -> (d.get((2 * i).toInt()) + d.get((2 * i + 1).toInt())) / 65536f }
                val p = Pista(d, n, sr, Golpes.onda(s, n, sr))
                main.post { if (abierta) { pistas[k] = p; if (pista == k) { poner(p); if (sonaba) { tocador.tocar(); pintarPlay() } } } }
                p.golpes = Golpes.buscar(s, n, sr); android.util.Log.i("SEPJAT", "ONDA $k lista: ${p.golpes.size} notas")
            } catch (e: Throwable) { f.delete(); if (abierta) main.post { if (abierta) { txtTiempo.text = "No se pudo leer"; a.toast("No se pudo abrir la pista: ${e.message}") } } }
            finally { main.post { leyendo.remove(k) } }
        }.start()
    }
    private fun poner(p: Pista) { onda.picos = p.onda; onda.total = p.n.toDouble() / p.sr; mapa.total = onda.total; tocador.cargar(p.datos, p.n, p.sr); tocador.ir(pos); mover(pos) }

    // ---------- moverse ----------

    private fun mover(t: Double) { pos = t.coerceIn(0.0, maxOf(0.0, onda.total)); onda.pos = pos; mapa.pos = pos; if (onda.total > 0) txtTiempo.text = reloj(pos) }
    /** end() en una animación que ya terminó la repite y devolvía la línea al sitio anterior: solo si sigue en marcha. */
    private fun acaba() { anima?.let { if (it.isRunning) it.end() }; anima = null }
    private fun alPunto() { acaba(); tocador.ir(pos) }
    private fun ir(t: Double) {
        if (tocador.tocando && !tocador.repite) { tocador.ir(t); mover(t); return }
        if (tocador.tocando) tocador.parar()
        anima?.cancel(); anima = ValueAnimator.ofFloat(0f, 1f).apply { duration = 180; val de = pos; addUpdateListener { mover(de + (t - de) * it.animatedFraction); if (it.animatedFraction == 1f) tocador.ir(t) }; start() }
    }
    private fun paso(d: Double) { if (tocador.tocando) { mover(tocador.donde()); tocador.parar() }; acaba(); mover(pos + d); tocador.arrastrar(pos) }
    private fun golpes() = pistas[pista]?.golpes ?: FloatArray(0)
    private fun nota(hacia: Int) {
        val g = golpes(); if (g.isEmpty()) { a.toast("Buscando las notas…"); return }
        val t = if (hacia > 0) g.firstOrNull { it > pos + .02 } else g.lastOrNull { it < pos - (if (tocador.tocando) .35 else .02) }
        if (t != null) ir(t.toDouble())
    }
    private fun soltarDedo() {
        tocador.ir(pos); if (!iman) return
        val t = golpes().minByOrNull { abs(it - pos) } ?: return
        if (abs(t - pos) < onda.ver * .06) { ir(t.toDouble()); decir("🧲 Pegado al inicio de la nota") }
    }

    // ---------- marcas ----------

    private fun marcar(tipo: String) {
        if (onda.total <= 0) return
        if (tocador.tocando) { if (!tocador.repite) mover(tocador.donde()); val r = tocador.repite; tocador.parar(); if (r) mover(tocador.donde()) }
        acaba()
        val t = Math.round(pos * 100) / 100.0; val clase = marcas.filter { it.tipo.isEmpty() == tipo.isEmpty() }
        if (clase.any { t >= it.t - .05 && t < it.t + it.l }) { decir("Esta parte ya está marcada"); return }
        val hasta = minOf(clase.filter { it.t > t }.minOfOrNull { it.t } ?: onda.total, onda.total) - t
        if (hasta < .5) { decir("Está muy pegado a otra marca. Alarga esa con +"); return }
        marcas.add(Marca(t, minOf(if (tipo.isEmpty()) 4.0 else 2.0, Math.floor(hasta * 2) / 2), tipo)); marcas.sortBy { it.t }
        cambio(); decir((if (tipo.isEmpty()) "📌 Marcado" else "⚠ ${nombre(tipo)}") + " en ${reloj(t)}")
    }
    private fun cambio() { cambios = true; PunteoRasgueo.ponerMarcas(aj, marcas); PunteoRasgueo.guardarAjustes(a, c.clave, aj); pintarMarcas() }
    private fun guardar() { PunteoRasgueo.guardarAjustes(a, c.clave, aj) }

    private fun pintarMarcas() {
        onda.marcas = marcas; mapa.marcas = marcas; onda.invalidate(); mapa.invalidate(); cajaMarcas.removeAllViews()
        txtCuantas.text = "Partes marcadas: ${marcas.size}"; var n = 0
        for (m in marcas) {
            if (m.tipo.isEmpty()) n++; val quien = if (m.tipo.isEmpty()) "$n" else "⚠"
            fun chico(t: String, d: String, f: () -> Unit) = a.boton(t, SUAVE, OSCURO).apply { contentDescription = "$d $quien"; setOnClickListener { f() } }
            cajaMarcas.addView(LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL
                addView(a.boton("$quien   ${reloj(m.t)} · ${dur(m.l)}" + if (m.tipo.isEmpty()) "" else "\n${nombre(m.tipo)}", Color.TRANSPARENT, if (m.tipo.isEmpty()) OSCURO else NARANJA).apply { gravity = Gravity.START or Gravity.CENTER_VERTICAL; contentDescription = "Ir a la parte $quien"; setPadding(0, a.dp(6), 0, a.dp(6)); setOnClickListener { ir(m.t) } }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(chico("−", "Más corta") { m.l = maxOf(.5, m.l - .5); cambio() }, LinearLayout.LayoutParams(a.dp(46), -2))
                addView(chico("+", "Más larga") { val tope = marcas.filter { it.tipo.isEmpty() == m.tipo.isEmpty() && it.t > m.t }.minOfOrNull { it.t } ?: onda.total; if (m.t + m.l + .5 <= tope) { m.l += .5; cambio() } else decir("Ya llega a la parte siguiente") }, LinearLayout.LayoutParams(a.dp(46), -2).apply { marginStart = a.dp(6) })
                addView(a.boton("✕", Color.parseColor("#F3D6D6"), Color.parseColor("#8A1F1F")).apply { contentDescription = "Borrar la parte $quien"; setOnClickListener { marcas.remove(m); cambio(); decir("Borrada. Las otras siguen marcadas.") } }, LinearLayout.LayoutParams(a.dp(46), -2).apply { marginStart = a.dp(6) })
            }, arriba(6))
        }
        if (marcas.isEmpty()) cajaMarcas.addView(texto("Todavía no hay marcas: la separación fue automática.", 16f, GRIS))
        btnOtraVez.visibility = if (cambios || marcas.isNotEmpty()) View.VISIBLE else View.GONE
    }

    // ---------- textos y ayudas ----------

    private fun pintarMetodo() {
        val n = aj.optString("nota", "")
        txtMetodo.text = when (aj.optString("metodo", "")) { "lados" -> "↔ Cada guitarra estaba a un lado: se separó por lados."; "mezcla" -> "Las dos guitarras están al centro: se separó por el sonido agudo del punteo."; else -> "" } + if (n.isBlank()) "" else " ($n)"
    }
    private fun pintarPlay() { val t = tocador.tocando; val r = tocador.repite; btnPlay.text = if (t) "❚❚" else "▶"; btnPlay.contentDescription = if (t) "Pausar" else "Tocar"; btnRepite.text = if (r) "■ Parar" else "🔁 Repetir 4 s"; if (!t && onda.total > 0) mover(tocador.donde()) }
    private fun pintarIman() { btnIman.text = if (iman) "🧲 Imán: SÍ" else "🧲 Imán: NO" }
    private fun decir(t: String) { txtAviso.text = t; txtAviso.setTextColor(OSCURO) }
    private fun nombre(t: String) = when (t) { "rasgueo" -> "Se coló rasgueo"; "nohay" -> "No hay punteo"; "falta" -> "Falta punteo"; else -> t }
    private fun reloj(s: Double) = "%d:%04.1f".format(java.util.Locale.US, (s / 60).toInt(), Math.floor(s % 60 * 10) / 10).replace('.', ',')
    private fun dur(l: Double) = (if (l % 1 == 0.0) "${l.toInt()}" else "$l".replace('.', ',')) + " s"
    private fun columna() = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
    private fun texto(t: String, sp: Float, color: Int, negrita: Boolean = false) = TextView(a).apply { text = t; textSize = sp; setTextColor(color); if (negrita) typeface = Typeface.DEFAULT_BOLD }
    private fun suave(t: String, d: String, f: () -> Unit) = a.boton(t, SUAVE, OSCURO).apply { textSize = 16f; contentDescription = d; setPadding(a.dp(4), a.dp(8), a.dp(4), a.dp(8)); setOnClickListener { f() } }
    private fun fila(vararg v: View) = LinearLayout(a).apply { v.forEachIndexed { i, x -> addView(x, LinearLayout.LayoutParams(0, -1, 1f).apply { if (i > 0) marginStart = a.dp(6) }) } }
    private fun arriba(m: Int) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = a.dp(m) }

    private fun soltar() {
        abierta = false; anima?.cancel(); main.removeCallbacks(tic); tocador.cerrar(); pistas.clear()
        if (cambios) { val app = a.applicationContext; Thread { PunteoRasgueo.respaldar(app, c.clave, aj) }.start() }
    }
}
