package dev.console.launcher.data

import androidx.core.content.edit
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.os.Build
import android.os.UserHandle
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@Immutable
data class WidgetState(val id: Int? = null, val heightDp: Int = 0)

@Immutable
data class WidgetChoice(
    val info: AppWidgetProviderInfo,
    val appLabel: String,
    val widgetLabel: String,
    val minWidthDp: Int,
    val minHeightDp: Int,
    val searchKey: String,
)

/**
 * One hosted home-screen widget (e.g. a prayer-times widget from another app).
 * Widget ids belong to this device, so they're kept out of layout export/import.
 */
class WidgetSlot(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("widget", Context.MODE_PRIVATE)
    private val density = appContext.resources.displayMetrics.density

    val manager: AppWidgetManager = AppWidgetManager.getInstance(appContext)
    val host = AppWidgetHost(appContext, HOST_ID)

    private val _state = MutableStateFlow(
        WidgetState(
            id = prefs.getInt(KEY_ID, -1).takeIf { it > 0 },
            heightDp = prefs.getInt(KEY_HEIGHT, 0),
        )
    )
    val state: StateFlow<WidgetState> = _state.asStateFlow()

    fun info(id: Int): AppWidgetProviderInfo? = runCatching { manager.getAppWidgetInfo(id) }.getOrNull()

    fun choices(): List<WidgetChoice> {
        val pm = appContext.packageManager
        return manager.installedProviders.map { info ->
            val app = runCatching {
                pm.getApplicationLabel(pm.getApplicationInfo(info.provider.packageName, 0)).toString()
            }.getOrDefault(info.provider.packageName)
            val label = runCatching { info.loadLabel(pm) }.getOrNull().orEmpty()
            WidgetChoice(
                info = info,
                appLabel = app,
                widgetLabel = label,
                minWidthDp = (info.minWidth / density).toInt(),
                minHeightDp = (info.minHeight / density).toInt(),
                searchKey = Search.normalize("$app $label"),
            )
        }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, WidgetChoice::appLabel).thenBy { it.widgetLabel })
    }

    fun allocate(): Int = host.allocateAppWidgetId()

    fun bindIfAllowed(id: Int, info: AppWidgetProviderInfo): Boolean = runCatching {
        manager.bindAppWidgetIdIfAllowed(id, info.profile ?: android.os.Process.myUserHandle(), info.provider, null)
    }.getOrDefault(false)

    /** True when the provider wants its setup screen shown before first use. */
    fun needsConfigure(info: AppWidgetProviderInfo): Boolean {
        if (info.configure == null) return false
        if (Build.VERSION.SDK_INT >= 31) {
            val optional = info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0
            val reconfigurable = info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE != 0
            if (optional && reconfigurable) return false
        }
        return true
    }

    /** Makes [id] the shown widget, releasing the previous one. */
    fun commit(id: Int) {
        val old = _state.value.id
        if (old != null && old != id) runCatching { host.deleteAppWidgetId(old) }
        val info = info(id)
        val defaultHeight = ((info?.minHeight ?: 0) / density).toInt().coerceIn(HEIGHT_MIN, 200).coerceAtLeast(110)
        save(WidgetState(id, defaultHeight))
    }

    fun discard(id: Int) {
        runCatching { host.deleteAppWidgetId(id) }
    }

    /** Frees ids this host allocated but never showed (an add interrupted part-way). */
    fun releaseOrphans() {
        val keep = _state.value.id
        host.appWidgetIds.filter { it != keep }.forEach { runCatching { host.deleteAppWidgetId(it) } }
    }

    fun remove() {
        _state.value.id?.let { discard(it) }
        save(WidgetState())
    }

    fun resize(deltaDp: Int) {
        val s = _state.value
        if (s.id == null) return
        save(s.copy(heightDp = (s.heightDp + deltaDp).coerceIn(HEIGHT_MIN, HEIGHT_MAX)))
    }

    fun profileOf(info: AppWidgetProviderInfo): UserHandle = info.profile ?: android.os.Process.myUserHandle()

    private fun save(s: WidgetState) {
        _state.value = s
        prefs.edit { putInt(KEY_ID, s.id ?: -1); putInt(KEY_HEIGHT, s.heightDp) }
    }

    companion object {
        const val HOST_ID = 0x0C0E
        const val HEIGHT_MIN = 60
        const val HEIGHT_MAX = 360
        private const val KEY_ID = "id"
        private const val KEY_HEIGHT = "height_dp"
    }
}
