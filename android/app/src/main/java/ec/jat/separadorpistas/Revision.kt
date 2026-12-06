package ec.jat.separadorpistas

import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject

/**
 * 🎼 Pantalla de revisión del punteo / rasgueo de una canción.
 *  - Escuchar Punteo · Rasgueo · Guitarra completa, con tiempo grande y saltos de 5 s.
 *  - 📌 "Aquí se oye claro el punteo": marca un ejemplo y la app aprende de ahí.
 *  - ⚠ "Aquí falló": se coló rasgueo · aquí no hay punteo · falta punteo.
 *  - 🔄 Volver a separar con esos ajustes.
 * JanOceans · JAT – Jorge Andrés Toledo · Cuenca, Ecuador · Dic 2026
 */
class Revision(private val a: MainActivity, private val c: MainActivity.Cancion) {

    private val dlg = Dialog(a, android.R.style.Theme_Material_Light_NoActionBar)
    private val main = Handler(Looper.getMainLooper())
    private var mp: MediaPlayer? = null
    private var pista = "p"                         // p = punteo, r = rasgueo, g = guitarra
    private val aj = PunteoRasgueo.ajustes(a, c.clave)
    private var cambios = false

    private val TEXTO = Color.parseColor("#1F2328")
    private val GRIS = Color.parseColor("#5F6670")
    private val MORADO = Color.parseColor("#534AB7")

    private lateinit var txtTiempo: TextView
    private lateinit var barra: SeekBar
    private lateinit var btnPlay: Button
    private lateinit var cajaMarcas: LinearLayout
    private lateinit var txtMetodo: TextView
    private val botonesPista = mutableMapOf<String, Button>()

    private val tic = object : Runnable {
        override fun run() {
            mp?.let { m ->
                try {
                    if (m.duration > 0) { barra.max = m.duration; barra.progress = m.currentPosition }
                    txtTiempo.text = "${mmss(m.currentPosition / 1000.0)} / ${mmss(m.duration / 1000.0)}"
                } catch (e: Exception) {}
            }
            main.postDelayed(this, 250)
        }
    }

    fun mostrar() {
        val raiz = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(a.dp(14), a.dp(14), a.dp(14), a.dp(14)); setBackgroundColor(Color.parseColor("#FBFBFC")) }
        raiz.addView(TextView(a).apply { text = "🎼 ${c.titulo}"; textSize = 22f; setTextColor(TEXTO); typeface = Typeface.DEFAULT_BOLD })
        txtMetodo = TextView(a).apply { textSize = 15f; setTextColor(GRIS); setPadding(0, a.dp(4), 0, a.dp(8)) }
        raiz.addView(txtMetodo)

        // qué escuchar
        val filaP = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
        for ((k, nom) in listOf("p" to "Punteo", "r" to "Rasgueo", "g" to "Guitarra")) {
            val b = a.boton(nom, Color.WHITE, TEXTO).apply { setOnClickListener { cambiarPista(k) } }
            botonesPista[k] = b
            filaP.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = a.dp(6) })
        }
        raiz.addView(filaP)

        // tiempo grande + barra + controles
        txtTiempo = TextView(a).apply { text = "0:00 / 0:00"; textSize = 34f; setTextColor(TEXTO); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; setPadding(0, a.dp(10), 0, a.dp(4)) }
        raiz.addView(txtTiempo)
        barra = SeekBar(a).apply {
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, v: Int, deUsuario: Boolean) { if (deUsuario) mp?.seekTo(v) }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        raiz.addView(barra)
        val filaC = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, a.dp(6), 0, a.dp(10)) }
        val atras = a.boton("⏪ 5 s", Color.parseColor("#E1F5EE"), Color.parseColor("#085041")).apply { setOnClickListener { saltar(-5000) } }
        btnPlay = a.boton("▶", Color.parseColor("#1B9E5A")).apply { textSize = 22f; setOnClickListener { alternar() } }
        val adelante = a.boton("5 s ⏩", Color.parseColor("#E1F5EE"), Color.parseColor("#085041")).apply { setOnClickListener { saltar(5000) } }
        for (b in listOf(atras, btnPlay, adelante)) filaC.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = a.dp(6) })
        raiz.addView(filaC)

        val scroll = ScrollView(a)
        val cuerpo = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(cuerpo)

        // 📌 ejemplo
        cuerpo.addView(titulo("📌 Enséñale un ejemplo"))
        cuerpo.addView(nota("Pon la Guitarra y toca este botón cuando se oiga claro el punteo. La app aprende de esos 4 segundos."))
        cuerpo.addView(a.boton("📌 Aquí se oye claro el punteo", MORADO).apply { setOnClickListener { marcarEjemplo() } }, ancho())

        // ⚠ fallos
        cuerpo.addView(titulo("⚠ Aquí falló"))
        cuerpo.addView(nota("Pon el Punteo, detén donde falló y toca lo que pasa:"))
        cuerpo.addView(a.boton("Se coló rasgueo en el punteo", Color.parseColor("#B26A00")).apply { setOnClickListener { marcarFallo("rasgueo") } }, ancho())
        cuerpo.addView(a.boton("Aquí no hay punteo", Color.parseColor("#B26A00")).apply { setOnClickListener { marcarFallo("nohay") } }, ancho())
        cuerpo.addView(a.boton("Falta punteo aquí", Color.parseColor("#B26A00")).apply { setOnClickListener { marcarFallo("falta") } }, ancho())

        cuerpo.addView(titulo("Tus marcas"))
        cajaMarcas = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        cuerpo.addView(cajaMarcas)

        cuerpo.addView(a.boton("🔄 Volver a separar con estas marcas", Color.parseColor("#1B9E5A")).apply {
            setOnClickListener {
                PunteoRasgueo.guardarAjustes(a, c.clave, aj)
                a.pedirPunteo(c)
                cerrar()
            }
        }, ancho().apply { topMargin = a.dp(14) })
        cuerpo.addView(a.boton("Cerrar", Color.parseColor("#E3E5E8"), TEXTO).apply { setOnClickListener { cerrar() } }, ancho())

        raiz.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        dlg.setContentView(raiz)
        dlg.setOnDismissListener { soltar() }
        pintarMetodo(); pintarMarcas()
        cambiarPista("p")
        main.post(tic)
        dlg.show()
    }

    // ---------- reproducir ----------

    private fun cambiarPista(k: String) {
        val u: Uri? = VozService.buscar(a, k + c.clave)
        if (u == null) { a.toast("Esa pista todavía no existe"); return }
        val pos = mp?.currentPosition ?: 0
        val sonaba = mp?.isPlaying == true
        soltarReproductor()
        pista = k
        for ((kk, b) in botonesPista) (b.background as? GradientDrawable)?.setColor(if (kk == k) Color.parseColor("#E8E4F8") else Color.WHITE)
        try {
            mp = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                setDataSource(a, u)
                prepare()
                seekTo(pos)
                setOnCompletionListener { btnPlay.text = "▶" }
                if (sonaba) start()
            }
            btnPlay.text = if (sonaba) "⏸" else "▶"
        } catch (e: Exception) { a.toast("No se pudo abrir la pista: ${e.message}") }
    }

    private fun alternar() {
        val m = mp ?: return
        if (m.isPlaying) { m.pause(); btnPlay.text = "▶" } else { m.start(); btnPlay.text = "⏸" }
    }

    private fun saltar(ms: Int) { mp?.let { it.seekTo((it.currentPosition + ms).coerceIn(0, maxOf(0, it.duration - 500))) } }

    private fun segundo(): Double = (mp?.currentPosition ?: 0) / 1000.0

    // ---------- marcas ----------

    private fun marcarEjemplo() {
        val t = maxOf(0.0, segundo() - 2.0)
        aj.put("ejemplo", Math.round(t * 10) / 10.0)
        cambios = true
        PunteoRasgueo.guardarAjustes(a, c.clave, aj)
        a.toast("📌 Ejemplo marcado: ${mmss(t)} a ${mmss(t + 4)}")
        pintarMarcas()
    }

    private fun marcarFallo(tipo: String) {
        val t = segundo()
        val l = aj.optJSONArray("fallos") ?: JSONArray().also { aj.put("fallos", it) }
        l.put(JSONObject().put("t", Math.round(t * 10) / 10.0).put("tipo", tipo))
        cambios = true
        PunteoRasgueo.guardarAjustes(a, c.clave, aj)
        a.toast("⚠ Marcado en ${mmss(t)}: ${nombreFallo(tipo)}")
        pintarMarcas()
    }

    private fun pintarMarcas() {
        cajaMarcas.removeAllViews()
        val ej = aj.optDouble("ejemplo", -1.0)
        if (ej >= 0) cajaMarcas.addView(filaMarca("📌 Ejemplo: ${mmss(ej)} a ${mmss(ej + 4)}") { aj.put("ejemplo", -1.0); cambios = true; PunteoRasgueo.guardarAjustes(a, c.clave, aj); pintarMarcas() })
        val l = aj.optJSONArray("fallos") ?: JSONArray()
        for (i in 0 until l.length()) {
            val f = l.optJSONObject(i) ?: continue
            cajaMarcas.addView(filaMarca("⚠ ${mmss(f.optDouble("t"))}: ${nombreFallo(f.optString("tipo"))}") {
                val nueva = JSONArray(); for (j in 0 until l.length()) if (j != i) nueva.put(l.get(j))
                aj.put("fallos", nueva); cambios = true; PunteoRasgueo.guardarAjustes(a, c.clave, aj); pintarMarcas()
            })
        }
        if (cajaMarcas.childCount == 0) cajaMarcas.addView(nota("Todavía no hay marcas: la separación fue automática."))
    }

    private fun filaMarca(txt: String, quitar: () -> Unit) = LinearLayout(a).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, a.dp(4), 0, a.dp(4))
        addView(TextView(a).apply { text = txt; textSize = 18f; setTextColor(TEXTO); typeface = Typeface.DEFAULT_BOLD }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(a.boton("✕", Color.parseColor("#F3D6D6"), Color.parseColor("#8A1F1F")).apply { setOnClickListener { quitar() } })
    }

    private fun pintarMetodo() {
        val m = aj.optString("metodo", "")
        val tramos = aj.optJSONArray("tramos")
        val t = StringBuilder()
        t.append(when (m) {
            "lados" -> "↔ Cada guitarra estaba a un lado: se separó por lados."
            "mezcla" -> "Las dos guitarras están al centro: se separó por el sonido agudo del punteo."
            else -> ""
        })
        val nota = aj.optString("nota", "")
        if (nota.isNotBlank()) t.append(" (").append(nota).append(")")
        if (tramos != null && tramos.length() > 0) {
            t.append("\nPunteo encontrado en: ")
            for (i in 0 until minOf(tramos.length(), 8)) {
                val r = tramos.optJSONArray(i) ?: continue
                if (i > 0) t.append(" · ")
                t.append(mmss(r.optDouble(0))).append("–").append(mmss(r.optDouble(1)))
            }
            if (tramos.length() > 8) t.append(" …")
        }
        txtMetodo.text = t.toString()
    }

    // ---------- ayudas ----------

    private fun nombreFallo(t: String) = when (t) { "rasgueo" -> "se coló rasgueo"; "nohay" -> "no hay punteo"; "falta" -> "falta punteo"; else -> t }
    private fun mmss(s: Double): String { val x = maxOf(0, s.toInt()); return "${x / 60}:${"%02d".format(x % 60)}" }
    private fun titulo(t: String) = TextView(a).apply { text = t; textSize = 20f; setTextColor(TEXTO); typeface = Typeface.DEFAULT_BOLD; setPadding(0, a.dp(14), 0, a.dp(2)) }
    private fun nota(t: String) = TextView(a).apply { text = t; textSize = 16f; setTextColor(GRIS); setPadding(0, 0, 0, a.dp(6)) }
    private fun ancho() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = a.dp(6) }

    private fun soltarReproductor() { try { mp?.release() } catch (e: Exception) {}; mp = null }
    private fun soltar() { main.removeCallbacks(tic); soltarReproductor() }
    private fun cerrar() { soltar(); dlg.dismiss() }
}
