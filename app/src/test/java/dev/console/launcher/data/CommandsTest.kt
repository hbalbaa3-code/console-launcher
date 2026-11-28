package dev.console.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandsTest {

    private fun calc(input: String): Command.Calc = Commands.parse(input) as Command.Calc
    private fun value(input: String) = calc(input).value

    @Test fun `prefix parsing`() {
        assertNull(Commands.parse(""))
        assertNull(Commands.parse("chrome"))
        assertTrue(Commands.parse("= 1+1") is Command.Calc)
        assertTrue(Commands.parse(":c 1+1") is Command.Calc)
        assertEquals(Command.Web("weather Alexandria"), Commands.parse(":w weather Alexandria"))
        assertEquals(Command.Note("call the plant"), Commands.parse(":t call the plant"))
        assertEquals(Command.Help(), Commands.parse(":"))
        assertEquals(Command.Help(unknown = "zz"), Commands.parse(":zz"))
        assertEquals(Command.Web(""), Commands.parse(":w"))
    }

    @Test fun `arithmetic and precedence`() {
        assertEquals("4410", value("= 245*18"))
        assertEquals("14", value("= 2*(3+4)"))
        assertEquals("-4", value("= -2^2"))
        assertEquals("1", value("= 10%3"))
        assertEquals("0.3", value("= 0.1+0.2"))
        assertEquals("2.5", value("= 5/2"))
        assertEquals("512", value("= 2^3^2")) // right-associative
    }

    @Test fun `lenient input while typing`() {
        assertEquals("3000", value("= 1,000*3"))
        assertEquals("6", value("= 2×3"))
        assertEquals("3", value("= 6÷2"))
        assertEquals("12", value("= ٣*٤"))
        assertEquals("14", value("= 2*(3+4")) // unclosed trailing parenthesis
        assertNull(value("= 5/"))
        assertNull(value("= 5/0"))
        assertNull(value("= "))
        assertNull(value("= (2+"))
    }

    @Test fun `length conversions`() {
        assertEquals("12.7 mm", value("= 0.5 in to mm"))
        assertEquals("12.7 mm", value("= 0.5 in in mm"))
        assertEquals("2032 µm", value("= 80 mil in µm"))
        assertEquals("0.0254 mm", value("= 1 mil to mm"))
        assertEquals("25.4 µm", value("= 1 mil to micron"))
        assertEquals("0.9144 m", value("= 3 ft to m"))
        assertEquals("0.196850393701 in", value("= 5mm to in"))
    }

    @Test fun `weight, pressure and temperature`() {
        assertEquals("22.0462262185 lb", value("= 2.5*4 kg to lb"))
        assertEquals("87.0226426381 psi", value("= 6 bar to psi"))
        assertEquals("356 °F", value("= 180 c to f"))
        assertEquals("100 °C", value("= 212 f to c"))
        assertEquals("273.15 K", value("= 0 c to k"))
        assertEquals("1 ton", value("= 1000 kg to ton"))
    }

    @Test fun `conversion copies the bare number`() {
        val c = calc("= 0.5 in to mm")
        assertEquals("12.7", c.copy)
    }

    @Test fun `mismatched or unknown units give no result`() {
        assertNull(value("= 5 kg to mm"))
        assertNull(value("= 5 parsec to mm"))
    }

    @Test fun `maths and conversions are recognised without a prefix`() {
        assertEquals("4410", (Commands.implicit("245*18") as Command.Calc).value)
        assertEquals("3.5", (Commands.implicit("(3+4)/2") as Command.Calc).value)
        assertEquals("12.7 mm", (Commands.implicit("0.5 in to mm") as Command.Calc).value)
        // Miles (found missing by the CI robot's "12 km to mi").
        assertEquals("7.45645430685 mi", (Commands.implicit("12 km to mi") as Command.Calc).value)
        assertEquals("1.609344 km", (Commands.implicit("1 mile to km") as Command.Calc).value)
        assertEquals("12", (Commands.implicit("٣*٤") as Command.Calc).value)
        assertNull("a bare number is an app search", Commands.implicit("9090"))
        assertNull(Commands.implicit("chrome"))
        assertNull(Commands.implicit("3d scanner"))
        assertNull(Commands.implicit(""))
        assertNull("leading minus stays a search", Commands.implicit("-5"))
    }

    @Test fun `formatting`() {
        assertEquals("0", Calc.format(0.0))
        assertEquals("0.333333333333", Calc.format(1.0 / 3))
        assertEquals("1.000000e+15", Calc.format(1e15))
    }

    @Test fun `x as times, percentages and VAT`() {
        fun v(t: String) = (Commands.implicit(t) as Command.Calc).value
        assertEquals("25", v("5x5"))
        assertEquals("25", v("5 X 5"))
        assertEquals("75", v("300/4"))
        assertEquals("2850", v("2500 + 14%"))
        assertEquals("2250", v("2500 - 10%"))
        assertEquals("300", v("15% of 2000"))
        assertEquals("300", v("2000 x 15%"))
        assertEquals("300", v("15% من 2000"))
        assertEquals("2", value("= 12%5")) // still the remainder
        assertEquals("8500", v("12000 - 3500")) // spaced minus is a sum, not a phone number
        assertEquals("750", v("1000 - 250"))
    }

    @Test fun `phone numbers and dates are not sums`() {
        assertNull(Commands.implicit("0100-123-4567"))
        assertNull(Commands.implicit("0100 123 4567"))
        assertNull(Commands.implicit("+20 100 123 4567"))
        assertNull(Commands.implicit("26/10/2026"))
        assertNull(Commands.implicit("26.10.2026"))
        assertNull(Commands.implicit("2026-10-26"))
        assertEquals("12.5", (Commands.implicit("25/2") as Command.Calc).value) // short fraction is maths
    }

    @Test fun `calculator edges`() {
        fun v(t: String) = (Commands.parse(t) as Command.Calc).value
        assertEquals("1000000000000", v("= 1000000 * 1000000"))
        assertEquals("1.000000e+20", v("= 10^20")) // huge numbers switch to scientific
        assertEquals("0.000001", v("= 1/1000000"))
        assertEquals("-12", v("= -(3*4)"))
        assertEquals("7", v("= ((((((1+6))))))"))
        assertNull(v("= 1/0"))
        assertNull(v("= 10^400")) // overflow is no answer, not "Infinity"
        assertEquals("0.3", v("= 0.1 + 0.2")) // floating-point noise is rounded away
        assertEquals("-40 °F", v("= -40 c to f"))
        assertEquals("0 K", v("= -273.15 c to k"))
        assertEquals("1140", v("= 1000 + 14%"))
    }
}
