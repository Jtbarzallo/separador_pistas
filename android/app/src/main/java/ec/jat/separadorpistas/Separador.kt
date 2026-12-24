package ec.jat.separadorpistas

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.Process
import android.provider.MediaStore
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.channels.FileChannel
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue

/**
 * El separador de voz (lo usan el botón de Acordes y la separación con WiFi en segundo plano).
 * JanOceans · JAT – Jorge Andrés Toledo · Cuenca, Ecuador · Dic 2026
 */
class Separador(private val ctx: Context) {

    companion object { const val SR = 44100 }
    var cancelado: () -> Boolean = { false }

    /** Pasa la canción a muestras estéreo (float, o enteros de 16 bits si corto) en un archivo temporal. Devuelve (cuadros, muestras por segundo). */
    fun decodificar(uri: Uri, salida: File, corto: Boolean = false): Pair<Long, Int> {
        val ex = MediaExtractor()
        ex.setDataSource(ctx, uri, null)
        var pista = -1
        for (i in 0 until ex.trackCount) if (ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) { pista = i; break }
        if (pista < 0) throw Exception("No encontré el sonido de esta canción.")
        ex.selectTrack(pista)
        val fmt = ex.getTrackFormat(pista)
        val dec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
        dec.configure(fmt, null, null, 0)
        dec.start()
        var sr = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var flotante = false
        val info = MediaCodec.BufferInfo()
        var finEntrada = false
        var frames = 0L
        val out = BufferedOutputStream(FileOutputStream(salida), 1 shl 20)
        val bb = ByteBuffer.allocate(8 * 8192).order(ByteOrder.LITTLE_ENDIAN)
        try {
            while (true) {
                if (!finEntrada) {
                    val ii = dec.dequeueInputBuffer(10000)
                    if (ii >= 0) {
                        val buf = dec.getInputBuffer(ii)!!
                        val k = ex.readSampleData(buf, 0)
                        if (k < 0) { dec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); finEntrada = true }
                        else { dec.queueInputBuffer(ii, 0, k, ex.sampleTime, 0); ex.advance() }
                    }
                }
                val oi = dec.dequeueOutputBuffer(info, 10000)
                if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val f = dec.outputFormat
                    sr = f.getInteger(MediaFormat.KEY_SAMPLE_RATE); ch = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    flotante = f.containsKey(MediaFormat.KEY_PCM_ENCODING) && f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                } else if (oi >= 0) {
                    val buf = dec.getOutputBuffer(oi)!!.order(ByteOrder.LITTLE_ENDIAN)
                    buf.position(info.offset); buf.limit(info.offset + info.size)
                    val muestras = info.size / (if (flotante) 4 else 2)
                    val n = muestras / ch
                    for (i in 0 until n) {
                        val l: Float; val r: Float
                        if (flotante) {
                            l = buf.getFloat(); r = if (ch > 1) buf.getFloat() else l
                            for (c in 2 until ch) buf.getFloat()
                        } else {
                            l = buf.getShort() / 32768f; r = if (ch > 1) buf.getShort() / 32768f else l
                            for (c in 2 until ch) buf.getShort()
                        }
                        if (corto) { bb.putShort((l * 32767f).toInt().coerceIn(-32768, 32767).toShort()); bb.putShort((r * 32767f).toInt().coerceIn(-32768, 32767).toShort()) } else { bb.putFloat(l); bb.putFloat(r) }
                        if (!bb.hasRemaining()) { out.write(bb.array(), 0, bb.position()); bb.clear() }
                    }
                    frames += n
                    dec.releaseOutputBuffer(oi, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
                if (cancelado()) throw InterruptedException("cancelado")
            }
            out.write(bb.array(), 0, bb.position())
        } finally {
            out.close()
            try { dec.stop() } catch (e: Exception) {}
            dec.release(); ex.release()
        }
        return Pair(frames, sr)
    }

    /** Copia la voz a Descargas/ReproductorJAT/Voces (queda aunque se desinstale la app). */
    fun guardar(p: VozService.Pedido, tmp: File) {
        val limpio = p.titulo.replace(Regex("[^\\p{L}\\p{N} ._-]"), " ").replace(Regex("\\s+"), " ").trim().take(60)
        val g = VozService.esGuitarra(p.clave)
        val nombre = if (g) "Guitarra ${p.clave.substring(1)} - $limpio.m4a" else "Voz ${p.clave} - $limpio.m4a"
        val uri: Uri
        if (Build.VERSION.SDK_INT >= 29) {
            VozService.buscar(ctx, p.clave)?.let { try { ctx.contentResolver.delete(it, null, null) } catch (e: Exception) {} }
            val v = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, nombre)
                put(MediaStore.Downloads.MIME_TYPE, "audio/mp4")
                put(MediaStore.Downloads.RELATIVE_PATH, if (g) VozService.CARPETA_G else VozService.CARPETA)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: throw java.io.IOException("no se pudo crear el archivo")
            ctx.contentResolver.openOutputStream(uri, "w")!!.use { o -> tmp.inputStream().use { it.copyTo(o) } }
            ctx.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        } else {
            val dir = File(ctx.getExternalFilesDir(null), if (g) "Guitarras" else "Voces").apply { mkdirs() }
            val f = File(dir, nombre); tmp.copyTo(f, true); uri = Uri.fromFile(f)
        }
        ctx.getSharedPreferences("voces", Context.MODE_PRIVATE).edit().putString(p.clave, uri.toString()).apply()
    }

    /** Guarda la voz en .m4a (AAC 160 kbps estéreo). */
    class CodificadorAac(archivo: File) {
        private val enc: MediaCodec
        private val mux = MediaMuxer(archivo.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        private var pista = -1
        private var iniciado = false
        private var cuadros = 0L
        private val info = MediaCodec.BufferInfo()

        init {
            val f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, SR, 2).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 160000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 1 shl 16)
            }
            enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            enc.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            enc.start()
        }

        fun escribir(l: FloatArray, r: FloatArray, n: Int) {
            var i = 0
            while (i < n) {
                val ii = enc.dequeueInputBuffer(10000)
                if (ii < 0) { sacar(false); continue }
                val buf = enc.getInputBuffer(ii)!!.order(ByteOrder.LITTLE_ENDIAN)
                buf.clear()
                val k = minOf(n - i, buf.capacity() / 4)
                for (j in 0 until k) {
                    buf.putShort((l[i + j].coerceIn(-1f, 1f) * 32767f).toInt().toShort())
                    buf.putShort((r[i + j].coerceIn(-1f, 1f) * 32767f).toInt().toShort())
                }
                enc.queueInputBuffer(ii, 0, k * 4, cuadros * 1_000_000L / SR, 0)
                cuadros += k; i += k
                sacar(false)
            }
        }

        private fun sacar(fin: Boolean) {
            while (true) {
                val oi = enc.dequeueOutputBuffer(info, if (fin) 10000 else 0)
                if (oi == MediaCodec.INFO_TRY_AGAIN_LATER) { if (!fin) return else continue }
                if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { pista = mux.addTrack(enc.outputFormat); mux.start(); iniciado = true; continue }
                if (oi < 0) continue
                val buf = enc.getOutputBuffer(oi)!!
                if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                if (info.size > 0 && iniciado) { buf.position(info.offset); buf.limit(info.offset + info.size); mux.writeSampleData(pista, buf, info) }
                enc.releaseOutputBuffer(oi, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            }
        }

        fun cerrar() {
            try {
                var ii: Int
                do { ii = enc.dequeueInputBuffer(10000); if (ii < 0) sacar(false) } while (ii < 0)
                enc.queueInputBuffer(ii, 0, 0, cuadros * 1_000_000L / SR, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                sacar(true)
            } catch (e: Exception) {}
            try { enc.stop() } catch (e: Exception) {}
            enc.release()
            try { if (iniciado) mux.stop() } catch (e: Exception) {}
            mux.release()
        }
    }
}
