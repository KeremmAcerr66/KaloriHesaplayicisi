package com.example.kalorihesaplaycs

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

object DateHelper {

    private val trLocale: Locale = Locale.forLanguageTag("tr-TR")
    private val displayDayFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("d MMMM yyyy, EEEE", trLocale)
    private val shortDateFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("d MMMM yyyy", trLocale)

    fun today(): LocalDate = LocalDate.now()

    fun todayKey(): String = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)

    fun toKey(date: LocalDate): String = date.format(DateTimeFormatter.ISO_LOCAL_DATE)

    fun parseKey(isoDate: String): LocalDate? = try {
        LocalDate.parse(isoDate, DateTimeFormatter.ISO_LOCAL_DATE)
    } catch (_: Exception) {
        null
    }

    fun formatDisplayDate(date: LocalDate): String = date.format(displayDayFormatter)

    fun formatShortDate(date: LocalDate): String = date.format(shortDateFormatter)

    fun daysUntil(targetIsoDate: String): Long? {
        val target = parseKey(targetIsoDate) ?: return null
        return ChronoUnit.DAYS.between(today(), target)
    }
}
