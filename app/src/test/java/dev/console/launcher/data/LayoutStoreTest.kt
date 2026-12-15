package dev.console.launcher.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The saved layout against a real (Robolectric) Context: what is saved comes back. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class)
class LayoutStoreTest {
    private val ctx: Context = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val prefs get() = ctx.getSharedPreferences("layout", Context.MODE_PRIVATE)

    @After fun tearDown() = scope.cancel()

    /** Saving runs on its own thread; wait for it like a restart would. */
    private fun waitForSave(check: (String) -> Boolean) {
        val until = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < until) {
            if (check(prefs.getString("layout_v1", null).orEmpty())) return
            Thread.sleep(20)
        }
        error("layout was not saved")
    }

    @Test fun `a hidden app is still hidden after a restart`() {
        LayoutStore(ctx, scope).setAppHidden("com.example/.Main", true)
        waitForSave { "com.example" in it }
        val again = LayoutStore(ctx, scope)
        assertTrue("com.example/.Main" in again.state.value.hiddenApps)
    }

    @Test fun `hand and quiet status line survive a restart`() {
        LayoutStore(ctx, scope).apply {
            setHand("left")
            setQuietStatus(false)
        }
        waitForSave { "\"hand\":\"left\"" in it && "\"quietStatus\":false" in it }
        val again = LayoutStore(ctx, scope).state.value
        assertEquals("left", again.hand)
        assertEquals(false, again.quietStatus)
    }

    @Test fun `a damaged layout with no backup starts fresh and keeps a copy`() {
        prefs.edit().putString("layout_v1", "{not json").commit()
        val store = LayoutStore(ctx, scope)
        assertEquals("", store.recoveredFrom)
        assertEquals(LayoutState().tabs.size, store.state.value.tabs.size)
        assertTrue(ctx.filesDir.listFiles().orEmpty().any { it.name.startsWith("layout-damaged-") })
    }
}
