package dev.console.launcher.data

import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.os.Build
import android.util.LruCache
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext

/**
 * Rendered app icons.
 *
 * - Prefers the adaptive icon's monochrome layer (Android 13+): a true glyph, drawn white
 *   and tinted at draw time. Otherwise renders the full icon, desaturated at draw time.
 * - Fixed size, memory LRU + PNG disk cache keyed by package, component, user and
 *   versionCode, so a cold start reads small PNGs instead of re-rendering drawables.
 */
class IconCache(context: Context) {

    @Immutable
    class Icon(val image: ImageBitmap, val isGlyph: Boolean, internal val bytes: Int)

    private val appContext = context.applicationContext
    private val densityDpi = appContext.resources.displayMetrics.densityDpi
    private val sizePx = (48f * appContext.resources.displayMetrics.density).toInt().coerceAtLeast(48)
    private val dir = File(appContext.cacheDir, "icons").apply { mkdirs() }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val io = Dispatchers.IO.limitedParallelism(4)

    private val memory = object : LruCache<String, Icon>(
        (Runtime.getRuntime().maxMemory() / 8).toInt().coerceAtMost(48 * 1024 * 1024)
    ) {
        override fun sizeOf(key: String, value: Icon) = value.bytes
    }

    /**
     * Drops PNGs from an older renderer or another icon size (a display size change), and
     * half-written files from a kill mid-write: a few hundred tiny files at most.
     */
    fun pruneOldRenders() {
        val current = "_${sizePx}_r${RENDER}"
        dir.listFiles { f -> !f.name.contains(current) || f.name.endsWith(".tmp") }?.forEach { it.delete() }
    }

    /** COLOR mode keeps the app's own artwork; otherwise the monochrome layer is preferred. */
    @Volatile var colorMode = false

    private fun memKey(app: AppEntry) = if (colorMode) app.key + "|c" else app.key

    fun peek(app: AppEntry): Icon? = memory.get(memKey(app))

    suspend fun load(app: AppEntry, info: LauncherActivityInfo?): Icon? {
        val k = memKey(app)
        memory.get(k)?.let { return it }
        withContext(io) { readDisk(app) }?.let { memory.put(k, it); return it }
        // Drawing (and the downsample to 48dp) is CPU work; only the PNG write goes to IO.
        val drawn = withContext(Dispatchers.Default) { render(app, info) } ?: return null
        withContext(io) { writeDisk(app, drawn) }
        memory.put(k, drawn.icon)
        return drawn.icon
    }

    suspend fun prefetch(apps: List<AppEntry>, info: (AppEntry) -> LauncherActivityInfo?) {
        for (app in apps) {
            if (memory.get(memKey(app)) == null) load(app, info(app))
        }
    }

    fun invalidatePackage(packageName: String) {
        memory.snapshot().keys
            .filter { it.startsWith("$packageName/") }
            .forEach { memory.remove(it) }
        dir.listFiles { f -> f.name.startsWith(filePrefix(packageName)) }?.forEach { it.delete() }
    }

    fun clearAll() {
        memory.evictAll()
        dir.listFiles()?.forEach { it.delete() }
    }

    fun diskBytes(): Long = dir.listFiles()?.sumOf { it.length() } ?: 0L

    /** Icons already drawn and on disk (the boot screen's ICONS line). */
    fun diskCount(): Int = dir.list()?.size ?: 0

    private fun filePrefix(packageName: String) = "${packageName}__"

    private fun baseName(app: AppEntry): String =
        filePrefix(app.packageName) +
            Integer.toHexString(app.key.hashCode()) + "_" + app.versionCode + "_" + sizePx + "_r$RENDER" + (if (colorMode) "_c" else "")

    private fun readDisk(app: AppEntry): Icon? {
        val base = baseName(app)
        for (glyph in if (colorMode) booleanArrayOf(false) else booleanArrayOf(true, false)) {
            val f = File(dir, base + if (glyph) "_g.png" else "_f.png")
            if (!f.exists()) continue
            val bmp = BitmapFactory.decodeFile(f.path) ?: continue
            return Icon(bmp.asImageBitmap(), glyph, bmp.byteCount)
        }
        return null
    }

    private class Drawn(val icon: Icon, val bitmap: Bitmap)

    private fun writeDisk(app: AppEntry, d: Drawn) {
        try {
            val f = File(dir, baseName(app) + if (d.icon.isGlyph) "_g.png" else "_f.png")
            // Written aside, then renamed: a kill mid-write leaves a .tmp, never a broken icon.
            val tmp = File(dir, f.name + ".tmp")
            FileOutputStream(tmp).use { d.bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (!tmp.renameTo(f)) tmp.delete()
        } catch (_: Exception) {
            // Disk cache is an optimisation only.
        }
    }

    /**
     * Draws the icon straight into a [sizePx] (48dp) bitmap, so a 512px source is scaled
     * down once here and never kept; tinting/colour filters are applied later at draw time.
     */
    private fun render(app: AppEntry, info: LauncherActivityInfo?): Drawn? {
        info ?: return null
        val drawable = try {
            info.getIcon(densityDpi)?.mutate()
        } catch (_: Throwable) {
            null
        } ?: return null

        val mono = if (!colorMode && Build.VERSION.SDK_INT >= 33 && drawable is AdaptiveIconDrawable) {
            drawable.monochrome?.mutate()
        } else {
            null
        }

        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        if (mono != null) {
            // Layers are 108dp with a 72dp visible window: extend 25% past each edge.
            val inset = (sizePx * AdaptiveIconDrawable.getExtraInsetFraction()).toInt()
            mono.setBounds(-inset, -inset, sizePx + inset, sizePx + inset)
            mono.setTint(Color.WHITE)
            mono.draw(canvas)
        } else {
            drawable.setBounds(0, 0, sizePx, sizePx)
            drawable.draw(canvas)
        }

        val glyph = mono != null
        // No themed icon: try the adaptive icon's foreground layer on its own. If it's a logo
        // on transparency (most apps), it becomes a glyph like the themed ones, so the dock
        // doesn't mix bare glyphs with grey squares. A full-bleed foreground keeps the full icon.
        if (!glyph && !colorMode && drawable is AdaptiveIconDrawable) {
            foregroundGlyph(drawable)?.let { fg ->
                bmp.recycle()
                return Drawn(Icon(fg.asImageBitmap(), true, fg.byteCount), fg)
            }
        }
        return Drawn(Icon(bmp.asImageBitmap(), glyph, bmp.byteCount), bmp)
    }

    /**
     * The foreground layer as a white glyph whose alpha keeps the layer's shading (darker parts
     * fainter), or null when it covers too much of the visible circle to read as a glyph.
     */
    private fun foregroundGlyph(d: AdaptiveIconDrawable): Bitmap? {
        val fg = d.foreground?.mutate() ?: return null
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val inset = (sizePx * AdaptiveIconDrawable.getExtraInsetFraction()).toInt()
        fg.setBounds(-inset, -inset, sizePx + inset, sizePx + inset)
        fg.draw(Canvas(bmp))
        val px = IntArray(sizePx * sizePx)
        bmp.getPixels(px, 0, sizePx, 0, 0, sizePx, sizePx)
        // Coverage inside the visible circle (the 72dp window maps to the whole bitmap here).
        val r = sizePx / 2f
        var inside = 0
        var opaque = 0
        for (y in 0 until sizePx) for (x in 0 until sizePx) {
            val dx = x + 0.5f - r
            val dy = y + 0.5f - r
            if (dx * dx + dy * dy > r * r) continue
            inside++
            if ((px[y * sizePx + x] ushr 24) > 128) opaque++
        }
        if (inside == 0 || opaque.toFloat() / inside > MAX_GLYPH_COVERAGE || opaque < inside / 50) {
            bmp.recycle()
            return null
        }
        for (i in px.indices) {
            val c = px[i]
            val a = c ushr 24
            if (a == 0) continue
            val lum = (0.299f * ((c shr 16) and 0xFF) + 0.587f * ((c shr 8) and 0xFF) + 0.114f * (c and 0xFF)) / 255f
            val na = (a * (0.45f + 0.55f * lum)).toInt().coerceIn(0, 255)
            px[i] = (na shl 24) or 0xFFFFFF
        }
        bmp.setPixels(px, 0, sizePx, 0, 0, sizePx, sizePx)
        return bmp
    }

    private companion object {
        /** Bumped when rendering changes, so old PNGs on disk are not reused. */
        const val RENDER = 2
        /** Above this share of the visible circle, a foreground is artwork, not a logo. */
        const val MAX_GLYPH_COVERAGE = 0.55f
    }
}
