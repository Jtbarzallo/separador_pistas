package ec.jat.separadorpistas

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.net.Uri

/** Toca las pistas juntas; cada una se puede callar al instante. Con [vientos], «Otros» suena partido: 5 = violines y otros, 6 = trompetas. */
class Mezcla(private val ctx: Context, private val uri: Uri, val vientos: Uri?, private val alCambiar: () -> Unit) {
    companion object { @Volatile var sonando = false }
    val n = if (vientos != null) 7 else 6
    val suena = BooleanArray(n) { true }
    /** Las elegidas con "Solo": suenan juntas todas las que se marquen; sin ninguna, suena todo. */
    val solo = BooleanArray(n)
    fun elegir(i: Int) { solo[i] = !solo[i]; val hay = solo.any { it }; for (k in 0 until n) suena[k] = !hay || solo[k] }
    fun callar(i: Int) { if (solo.any { it }) elegir(i) else suena[i] = !suena[i] }
    fun todas() { solo.fill(false); suena.fill(true) }
    @Volatile var tocando = false; private set
    @Volatile private var ir = -1L; @Volatile private var fin = false
    @Volatile var cuadro = 0L; private set
    @Volatile var total = 0L; private set
    private var hilo: Thread? = null
    private val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val foco = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
        .setOnAudioFocusChangeListener { if (it < 0) pausar() }.build()
    private val ruido = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) = pausar() }      // se salieron los audífonos

    init { ctx.registerReceiver(ruido, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)) }

    fun tocar() {
        if (tocando || fin) return
        am.requestAudioFocus(foco); tocando = true; sonando = true
        val antes = hilo; hilo = Thread { antes?.join(); correr() }.also { it.start() }
        alCambiar()
    }
    fun pausar() { if (tocando) { tocando = false; sonando = false; am.abandonAudioFocusRequest(foco); alCambiar() } }
    fun saltar(c: Long) { if (tocando) ir = c else cuadro = c }
    fun cerrar() { pausar(); fin = true; try { ctx.unregisterReceiver(ruido) } catch (e: Exception) {} }

    private fun correr() {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO)
        val M = 1024; val x = ShortArray(M * 6); val w = ShortArray(M * 2); val y = ShortArray(M * 2); val g = FloatArray(n) { if (suena[it]) 1f else 0f }
        val ps = ArrayList<Pistas.Par>(); var at: AudioTrack? = null
        try {
            for (i in 0..2) ps.add(Pistas.Par(ctx, uri, i))
            vientos?.let { ps.add(Pistas.Par(ctx, it, 0)) }; total = ps[0].cuadros; if (cuadro >= total) cuadro = 0; ps.forEach { it.ir(cuadro) }
            val min = AudioTrack.getMinBufferSize(Pistas.SR, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
            at = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(Pistas.SR).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                .setBufferSizeInBytes(maxOf(min, Pistas.SR * 4 / 3)).build().apply { play() }
            while (tocando) {
                if (ir >= 0) { cuadro = ir.coerceIn(0, total); ir = -1; ps.forEach { it.ir(cuadro) }; at.pause(); at.flush(); at.play() }
                if (cuadro >= total) { cuadro = 0; break }
                ps.forEachIndexed { i, p -> if (i < 3) p.leer(x, i * 2, M) else p.leer(w, 0, M, 2) }
                for (i in 0 until M) {
                    var s = 0f
                    for (k in 0 until n) { g[k] += ((if (suena[k]) 1f else 0f) - g[k]) * .004f; s += (if (vientos == null || k < 5) x[i * 6 + k] else w[i * 2 + 6 - k]) * g[k] }
                    val v = s.coerceIn(-32768f, 32767f).toInt().toShort(); y[2 * i] = v; y[2 * i + 1] = v
                }
                at.write(y, 0, M * 2); cuadro += M
            }
        } catch (e: Throwable) { android.util.Log.w("SEPJAT", "Mezcla", e) }
        finally {
            ps.forEach { it.cerrar() }; try { at?.pause(); at?.release() } catch (e: Exception) {}
            if (tocando && hilo === Thread.currentThread()) { tocando = false; sonando = false }
            alCambiar()
        }
    }
}
