package com.yuererg.cabuknot.core

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val TR = Locale.forLanguageTag("tr-TR")
private val clock = DateTimeFormatter.ofPattern("HH:mm", TR)

fun formatClock(ms: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    clock.format(Instant.ofEpochMilli(ms).atZone(zone))

/** "bugün", "yarın", "salı", "12 Mayıs", "12 Mayıs 2028" */
fun formatDay(ms: Long, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String {
    val day = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return when (ChronoUnit.DAYS.between(today, day)) {
        -1L -> "dün"
        0L -> "bugün"
        1L -> "yarın"
        in 2L..6L -> DateTimeFormatter.ofPattern("EEEE", TR).format(day).lowercase(TR)
        else -> DateTimeFormatter.ofPattern(if (day.year == today.year) "d MMMM" else "d MMMM yyyy", TR).format(day)
    }
}

/** "12 Mayıs", "12 Mayıs 2028" */
fun dayText(day: java.time.LocalDate, withYear: Boolean): String =
    DateTimeFormatter.ofPattern(if (withYear) "d MMMM yyyy" else "d MMMM", TR).format(day)

fun formatWhen(ms: Long, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String =
    "${formatDay(ms, now, zone)} ${formatClock(ms, zone)}"

/** Arşivdeki gün başlığı ve yanındaki tarih: "Bugün" "26 Aralık Cumartesi", "Çarşamba" "23 Aralık" */
fun dayTitle(ms: Long, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Pair<String, String> {
    val day = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val name = DateTimeFormatter.ofPattern("EEEE", TR).format(day)
    val date = dayText(day, day.year != today.year)
    return when (ChronoUnit.DAYS.between(day, today)) {
        0L -> "Bugün" to "$date $name"
        1L -> "Dün" to "$date $name"
        else -> name to date
    }
}

fun String.capitalizeTr(): String = replaceFirstChar { it.toString().uppercase(TR) }
