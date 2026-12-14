package dev.console.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The full converter as typed in the search box (no "=" needed) and k / M / B multipliers. */
class UnitsTest {
    private fun conv(q: String): String? = (Commands.implicit(q) as? Command.Calc)?.value
    private fun calc(q: String): String? = (Commands.implicit(q) as? Command.Calc)?.value

    /** Rounded to 4 significant digits so the table stays readable. */
    private fun approx(q: String): String? {
        val v = conv(q) ?: return null
        val num = v.substringBefore(' ').toDouble()
        val unit = v.substringAfter(' ', "")
        val r = java.math.BigDecimal(num).round(java.math.MathContext(4)).stripTrailingZeros().toPlainString()
        return if (unit.isEmpty()) r else "$r $unit"
    }

    @Test fun `thousands, millions and billions on numbers`() {
        assertEquals("413601.408 km", conv("257k mi to km"))
        assertEquals("413601.408 km", conv("257000 mi to km"))
        assertEquals("514000", calc("257k * 2"))
        assertEquals("208333.333333", calc("2.5M / 12"))
        assertEquals("2500000", calc("2.5m + 0"))
        assertEquals("1200000000", calc("1.2bn + 0"))
        assertEquals("3000000000", calc("3B * 1"))
        assertEquals("2850", calc("2.5k + 14%"))
        assertEquals("300", calc("15% of 2k"))
        assertEquals("1.5 GB", conv("1500 MB to GB"))
    }

    @Test fun `a unit letter after a number is still a unit`() {
        assertEquals("1 km", conv("1000m to km")) // metres, not a million
        assertEquals("26.85 °C", conv("300k to c")) // kelvin, not thousands
        assertEquals("16.4041994751 ft", conv("5m to ft"))
        assertEquals("6 m", conv("2x3m to m")) // 2×3 metres, "x3m" is not a unit
        assertEquals("5000 g", conv("5kg to g"))
    }

    @Test fun `length area volume weight`() {
        assertEquals("1.852 km", conv("1 nmi to km"))
        assertEquals("1.852 km", conv("1 nautical mile to km"))
        assertEquals("10.76 ft²", approx("1 m2 to ft2"))
        assertEquals("10.76 ft²", approx("1 sq m to sq ft"))
        assertEquals("2.471 acre", approx("1 ha to acre"))
        assertEquals("1.038 acre", approx("1 feddan to acres"))
        assertEquals("24 qirat", approx("1 feddan to qirat"))
        assertEquals("3.785 L", approx("1 gal to l"))
        assertEquals("4.546 L", approx("1 imperial gallon to liters"))
        assertEquals("29.57 mL", approx("1 fl oz to ml"))
        assertEquals("1000 L", conv("1 m3 to L"))
        assertEquals("159 L", approx("1 bbl to l"))
        assertEquals("6.35 kg", approx("1 stone to kg"))
        assertEquals("907.2 kg", approx("1 short ton to kg"))
        assertEquals("1 g", conv("5 ct to g"))
    }

    @Test fun `temperature pressure speed flow`() {
        assertEquals("98.6 °F", conv("37 c to f"))
        assertEquals("1.01325 bar", conv("1 atm to bar"))
        assertEquals("14.5 psi", approx("1 bar to psi"))
        assertEquals("98.07 kPa", approx("1 kgf/cm2 to kPa"))
        assertEquals("760 mmHg", approx("1 atm to mmHg"))
        assertEquals("62.14 mph", approx("100 km/h to mph"))
        assertEquals("62.14 mph", approx("100 kph to mph"))
        assertEquals("27.78 m/s", approx("100 km/h to m/s"))
        assertEquals("185.2 km/h", approx("100 knots to km/h"))
        assertEquals("492.1 ft/min", approx("150 m/min to ft/min"))
        assertEquals("16.67 L/s", approx("60 m3/h to l/s"))
        assertEquals("15.85 gpm", approx("60 l/min to gpm"))
    }

    @Test fun `time energy power force torque angle data`() {
        assertEquals("1.5 h", conv("90 min to h"))
        assertEquals("2 day", conv("48 hours to days"))
        assertEquals("3600 s", conv("1 hr to sec"))
        assertEquals("3.6 MJ", conv("1 kWh to MJ"))
        assertEquals("4.184 kJ", conv("1 kcal to kJ"))
        assertEquals("1055 J", approx("1 btu to J"))
        assertEquals("134.1 hp", approx("100 kW to hp"))
        assertEquals("136 PS", approx("100 kW to PS"))
        assertEquals("3.517 kW", approx("1 TR to kW"))
        assertEquals("9.807 N", approx("1 kgf to N"))
        assertEquals("224.8 lbf", approx("1 kN to lbf"))
        assertEquals("295 lb·ft", approx("400 Nm to lb ft"))
        assertEquals("295 lb·ft", approx("400 nm to lbft"))
        assertEquals("542.3 N·m", approx("400 lb-ft to Nm"))
        assertEquals("3.142 rad", approx("180 deg to rad"))
        assertEquals("1.571 rad", approx("90° to rad"))
        assertEquals("0.9313 GiB", approx("1 GB to GiB"))
        assertEquals("1 MB", conv("8 Mbit to MB"))
    }

    @Test fun `exact case first then any case then plural`() {
        assertEquals("1000 N", conv("1 kN to N")) // force
        assertEquals("1.852 km/h", approx("1 kn to km/h")) // knots
        assertEquals("1609.344 m", conv("1 MILES to m"))
        assertEquals("1000 g", conv("1 KG to g"))
        assertEquals("2 week", conv("14 days to weeks"))
    }

    @Test fun `arabic unit names and connector`() {
        assertEquals("5 km", conv("5000 م إلى كم"))
        assertEquals("1000 g", conv("1 كيلو الى جرام"))
        assertEquals("4200.83 m²", conv("1 فدان إلى m2"))
        assertEquals("12 km", conv("١٢ كم إلى كم"))
    }

    @Test fun `not conversions`() {
        assertNull(conv("5 kg to mm"))
        assertNull(conv("5 parsec to mm"))
        assertNull(Commands.implicit("257k")) // a bare number stays a search
        assertNull(Commands.implicit("2026 bmw"))
        assertNull(Commands.implicit("0100 123 4567"))
        assertNull(Commands.implicit("26/10/2026"))
    }

    @Test fun `scratchpad reads multipliers and the new units too`() {
        val lines = NoteMath.evaluate("budget = 2.5k\nbudget * 4 =\n257k mi to km\n100 km/h to mph")
        assertEquals("10000", lines[1]?.display)
        assertEquals("413601.408 km", lines[2]?.display)
        assertEquals("62.1371192237 mph", lines[3]?.display)
    }

    @Test fun `answers read grouped, conversions rounded to what they measure`() {
        assertEquals("413,601.41 km", (Commands.implicit("257k mi to km") as Command.Calc).shown)
        assertEquals("413601.408 km", (Commands.implicit("257k mi to km") as Command.Calc).value) // copy stays whole
        assertEquals("208,333.333333", Calc.display(2_500_000.0 / 12))
        assertEquals("295.02", Calc.display(295.024859711, conversion = true))
        assertEquals("16.4042", Calc.display(16.4041994751, conversion = true))
        assertEquals("0.19685", Calc.display(0.196850393701, conversion = true))
        assertEquals("-1,234,567", Calc.display(-1234567.0))
        assertEquals("4,410", Calc.display(4410.0))
        assertEquals("1.000000e+15", Calc.display(1e15))
    }
}
