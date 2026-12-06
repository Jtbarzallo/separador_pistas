package ec.jat.separadorpistas

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Process
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * 📶 Voces con WiFi: separa en segundo plano la voz de todas las canciones (favoritas primero),
 * solo mientras hay WiFi y la batería no está baja. Sin WiFi se pausa y sigue sola cuando vuelve.
 * Las voces quedan en Descargas/ReproductorJAT/Voces (respaldo).
 * JanOceans · JAT – Jorge Andrés Toledo · Cuenca, Ecuador · Dic 2026
 */
class VocesWifi(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {

    companion object {
        private const val NOMBRE = "voces_wifi"
        private const val CANAL = "voz_wifi"
        private const val NOTIF = 79

        private fun prefs(c: Context) = c.getSharedPreferences("voces_wifi", Context.MODE_PRIVATE)

        /** Prender / apagar. La lista viene de la página: [{mid, clave, titulo}] en el orden a separar. */
        fun configurar(c: Context, activo: Boolean, lista: String?) {
            val e = prefs(c).edit().putBoolean("activo", activo)
            if (lista != null) e.putString("lista", lista)
            e.apply()
            if (activo) iniciar(c) else {
                WorkManager.getInstance(c).cancelUniqueWork(NOMBRE)
                guardarEstado(c, JSONObject().put("txt", "Apagado"))
            }
        }

        fun iniciar(c: Context) {
            if (!prefs(c).getBoolean("activo", false)) return
            val r = OneTimeWorkRequestBuilder<VocesWifi>()
                .setConstraints(Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.UNMETERED)     // solo WiFi
                    .setRequiresBatteryNotLow(true)
                    .build())
                .setBackoffCriteria(BackoffPolicy.LINEAR, 1, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(c).enqueueUniqueWork(NOMBRE, ExistingWorkPolicy.KEEP, r)
        }

        /** Para la página: {activo, hechas, total, txt, titulo, p}. */
        fun estado(c: Context): String {
            val o = try { JSONObject(prefs(c).getString("estado", "{}")!!) } catch (e: Exception) { JSONObject() }
            o.put("activo", prefs(c).getBoolean("activo", false))
            val (hechas, total) = contar(c)
            o.put("hechas", hechas).put("total", total)
            return o.toString()
        }

        private fun guardarEstado(c: Context, o: JSONObject) {
            prefs(c).edit().putString("estado", o.toString()).apply()
            val (hechas, total) = contar(c)
            MainActivity.avisoVozWifi(JSONObject(o.toString()).put("activo", prefs(c).getBoolean("activo", false)).put("hechas", hechas).put("total", total).toString())
        }

        private fun lista(c: Context): List<VozService.Pedido> = try {
            val a = JSONArray(prefs(c).getString("lista", "[]"))
            (0 until a.length()).mapNotNull { i ->
                val o = a.getJSONObject(i)
                val mid = o.optString("mid").toLongOrNull() ?: return@mapNotNull null
                VozService.Pedido(mid, o.optString("clave"), o.optString("titulo"))
            }
        } catch (e: Exception) { emptyList() }

        private fun fallidas(c: Context) = prefs(c).getStringSet("fallidas", emptySet())!!

        private fun hecha(c: Context, clave: String) = VozService.buscar(c, clave) != null

        private fun contar(c: Context): Pair<Int, Int> {
            val l = lista(c)
            return Pair(l.count { prefs(c).getBoolean("ok_" + it.clave, false) }, l.size)
        }

        fun hayWifi(c: Context): Boolean {
            val cm = c.getSystemService(ConnectivityManager::class.java)
            val cap = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
            return cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || cap.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        }
    }

    private fun notif(txt: String, p: Double): ForegroundInfo {
        val c = applicationContext
        val nm = c.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CANAL) == null)
            nm.createNotificationChannel(NotificationChannel(CANAL, "Voces con WiFi", NotificationManager.IMPORTANCE_LOW))
        val abrir = PendingIntent.getActivity(c, 8, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val b = if (Build.VERSION.SDK_INT >= 26) android.app.Notification.Builder(c, CANAL) else @Suppress("DEPRECATION") android.app.Notification.Builder(c)
        b.setSmallIcon(R.drawable.ic_nota).setContentTitle("📶 Separando voces con WiFi").setContentText(txt)
            .setStyle(android.app.Notification.BigTextStyle().bigText(txt))
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(abrir)
        if (p >= 0) b.setProgress(1000, (p * 1000).toInt(), false) else b.setProgress(0, 0, true)
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(NOTIF, b.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(NOTIF, b.build())
    }

    override fun doWork(): Result {
        val c = applicationContext
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
        try { setForegroundAsync(notif("Preparando…", -1.0)).get() } catch (e: Exception) {}
        while (true) {
            if (isStopped || !prefs(c).getBoolean("activo", false)) return Result.success()
            if (!hayWifi(c)) {
                guardarEstado(c, JSONObject().put("txt", "⏸ En pausa: sin WiFi. Sigue sola cuando vuelva el WiFi."))
                return Result.retry()
            }
            // si estás separando una voz a mano (botón de Acordes), espera a que termine
            if (VozService.vivo) { Thread.sleep(15000); continue }

            val fall = fallidas(c)
            val p = lista(c).firstOrNull { !fall.contains(it.clave) && !prefs(c).getBoolean("ok_" + it.clave, false) && !hechaMarcar(it.clave) }
            if (p == null) {
                guardarEstado(c, JSONObject().put("txt", "✅ Todas las voces están separadas."))
                return Result.success()
            }
            VozService.estados[p.clave] = JSONObject().put("p", 0.0).put("txt", "📶 Con WiFi…").put("titulo", p.titulo)
            var ultimo = 0L
            try {
                Separador(c).separar(p, { v, txt ->
                    VozService.estados[p.clave]?.put("p", v)?.put("txt", txt)
                    val ahora = System.currentTimeMillis()
                    if (ahora - ultimo > 1500) {
                        ultimo = ahora
                        VozService.avisar(JSONObject().put("clave", p.clave).put("p", v).put("txt", txt))
                        guardarEstado(c, JSONObject().put("txt", txt).put("titulo", p.titulo).put("clave", p.clave).put("p", v))
                        setForegroundAsync(notif(p.titulo + "\n" + txt, v))
                    }
                }, { isStopped || VozService.cancelar == p.clave || !prefs(c).getBoolean("activo", false) || !hayWifi(c) })
                prefs(c).edit().putBoolean("ok_" + p.clave, true).apply()
                VozService.estados.remove(p.clave)
                VozService.avisar(JSONObject().put("clave", p.clave).put("listo", true).put("auto", true))
            } catch (e: Throwable) {
                VozService.estados.remove(p.clave)
                if (VozService.cancelar == p.clave) {               // la cancelaste en Acordes: no insistir con esa canción
                    VozService.cancelar = null
                    prefs(c).edit().putStringSet("fallidas", fall + p.clave).apply()
                    continue
                }
                if (isStopped || !hayWifi(c) || !prefs(c).getBoolean("activo", false)) {
                    VozService.avisar(JSONObject().put("clave", p.clave).put("cancelado", true))
                    guardarEstado(c, JSONObject().put("txt", "⏸ En pausa: sin WiFi. Sigue sola cuando vuelva el WiFi."))
                    return Result.retry()
                }
                if (e is java.io.IOException) return Result.retry()      // no se pudo bajar el modelo: probar más tarde
                prefs(c).edit().putStringSet("fallidas", fall + p.clave).apply()   // canción que no se puede leer: saltarla
                VozService.avisar(JSONObject().put("clave", p.clave).put("error", e.message ?: "no se pudo"))
            }
        }
    }

    /** Si la voz ya estaba separada (a mano o antes), la marca como hecha. */
    private fun hechaMarcar(clave: String): Boolean {
        val c = applicationContext
        if (!hecha(c, clave)) return false
        prefs(c).edit().putBoolean("ok_$clave", true).apply()
        return true
    }
}
