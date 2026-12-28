package dev.darb.widgets

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.util.TypedValue
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import dev.darb.widgets.widget.PrayerWidget
import dev.darb.widgets.widget.WeatherWidget
import dev.darb.widgets.widget.Widgets

/**
 * A stand-in home screen for screenshots: every widget at One UI's usual sizes on an A56
 * (2x2, 4x2 and 4x1 cells), on a plain wallpaper. Widgets are bound with the robot's
 * `appwidget grantbind`; a real launcher does the same through its own picker.
 */
class WidgetHostActivity : Activity() {
    private lateinit var host: AppWidgetHost

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val night = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        host = AppWidgetHost(this, 4711)
        host.deleteHost()
        val mgr = AppWidgetManager.getInstance(this)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(40), dp(14), dp(24))
        }
        val wall = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            if (night) intArrayOf(Color.rgb(28, 36, 52), Color.rgb(54, 44, 60)) else intArrayOf(Color.rgb(150, 178, 206), Color.rgb(214, 190, 170)),
        )
        fun add(cls: Class<*>, wDp: Int, hDp: Int, row: LinearLayout) {
            val id = host.allocateAppWidgetId()
            val provider = ComponentName(this, cls)
            if (!mgr.bindAppWidgetIdIfAllowed(id, provider)) throw IllegalStateException("bind not allowed: run appwidget grantbind")
            val info = mgr.getAppWidgetInfo(id)
            val view = host.createView(this, id, info)
            val opts = Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, wDp)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, wDp)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, hDp)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, hDp)
            }
            if (Build.VERSION.SDK_INT >= 31) view.updateAppWidgetSize(opts, listOf(SizeF(wDp.toFloat(), hDp.toFloat())))
            else mgr.updateAppWidgetOptions(id, opts)
            row.addView(view, LinearLayout.LayoutParams(dp(wDp), dp(hDp)).apply { setMargins(dp(6), dp(6), dp(6), dp(6)) })
        }
        fun row() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }.also { column.addView(it) }
        // "set" picks the sizes: the usual cells, his A56 at 4x2, or taller widgets (resized up).
        when (intent.getStringExtra("set")) {
            "phone" -> {
                row().let { add(PrayerWidget::class.java, 166, 173, it); add(WeatherWidget::class.java, 166, 173, it) }
                row().let { add(WeatherWidget::class.java, 340, 173, it) }
                row().let { add(PrayerWidget::class.java, 340, 173, it) }
            }
            "tall" -> {
                row().let { add(PrayerWidget::class.java, 340, 250, it) }
                row().let { add(WeatherWidget::class.java, 340, 330, it) }
            }
            "taller" -> {
                row().let { add(PrayerWidget::class.java, 340, 320, it) }
                row().let { add(WeatherWidget::class.java, 340, 400, it) }
            }
            else -> {
                row().let { add(PrayerWidget::class.java, 170, 170, it); add(WeatherWidget::class.java, 170, 170, it) }
                row().let { add(PrayerWidget::class.java, 352, 180, it) }
                row().let { add(WeatherWidget::class.java, 352, 190, it) }
                row().let { add(PrayerWidget::class.java, 352, 84, it) }
                row().let { add(WeatherWidget::class.java, 352, 84, it) }
            }
        }
        val scroll = ScrollView(this).apply { addView(column) }
        val frame = FrameLayout(this).apply { background = wall; addView(scroll) }
        setContentView(frame)
        Widgets.updateAll(this)
    }

    override fun onStart() {
        super.onStart()
        host.startListening()
    }

    override fun onStop() {
        host.stopListening()
        super.onStop()
    }
}
