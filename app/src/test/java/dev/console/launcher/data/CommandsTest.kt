package dev.console.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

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

    // ---- timer / alarm ----------------------------------------------------------------

    private fun timer(input: String) = Commands.parse(input) as Command.Timer
    private fun alarm(input: String) = (Commands.parse(input) as Command.Alarm).time

    @Test fun `timer in minutes`() {
        assertEquals(300, timer("timer 5").seconds)
        assertEquals(5400, timer("timer 90").seconds)
        assertEquals(600, timer("Timer 10 min").seconds)
        assertEquals(90, timer("timer 1.5").seconds)
        assertEquals(600, timer("مؤقت ١٠").seconds)
        assertEquals(Commands.MAX_TIMER_SECONDS, timer("timer 1440").seconds)
    }

    @Test fun `bad timers are commands with no length`() {
        assertEquals(Command.Timer("", null), Commands.parse("timer "))
        assertNull(timer("timer 0").seconds)
        assertNull(timer("timer 1441").seconds)
        assertNull(timer("timer 5x").seconds)
    }

    @Test fun `timer and alarm words alone stay app searches`() {
        assertNull(Commands.parse("timer"))
        assertNull(Commands.parse("alarm"))
        assertNull(Commands.parse("alarm clock"))
        assertNull(Commands.parse("timer app"))
    }

    @Test fun `alarm times`() {
        assertEquals(LocalTime.of(7, 30), alarm("alarm 7:30 am"))
        assertEquals(LocalTime.of(19, 30), alarm("alarm 07:30pm"))
        assertEquals(LocalTime.of(19, 30), alarm("ALARM 7.30 PM"))
        assertEquals(LocalTime.of(0, 0), alarm("alarm 12:00 am"))
        assertEquals(LocalTime.of(12, 15), alarm("alarm 12:15 pm"))
        assertEquals(LocalTime.of(7, 0), alarm("alarm 7 am"))
        assertEquals(LocalTime.of(19, 30), alarm("alarm 19:30"))
        assertEquals(LocalTime.of(6, 45), alarm("alarm 6:45 a.m."))
        assertEquals(LocalTime.of(21, 0), alarm("منبه ٩ م"))
        assertEquals(LocalTime.of(5, 10), alarm("منبه 5:10 ص"))
    }

    @Test fun `bad alarm times are commands with no time`() {
        assertEquals(Command.Alarm("", null), Commands.parse("alarm "))
        assertNull(alarm("alarm 13:00 pm"))
        assertNull(alarm("alarm 7:75 am"))
        assertNull(alarm("alarm 25:00"))
        assertNull(alarm("alarm 7")) // morning or evening?
        assertNull(alarm("alarm 0 am"))
    }

    @Test fun `clock labels`() {
        assertEquals("10:00", Commands.clockLength(600))
        assertEquals("0:45", Commands.clockLength(45))
        assertEquals("1:30:00", Commands.clockLength(5400))
        assertEquals(8 to 12, Commands.untilAlarm(LocalTime.of(23, 18), LocalTime.of(7, 30)))
        assertEquals(0 to 1, Commands.untilAlarm(LocalTime.of(7, 29), LocalTime.of(7, 30)))
        assertEquals(24 to 0, Commands.untilAlarm(LocalTime.of(7, 30), LocalTime.of(7, 30)))
    }

    @Test
    fun aTimeBeingTypedIsNotAProblemYet() {
        for (t in listOf("", "7", "7:", "7:3", "7:30", "7:30 p", "7:30 pm", "19:30", "7 م", "٧:٣٠ ص")) {
            assertTrue(t, Commands.couldBeTime(t))
        }
        for (t in listOf("25", "7:75", "7x", "7:30 pmx", "abc")) {
            assertTrue(t, !Commands.couldBeTime(t))
        }
    }

    @Test
    fun minutesBeingTypedAreNotAProblemYet() {
        for (t in listOf("", "1", "1.", "1.5", "10 mi", "10 min", "١٠ د")) {
            assertTrue(t, Commands.couldBeMinutes(t))
        }
        for (t in listOf("10x", "5000", "abc")) {
            assertTrue(t, !Commands.couldBeMinutes(t))
        }
    }

    @Test
    fun timerTakesSecondsHoursClockFormAndArabicDecimals() {
        assertEquals(30, Commands.timerSeconds("30 s"))
        assertEquals(45, Commands.timerSeconds("45 ثانية"))
        assertEquals(7200, Commands.timerSeconds("2 h"))
        assertEquals(5400, Commands.timerSeconds("1.5 ساعة"))
        assertEquals(90, Commands.timerSeconds("1:30"))
        assertEquals(3600, Commands.timerSeconds("1:00:00"))
        assertEquals(90, Commands.timerSeconds("١٫٥"))
        assertEquals(600, Commands.timerSeconds("10"))
        assertNull(Commands.timerSeconds("1:75"))
        assertNull(Commands.timerSeconds("25 h"))
        for (t in listOf("30 se", "2 ho", "1:3", "١٫")) assertTrue(t, Commands.couldBeMinutes(t))
        assertTrue(!Commands.couldBeMinutes("1:7"))
        assertEquals(LocalTime.of(7, 30), Commands.alarmTime("7:30 صباحاً"))
        assertEquals(LocalTime.of(19, 0), Commands.alarmTime("7 مساءا"))
    }
}
