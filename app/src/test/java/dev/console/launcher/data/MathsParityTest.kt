package dev.console.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** The search box and the scratchpad share one maths engine: same text, same answer. */
class MathsParityTest {
    private val cases = listOf(
        "245*18" to "4410",
        "5x5" to "25",
        "3 x 4" to "12",
        "300/4" to "75",
        "(3+4)/2" to "3.5",
        "2^10" to "1024",
        "2500 + 14%" to "2850",
        "2500 - 10%" to "2250",
        "15% of 2000" to "300",
        "2000 x 15%" to "300",
        "200 + 2,5%" to "205",
        "0.5 in to mm" to "12.7 mm",
        "180 c to f" to "356 °F",
    )

    @Test fun `search and scratchpad agree`() {
        for ((text, want) in cases) {
            val search = (Commands.implicit(text) as? Command.Calc)?.value
            val note = NoteMath.evaluate(text).single()?.takeIf { it.shown }?.display
            assertEquals("search: $text", want, search)
            assertEquals("scratchpad: $text", want, note)
        }
    }
}
