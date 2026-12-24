package ec.jat.separadorpistas

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Busca en GitHub si hay una versión nueva del Separador de Pistas y la instala.
 * Cada compilación en GitHub publica "jat8d-v1.0.N"; N es el número de versión de la app.
 */
object Actualizador {
    private const val REPO = "Jtbarzallo/separador_pistas"
    private const val APK = "SeparadorPistasJAT.apk"
    private val main = Handler(Looper.getMainLooper())
    private var buscando = false

    fun versionActual(ctx: Context): Long {
        val p = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        @Suppress("DEPRECATION")
        return if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else p.versionCode.toLong()
    }

    /** silencioso = true: solo avisa si hay versión nueva (se usa al abrir la app). */
    fun buscar(act: Activity, silencioso: Boolean) {
        if (buscando) return
        buscando = true
        if (!silencioso) Toast.makeText(act, "Buscando actualizaciones…", Toast.LENGTH_SHORT).show()
        Thread {
            var nueva = -1L
            var url: String? = null
            var notas = ""
            var error: String? = null
            try {
                val c = URL("https://api.github.com/repos/$REPO/releases?per_page=60").openConnection() as HttpURLConnection
                c.connectTimeout = 10000; c.readTimeout = 10000
                c.setRequestProperty("Accept", "application/vnd.github+json")
                // en el mismo repositorio está el Reproductor JAT: 
                val todas = org.json.JSONArray(c.inputStream.bufferedReader().use { it.readText() })
                val j = (0 until todas.length()).map { todas.getJSONObject(it) }.filter { it.optString("tag_name").startsWith("v1.0.") }
                    .maxByOrNull { it.optString("tag_name").substringAfterLast('.').toLongOrNull() ?: -1L } ?: JSONObject()
                nueva = j.optString("tag_name").substringAfterLast('.').toLongOrNull() ?: -1L
                notas = j.optString("name")
                val assets = j.optJSONArray("assets")
                if (assets != null) for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.optString("name").endsWith(".apk")) url = a.optString("browser_download_url")
                }
            } catch (e: Exception) { error = "Sin internet o GitHub no responde" }
            val err = error; val link = url; val nv = nueva; val nt = notas
            main.post {
                buscando = false
                if (act.isFinishing) return@post
                val actual = versionActual(act)
                when {
                    err != null -> if (!silencioso) aviso(act, "No se pudo buscar", err)
                    nv > actual && link != null -> AlertDialog.Builder(act)
                        .setTitle("🎉 Hay una versión nueva")
                        .setMessage("Tienes la versión 1.0.$actual.\nNueva: 1.0.$nv\n\n$nt\n\n¿Descargar e instalar ahora? Tus canciones y ajustes no se borran.")
                        .setPositiveButton("Actualizar") { _, _ -> descargar(act, link) }
                        .setNegativeButton("Después", null)
                        .show()
                    else -> if (!silencioso) aviso(act, "✅ Ya tienes la última versión", "Versión 1.0.$actual")
                }
            }
        }.start()
    }

    private fun aviso(act: Activity, t: String, m: String) =
        AlertDialog.Builder(act).setTitle(t).setMessage(m).setPositiveButton("OK", null).show()

    private fun descargar(act: Activity, url: String) {
        // Android pide permiso una vez para instalar apps desde el Reproductor
        if (Build.VERSION.SDK_INT >= 26 && !act.packageManager.canRequestPackageInstalls()) {
            AlertDialog.Builder(act)
                .setTitle("Falta un permiso")
                .setMessage("Activa \"Permitir de esta fuente\" para el Separador de Pistas, vuelve atrás y toca Actualizar otra vez.")
                .setPositiveButton("Abrir ajuste") { _, _ ->
                    act.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${act.packageName}")))
                }
                .setNegativeButton("Cancelar", null).show()
            return
        }
        try {
            File(act.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), APK).delete()
            val dm = act.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val id = dm.enqueue(DownloadManager.Request(Uri.parse(url))
                .setTitle("Separador de Pistas (actualización)")
                .setAllowedOverMetered(false)      // solo WiFi, nunca datos móviles
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setDestinationInExternalFilesDir(act, Environment.DIRECTORY_DOWNLOADS, APK))
            Toast.makeText(act, "Descargando por WiFi…", Toast.LENGTH_LONG).show()
            vigilar(act.applicationContext, dm, id)
        } catch (e: Exception) {
            aviso(act, "No se pudo descargar", e.message ?: "")
        }
    }

    // Revisa cada segundo si terminó la descarga (más seguro que esperar un aviso del sistema)
    private fun vigilar(ctx: Context, dm: DownloadManager, id: Long) {
        main.postDelayed({
            var estado = -1
            try {
                dm.query(DownloadManager.Query().setFilterById(id))?.use { c ->
                    if (c.moveToFirst()) estado = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                }
            } catch (_: Exception) {}
            when (estado) {
                DownloadManager.STATUS_SUCCESSFUL -> instalar(ctx, dm, id)
                DownloadManager.STATUS_FAILED, -1 -> Toast.makeText(ctx, "La descarga falló. Intenta otra vez.", Toast.LENGTH_LONG).show()
                else -> vigilar(ctx, dm, id)
            }
        }, 1000)
    }

    private fun instalar(ctx: Context, dm: DownloadManager, id: Long) {
        val uri = dm.getUriForDownloadedFile(id) ?: return
        ctx.startActivity(Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
