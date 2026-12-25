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

/** Arşivdeki gün başlığı: "Bugün", "Dün", "23 Aralık Çarşamba", "23 Aralık 2025 Salı" */
fun dayTitle(ms: Long, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String {
    val day = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return when (ChronoUnit.DAYS.between(day, today)) {
        0L -> "Bugün"
        1L -> "Dün"
        else -> DateTimeFormatter.ofPattern(if (day.year == today.year) "d MMMM EEEE" else "d MMMM yyyy EEEE", TR).format(day)
    }
}

/** "13:10'da", "09:15'te", "20:00'de": ek, son söylenen sayıya uyar. */
fun atClock(ms: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val time = Instant.ofEpochMilli(ms).atZone(zone)
    val said = if (time.minute > 0) time.minute else time.hour
    val end = if (said % 10 > 0) listOf("", "de", "de", "te", "te", "te", "da", "de", "de", "da")[said % 10]
    else listOf("da", "da", "de", "da", "ta", "de")[said / 10]
    return "${formatClock(ms, zone)}'$end"
}

fun String.capitalizeTr(): String = replaceFirstChar { it.toString().uppercase(TR) }
