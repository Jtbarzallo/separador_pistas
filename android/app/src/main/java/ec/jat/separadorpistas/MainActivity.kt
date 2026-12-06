package ec.jat.separadorpistas

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.text.Editable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.lang.ref.WeakReference

/**
 * Separador de Pistas JAT
 * Separa en el celular, sin internet (después de bajar el modelo una vez):
 *   🎤 la voz del artista (MDX-Net Kim Vocal 2)
 *   🎸 la guitarra (HT-Demucs 6 pistas)
 * y las guarda en Descargas/ReproductorJAT/Voces y /Guitarras, con el mismo nombre que
 * busca el Reproductor JAT. Así el Reproductor solo las lee y su Mixer no se traba.
 * Es el mismo código de separación que tenía el Reproductor (Separador.kt, MdxVoz.java, VozService.kt).
 *
 * JanOceans · JAT – Jorge Andrés Toledo · Cuenca, Ecuador · Dic 2026
 */
class MainActivity : Activity() {

    /** Una canción del celular. clave = la misma que calcula el Reproductor JAT (FNV-1a de carpeta/archivo). */
    data class Cancion(val id: Long, val titulo: String, val artista: String, val clave: String)

    companion object {
        private var actual: WeakReference<MainActivity>? = null
        const val PAQUETE_REPRODUCTOR = "ec.jat.reproductor"
        private const val REQ_PERMISO = 1

        /** Los servicios avisan el avance aquí (lo mismo que hacían en el Reproductor). */
        fun avisoVoz(json: String) { actual?.get()?.let { a -> a.main.post { a.alAviso(json) } } }
        fun avisoVozWifi(json: String) { actual?.get()?.let { a -> a.main.post { a.pintarWifi(json) } } }

        /** Misma cuenta que acVozClave() del Reproductor JAT (index.html). */
        fun clave(ruta: String): String {
            var h = 0x811c9dc5.toInt()
            for (ch in ruta) { h = h xor ch.code; h *= 0x01000193 }
            return String.format("%08x", h)
        }

        /** Igual que Biblioteca.SIN_VOCES del Reproductor: no listar las voces y pistas ya separadas. */
        val SIN_SEPARADAS: String = if (Build.VERSION.SDK_INT >= 29)
            " AND (${MediaStore.Audio.Media.RELATIVE_PATH} IS NULL OR ${MediaStore.Audio.Media.RELATIVE_PATH} NOT LIKE 'Download/ReproductorJAT/%')"
        else " AND ${MediaStore.Audio.Media.DATA} NOT LIKE '%/Download/ReproductorJAT/%'"
    }

    val main = Handler(Looper.getMainLooper())
    private val VERDE = Color.parseColor("#1B9E5A")
    private val AZUL = Color.parseColor("#14786E")
    private val TEXTO = Color.parseColor("#1F2328")
    private val GRIS = Color.parseColor("#5F6670")

    private var todas = listOf<Cancion>()
    private var vistas = listOf<Cancion>()
    /** clave → true si esa voz/guitarra ya está separada (se revisa en segundo plano). */
    private val listas = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    private lateinit var adaptador: Adaptador
    private lateinit var txtWifi: TextView
    private lateinit var btnWifi: Button
    private lateinit var txtResumen: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        actual = WeakReference(this)
        window.statusBarColor = Color.parseColor("#FBFBFC")
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        construirPantalla()
        if (tienePermiso()) cargarCanciones() else pedirPermisos()
    }

    override fun onResume() {
        super.onResume()
        if (tienePermiso() && todas.isNotEmpty()) revisarListas()
        pintarWifi(null)
    }

    override fun onDestroy() {
        if (actual?.get() === this) actual = null
        super.onDestroy()
    }

    // ---------------- Pantalla ----------------

    fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    fun boton(texto: String, fondo: Int, letra: Int = Color.WHITE): Button = Button(this).apply {
        text = texto; isAllCaps = false; textSize = 17f; setTextColor(letra); typeface = Typeface.DEFAULT_BOLD
        background = GradientDrawable().apply { setColor(fondo); cornerRadius = dp(12).toFloat() }
        setPadding(dp(12), dp(10), dp(12), dp(10))
    }

    private fun construirPantalla() {
        val raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#FBFBFC"))
            setPadding(dp(14), dp(14), dp(14), dp(4))
        }
        raiz.addView(TextView(this).apply {
            text = "Separador de Pistas JAT"; textSize = 26f; setTextColor(TEXTO); typeface = Typeface.DEFAULT_BOLD
        })
        raiz.addView(TextView(this).apply {
            text = "Separa la voz y la guitarra en el celular. El Reproductor JAT las encuentra solas."
            textSize = 16f; setTextColor(GRIS); setPadding(0, dp(4), 0, dp(10))
        })

        val fila = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btnWifi = boton("📶 Voces con WiFi: No", AZUL).apply {
            setOnClickListener { alternarWifi() }
        }
        fila.addView(btnWifi, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
        fila.addView(boton("🎵 Reproductor", Color.parseColor("#E1F5EE"), Color.parseColor("#085041")).apply {
            setOnClickListener { abrirReproductor() }
        })
        raiz.addView(fila)
        txtWifi = TextView(this).apply { textSize = 15f; setTextColor(GRIS); setPadding(0, dp(6), 0, dp(6)) }
        raiz.addView(txtWifi)

        raiz.addView(EditText(this).apply {
            hint = "🔍 Buscar canción o artista"; textSize = 18f; setSingleLine()
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) { filtrar(s?.toString() ?: "") }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        })
        txtResumen = TextView(this).apply { textSize = 15f; setTextColor(GRIS); setPadding(0, dp(4), 0, dp(4)) }
        raiz.addView(txtResumen)

        adaptador = Adaptador()
        raiz.addView(ListView(this).apply {
            adapter = adaptador; dividerHeight = dp(8); divider = null
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        raiz.addView(firma())
        setContentView(raiz)
    }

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

    // ---------------- Lista de canciones ----------------

    inner class Adaptador : BaseAdapter() {
        override fun getCount() = vistas.size
        override fun getItem(p: Int) = vistas[p]
        override fun getItemId(p: Int) = vistas[p].id

        override fun getView(p: Int, convertView: View?, parent: ViewGroup?): View {
            val c = vistas[p]
            val caja = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = dp(12).toFloat(); setStroke(dp(1), Color.parseColor("#E3E5E8")) }
            }
            caja.addView(TextView(this@MainActivity).apply {
                text = c.titulo; textSize = 19f; setTextColor(TEXTO); typeface = Typeface.DEFAULT_BOLD
            })
            if (c.artista.isNotBlank()) caja.addView(TextView(this@MainActivity).apply { text = c.artista; textSize = 15f; setTextColor(GRIS) })

            val fila = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, 0) }
            fila.addView(botonPista(c, c.clave, "🎤 Voz"), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
            fila.addView(botonPista(c, "g" + c.clave, "🎸 Guitarra"), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            caja.addView(fila)
            // 🎼 Punteo / Rasgueo: aparece cuando la guitarra ya está separada
            if (listas["g" + c.clave] == true || VozService.estados.containsKey("p" + c.clave)) {
                caja.addView(botonPunteo(c), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
            }
            return caja
        }
    }

    /** Botón de cada pista: separar · avance (toca para cancelar) · lista ✔. */
    private fun botonPista(c: Cancion, clave: String, nombre: String): Button {
        val trabajando = VozService.estados[clave]
        val lista = listas[clave] == true
        return when {
            trabajando != null -> {
                val pct = (trabajando.optDouble("p", 0.0) * 100).toInt()
                boton("⏳ $pct %  ✕", Color.parseColor("#B26A00")).apply {
                    setOnClickListener {
                        VozService.cancelarClave(clave); toast("Cancelado: $nombre"); adaptador.notifyDataSetChanged()
                    }
                }
            }
            lista -> boton("$nombre ✔", Color.parseColor("#E1F5EE"), Color.parseColor("#085041")).apply {
                setOnClickListener { toast("Ya está separada. Ábrela en el Reproductor JAT → 🎸 Acordes") }
            }
            else -> boton("$nombre: separar", VERDE).apply {
                setOnClickListener {
                    val titulo = c.titulo + if (c.artista.isNotBlank()) " - " + c.artista else ""
                    VozService.pedir(this@MainActivity, VozService.Pedido(c.id, clave, titulo))
                    toast("$nombre: en cola. Sigue aunque salgas de la app.")
                    adaptador.notifyDataSetChanged()
                }
            }
        }
    }

    /** 🎼 Punteo / Rasgueo: separar · avance · ✔ revisar (abre la pantalla de revisión). */
    private fun botonPunteo(c: Cancion): Button {
        val clave = "p" + c.clave
        val trabajando = VozService.estados[clave]
        return when {
            trabajando != null -> {
                val pct = (trabajando.optDouble("p", 0.0) * 100).toInt()
                boton("🎼 Punteo / Rasgueo ⏳ $pct %  ✕", Color.parseColor("#B26A00")).apply {
                    setOnClickListener { VozService.cancelarClave(clave); toast("Cancelado: punteo / rasgueo"); adaptador.notifyDataSetChanged() }
                }
            }
            listas[clave] == true -> boton("🎼 Punteo / Rasgueo ✔ · escuchar y revisar", Color.parseColor("#E8E4F8"), Color.parseColor("#3C3489")).apply {
                setOnClickListener { Revision(this@MainActivity, c).mostrar() }
            }
            else -> boton("🎼 Separar punteo y rasgueo", Color.parseColor("#534AB7")).apply {
                setOnClickListener { pedirPunteo(c) }
            }
        }
    }

    fun pedirPunteo(c: Cancion) {
        val titulo = c.titulo + if (c.artista.isNotBlank()) " - " + c.artista else ""
        VozService.pedir(this, VozService.Pedido(c.id, "p" + c.clave, titulo))
        toast("🎼 Punteo / Rasgueo: en cola. Sigue aunque salgas de la app.")
        adaptador.notifyDataSetChanged()
    }

    private fun filtrar(q: String) {
        val t = q.trim().lowercase()
        vistas = if (t.isEmpty()) todas else todas.filter { it.titulo.lowercase().contains(t) || it.artista.lowercase().contains(t) }
        adaptador.notifyDataSetChanged()
    }

    /** Lee las canciones del celular (igual que el Reproductor JAT, para que la clave coincida). */
    private fun cargarCanciones() {
        txtResumen.text = "Leyendo tu música…"
        Thread {
            val l = mutableListOf<Cancion>()
            val col = mutableListOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DISPLAY_NAME,
                MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST)
            col.add(if (Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.RELATIVE_PATH else MediaStore.Audio.Media.DATA)
            try {
                contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, col.toTypedArray(),
                    "${MediaStore.Audio.Media.IS_MUSIC} != 0" + SIN_SEPARADAS, null,
                    MediaStore.Audio.Media.TITLE + " COLLATE NOCASE")?.use { k ->
                    while (k.moveToNext()) {
                        val id = k.getLong(0)
                        val nombre = k.getString(1) ?: continue
                        val carpeta = if (Build.VERSION.SDK_INT >= 29) (k.getString(4) ?: "").trimEnd('/')
                        else (k.getString(4) ?: "").substringBeforeLast('/').substringAfter("/0/")
                        val ruta = if (carpeta.isEmpty()) nombre else "$carpeta/$nombre"
                        val tit = k.getString(2)?.takeIf { it.isNotBlank() } ?: nombre.substringBeforeLast('.')
                        val art = k.getString(3)?.takeIf { it != "<unknown>" } ?: ""
                        l.add(Cancion(id, tit, art, clave(ruta)))
                    }
                }
            } catch (e: Exception) {}
            main.post {
                todas = l; vistas = l; adaptador.notifyDataSetChanged()
                guardarListaWifi()
                revisarListas()
            }
        }.start()
    }

    /** Revisa en segundo plano qué voces y guitarras ya existen (en Descargas/ReproductorJAT). */
    private fun revisarListas() {
        val copia = todas
        Thread {
            var voces = 0; var guitarras = 0
            for ((i, c) in copia.withIndex()) {
                val v = VozService.buscar(this, c.clave) != null
                val g = VozService.buscar(this, "g" + c.clave) != null
                listas[c.clave] = v; listas["g" + c.clave] = g
                listas["p" + c.clave] = g && VozService.buscar(this, "p" + c.clave) != null
                if (v) voces++; if (g) guitarras++
                if (i % 40 == 39) main.post { adaptador.notifyDataSetChanged() }
            }
            main.post {
                txtResumen.text = "${copia.size} canciones · 🎤 $voces voces · 🎸 $guitarras guitarras separadas"
                adaptador.notifyDataSetChanged()
            }
        }.start()
    }

    // ---------------- Avisos de los servicios ----------------

    fun alAviso(json: String) {
        val o = try { JSONObject(json) } catch (e: Exception) { return }
        val clave = o.optString("clave")
        if (o.optBoolean("listo")) { listas[clave] = true; revisarResumen() }
        if (o.has("error")) toast("⚠ No se pudo separar: " + o.optString("error"))
        adaptador.notifyDataSetChanged()
    }

    private fun revisarResumen() {
        val v = todas.count { listas[it.clave] == true }
        val g = todas.count { listas["g" + it.clave] == true }
        txtResumen.text = "${todas.size} canciones · 🎤 $v voces · 🎸 $g guitarras separadas"
    }

    // ---------------- 📶 Voces con WiFi ----------------

    /** La lista para separar con WiFi: todas las canciones (el Reproductor ponía las favoritas primero). */
    private fun guardarListaWifi() {
        val a = JSONArray()
        for (c in todas) a.put(JSONObject().put("mid", c.id.toString()).put("clave", c.clave)
            .put("titulo", c.titulo + if (c.artista.isNotBlank()) " - " + c.artista else ""))
        val activo = getSharedPreferences("voces_wifi", MODE_PRIVATE).getBoolean("activo", false)
        try { VocesWifi.configurar(this, activo, a.toString()) } catch (e: Exception) {}
    }

    private fun alternarWifi() {
        val activo = !getSharedPreferences("voces_wifi", MODE_PRIVATE).getBoolean("activo", false)
        try { VocesWifi.configurar(this, activo, null) } catch (e: Exception) {}
        toast(if (activo) "📶 Separará las voces cuando haya WiFi y batería" else "📶 Voces con WiFi apagado")
        pintarWifi(null)
    }

    fun pintarWifi(json: String?) {
        if (!::btnWifi.isInitialized) return
        val o = try { JSONObject(json ?: VocesWifi.estado(this)) } catch (e: Exception) { JSONObject() }
        val activo = o.optBoolean("activo", false)
        btnWifi.text = "📶 Voces con WiFi: " + if (activo) "Sí" else "No"
        txtWifi.text = if (activo) {
            val t = o.optString("txt", "")
            "Van ${o.optInt("hechas")} de ${o.optInt("total")}" + if (t.isNotBlank()) " · $t" else ""
        } else "Apagado. No uses el Mixer del Reproductor mientras separa: se puede cortar la música."
        if (json != null) adaptador.notifyDataSetChanged()
    }

    // ---------------- Varios ----------------

    private fun abrirReproductor() {
        val i = packageManager.getLaunchIntentForPackage(PAQUETE_REPRODUCTOR)
        if (i != null) startActivity(i) else toast("El Reproductor JAT no está instalado")
    }

    fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    private fun tienePermiso(): Boolean {
        val p = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
        return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    }

    private fun pedirPermisos() {
        val l = mutableListOf(if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE)
        if (Build.VERSION.SDK_INT >= 33) l.add(Manifest.permission.POST_NOTIFICATIONS)
        requestPermissions(l.toTypedArray(), REQ_PERMISO)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (tienePermiso()) cargarCanciones() else txtResumen.text = "Necesito permiso para ver tu música. Cierra y abre la app para darlo."
    }
}
