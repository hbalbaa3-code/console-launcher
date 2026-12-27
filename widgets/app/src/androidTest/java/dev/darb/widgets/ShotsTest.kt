package dev.darb.widgets

import android.content.Intent
import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import dev.darb.widgets.core.AlertMode
import dev.darb.widgets.core.Lang
import dev.darb.widgets.ui.MainActivity
import dev.darb.widgets.widget.WeatherJob
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import androidx.test.uiautomator.Until
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The robot's screenshots: every widget size and the app screen, in the language and look the
 * robot set (widgets/ci/shots.sh passes `lang` and `tag`). Fails if a widget can't load.
 */
@RunWith(AndroidJUnit4::class)
class ShotsTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private val device = UiDevice.getInstance(inst)
    private val args = InstrumentationRegistry.getArguments()
    private val tag = args.getString("tag") ?: "shot"

    private fun save(name: String) {
        Thread.sleep(1500)
        val bmp: Bitmap = inst.uiAutomation.takeScreenshot() ?: return
        val dir = File(ctx.getExternalFilesDir(null), "shots").apply { mkdirs() }
        File(dir, "$tag-$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun widgetsAndScreen() {
        Lang.set(ctx, args.getString("lang") ?: "en")
        val app = ctx.applicationContext as WidgetsApp
        // Alexandria, with the athan on for Maghrib and a notification for Fajr.
        app.prayer.setCoordinates(31.2001, 29.9187)
        val name = runBlocking { app.locator.placeName(31.2001, 29.9187) }
        app.prayer.update { c ->
            c.copy(place = name, alerts = listOf(AlertMode.NOTIFY, AlertMode.OFF, AlertMode.OFF, AlertMode.ATHAN, AlertMode.OFF))
        }
        runBlocking { runCatching { WeatherJob.refresh(ctx, force = true) } }
        File(ctx.getExternalFilesDir(null), "shots").apply { mkdirs() }.resolve("$tag-info.txt")
            .writeText("place=$name\nweather=${app.weather.state.value.data != null} error=${app.weather.state.value.error}\nzone=${java.time.ZoneId.systemDefault()}\n")

        inst.startActivitySync(Intent(ctx, WidgetHostActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        device.waitForIdle()
        save("widgets")
        // A widget that fails to inflate shows the launcher's "can't load" text instead.
        assertNull("a widget failed to load", device.findObject(By.textContains("load widget")))
        assertNull("a widget failed to load", device.findObject(By.textContains("Problem loading")))

        val words = dev.darb.widgets.core.Words(Lang.context(ctx))
        // Tapping the weather widget opens the whole weather sheet.
        device.findObject(By.res(ctx.packageName, "w_sky"))?.click()
        assertTrue("the weather widget didn't open the weather sheet", device.wait(Until.hasObject(By.text(words.s(R.string.weather))), 8000))
        save("sheet")
        // Tap a reading: its explanation opens under it.
        val feels = device.findObject(By.text(words.s(R.string.g_feels))) ?: run {
            device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight / 3, 30)
            Thread.sleep(800)
            device.findObject(By.text(words.s(R.string.g_feels)))
        }
        feels?.click()
        assertTrue("a reading didn't open its explanation", device.wait(Until.hasObject(By.text(words.s(R.string.close))), 5000))
        save("sheet-open")
        device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight / 4, 30)
        save("sheet2")
        device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight / 4, 30)
        save("sheet3")
        device.pressBack()

        // Tapping the prayer widget opens the athan settings.
        inst.startActivitySync(Intent(ctx, WidgetHostActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        device.waitForIdle()
        device.findObject(By.res(ctx.packageName, "p_name"))?.click()
        assertTrue("the prayer widget didn't open the athan settings", device.wait(Until.hasObject(By.text(words.s(R.string.athan_recording))), 8000))
        save("athan")
        device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight / 4, 30)
        save("athan2")

        // The weather widget's own update button.
        inst.startActivitySync(Intent(ctx, WidgetHostActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        device.waitForIdle()
        val before = app.weather.state.value.data?.fetchedAt ?: 0L
        device.findObject(By.res(ctx.packageName, "w_refresh"))?.click()
        Thread.sleep(6000)
        File(ctx.getExternalFilesDir(null), "shots").resolve("$tag-info.txt")
            .appendText("update button: before=$before after=${app.weather.state.value.data?.fetchedAt}\n")

        inst.startActivitySync(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        device.waitForIdle()
        save("app")
        device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight / 4, 30)
        save("app2")
        device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight / 4, 30)
        save("app3")
    }
}
