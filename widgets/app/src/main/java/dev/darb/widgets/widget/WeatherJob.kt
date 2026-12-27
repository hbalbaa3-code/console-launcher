package dev.darb.widgets.widget

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import dev.darb.widgets.WidgetsApp
import dev.darb.widgets.core.DirectBoot
import dev.darb.widgets.core.Weather
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Keeps the weather fresh while a weather widget is placed: every 30 minutes when there is a
 * connection (Android picks the moment, so it may be later on a sleeping phone). With location
 * "All the time" it also checks where the phone is, so a move updates the place.
 */
class WeatherJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        if (!DirectBoot.unlocked(this)) return false
        work = scope.launch {
            try {
                refresh(applicationContext, force = false)
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return true
    }

    companion object {
        private const val PERIODIC = 41
        private const val ONCE = 42

        /** Where the phone is (if it may be asked), then the weather for the place, then the widgets. */
        suspend fun refresh(ctx: Context, force: Boolean) {
            val app = ctx.applicationContext as WidgetsApp
            if (backgroundLocation(ctx)) runCatching { app.prayer.autoLocate() }
            val c = app.prayer.config.value
            app.weather.refresh(c.lat, c.lng, force)
            Widgets.updateAll(ctx)
        }

        /** The update button (widget or sheet): the widgets show it working, then the new reading. */
        suspend fun update(ctx: Context) {
            Widgets.updating = true
            Widgets.updateAll(ctx)
            try {
                refresh(ctx, force = true)
            } finally {
                Widgets.updating = false
                Widgets.updateAll(ctx)
            }
        }

        fun backgroundLocation(ctx: Context): Boolean =
            ctx.checkSelfPermission(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED

        fun schedule(ctx: Context) {
            val js = ctx.getSystemService(JobScheduler::class.java) ?: return
            if (Widgets.weatherIds(ctx).isEmpty()) return
            if (js.getPendingJob(PERIODIC) != null) return
            js.schedule(
                JobInfo.Builder(PERIODIC, ComponentName(ctx, WeatherJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(Weather.REFRESH_MINUTES * 60_000L, 10 * 60_000L)
                    .setPersisted(true)
                    .build(),
            )
        }

        /** A fetch as soon as there is a connection (a widget was just placed). */
        fun runNow(ctx: Context) {
            val js = ctx.getSystemService(JobScheduler::class.java) ?: return
            js.schedule(
                JobInfo.Builder(ONCE, ComponentName(ctx, WeatherJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .build(),
            )
        }

        fun cancel(ctx: Context) {
            ctx.getSystemService(JobScheduler::class.java)?.cancel(PERIODIC)
        }
    }
}
