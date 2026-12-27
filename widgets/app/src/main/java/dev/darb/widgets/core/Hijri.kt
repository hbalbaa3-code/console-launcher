package dev.darb.widgets.core

import dev.darb.widgets.R
import java.time.LocalDate
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField

/** Hijri date (Umm al-Qura calendar, built into Java), with a ±days correction for local sighting. */
object Hijri {
    /** Day, month (1-12) and year, or null if the date is outside the calendar's range. */
    fun parts(date: LocalDate, adjustDays: Int): Triple<Int, Int, Int>? = runCatching {
        val h = HijrahDate.from(date.plusDays(adjustDays.toLong()))
        Triple(h.get(ChronoField.DAY_OF_MONTH), h.get(ChronoField.MONTH_OF_YEAR), h.get(ChronoField.YEAR))
    }.getOrNull()

    /** "7 Rajab 1448" / «٧ رجب ١٤٤٨ هـ». */
    fun label(w: Words, date: LocalDate, adjustDays: Int): String {
        val (d, m, y) = parts(date, adjustDays) ?: return ""
        val months = w.c.resources.getStringArray(R.array.hijri_months)
        return w.s(R.string.hijri_day_month_year, d, months[m - 1], y)
    }
}
