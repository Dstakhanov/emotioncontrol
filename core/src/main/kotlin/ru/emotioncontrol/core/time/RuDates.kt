package ru.emotioncontrol.core.time

import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.DayOfWeek
import java.util.Locale

/** Даты по-русски независимо от языка телефона. */
object RuDates {
    val locale: Locale = Locale.forLanguageTag("ru")
    private val day = DateTimeFormatter.ofPattern("d MMMM", locale)
    private val dayYear = DateTimeFormatter.ofPattern("d MMMM yyyy", locale)
    private val time = DateTimeFormatter.ofPattern("HH:mm", locale)

    fun day(date: LocalDate): String = date.format(day)
    fun dayYear(date: LocalDate): String = date.format(dayYear)
    fun time(value: LocalTime): String = value.format(time)
    fun month(month: YearMonth): String =
        month.month.getDisplayName(TextStyle.FULL_STANDALONE, locale).replaceFirstChar { it.titlecase(locale) } + " " + month.year
    fun weekday(day: DayOfWeek): String = day.getDisplayName(TextStyle.SHORT_STANDALONE, locale).replaceFirstChar { it.titlecase(locale) }
}
