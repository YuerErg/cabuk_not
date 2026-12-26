package com.yuererg.cabuknot.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Alarmın tekrarı; gün, ay günü, yıl günü ve aralıktan yalnızca biri doludur.
 * @param days Haftanın günleri, pazartesi 1. bit.
 * @param monthDay Ayın günü. Ay kısaysa son gün çalar.
 * @param everyMin Kaç dakikada bir.
 * @param night Sık tekrar gece sessizliğinde de çalsın.
 * @param sky Doluysa saat sabit değildir, her gün güneşe göre yeniden hesaplanır; [shift] dakika farkıdır.
 * @param yearDay Yılda bir: ay * 100 + gün. 29 Şubat, artık olmayan yılda 28 Şubat'ta çalar.
 * @param until Çalacağı son gün (epoch günü); 0 ise bitmez.
 * @param untilMin Aralıklı tekrarda son çalabileceği an (epoch dakikası): "akşam 6'ya kadar". 0 ise saat sınırı yok.
 */
data class Repeat(
    val days: Int = 0, val monthDay: Int = 0, val everyMin: Int = 0, val night: Boolean = false,
    val sky: SkyTime? = null, val shift: Int = 0,
    val yearDay: Int = 0, val until: Long = 0, val untilMin: Long = 0,
) {

    /** Gece sessizliği yalnızca bunlara uygulanır ("2 saatte bir su iç"); 4 saat ve üstü (ilaç) hep çalar. */
    val frequent get() = everyMin in 1 until 240

    /** Bu tekrarın uyacağı sessizlik. */
    fun quiet(setting: Quiet = Quiet.current) = if (frequent && !night) setting else Quiet.OFF

    /** [at] son günden ya da bitiş saatinden sonra mı kalıyor? */
    fun over(at: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()) = until > 0 && at.toLocalDate().toEpochDay() > until ||
        everyMin > 0 && untilMin > 0 && at.atZone(zone).toEpochSecond() / 60 > untilMin

    /** Sıradaki çalma; tekrar bittiyse null. */
    fun nextOrEnd(anchor: Long, after: Long, zone: ZoneId = ZoneId.systemDefault()): Long? =
        next(anchor, after, zone).takeUnless { over(LocalDateTime.ofInstant(Instant.ofEpochMilli(it), zone), zone) }

    /** [after] anından sonraki ilk çalma. Bitişe bakmaz; bunun için [nextOrEnd]. Saat, ve aralıklı tekrarda başlangıç, [anchor]'dan gelir. */
    fun next(anchor: LocalDateTime, after: LocalDateTime): LocalDateTime {
        if (everyMin > 0) {
            var at = if (anchor > after) anchor else {
                val passed = ChronoUnit.MINUTES.between(anchor, after) / everyMin
                anchor.plusMinutes((passed + 1) * everyMin)
            }
            return afterQuiet(at)
        }
        val place = MyDay.place
        if (sky != null && place != null) {
            return (-1L..400L).asSequence().map { after.toLocalDate().plusDays(it) }.filter(::onDay)
                .map { Sky.at(sky, it, place).plusMinutes(shift.toLong()) }.first { it > after }
        }
        val time = anchor.toLocalTime()
        if (yearDay > 0) return (0..1).map { inYear(after.year + it).atTime(time) }.first { it > after }
        if (monthDay > 0) {
            val month = YearMonth.from(after)
            return (0L..1L).map { month.plusMonths(it) }
                .map { it.atDay(minOf(monthDay, it.lengthOfMonth())).atTime(time) }.first { it > after }
        }
        return (0L..7L).map { after.toLocalDate().plusDays(it).atTime(time) }
            .first { it > after && days and (1 shl (it.dayOfWeek.value - 1)) != 0 }
    }

    private fun inYear(year: Int): LocalDate =
        YearMonth.of(year, yearDay / 100).let { it.atDay(minOf(yearDay % 100, it.lengthOfMonth())) }

    private fun onDay(day: LocalDate) =
        if (yearDay > 0) day == inYear(day.year) else if (monthDay > 0) day.dayOfMonth == minOf(monthDay, day.lengthOfMonth()) else days and (1 shl (day.dayOfWeek.value - 1)) != 0

    /** Sessiz saate düşen çalma, aralık bozulmadan sessizlikten sonraki ilk sıraya kalır. */
    fun afterQuiet(first: LocalDateTime): LocalDateTime {
        val quiet = quiet()
        var at = first
        while (quiet.covers(at.toLocalTime())) {
            at = at.plusMinutes(everyMin.toLong())
            // Sessizlik neredeyse bütün günse aralık boş saate hiç denk gelmeyebilir; bittiği an çalar.
            if (at > first.plusDays(2)) {
                val end = first.toLocalDate().atTime(quiet.to / 60, quiet.to % 60)
                return if (end > first) end else end.plusDays(1)
            }
        }
        return at
    }

    fun next(anchor: Long, after: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        fun local(ms: Long) = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), zone)
        return next(local(anchor), local(after)).atZone(zone).toInstant().toEpochMilli()
    }

    /** "her gün", "her gün, son gün 3 Ocak" */
    val label: String get() = plain + (if (everyMin > 0 && untilMin > 0) ", bitiş $untilTimeText" else "") + if (until > 0) ", son gün $untilText" else ""

    /** "18.00"; bugün değilse "26 Aralık 17.00" */
    val untilTimeText: String get() = LocalDateTime.ofInstant(Instant.ofEpochMilli(untilMin * 60_000), ZoneId.systemDefault()).let {
        val day = it.toLocalDate()
        (if (day == LocalDate.now()) "" else dayText(day, withYear = day.year != LocalDate.now().year) + " ") + "%02d.%02d".format(java.util.Locale.ROOT, it.hour, it.minute)
    }

    val untilText: String get() = LocalDate.ofEpochDay(until).let { dayText(it, withYear = it.year != LocalDate.now().year) }

    private val plain: String
        get() = if (sky == null) rule else rule + ", " + when {
            shift < 0 -> "${sky.from} ${-shift} dk önce"
            shift > 0 -> "${sky.from} $shift dk sonra"
            else -> sky.at
        }

    private val rule: String
        get() = when {
            everyMin == 7 * 1440 -> "haftada bir"
            everyMin == 1440 -> "24 saatte bir"
            everyMin > 0 && everyMin % 1440 == 0 -> "${everyMin / 1440} günde bir"
            everyMin == 60 -> "saatte bir"
            everyMin > 0 && everyMin % 60 == 0 -> "${everyMin / 60} saatte bir"
            everyMin > 60 -> "${everyMin / 60} saat ${everyMin % 60} dakikada bir"
            everyMin > 0 -> "$everyMin dakikada bir"
            yearDay > 0 -> "her yıl " + dayText(LocalDate.of(2028, yearDay / 100, yearDay % 100), withYear = false)
            monthDay == 31 -> "her ayın son günü"
            monthDay > 0 -> "her ayın $monthDay. günü"
            days == EVERY_DAY -> "her gün"
            days == WORKDAYS -> "hafta içi"
            days == WEEKEND -> "hafta sonları"
            else -> "her " + DAY_NAMES.filterIndexed { i, _ -> days and (1 shl i) != 0 }.joinToString(", ")
        }

    companion object {
        fun yearDay(day: LocalDate) = day.monthValue * 100 + day.dayOfMonth

        const val EVERY_DAY = 127
        const val WORKDAYS = 31
        const val WEEKEND = 96
        val DAY_NAMES = listOf("pazartesi", "salı", "çarşamba", "perşembe", "cuma", "cumartesi", "pazar")
    }
}
