package dev.console.launcher.ui.theme

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.AndroidFont
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class Accent(val key: String, val label: String, val color: Color) {
    AMBER("amber", "AMBER", Color(0xFFFF9F1C)),
    PHOSPHOR("phosphor", "PHOSPHOR", Color(0xFF00E676)),
    CYAN("cyan", "CYAN", Color(0xFF22D3EE)),
    SIGNAL("signal", "SIGNAL", Color(0xFFFF4D4D)),
    VIOLET("violet", "VIOLET", Color(0xFFB18CFF)),
    // Light ice blue rather than near-white, so what you can touch still stands apart from text.
    ICE("ice", "ICE", Color(0xFFA6D1FF));

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: AMBER
    }
}

/**
 * The whole look. TELEMETRY is the instrument console (OLED black, accent, phosphor readouts).
 * The two INK looks are an E-Ink page: one ink on one paper, greys only, no glow, no hue;
 * emphasis is ink strength and weight. PAPER is warm off-white with black ink, NIGHT is black
 * with light ink.
 */
enum class Look(val key: String, val label: String) {
    TELEMETRY("telemetry", "TELEMETRY"),
    PAPER("paper", "INK · PAPER"),
    NIGHT("night", "INK · NIGHT");

    val ink: Boolean get() = this != TELEMETRY

    companion object {
        /** The LOOK setting "ink" turns the page over at sunset: PAPER by day, NIGHT after. */
        const val INK_AUTO = "ink"

        /** "ink" counts as PAPER wherever only "is it ink?" matters. */
        fun of(key: String?) = if (key == INK_AUTO) PAPER else entries.firstOrNull { it.key == key } ?: TELEMETRY

        fun label(key: String?): String = if (key == INK_AUTO) "INK · PAPER BY DAY, NIGHT AFTER MAGHRIB" else of(key).label

        /** The look actually drawn: "ink" becomes "paper" or "night"; the rest are themselves. */
        fun resolve(key: String, night: Boolean): String = if (key == INK_AUTO) (if (night) NIGHT.key else PAPER.key) else key

        /** Night runs from Maghrib (sunset) to sunrise. */
        fun isNight(now: java.time.LocalDateTime, sunrise: java.time.LocalDateTime, maghrib: java.time.LocalDateTime): Boolean =
            now.isBefore(sunrise) || !now.isBefore(maghrib)

        /** When the page turns next: today's sunrise, today's Maghrib, or (after Maghrib) [tomorrowSunrise]. */
        fun nextTurn(
            now: java.time.LocalDateTime,
            sunrise: java.time.LocalDateTime,
            maghrib: java.time.LocalDateTime,
            tomorrowSunrise: java.time.LocalDateTime,
        ): java.time.LocalDateTime = when {
            now.isBefore(sunrise) -> sunrise
            now.isBefore(maghrib) -> maghrib
            else -> tomorrowSunrise
        }
    }
}

/** Colours follow [look] and [accent]; reads recompose when either changes. */
object Palette {
    var look by mutableStateOf(Look.TELEMETRY)
    /** True on either E-Ink page. */
    val ink: Boolean get() = look.ink

    /**
     * TELEMETRY at night (Isha to Fajr), when NIGHT DIMMING is on: white text and the phosphor
     * readouts step down to roughly half their light (channels at about 70%), the grey labels
     * only a little so they stay quieter than the text, no glow. The accent stays as it is:
     * amber is what still needs you at night. Still OLED black, still no new hue.
     *
     * Why not lower: every step is held to 4.5:1 on the page, a card, a raised card and a
     * selected row (ContrastTest). At night phosphor on a card is 5.5:1 and on a selected row
     * 4.6:1; at 60% it would fall under 4.5:1 on cards. The selected-row wash is thinner at
     * night too, so the dimmed labels on it still read. The INK looks have their own night page.
     */
    var nightDim by mutableStateOf(false)
    /** The robot's switch for the night look (null: go by Isha and Fajr). Never set by the app. */
    var forceNight by mutableStateOf<Boolean?>(null)
    val dimmed: Boolean get() = nightDim && look == Look.TELEMETRY
    /** Scales the sRGB channels (not an Oklab blend, which would darken far more than the step says). */
    private fun night(c: Color, step: Float): Color =
        if (dimmed) Color(c.red * (1f - step), c.green * (1f - step), c.blue * (1f - step), c.alpha) else c

    /** How far each role steps toward black at night (0 = unchanged). */
    internal const val NIGHT_TEXT = 0.28f
    internal const val NIGHT_PHOSPHOR = 0.30f
    internal const val NIGHT_DIM = 0.12f
    internal const val NIGHT_FAINT = 0.04f

    private fun pick(telemetry: Color, paper: Color, night: Color): Color = when (look) {
        Look.TELEMETRY -> telemetry
        Look.PAPER -> paper
        Look.NIGHT -> night
    }

    val Canvas: Color get() = pick(Color(0xFF000000), Color(0xFFF3F1EA), Color(0xFF000000))
    val Card: Color get() = pick(Color(0xFF121316), Color(0xFFECE9E1), Color(0xFF0B0B0B))
    val CardRaised: Color get() = pick(Color(0xFF181A1E), Color(0xFFE0DDD3), Color(0xFF1A1A1A))
    /**
     * Structural hairline: white at 14% over black on the console (8% melted into OLED black
     * at normal brightness), a pencil rule on the page.
     */
    val Line: Color get() = pick(Color(0x24FFFFFF), Color(0x38000000), Color(0x33FFFFFF))
    /** The unlit ticks of a segment gauge: visible as a scale, clearly not lit. */
    val Track: Color get() = pick(Color(0xFF5A5F6C), Color(0xFF8E8B82), Color(0xFF5E5E5E))
    /** Hairline for active/armed cells. */
    val LineActive: Color get() = pick(accent.color.copy(alpha = 0.15f), Color(0xB3000000), Color(0xB3FFFFFF))
    /** Control outlines: at least 3:1 against a card on every look. */
    val LineStrong: Color get() = pick(Color(0xFF636A7C), Color(0xFF55534E), Color(0xFF8A8882))
    /** The accent ("Amber" for historical reasons) follows the ACCENT setting; on an INK page it is the emphasis ink. */
    var accent by mutableStateOf(Accent.AMBER)
    val Amber: Color get() = pick(accent.color, Color(0xFF000000), Color(0xFFFFFFFF))
    /** Selected-row fill. The pale ICE accent washes lighter, so it gets less of it: grey labels stay at 4.5:1. */
    val AmberWash: Color get() = pick(
        accent.color.copy(alpha = if (accent == Accent.ICE) { if (dimmed) 0.08f else 0.12f } else { if (dimmed) 0.10f else 0.15f }),
        Color(0x1F000000), Color(0x29FFFFFF),
    )
    /**
     * Readout colour: phosphor green, or readout ink. When the accent itself is PHOSPHOR the
     * readings turn white, so "live reading" and "you can touch this" still look different.
     */
    val Phosphor: Color get() = pick(
        if (accent == Accent.PHOSPHOR) night(Color(0xFFE4E6EB), NIGHT_TEXT) else night(Color(0xFF00E676), NIGHT_PHOSPHOR),
        Color(0xFF161616), Color(0xFFE9E7E0),
    )
    val PhosphorDim: Color get() = pick(Color(0xFF0E3B25), Color(0xFFCFCCC3), Color(0xFF2A2A2A))
    val Text: Color get() = pick(night(Color(0xFFE4E6EB), NIGHT_TEXT), Color(0xFF161616), Color(0xFFE2E0D9))
    val Dim: Color get() = pick(night(Color(0xFFA3A8B3), NIGHT_DIM), Color(0xFF3D3B37), Color(0xFFB8B6AF))
    /**
     * Small labels (9sp readout labels). At least 4.5:1 on the page, on cards, raised cards
     * and the accent wash of a selected row, on every look (the accessibility minimum for
     * small text); still clearly quieter than [Dim].
     */
    val Faint: Color get() = pick(night(Color(0xFF8D95A4), NIGHT_FAINT), Color(0xFF55534D), Color(0xFFA09E97))
    /**
     * The grey INK icons: the art's own light and dark, squeezed into this range of grey
     * (0 = black, 1 = white), so every part of an icon stands out from the page.
     *
     * PAPER: the lightest part (often an icon's white background) becomes grey #7A, 3.8:1 on
     * the paper (#F3F1EA), 3.5:1 on a card and 3.1:1 on a raised card; the dark parts stay
     * dark. Touched: lighter end #66, 4.2:1 even on a raised card. NIGHT: the darkest part lifts to #6B, 4.0:1 on black and
     * 3.3:1 on a raised card (#1A1A1A); the light parts stay light. Touched: from #8C, 5.2:1.
     * ContrastTest checks all of it at 3:1 (artwork, not text).
     */
    fun inkIconRange(active: Boolean): ClosedFloatingPointRange<Float> = when (look) {
        Look.PAPER -> 0f..(if (active) 0.40f else 0.48f)
        Look.NIGHT -> (if (active) 0.55f else 0.42f)..1f
        Look.TELEMETRY -> 0f..1f
    }
    /** Red on the console; on an INK page alerts are ink too and read by weight and wording. */
    val Alert: Color get() = pick(Color(0xFFFF5F52), Color(0xFF000000), Color(0xFFFFFFFF))
    /**
     * Caution (a problem that isn't an error: alerts may be late, no internet). Always drawn
     * as a filled tag with ▲ ([dev.console.launcher.ui.Tag]), so it never reads as the accent
     * even when the accent is amber. On an INK page it is a black block with paper text.
     */
    val Caution: Color get() = pick(Color(0xFFFFB020), Color(0xFF000000), Color(0xFFFFFFFF))
    /** Text on a filled tag or an inverse-printed block. */
    val OnTag: Color get() = pick(Color(0xFF000000), Color(0xFFF3F1EA), Color(0xFF000000))
}

/** Phosphor glow, used sparingly: active tab, the > prompt, IMMINENT. Body text stays flat; ink never glows. */
fun TextStyle.glow(): TextStyle = if (Palette.ink || Palette.dimmed) this else copy(
    shadow = androidx.compose.ui.graphics.Shadow(color = Palette.Amber.copy(alpha = 0.4f), blurRadius = 8f),
)

object Shapes {
    val Tile = RoundedCornerShape(3.dp)
    val Panel = RoundedCornerShape(4.dp)
    /** The instrument bezel: 4 dp corners, the top end cut at 45° by 10 dp. Mirrors in RTL. */
    val Chamfer = androidx.compose.foundation.shape.CutCornerShape(topStart = 0.dp, topEnd = 10.dp, bottomEnd = 0.dp, bottomStart = 0.dp)
}

/**
 * Bundled fonts are optional. Drop TTFs into app/src/main/res/font/ with these names and
 * they are picked up automatically; otherwise system monospace / sans are used.
 *   jetbrains_mono_regular.ttf, jetbrains_mono_medium.ttf, jetbrains_mono_bold.ttf
 *   space_grotesk_regular.ttf, space_grotesk_medium.ttf, space_grotesk_semibold.ttf
 *   ibm_plex_arabic_regular/medium/semibold/bold.ttf — the Arabic glyphs. Neither JetBrains
 *   Mono nor Space Grotesk has any, so without these Arabic falls through to Samsung's
 *   system font, which doesn't match the weight or the instrument look.
 */
@Immutable
class ConsoleFonts(val mono: FontFamily, val sans: FontFamily) {
    companion object {
        fun load(ctx: Context): ConsoleFonts = ConsoleFonts(
            mono = family(
                ctx, FontFamily.Monospace, "monospace",
                Face("jetbrains_mono_regular", FontWeight.Normal, "ibm_plex_arabic_regular"),
                Face("jetbrains_mono_medium", FontWeight.Medium, "ibm_plex_arabic_medium"),
                Face("jetbrains_mono_bold", FontWeight.Bold, "ibm_plex_arabic_bold"),
            ),
            sans = family(
                ctx, FontFamily.SansSerif, "sans-serif",
                Face("space_grotesk_regular", FontWeight.Normal, "ibm_plex_arabic_regular"),
                Face("space_grotesk_medium", FontWeight.Medium, "ibm_plex_arabic_medium"),
                Face("space_grotesk_semibold", FontWeight.SemiBold, "ibm_plex_arabic_semibold"),
            ),
        )

        private class Face(val name: String, val weight: FontWeight, val arabic: String)

        @SuppressLint("DiscouragedApi")
        private fun family(ctx: Context, fallback: FontFamily, system: String, vararg faces: Face): FontFamily {
            fun id(name: String) = ctx.resources.getIdentifier(name, "font", ctx.packageName)
            val fonts = faces.mapNotNull { f ->
                val main = id(f.name)
                if (main == 0) return@mapNotNull null
                val ar = id(f.arabic)
                // Latin face first, then the Arabic face, then the system chain for anything else.
                val tf = if (ar != 0) runCatching { withFallback(ctx, main, ar, f.weight.weight, system) }.getOrNull() else null
                if (tf != null) TypefaceFont(tf, f.weight) else Font(main, f.weight)
            }
            return if (fonts.isEmpty()) fallback else FontFamily(fonts)
        }

        private fun withFallback(ctx: Context, main: Int, arabic: Int, weight: Int, system: String): android.graphics.Typeface {
            fun fam(res: Int) = android.graphics.fonts.FontFamily.Builder(
                android.graphics.fonts.Font.Builder(ctx.resources, res).setWeight(weight).setSlant(android.graphics.fonts.FontStyle.FONT_SLANT_UPRIGHT).build(),
            ).build()
            return android.graphics.Typeface.CustomFallbackBuilder(fam(main))
                .addCustomFallback(fam(arabic))
                .setStyle(android.graphics.fonts.FontStyle(weight, android.graphics.fonts.FontStyle.FONT_SLANT_UPRIGHT))
                .setSystemFallback(system)
                .build()
        }
    }
}

/** A ready Android [android.graphics.Typeface] (with its own fallback chain) as one Compose font face. */
@OptIn(ExperimentalTextApi::class)
private class TypefaceFont(val typeface: android.graphics.Typeface, override val weight: FontWeight) :
    AndroidFont(FontLoadingStrategy.Blocking, Loader, FontVariation.Settings()) {
    override val style: FontStyle = FontStyle.Normal

    private object Loader : AndroidFont.TypefaceLoader {
        override fun loadBlocking(context: Context, font: AndroidFont) = (font as TypefaceFont).typeface
        override suspend fun awaitLoad(context: Context, font: AndroidFont) = (font as TypefaceFont).typeface
    }
}

@Immutable
/**
 * One type scale (at ×1.0): display 44, title 24, value 16, body 14, prose 13 (sentences, in
 * the sans face), label 11, micro 10, and app names in Space Grotesk at 16 (drawer) and 11 (dock). Nothing is under
 * 10 sp. Every size is multiplied by [scale] (the TEXT SIZE setting).
 *
 * The old style names stay so every screen keeps compiling; each now points at a scale size.
 * Letter spacing is for Latin capitals only: Arabic letters join, so tracked styles drop it
 * when the interface is Arabic.
 */
class ConsoleType(fonts: ConsoleFonts, val scale: Float, private val arabic: Boolean = false) {
    /** Arabic letters read smaller than Latin capitals at the same size, so Arabic is set a step up. */
    private val k = if (arabic) scale * 1.06f else scale
    /** Tracking for capitals; none for Arabic, whose letters must stay joined. */
    private fun track(v: Float) = if (arabic) 0.sp else (v * k).sp

    // ---- the scale ----
    val display = TextStyle(fontFamily = fonts.mono, fontWeight = FontWeight.Medium, fontSize = (44f * k).sp, letterSpacing = if (arabic) 0.sp else (-0.5f * k).sp, color = Palette.Text)
    val title = TextStyle(fontFamily = fonts.mono, fontWeight = FontWeight.Medium, fontSize = (24f * k).sp, color = Palette.Text)
    val value = TextStyle(fontFamily = fonts.mono, fontWeight = FontWeight.Medium, fontSize = (16f * k).sp, color = Palette.Phosphor)
    val body = TextStyle(fontFamily = fonts.mono, fontWeight = FontWeight.Normal, fontSize = (14f * k).sp, color = Palette.Text, lineHeight = (19f * k).sp)
    val label = TextStyle(fontFamily = fonts.mono, fontWeight = FontWeight.Normal, fontSize = (11f * k).sp, letterSpacing = track(1.1f), color = Palette.Faint)
    val micro = TextStyle(fontFamily = fonts.mono, fontWeight = FontWeight.Normal, fontSize = (10f * k).sp, color = Palette.Faint)
    /**
     * Sentences: anything that can run past one line (setup, help under settings, the weather
     * explanations) is set in the sans face, in normal case. Mono capitals stay for labels,
     * values, numbers and buttons, where the instrument look belongs.
     */
    val prose = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.Normal, fontSize = (13f * k).sp, color = Palette.Text, lineHeight = (19f * k).sp)

    // ---- the names every screen uses, mapped onto the scale ----
    val clock = display
    val clockSeconds = TextStyle(fontFamily = fonts.mono, fontWeight = FontWeight.Normal, fontSize = (24f * k).sp, color = Palette.Amber)
    val header = label.copy(fontWeight = FontWeight.Medium, letterSpacing = track(1.4f), color = Palette.Dim)
    val readoutLabel = label
    val readout = value
    val mono = body
    val monoSmall = TextStyle(fontFamily = fonts.mono, fontWeight = FontWeight.Normal, fontSize = (11f * k).sp, color = Palette.Dim)
    val chip = TextStyle(fontFamily = fonts.mono, fontWeight = FontWeight.Bold, fontSize = (11f * k).sp, letterSpacing = track(1f))
    val tileLabel = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.Medium, fontSize = (11f * k).sp, letterSpacing = track(0.6f), color = Palette.Text)
    val listLabel = TextStyle(fontFamily = fonts.sans, fontWeight = FontWeight.Normal, fontSize = (16f * k).sp, color = Palette.Text)
    val slotIndex = micro
}

val LocalType = staticCompositionLocalOf<ConsoleType> { error("ConsoleTheme missing") }

@Composable
fun ConsoleTheme(textScale: Float, accent: String = "amber", look: String = "telemetry", nightDim: Boolean = false, content: @Composable () -> Unit) {
    // The palette is set here, before anything below reads it in this pass, so the first frame
    // is already in the right look. (Setting it from an effect would show one frame of the old
    // look at every start.) Each write is skipped when nothing changed.
    if (Palette.nightDim != nightDim) Palette.nightDim = nightDim
    val a = Accent.of(accent)
    if (Palette.accent != a) Palette.accent = a
    val l = Look.of(look)
    if (Palette.look != l) Palette.look = l
    val ctx = LocalContext.current
    val fonts = remember { ConsoleFonts.load(ctx) }
    // Text styles carry their colour, so they are rebuilt when the look or accent changes.
    val arabic = dev.console.launcher.i18n.I18n.isArabic
    val type = remember(textScale, a, l, arabic, nightDim) { ConsoleType(fonts, textScale, arabic) }
    val selection = remember(a, l, nightDim) { TextSelectionColors(handleColor = Palette.Amber, backgroundColor = Palette.AmberWash) }
    val scheme = if (l == Look.PAPER) {
        lightColorScheme(
            primary = Palette.Amber, onPrimary = Palette.Canvas, background = Palette.Canvas,
            surface = Palette.Card, surfaceContainer = Palette.CardRaised, onSurface = Palette.Text,
            onSurfaceVariant = Palette.Dim, outline = Palette.Line,
        )
    } else {
        darkColorScheme(
            primary = Palette.Amber, onPrimary = Palette.Canvas, background = Palette.Canvas,
            surface = Palette.Card, surfaceContainer = Palette.CardRaised, onSurface = Palette.Text,
            onSurfaceVariant = Palette.Dim, outline = Palette.Line,
        )
    }
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(
            androidx.compose.ui.platform.LocalLayoutDirection provides
                if (dev.console.launcher.i18n.I18n.isArabic) androidx.compose.ui.unit.LayoutDirection.Rtl
                else androidx.compose.ui.unit.LayoutDirection.Ltr,
            LocalType provides type,
            LocalTextSelectionColors provides selection,
            content = content,
        )
    }
}


/**
 * One spacing scale. Screens that were rebuilt use these steps instead of one-off numbers, so
 * gaps line up from screen to screen.
 */
object Space {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
}
