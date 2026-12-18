package dev.console.launcher.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import dev.console.launcher.ui.theme.Accent
import dev.console.launcher.ui.theme.Look
import dev.console.launcher.ui.theme.Palette
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/** Small grey labels must stay readable (4.5:1) wherever they sit; outlines at least 3:1. */
class ContrastTest {
    private fun channel(c: Float) = if (c <= 0.03928f) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    private fun lum(c: Color) = 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)
    private fun ratio(a: Color, b: Color): Double {
        val (hi, lo) = listOf(lum(a), lum(b)).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }

    @After fun reset() {
        Palette.look = Look.TELEMETRY
        Palette.accent = Accent.AMBER
        Palette.nightDim = false
    }

    @Test fun faintLabelsReadOnEverySurface() {
        for (look in Look.entries) for (accent in Accent.entries) {
            Palette.look = look
            Palette.accent = accent
            val wash = Palette.AmberWash.compositeOver(Palette.Card)
            for ((name, bg) in listOf("canvas" to Palette.Canvas, "card" to Palette.Card, "raised" to Palette.CardRaised, "wash" to wash)) {
                val r = ratio(Palette.Faint, bg)
                assertTrue("Faint on $name in $look/$accent is ${"%.2f".format(r)}", r >= 4.5)
            }
            val outline = ratio(Palette.LineStrong, Palette.Card)
            assertTrue("LineStrong on card in $look is ${"%.2f".format(outline)}", outline >= 3.0)
        }
    }

    @Test fun everyAccentReadsOnACardAtNight() {
        Palette.look = Look.TELEMETRY
        Palette.nightDim = true
        for (a in Accent.entries) {
            Palette.accent = a
            val r = ratio(Palette.Amber, Palette.Card)
            assertTrue("$a at night on a card is ${"%.2f".format(r)}", r >= 4.5)
        }
    }

    /** NIGHT DIMMING: text and readouts step down, but every line still reads (4.5:1) wherever it sits. */
    @Test fun nightTextStillReadsOnEverySurface() {
        Palette.look = Look.TELEMETRY
        Palette.nightDim = true
        for (accent in Accent.entries) {
            Palette.accent = accent
            val wash = Palette.AmberWash.compositeOver(Palette.Card)
            for ((role, c) in listOf("text" to Palette.Text, "phosphor" to Palette.Phosphor, "dim" to Palette.Dim, "faint" to Palette.Faint)) {
                for ((name, bg) in listOf("canvas" to Palette.Canvas, "card" to Palette.Card, "raised" to Palette.CardRaised, "wash" to wash)) {
                    val r = ratio(c, bg)
                    assertTrue("night $role on $name with $accent is ${"%.2f".format(r)}", r >= 4.5)
                }
            }
        }
    }

    /** At night the text is clearly softer than by day, still brighter than the grey labels; the accent stays as it is. */
    @Test fun nightIsSofterButKeepsItsOrder() {
        Palette.look = Look.TELEMETRY
        Palette.accent = Accent.AMBER
        Palette.nightDim = false
        val dayText = lum(Palette.Text)
        val dayPhosphor = lum(Palette.Phosphor)
        val dayAmber = Palette.Amber
        Palette.nightDim = true
        assertTrue("night text should be well under day", lum(Palette.Text) < dayText * 0.65)
        assertTrue("night phosphor should be well under day", lum(Palette.Phosphor) < dayPhosphor * 0.65)
        assertTrue("text above dim at night", lum(Palette.Text) > lum(Palette.Dim))
        assertTrue("dim above faint at night", lum(Palette.Dim) > lum(Palette.Faint))
        assertTrue("amber unchanged at night", Palette.Amber == dayAmber)
        assertTrue("OLED black stays", Palette.Canvas == Color.Black)
    }

    /** Grey INK icons: the art's lightest part on the page, its darkest part at night, at least 3:1 (artwork). */
    @Test fun inkIconsStandOutFromThePage() {
        for (look in listOf(Look.PAPER, Look.NIGHT)) for (active in listOf(false, true)) {
            Palette.look = look
            val range = Palette.inkIconRange(active)
            // On paper the light end is the one that could vanish, at night the dark end.
            val edge = if (look == Look.PAPER) range.endInclusive else range.start
            val grey = Color(edge, edge, edge)
            for ((name, bg) in listOf("canvas" to Palette.Canvas, "card" to Palette.Card, "raised" to Palette.CardRaised)) {
                val r = ratio(grey, bg)
                assertTrue("$look icon (active=$active) on $name is ${"%.2f".format(r)}", r >= 3.0)
            }
        }
    }
}
