package ec.jat.separadorpistas

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.text.Editable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.lang.ref.WeakReference

/**
 * Separador de Pistas JAT: separa cada canción en seis pistas (voz, bajo, batería, teclado, guitarra y otros) dentro del
 * celular y sin internet, y reúne en un solo lugar las canciones, sus pistas y sus partituras.
 * Las pistas quedan en el mismo formato y carpeta de JAT 8D: lo que separa una app le sirve a la otra.
 *
 * JanOceans · JAT – Jorge Andrés Toledo · Cuenca, Ecuador · Dic 2026
 */
class MainActivity : Activity() {

    /** clave = la que usan Tablaturas y el Reproductor (carpeta/archivo); huella = la que usa JAT 8D (archivo y tamaño). */
    data class Cancion(val id: Long, val titulo: String, val artista: String, val clave: String, val huella: String) {
        val completo get() = titulo + if (artista.isNotBlank()) " - $artista" else ""
    }

    companion object {
        private var actual: WeakReference<MainActivity>? = null
        private const val REQ_PERMISO = 1; private const val REQ_XML = 2
        val PISTAS = arrayOf("🎙️ Voz", "🎸 Bajo", "🥁 Batería", "🎹 Teclado", "🎸 Guitarra", "🎻 Otros")
        private val TILDES = Regex("\\p{M}+")
        // audios de WhatsApp, notas de voz, grabadora y llamadas no son música (igual que JAT 8D)
        private val VOZ = Regex("whatsapp|voice ?note|voicenote|recordings?|grabaci|sound_recorder|call_rec|notificaci|ringtone|alarms", RegexOption.IGNORE_CASE)
        private val ARCHIVO_VOZ = Regex("^(ptt|aud)-\\d{8}|\\.(opus|amr)$", RegexOption.IGNORE_CASE)

        /** El servicio avisa el avance aquí. */
        fun avisoVoz(json: String) { actual?.get()?.let { a -> a.main.post { a.alAviso(json) } } }

        /** Misma cuenta que acVozClave() del Reproductor JAT (index.html). */
        fun clave(ruta: String): String {
            var h = 0x811c9dc5.toInt()
            for (ch in ruta) { h = h xor ch.code; h *= 0x01000193 }
            return String.format("%08x", h)
        }
        fun huella(archivo: String, bytes: Long) = java.security.MessageDigest.getInstance("SHA-1").digest("$archivo|$bytes".toByteArray()).take(6).joinToString("") { "%02x".format(it) }

        fun leerMusica(ctx: Context): List<Cancion> {
            val l = ArrayList<Cancion>(); val M = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI; val q = Build.VERSION.SDK_INT >= 29
            val col = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
                if (q) MediaStore.Audio.Media.RELATIVE_PATH else MediaStore.Audio.Media.DATA, MediaStore.Audio.Media.SIZE)
            ctx.contentResolver.query(M, col, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, MediaStore.Audio.Media.TITLE + " COLLATE NOCASE")?.use { k ->
                while (k.moveToNext()) {
                    val nombre = k.getString(1) ?: continue; val r = k.getString(4) ?: ""
                    val carpeta = if (q) r.trimEnd('/') else r.substringBeforeLast('/').substringAfter("/0/")
                    if (carpeta.startsWith("Download/ReproductorJAT") || carpeta.startsWith("Download/AcordesJAT") || carpeta.startsWith("Download/JAT8D") || VOZ.containsMatchIn(carpeta) || ARCHIVO_VOZ.containsMatchIn(nombre)) continue
                    l.add(Cancion(k.getLong(0), k.getString(2)?.takeIf { it.isNotBlank() } ?: nombre.substringBeforeLast('.'), k.getString(3)?.takeIf { it != "<unknown>" } ?: "",
                        clave(if (carpeta.isEmpty()) nombre else "$carpeta/$nombre"), huella(nombre, k.getLong(5))))
                }
            }
            return l
        }
    }

    val main = Handler(Looper.getMainLooper())
    private val VERDE = Color.parseColor("#1B9E5A"); private val AZUL = Color.parseColor("#14786E"); private val NARANJA = Color.parseColor("#B26A00"); private val MORADO = Color.parseColor("#534AB7")
    private val TEXTO = Color.parseColor("#1F2328"); private val GRIS = Color.parseColor("#5F6670"); private val FONDO = Color.parseColor("#FBFBFC"); private val SUAVE = Color.parseColor("#E1F5EE"); private val OSCURO = Color.parseColor("#085041")

    private var todas = listOf<Cancion>(); private var vistas = listOf<Cancion>()
    private var hechas = mapOf<String, Pistas.Hecha>(); private var hojas = listOf<Partituras.Hoja>()
    private var filtro = 0; private var abierta: Cancion? = null; private var mezcla: Mezcla? = null
    private var escribiendo: String? = null; private var escribeTxt = ""
    private lateinit var adaptador: Adaptador; private lateinit var txtResumen: TextView; private lateinit var buscar: EditText
    private lateinit var paginaLista: View; private lateinit var paginaCancion: ScrollView; private lateinit var filtros: List<Button>
    private var barra: SeekBar? = null; private var tiempo: TextView? = null; private var play: Button? = null; private var txtAvance: TextView? = null; private var txtPunteo: TextView? = null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        actual = WeakReference(this)
        window.statusBarColor = FONDO; window.navigationBarColor = FONDO
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        paginaLista = armarLista(); paginaCancion = ScrollView(this).apply { setBackgroundColor(FONDO); visibility = View.GONE; isClickable = true }
        setContentView(FrameLayout(this).apply { addView(paginaLista); addView(paginaCancion) })
        if (tienePermiso()) cargar() else pedirPermisos()
    }
    override fun onStart() {
        super.onStart(); Seis.alCambiar = { main.post { if (!isDestroyed) alAvanzar() } }
        contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, cambios)
        if (tienePermiso()) { cargar(); Noche.revisar(this) }; main.post(reloj)
    }
    override fun onStop() { mezcla?.pausar(); Seis.alCambiar = null; contentResolver.unregisterContentObserver(cambios); main.removeCallbacks(otraVez); main.removeCallbacks(reloj); super.onStop() }
    override fun onDestroy() { mezcla?.cerrar(); if (actual?.get() === this) actual = null; super.onDestroy() }
    @Deprecated("Botón atrás")
    override fun onBackPressed() { if (abierta != null) cerrar() else moveTaskToBack(true) }

    /** Canción nueva en el celular, o pistas nuevas que hizo JAT 8D: se actualiza sola. */
    private val otraVez = Runnable { cargar() }
    private val cambios = object : android.database.ContentObserver(main) { override fun onChange(s: Boolean) { main.removeCallbacks(otraVez); main.postDelayed(otraVez, 1500) } }

    // ---------------- piezas ----------------
    fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun caja(color: Int, r: Int = 12, borde: Boolean = false) = GradientDrawable().apply { setColor(color); cornerRadius = dp(r).toFloat(); if (borde) setStroke(dp(1), Color.parseColor("#E3E5E8")) }
    fun boton(texto: String, fondo: Int, letra: Int = Color.WHITE): Button = Button(this).apply {
        text = texto; isAllCaps = false; textSize = 17f; setTextColor(letra); typeface = Typeface.DEFAULT_BOLD; background = caja(fondo); setPadding(dp(10), dp(10), dp(10), dp(10)); stateListAnimator = null; minHeight = dp(50); minimumHeight = dp(50); minWidth = 0; minimumWidth = 0
    }
    private fun texto(t: String, sp: Float, color: Int = TEXTO, negrita: Boolean = false) = TextView(this).apply { text = t; textSize = sp; setTextColor(color); if (negrita) typeface = Typeface.DEFAULT_BOLD }
    private fun columna() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun fila(vararg v: View, peso: Float = 1f) = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; v.forEachIndexed { i, x -> addView(x, LinearLayout.LayoutParams(0, -2, peso).apply { if (i > 0) marginStart = dp(8) }) } }
    private fun LinearLayout.mas(v: View, arriba: Int = 0) = addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(arriba) })
    private fun tarjeta(titulo: String?) = columna().apply { background = caja(Color.WHITE, 14, true); setPadding(dp(14), dp(14), dp(14), dp(14)); if (titulo != null) addView(texto(titulo, 20f, TEXTO, true)) }
    fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    /** Firma JanOceans: olas verdes · "Jan" en verde · autor, ciudad y fecha. */
    private fun firma(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, dp(6), 0, dp(6))
        addView(TextView(this@MainActivity).apply { text = "〰〰〰"; textSize = 14f; setTextColor(VERDE); gravity = Gravity.CENTER })
        addView(TextView(this@MainActivity).apply {
            val s = SpannableString("JanOceans")
            s.setSpan(ForegroundColorSpan(VERDE), 0, 3, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            s.setSpan(ForegroundColorSpan(Color.parseColor("#37474F")), 3, 9, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            text = s; textSize = 18f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
        })
        addView(TextView(this@MainActivity).apply {
            text = "JAT – Jorge Andrés Toledo · Cuenca, Ecuador · diciembre 2026"; textSize = 12f; setTextColor(GRIS); gravity = Gravity.CENTER
        })
    }

    // ---------------- lista de canciones ----------------
    private fun armarLista(): View {
        val c = columna().apply { setBackgroundColor(FONDO); setPadding(dp(14), dp(10), dp(14), 0) }
        c.addView(LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL
            addView(texto("Separador de Pistas", 25f, TEXTO, true), LinearLayout.LayoutParams(0, -2, 1f))
            addView(boton("⋮", FONDO, TEXTO).apply { textSize = 26f; contentDescription = "Más opciones"; setOnClickListener { menu(it) } }, LinearLayout.LayoutParams(dp(52), dp(52))) })
        buscar = EditText(this).apply {
            hint = "🔍 Buscar canción o artista"; textSize = 18f; setSingleLine(); background = caja(Color.WHITE, 12, true); setPadding(dp(14), dp(12), dp(14), dp(12))
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) { filtrar() }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        c.mas(buscar, 6)
        filtros = listOf("Todas", "Separadas", "Partituras").mapIndexed { i, t -> boton(t, SUAVE, OSCURO).apply { textSize = 16f; setOnClickListener { filtro = i; filtrar() } } }
        c.mas(fila(*filtros.toTypedArray()), 8)
        txtResumen = texto("", 16f, GRIS).apply { setPadding(0, dp(8), 0, dp(6)) }; c.addView(txtResumen)
        adaptador = Adaptador()
        c.addView(ListView(this).apply { adapter = adaptador; divider = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT); dividerHeight = dp(10); isFastScrollEnabled = true; clipToPadding = false; setPadding(0, 0, 0, dp(16)); addFooterView(firma(), null, false); setOnItemClickListener { _, _, i, _ -> vistas.getOrNull(i)?.let { abrir(it) } } }, LinearLayout.LayoutParams(-1, 0, 1f))
        return c
    }

    inner class Adaptador : BaseAdapter() {
        override fun getCount() = vistas.size
        override fun getItem(p: Int) = vistas[p]
        override fun getItemId(p: Int) = vistas[p].id
        override fun getView(p: Int, v: View?, g: ViewGroup?): View {
            val f = v as? LinearLayout ?: columna().apply { setPadding(dp(14), dp(12), dp(14), dp(12)); background = caja(Color.WHITE, 12, true)
                addView(texto("", 19f, TEXTO, true).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }); addView(texto("", 16f, GRIS).apply { setSingleLine(); ellipsize = TextUtils.TruncateAt.END }); addView(texto("", 16f, GRIS, true).apply { setPadding(0, dp(4), 0, 0) }) }
            val c = vistas[p]; val e = VozService.estados["s" + c.huella]; val n = hojas.count { it.huella == c.huella }; val lista = c.huella in hechas
            (f.getChildAt(0) as TextView).text = c.titulo
            (f.getChildAt(1) as TextView).apply { text = c.artista; visibility = if (c.artista.isBlank()) View.GONE else View.VISIBLE }
            (f.getChildAt(2) as TextView).apply {
                text = if (e != null) (if (VozService.espera("s" + c.huella) != null) "⏳ En espera" else "⏳ Separando: ${(e.optDouble("p", 0.0) * 100).toInt()} %") else (if (lista) "✔ 6 pistas" else "Sin separar") + if (n > 0) "  ·  🎼 $n partitura${if (n > 1) "s" else ""}" else ""
                setTextColor(if (e != null) NARANJA else if (lista) VERDE else GRIS)
            }
            return f
        }
    }

    private fun llano(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(TILDES, "")
    private fun filtrar() {
        val t = llano(buscar.text.toString().trim())
        filtros.forEachIndexed { i, b -> b.background = caja(if (i == filtro) AZUL else SUAVE); b.setTextColor(if (i == filtro) Color.WHITE else OSCURO); b.isSelected = i == filtro }
        val con = hojas.map { it.huella }.toSet()
        vistas = todas.filter { (filtro == 0 || filtro == 1 && it.huella in hechas || filtro == 2 && it.huella in con) && (t.isEmpty() || llano(it.titulo).contains(t) || llano(it.artista).contains(t)) }
        val n = todas.count { it.huella in hechas }
        txtResumen.text = if (vistas.isEmpty() && todas.isNotEmpty()) (if (t.isNotEmpty()) "No encontré esa canción." else if (filtro == 1) "Todavía no hay canciones separadas. Toca una para empezar." else "Todavía no hay partituras. Abre una canción separada y toca 🎼.") else "${todas.size} canciones · $n ${if (n == 1) "separada" else "separadas"}"
        adaptador.notifyDataSetChanged()
    }

    private fun cargar() {
        if (todas.isEmpty()) txtResumen.text = "Leyendo tu música…"
        val app = applicationContext
        Thread {
            val l = try { leerMusica(app) } catch (e: Exception) { android.util.Log.w("SEPJAT", "Música", e); null }
            val h = Pistas.leer(app, true); val p = Partituras.leer(app)
            main.post { if (!isDestroyed) {
                if (l == null) txtResumen.text = "No pude leer tu música. Cierra y abre la app."
                else { val cambio = h.keys != hechas.keys || p.size != hojas.size; todas = l; hechas = h; hojas = p; filtrar(); if (cambio && abierta != null) pintarCancion() }
            } }
        }.start()
    }

    private fun menu(v: View) = PopupMenu(this, v).apply {
        menu.add(0, 0, 0, (if (Noche.activa(this@MainActivity)) "✔ " else "") + "🌙 Separar de noche (12 a 7, cargando)"); menu.add(0, 1, 1, "🔄 Buscar actualización"); menu.add(0, 2, 2, "🎵 Abrir JAT 8D"); menu.add(0, 3, 3, "🎼 Abrir Tablaturas JAT")
        setOnMenuItemClickListener { when (it.itemId) { 0 -> noche(); 1 -> Actualizador.buscar(this@MainActivity, false); 2 -> abrirApp("ec.jat.ocho", "JAT 8D"); else -> abrirApp("ec.jat.tablaturas", "Tablaturas JAT") }; true }
    }.show()
    private fun noche() {
        val si = !Noche.activa(this)
        if (si && !Seis.hayModelo(this)) { pedirModelo { noche() }; return }
        if (si && packageManager.getLaunchIntentForPackage("ec.jat.ocho") != null) AlertDialog.Builder(this).setTitle("🌙 Separar de noche")
            .setMessage("JAT 8D ya puede separar tus canciones de noche, y lo que separa aparece aquí también.\n\nPrende solo una de las dos: juntas gastan mucha memoria. ¿La prendo aquí?")
            .setPositiveButton("Prender aquí") { _, _ -> Noche.activar(this, true); toast("🌙 Prendido. Apágalo en JAT 8D.") }.setNegativeButton("Dejar en JAT 8D", null).show()
        else { Noche.activar(this, si); toast(if (si) "🌙 Separará de 12 a 7 con el celular cargando" else "🌙 Apagado") }
    }
    private fun abrirApp(p: String, n: String) { packageManager.getLaunchIntentForPackage(p)?.let { startActivity(it) } ?: toast("$n no está instalada") }

    // ---------------- una canción ----------------
    private fun abrir(c: Cancion) {
        abierta = c; (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(buscar.windowToken, 0)
        pintarCancion(); paginaCancion.scrollTo(0, 0); paginaCancion.visibility = View.VISIBLE; paginaLista.visibility = View.GONE
    }
    private fun cerrar() { mezcla?.cerrar(); mezcla = null; abierta = null; paginaCancion.visibility = View.GONE; paginaLista.visibility = View.VISIBLE; filtrar() }

    private fun pintarCancion() {
        val s = abierta ?: return; val h = hechas[s.huella]; val y = paginaCancion.scrollY
        barra = null; tiempo = null; play = null; txtAvance = null; txtPunteo = null
        val c = columna().apply { setPadding(dp(14), dp(6), dp(14), dp(24)) }
        c.addView(LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL
            addView(boton("←", FONDO, TEXTO).apply { textSize = 26f; contentDescription = "Volver a la lista"; setOnClickListener { cerrar() } }, LinearLayout.LayoutParams(dp(52), dp(52)))
            addView(columna().apply { addView(texto(s.titulo, 21f, TEXTO, true).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }); if (s.artista.isNotBlank()) addView(texto(s.artista, 16f, GRIS)) }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(6) }) })
        val e = VozService.estados["s" + s.huella]
        if (h == null || e != null) c.mas(tarjeta("Seis pistas").apply {
            if (e != null) { txtAvance = texto(VozService.texto("s" + s.huella), 17f, NARANJA, true); mas(txtAvance!!, 6); mas(boton("✖ Detener", NARANJA).apply { setOnClickListener { VozService.cancelarClave("s" + s.huella); toast("Detenido. Si la separas otra vez, sigue desde donde quedó."); pintarCancion() } }, 10) }
            else {
                mas(texto("Voz, bajo, batería, teclado, guitarra y otros, cada uno por su lado. Se hace en tu celular y tarda varios minutos.", 16f, GRIS), 4)
                mas(boton("Separar en 6 pistas", VERDE).apply { setOnClickListener { separar(s) } }, 10)
            }
        }, 10)
        if (h != null) { c.mas(tarjetaPistas(s, h), 10); c.mas(tarjetaPartituras(s), 12); c.mas(tarjetaGuitarra(s), 12) } else if (hojas.any { it.huella == s.huella } || e == null) c.mas(tarjetaPartituras(s), 12)
        paginaCancion.removeAllViews(); paginaCancion.addView(c); paginaCancion.post { paginaCancion.scrollTo(0, y) }
    }

    private fun tarjetaPistas(s: Cancion, h: Pistas.Hecha) = tarjeta("Seis pistas").apply {
        val m = mezcla ?: Mezcla(applicationContext, h.uri) { main.post { pintarPlay() } }.also { mezcla = it }
        play = boton("", AZUL).apply { textSize = 19f; setOnClickListener { if (m.tocando) m.pausar() else m.tocar() } }; mas(play!!, 10)
        barra = SeekBar(this@MainActivity).apply { contentDescription = "Avance"; progressTintList = ColorStateList.valueOf(AZUL); thumbTintList = progressTintList; setPadding(dp(14), dp(12), dp(14), dp(8))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener { override fun onProgressChanged(b: SeekBar, v: Int, u: Boolean) {}; override fun onStartTrackingTouch(b: SeekBar) {}; override fun onStopTrackingTouch(b: SeekBar) { m.saltar(b.progress.toLong() * 1024) } }) }
        mas(barra!!); tiempo = texto("", 15f, GRIS).apply { gravity = Gravity.CENTER }; mas(tiempo!!)
        val callar = ArrayList<Button>(); val solos = ArrayList<Button>()
        val cuales = texto("", 16f, OSCURO, true); val vuelve = boton("🔊 Oír todas", SUAVE, OSCURO)
        fun pintar() { for (i in 0..5) {
            callar[i].text = if (m.suena[i]) "🔊 Suena" else "🔇 Callada"; callar[i].contentDescription = PISTAS[i].substringAfter(' ') + if (m.suena[i]) ": suena" else ": callada"
            callar[i].background = caja(if (m.suena[i]) SUAVE else Color.parseColor("#ECEDEF")); callar[i].setTextColor(if (m.suena[i]) OSCURO else GRIS)
            solos[i].text = if (m.solo[i]) "✔ Solo" else "Solo"; solos[i].background = caja(if (m.solo[i]) AZUL else SUAVE); solos[i].setTextColor(if (m.solo[i]) Color.WHITE else OSCURO) }
            val van = (0..5).filter { m.suena[it] }.map { PISTAS[it].substringAfter(' ') }
            cuales.text = if (van.size == 6) "Toca Solo en una, dos o más pistas para oírlas juntas." else if (van.isEmpty()) "Todas calladas" else "Suenan: " + van.joinToString(" + ")
            vuelve.visibility = if (van.size == 6) View.GONE else View.VISIBLE }
        mas(cuales, 8)
        for (i in 0..5) {
            callar.add(boton("", SUAVE).apply { textSize = 15f; setOnClickListener { m.callar(i); pintar() } })
            solos.add(boton("Solo", SUAVE).apply { textSize = 15f; contentDescription = "Solo " + PISTAS[i].substringAfter(' '); setOnClickListener { m.elegir(i); pintar() } })
            mas(LinearLayout(this@MainActivity).apply { gravity = Gravity.CENTER_VERTICAL; addView(texto(PISTAS[i], 18f, TEXTO, true), LinearLayout.LayoutParams(0, -2, 1f)); addView(solos[i], LinearLayout.LayoutParams(dp(86), -2)); addView(callar[i], LinearLayout.LayoutParams(dp(112), -2).apply { marginStart = dp(6) }) }, 6)
        }
        mas(vuelve.apply { setOnClickListener { m.todas(); pintar() } }, 10)
        pintar(); pintarPlay()
    }
    private fun pintarPlay() { play?.text = if (mezcla?.tocando == true) "❚❚  Pausar" else "▶  Tocar las pistas"; avance() }
    private fun avance() {
        val m = mezcla ?: return; val b = barra ?: return
        if (m.total > 0) { b.max = (m.total / 1024).toInt(); if (!b.isPressed) b.progress = (m.cuadro / 1024).toInt(); tiempo?.text = "${mmss(m.cuadro)} / ${mmss(m.total)}" }
    }
    private fun mmss(c: Long) = (c / Pistas.SR).let { "%d:%02d".format(it / 60, it % 60) }
    private val reloj = object : Runnable { override fun run() { avance(); abierta?.let { s -> decir(txtAvance, "s" + s.huella); decir(txtPunteo, "p" + s.clave) }; main.postDelayed(this, 500) } }

    private fun decir(t: TextView?, clave: String) { val x = VozService.texto(clave); if (t != null && x.isNotEmpty() && t.text.toString() != x) t.text = x }

    private fun separar(s: Cancion) {
        if (!Pistas.disponible()) { toast("Este celular no puede separar (necesita Android 10 y 64 bits)"); return }
        if (!Seis.hayModelo(this)) { pedirModelo { separar(s) }; return }
        VozService.pedir(this, VozService.Pedido(s.id, "s" + s.huella, s.completo, s)); toast("Empezó. Sigue aunque salgas de la app."); pintarCancion()
    }
    private var alBajar: (() -> Unit)? = null; private var dlgModelo: AlertDialog? = null
    private fun pedirModelo(despues: () -> Unit) {
        AlertDialog.Builder(this).setTitle("⬇️ Falta el modelo de IA").setMessage("Pesa 136 MB y se descarga una sola vez, solo por WiFi. Después todo funciona sin internet.")
            .setPositiveButton("Descargar") { _, _ -> alBajar = despues
                Seis.bajar(applicationContext) { main.post { dlgModelo?.dismiss(); dlgModelo = null; alBajar?.invoke(); alBajar = null } }
                dlgModelo = AlertDialog.Builder(this).setTitle("⬇️ Modelo de IA").setMessage(Seis.estado).setCancelable(false).setNegativeButton("Cancelar") { _, _ -> Seis.cancelar = Seis.bajando; alBajar = null; dlgModelo = null }.show()
            }.setNegativeButton("Ahora no", null).show()
    }
    private fun alAvanzar() { dlgModelo?.setMessage(Seis.estado) }

    fun alAviso(json: String) {
        val o = try { JSONObject(json) } catch (e: Exception) { return }
        val s = abierta; val mia = s != null && (o.optString("clave") == "s" + s.huella || o.optString("clave").drop(1) == s.clave)
        if (o.has("error")) toast("⚠ " + o.optString("error"))
        if (o.optBoolean("listo")) { cargar(); if (mia) pintarCancion() } else if (o.has("p")) { if (mia && (if (o.optString("clave")[0] == 'p') txtPunteo else txtAvance) == null) pintarCancion(); if (s == null) adaptador.notifyDataSetChanged() } else { if (mia) pintarCancion(); adaptador.notifyDataSetChanged() }
    }

    // ---------------- partituras ----------------
    private fun tarjetaPartituras(s: Cancion) = tarjeta("🎼 Partituras (XML)").apply {
        val mias = hojas.filter { it.huella == s.huella }
        for (p in mias) mas(columna().apply { background = caja(Color.parseColor("#F4F3FC")); setPadding(dp(12), dp(10), dp(12), dp(10))
            addView(texto(p.nombre, 17f, TEXTO, true))
            mas(fila(boton("👁 Ver", MORADO).apply { setOnClickListener { ver(p) } }, boton("MuseScore", Color.parseColor("#E8E4F8"), Color.parseColor("#3C3489")).apply { textSize = 15f; contentDescription = "Abrir con MuseScore"; setOnClickListener { enviar(p, true) } }, boton("Enviar", Color.parseColor("#E8E4F8"), Color.parseColor("#3C3489")).apply { textSize = 15f; setOnClickListener { enviar(p, false) } }), 8) }, 10)
        if (escribiendo == s.huella) mas(texto("⏳ $escribeTxt", 17f, NARANJA, true), 10)
        else if (s.huella in hechas) {
            mas(texto("✍ Crear partitura de:", 18f, TEXTO, true), 14)
            mas(fila(boton("🎸 Guitarra", MORADO).apply { contentDescription = "Crear partitura de guitarra"; setOnClickListener { crear(s, 1) } }, boton("🎹 Piano", MORADO).apply { contentDescription = "Crear partitura de piano"; setOnClickListener { crear(s, 2) } }), 8)
            mas(boton("🎤 Voz y bajo", MORADO).apply { contentDescription = "Crear partitura de voz y bajo"; setOnClickListener { crear(s, 0) } }, 8)
            mas(texto("Son borradores para corregir. Guitarra y piano traen los acordes escritos arriba. El piano junta teclado, guitarra y otros, para tocar todo el acompañamiento.", 15f, GRIS), 8)
        } else mas(texto("Separa la canción para poder crear su partitura.", 16f, GRIS), 6)
        mas(boton("📂 Agregar un archivo XML o MXL", SUAVE, OSCURO).apply { setOnClickListener {
            try { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQ_XML) } catch (e: Exception) { toast("No pude abrir tus archivos") } } }, 10)
    }
    private fun crear(s: Cancion, que: Int) {
        if (escribiendo != null) { toast("Espera a que termine la otra partitura"); return }
        escribiendo = s.huella; escribeTxt = "Empezando…"; pintarCancion(); val app = applicationContext
        Thread {
            var mal: String? = null
            val decir = { t: String -> main.post { escribeTxt = t; if (abierta == s) pintarCancion() }; Unit }
            try { if (que == 0) Partituras.crear(app, s, decir) else Partituras.crearVarias(app, s, que == 1, decir) }
            catch (e: Throwable) { android.util.Log.w("SEPJAT", "Partitura", e); mal = if (e is OutOfMemoryError) "Faltó memoria. Cierra otras apps e intenta otra vez." else e.message ?: "No se pudo" }
            val p = Partituras.leer(app)
            main.post { escribiendo = null; hojas = p; if (!isDestroyed) { toast(mal ?: "🎼 Partitura lista"); if (abierta == s) pintarCancion() else filtrar() } }
        }.start()
    }
    override fun onActivityResult(q: Int, r: Int, i: Intent?) {
        val u = i?.data; val s = abierta; if (q != REQ_XML || r != RESULT_OK || u == null || s == null) return
        try { Partituras.agregar(this, s, u); hojas = Partituras.leer(this); toast("🎼 Agregada"); pintarCancion() } catch (e: Exception) { toast(e.message ?: "No pude leer ese archivo") }
    }
    private fun enviar(p: Partituras.Hoja, abrir: Boolean) {
        val tipo = if (p.nombre.endsWith(".mxl", true)) "application/vnd.recordare.musicxml" else "application/vnd.recordare.musicxml+xml"
        val i = if (abrir) Intent(Intent.ACTION_VIEW).setDataAndType(p.uri, tipo) else Intent(Intent.ACTION_SEND).setType(tipo).putExtra(Intent.EXTRA_STREAM, p.uri)
        i.clipData = android.content.ClipData.newRawUri(p.nombre, p.uri); i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try { if (abrir) startActivity(i) else startActivity(Intent.createChooser(i, "Enviar partitura")) }
        catch (e: Exception) { if (abrir) toast("No encontré una app para abrirla. En MuseScore, ábrela desde Descargas → SeparadorJAT → Partituras.") else toast("No se pudo enviar") }
    }

    inner class Puente(private val x: String) {
        @JavascriptInterface fun xml() = x
        @JavascriptInterface fun lista(n: Int) { android.util.Log.i("SEPJAT", "PARTITURA DIBUJADA: $n hojas") }
    }
    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    private fun ver(p: Partituras.Hoja) {
        val x = try { Partituras.xml(this, p.uri) } catch (e: Exception) { toast(e.message ?: "No pude abrirla"); return }
        val w = WebView(this).apply { settings.javaScriptEnabled = true; settings.blockNetworkLoads = true; addJavascriptInterface(Puente(x), "JAT"); loadUrl("file:///android_asset/partitura.html") }
        Dialog(this, android.R.style.Theme_Material_Light_NoActionBar).apply {
            setContentView(columna().apply { setBackgroundColor(Color.WHITE)
                addView(LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(6), dp(6), dp(10), dp(6))
                    addView(boton("←", Color.WHITE, TEXTO).apply { textSize = 26f; contentDescription = "Cerrar partitura"; setOnClickListener { dismiss() } }, LinearLayout.LayoutParams(dp(52), dp(52)))
                    addView(texto(p.nombre, 17f, TEXTO, true).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, -2, 1f))
                    for ((t, v) in listOf("A−" to .8, "A+" to 1.25)) addView(boton(t, SUAVE, OSCURO).apply { contentDescription = if (v < 1) "Más chica" else "Más grande"; setOnClickListener { w.evaluateJavascript("zoom($v)", null) } }, LinearLayout.LayoutParams(dp(56), dp(50)).apply { marginStart = dp(6) }) })
                addView(w, LinearLayout.LayoutParams(-1, 0, 1f)) })
            setOnDismissListener { w.destroy() }; show()
        }
    }

    // ---------------- guitarra: Tablaturas y punteo / rasgueo ----------------
    private fun tarjetaGuitarra(s: Cancion) = tarjeta("🎸 Guitarra").apply {
        val hay = VozService.buscar(this@MainActivity, "g" + s.clave) != null; val e = VozService.estados["p" + s.clave]
        if (!hay) { mas(texto("Esta canción la separó JAT 8D. Prepara su guitarra para usarla en Tablaturas JAT.", 16f, GRIS), 4)
            mas(boton("Preparar guitarra", VERDE).apply { setOnClickListener { isEnabled = false; text = "⏳ Preparando…"; val app = applicationContext
                Thread { val mal = try { Seis.prepararGuitarra(app, s); null } catch (x: Exception) { x.message ?: "No se pudo" }; main.post { if (!isDestroyed) { toast(mal ?: "🎸 Guitarra lista para Tablaturas JAT"); pintarCancion() } } }.start() } }, 10) }
        else {
            mas(texto("✔ Lista para Tablaturas JAT", 16f, VERDE, true), 4)
            if (e != null) { txtPunteo = texto(VozService.texto("p" + s.clave), 17f, NARANJA, true); mas(txtPunteo!!, 8) }
            mas(if (e != null) boton("✖ Detener punteo y rasgueo", NARANJA).apply { setOnClickListener { VozService.cancelarClave("p" + s.clave); pintarCancion() } }
                else if (VozService.buscar(this@MainActivity, "p" + s.clave) != null) boton("🎼 Escuchar punteo y rasgueo", Color.parseColor("#E8E4F8"), Color.parseColor("#3C3489")).apply { setOnClickListener { mezcla?.pausar(); Revision(this@MainActivity, s).mostrar() } }
                else boton("Separar punteo y rasgueo", MORADO).apply { setOnClickListener { pedirPunteo(s) } }, 10)
        }
    }
    fun pedirPunteo(c: Cancion) { VozService.pedir(this, VozService.Pedido(c.id, "p" + c.clave, c.completo)); toast("🎼 Punteo y rasgueo: empezó."); pintarCancion() }

    // ---------------- permisos ----------------
    private fun permiso() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    private fun tienePermiso() = checkSelfPermission(permiso()) == PackageManager.PERMISSION_GRANTED
    private fun pedirPermisos() = requestPermissions(if (Build.VERSION.SDK_INT >= 33) arrayOf(permiso(), Manifest.permission.POST_NOTIFICATIONS) else arrayOf(permiso()), REQ_PERMISO)
    override fun onRequestPermissionsResult(q: Int, p: Array<out String>, r: IntArray) {
        if (tienePermiso()) cargar() else { txtResumen.text = "Toca aquí y permite \"Música y audio\" para ver tus canciones."; txtResumen.setOnClickListener { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) } }
    }
}
