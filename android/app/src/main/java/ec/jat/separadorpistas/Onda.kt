package ec.jat.separadorpistas

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import java.nio.ShortBuffer
import kotlin.math.abs
import kotlin.math.ceil

/** Una parte marcada: desde t, dura l segundos. tipo "" = punteo claro; si no, el fallo. */
class Marca(val t: Double, var l: Double, val tipo: String)

private val MORADO = Color.parseColor("#7F77DD"); private val GRIS = Color.parseColor("#8A9099"); private val NARANJA = Color.parseColor("#D85A30")
private fun fondo(m: Marca, a: Int) = if (m.tipo.isEmpty()) Color.argb(a, 29, 158, 117) else Color.argb(a, 226, 140, 20)

/** 🌊 La onda ampliada: se arrastra con el dedo y la línea del centro es el punto exacto. Con dos dedos se acerca o aleja. */
@SuppressLint("ViewConstructor")
class Onda(ctx: Context, private val alMover: (Double) -> Unit, private val alSoltar: () -> Unit) : View(ctx) {
    var picos = FloatArray(0); var total = 0.0; var tramos = listOf<DoubleArray>(); var marcas = listOf<Marca>()
    var pos = 0.0; set(v) { field = v; invalidate() }
    var ver = 8.0; set(v) { field = v.coerceIn(1.5, 30.0); invalidate() }
    private val d = resources.displayMetrics.density; private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val flecha = Path()
    private var x0 = 0f; private var p0 = 0.0; private var arrastra = false; private var dosDedos = false
    private val zoom = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() { override fun onScale(g: ScaleGestureDetector): Boolean { ver /= g.scaleFactor; return true } })

    init { contentDescription = "Onda ampliada: arrástrala con el dedo" }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (picos.isEmpty()) return false
        zoom.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { parent.requestDisallowInterceptTouchEvent(true); x0 = e.x; p0 = pos; arrastra = false; dosDedos = false }
            MotionEvent.ACTION_POINTER_DOWN -> dosDedos = true
            MotionEvent.ACTION_MOVE -> if (!dosDedos) {
                if (!arrastra && abs(e.x - x0) > 6 * d) { arrastra = true; x0 = e.x; p0 = pos }
                if (arrastra) alMover((p0 - (e.x - x0) / width * ver).coerceIn(0.0, total))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { if (arrastra) alSoltar(); arrastra = false }
        }
        return true
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val alto = height - 20 * d; val medio = alto / 2
        fun x(t: Double) = (w / 2 + (t - pos) / ver * w).toFloat()
        p.color = Color.parseColor("#F1F2F4"); c.drawRoundRect(0f, 0f, w, alto, 10 * d, 10 * d, p)
        var n = 0
        for (m in marcas) { if (m.tipo.isEmpty()) n++
            val a = x(m.t); val b = x(m.t + m.l); if (b < 0 || a > w) continue
            p.color = fondo(m, 70); c.drawRect(a, 0f, b, alto, p)
            p.color = fondo(m, 255); c.drawRect(a, 0f, a + 26 * d, 24 * d, p); p.color = Color.WHITE; p.textSize = 16 * d; p.isFakeBoldText = true; p.textAlign = Paint.Align.CENTER; c.drawText(if (m.tipo.isEmpty()) "$n" else "!", a + 13 * d, 18 * d, p) }
        if (picos.isNotEmpty()) {
            val paso = 4 * d; val s = ver / w * paso; var i = ceil((pos - ver / 2) / s).toLong()      // las barras van pegadas al sonido: no tiemblan al arrastrar
            while (true) { val t = i * s; i++; val q = x(t); if (q > w || t > total) break; if (t < 0) continue
                var v = 0f; for (k in (t * 200).toInt()..((t + s) * 200).toInt()) if (k in picos.indices && picos[k] > v) v = picos[k]
                p.color = if (tramos.any { t >= it[0] && t < it[1] }) MORADO else GRIS
                val h = maxOf(1.5f * d, v * alto * .46f); c.drawRect(q, medio - h, q + 2.6f * d, medio + h, p) }
        }
        p.isFakeBoldText = false; p.textSize = 13 * d; p.textAlign = Paint.Align.CENTER; p.color = Color.parseColor("#5F6670")
        val e = if (ver > 14) 5 else if (ver > 5) 2 else 1; var t = ceil((pos - ver / 2) / e).toInt() * e
        while (t < pos + ver / 2) { if (t >= 0 && t <= total) { val q = x(t.toDouble()); if (q > 18 * d && q < w - 18 * d) c.drawText("%d:%02d".format(t / 60, t % 60), q, height - 4 * d, p) }; t += e }
        p.color = NARANJA; c.drawRect(w / 2 - 1.5f * d, 0f, w / 2 + 1.5f * d, alto, p)
        flecha.reset(); flecha.moveTo(w / 2 - 9 * d, 0f); flecha.lineTo(w / 2 + 9 * d, 0f); flecha.lineTo(w / 2, 12 * d); flecha.close(); c.drawPath(flecha, p)
    }
}

/** Toda la canción en una barra: lo morado es punteo. Tocar un tramo lleva a su inicio; arrastrar va a cualquier lado. */
@SuppressLint("ViewConstructor")
class Mapa(ctx: Context, private val ir: (Double, Boolean) -> Unit) : View(ctx) {
    var total = 0.0; var tramos = listOf<DoubleArray>(); var marcas = listOf<Marca>()
    var pos = 0.0; set(v) { field = v; invalidate() }
    private val d = resources.displayMetrics.density; private val p = Paint(Paint.ANTI_ALIAS_FLAG); private var x0 = 0f; private var arrastra = false
    init { contentDescription = "Toda la canción" }
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (total <= 0) return false
        val t = (e.x / width).coerceIn(0f, 1f) * total
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { parent.requestDisallowInterceptTouchEvent(true); x0 = e.x; arrastra = false }
            MotionEvent.ACTION_MOVE -> { if (abs(e.x - x0) > 8 * d) arrastra = true; if (arrastra) ir(t, false) }
            MotionEvent.ACTION_UP -> if (!arrastra) { val m = 12 * d / width * total; ir(tramos.filter { t > it[0] - m && t < it[1] + m }.minByOrNull { abs((it[0] + it[1]) / 2 - t) }?.get(0) ?: t, true) }
        }
        return true
    }
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); if (total <= 0) return
        fun x(t: Double) = (t / total * w).toFloat()
        p.color = Color.parseColor("#D5D8DC"); c.drawRect(0f, h * .4f, w, h * .52f, p)
        p.color = MORADO; for (r in tramos) c.drawRect(x(r[0]), h * .14f, maxOf(x(r[1]), x(r[0]) + 3 * d), h * .7f, p)
        for (m in marcas) { p.color = fondo(m, 255); c.drawRect(x(m.t), h * .77f, maxOf(x(m.t + m.l), x(m.t) + 5 * d), h, p) }
        p.color = NARANJA; c.drawRect(x(pos) - 1.5f * d, 0f, x(pos) + 1.5f * d, h, p)
    }
}

/** Toca desde la memoria con posición exacta: seguir, repetir un pedazo o sonar mientras se arrastra. */
class Tocador(ctx: Context, private val alParar: () -> Unit) {
    private val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val atr = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    private val foco = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(atr).setOnAudioFocusChangeListener { if (it < 0) parar() }.build()
    private val llave = Object(); private var son: ShortBuffer? = null; private var n = 0L; private var sr = 44100
    private var modo = 0; private var pos = 0L; private var ini = -1L; private var fin = -1L; private var vivo = true; private var cambio = false      // modo: 0 quieto, 1 toca, 2 arrastra
    private var escritos = 0L; private var at: AudioTrack? = null

    val tocando get() = synchronized(llave) { modo == 1 }
    val repite get() = synchronized(llave) { modo == 1 && fin > 0 }

    /** Segundo que se está oyendo (descuenta lo que falta por salir). */
    fun donde(): Double = synchronized(llave) {
        if (modo != 1) return pos.toDouble() / sr
        val falta = try { escritos - (at?.playbackHeadPosition ?: 0) } catch (e: Exception) { 0L }
        var p = pos - falta.coerceIn(0, sr.toLong() / 2); if (fin > 0 && p < ini) p += fin - ini
        p.coerceAtLeast(0).toDouble() / sr
    }
    fun cargar(s: ShortBuffer, cuadros: Long, r: Int) = synchronized(llave) { val t = donde(); son = s; n = cuadros; if (r != sr) at?.let { a -> at = null; a.release() }; sr = r; pos = (t * r).toLong().coerceIn(0, n); cambio = true; llave.notifyAll() }
    fun quitar() = synchronized(llave) { pos = (donde() * sr).toLong(); modo = 0; son = null; cambio = true; at?.let { a -> try { a.pause(); a.flush() } catch (e: Exception) {} } }
    fun tocar(repetir: Double = 0.0) = synchronized(llave) { if (son == null) return@synchronized; am.requestAudioFocus(foco); if (pos >= n) pos = 0
        if (repetir > 0) { ini = pos; fin = minOf(n, pos + (repetir * sr).toLong()) } else { ini = -1; fin = -1 }; modo = 1; cambio = true; llave.notifyAll() }
    fun parar() { val estaba = synchronized(llave) { val e = modo == 1; if (e) { pos = if (fin > 0) ini else (donde() * sr).toLong() }; modo = 0; ini = -1; fin = -1; cambio = true; e }; if (estaba) alParar() }
    fun ir(t: Double) = synchronized(llave) { ini = -1; fin = -1; pos = (t * sr).toLong().coerceIn(0, n); cambio = true; llave.notifyAll() }
    fun arrastrar(t: Double) = synchronized(llave) { modo = 2; ini = -1; fin = -1; pos = (t * sr).toLong().coerceIn(0, n); llave.notifyAll() }
    fun cerrar() { parar(); synchronized(llave) { vivo = false; son = null; llave.notifyAll() }; am.abandonAudioFocusRequest(foco) }

    private val hilo = Thread {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO)
        val M = 512; val y = ShortArray(2048 * 2); var ultimo = -1L
        try { while (true) {
            var k = 0; var a: AudioTrack? = null; var acabo = false
            synchronized(llave) {
                if (!vivo) return@Thread
                val s = son
                if (s == null || modo == 0 || modo == 2 && pos == ultimo) { if (cambio) { at?.pause(); at?.flush(); escritos = 0; cambio = false }; llave.wait(1000) }
                else {
                    a = at ?: AudioTrack.Builder().setAudioAttributes(atr).setAudioFormat(AudioFormat.Builder().setSampleRate(sr).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                        .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT), sr / 12 * 4)).build().also { at = it; escritos = 0 }
                    if (cambio) { a!!.pause(); a!!.flush(); escritos = 0; cambio = false }
                    if (a!!.playState != AudioTrack.PLAYSTATE_PLAYING) a!!.play()
                    val g = modo == 2; k = minOf(if (g) sr / 22 else M, 2048, (n - pos).toInt().coerceAtLeast(0))
                    if (!g && fin > 0) k = minOf(k.toLong(), fin - pos).toInt()
                    for (i in 0 until k * 2) y[i] = s.get((pos * 2 + i).toInt())
                    if (g) { val r = k / 4; for (i in 0 until r) for (c in 0..1) { y[2 * i + c] = (y[2 * i + c] * i / r).toShort(); val z = 2 * (k - 1 - i) + c; y[z] = (y[z] * i / r).toShort() }; ultimo = pos }      // pedacito con bordes suaves
                    else { ultimo = -1; pos += k; if (fin > 0 && pos >= fin) pos = ini else if (pos >= n) { modo = 0; pos = 0; acabo = true } }
                    escritos += k
                }
            }
            if (k > 0) a?.write(y, 0, k * 2)
            if (acabo) alParar()
        } } catch (e: Throwable) { android.util.Log.w("SEPJAT", "Tocador", e) }
        finally { synchronized(llave) { try { at?.release() } catch (e: Exception) {}; at = null } }
    }.also { it.start() }
}
