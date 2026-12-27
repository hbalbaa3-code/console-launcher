package dev.darb.widgets

import android.app.Application
import dev.darb.widgets.core.DirectBoot
import dev.darb.widgets.core.Locator
import dev.darb.widgets.core.PrayerStore
import dev.darb.widgets.core.WeatherStore

/**
 * Holds the one place and its settings ([prayer]) and the last weather reading ([weather]).
 * Both read normal storage, so they are only made once the phone has been unlocked since it
 * started; before that the athan runs alone from the device-protected copy of the settings.
 */
class WidgetsApp : Application() {
    val locator by lazy { Locator(this) }
    val prayer by lazy { PrayerStore(this, locator) }
    val weather by lazy { WeatherStore(this) }

    val ready: Boolean get() = DirectBoot.unlocked(this)

    override fun onCreate() {
        super.onCreate()
        if (ready) {
            runCatching { prayer.writeBootCopy() }
        }
    }
}
