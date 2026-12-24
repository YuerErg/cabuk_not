package com.yuererg.cabuknot.core

import java.time.Instant
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Alarmın tekrarı; üç alandan yalnızca biri doludur.
 * @param days Haftanın günleri, pazartesi 1. bit.
 * @param monthDay Ayın günü. Ay kısaysa son gün çalar.
 * @param everyMin Kaç dakikada bir.
 */
data class Repeat(val days: Int = 0, val monthDay: Int = 0, val everyMin: Int = 0) {

    /** Sık aralıklar ("2 saatte bir su iç") gece uyandırmasın; 4 saat ve üstü (ilaç) gece de çalar. */
    val quietAtNight get() = everyMin in 1 until 240

    /** [after] anından sonraki ilk çalma. Saat, ve aralıklı tekrarda başlangıç, [anchor]'dan gelir. */
    fun next(anchor: LocalDateTime, after: LocalDateTime): LocalDateTime {
        if (everyMin > 0) {
            var at = if (anchor > after) anchor else {
                val passed = ChronoUnit.MINUTES.between(anchor, after) / everyMin
                anchor.plusMinutes((passed + 1) * everyMin)
            }
            while (quietAtNight && (at.hour >= 23 || at.hour < 8)) at = at.plusMinutes(everyMin.toLong())
            return at
        }
        val time = anchor.toLocalTime()
        if (monthDay > 0) {
            val month = YearMonth.from(after)
            return (0L..1L).map { month.plusMonths(it) }
                .map { it.atDay(minOf(monthDay, it.lengthOfMonth())).atTime(time) }.first { it > after }
        }
        return (0L..7L).map { after.toLocalDate().plusDays(it).atTime(time) }
            .first { it > after && days and (1 shl (it.dayOfWeek.value - 1)) != 0 }
    }

    fun next(anchor: Long, after: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        fun local(ms: Long) = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), zone)
        return next(local(anchor), local(after)).atZone(zone).toInstant().toEpochMilli()
    }

    val label: String
        get() = when {
            everyMin == 7 * 1440 -> "haftada bir"
            everyMin == 1440 -> "24 saatte bir"
            everyMin > 0 && everyMin % 1440 == 0 -> "${everyMin / 1440} günde bir"
            everyMin == 60 -> "saatte bir"
            everyMin > 0 && everyMin % 60 == 0 -> "${everyMin / 60} saatte bir"
            everyMin > 60 -> "${everyMin / 60} saat ${everyMin % 60} dakikada bir"
            everyMin > 0 -> "$everyMin dakikada bir"
            monthDay == 31 -> "her ayın son günü"
            monthDay > 0 -> "her ayın $monthDay. günü"
            days == EVERY_DAY -> "her gün"
            days == WORKDAYS -> "hafta içi"
            days == WEEKEND -> "hafta sonları"
            else -> "her " + DAY_NAMES.filterIndexed { i, _ -> days and (1 shl i) != 0 }.joinToString(", ")
        }

    companion object {
        const val EVERY_DAY = 127
        const val WORKDAYS = 31
        const val WEEKEND = 96
        val DAY_NAMES = listOf("pazartesi", "salı", "çarşamba", "perşembe", "cuma", "cumartesi", "pazar")
    }
}
