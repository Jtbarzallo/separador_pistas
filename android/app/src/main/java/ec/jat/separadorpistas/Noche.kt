package ec.jat.separadorpistas

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import java.util.Calendar

/**
 * 🌙 Cada noche de 12 a 7, solo con el celular cargando, separa las canciones que faltan.
 * Android deja trabajar unos 10 minutos seguidos por detrás: se hace por turnos de 8 y el avance queda anotado.
 */
class Noche : JobService() {
    @Volatile private var parar = false

    override fun onStartJob(p: JobParameters): Boolean {
        val hasta = System.currentTimeMillis() + 8 * 60_000L
        Thread {
            var espera = 2_000L
            try {
                val todas = MainActivity.leerMusica(this)
                while (!parar) {
                    if (!esHora()) { espera = -1; break }
                    if (caliente(this)) { espera = 15 * 60_000L; break }
                    if (Mezcla.sonando || Seis.trabajando) { espera = 10 * 60_000L; break }      // está escuchando música: no se la trabo
                    val hechas = Pistas.leer(this, true); val malas = Seis.falladas(this); val media = Seis.aMedias(this)
                    if (Pistas.ocupa(this) > Pistas.LIMITE - 30_000_000L) { espera = -1; break }      // lleno: no borra lo ya hecho para poner otra
                    val s = todas.filter { it.huella !in hechas && it.huella !in malas }.sortedByDescending { it.huella == media }.firstOrNull()
                    if (s == null) { espera = -1; break }
                    Seis.separar(this, s, 4) { !parar && System.currentTimeMillis() < hasta && esHora() && !Mezcla.sonando && !caliente(this) }
                    if (System.currentTimeMillis() >= hasta) break
                }
            } catch (e: Throwable) { android.util.Log.w("SEPJAT", "Noche", e); espera = 10 * 60_000L }
            jobFinished(p, false); programar(this, espera)
        }.start()
        return true
    }
    override fun onStopJob(p: JobParameters): Boolean { parar = true; programar(this, 60_000L); return false }

    companion object {
        private const val ID = 80
        fun activa(c: Context) = c.getSharedPreferences("separador", Context.MODE_PRIVATE).getBoolean("noche", false)
        fun activar(c: Context, si: Boolean) { c.getSharedPreferences("separador", Context.MODE_PRIVATE).edit().putBoolean("noche", si).apply(); programar(c) }
        fun esHora() = Calendar.getInstance().get(Calendar.HOUR_OF_DAY) < 7
        private fun caliente(c: Context) = (c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) > 430    // 43 °C

        /** espera < 0: hasta las próximas 12 de la noche. */
        fun programar(c: Context, espera: Long = if (esHora()) 5_000L else -1) {
            val js = c.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
            if (!activa(c) || !Seis.hayModelo(c)) { js.cancel(ID); return }
            val ms = if (espera >= 0) espera else Calendar.getInstance().run {
                add(Calendar.DAY_OF_YEAR, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 1); set(Calendar.SECOND, 0); timeInMillis - System.currentTimeMillis() }
            js.schedule(JobInfo.Builder(ID, ComponentName(c, Noche::class.java)).setRequiresCharging(true).setMinimumLatency(ms).setPersisted(true).build())
        }
        /** Al abrir la app: si no está programada, la programa. */
        fun revisar(c: Context) { if ((c.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler).getPendingJob(ID) == null) programar(c) }
    }
}
