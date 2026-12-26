package com.yuererg.cabuknot.core

import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

/** "10 gün boyunca", "5 ocağa kadar her gün": tekrarın ne zaman biteceği. */
internal class Span private constructor(private val range: IntRange, private val last: LocalDate?, private val count: Int, private val unit: String, private val put: String = "") {
    fun without(text: String) = text.replaceRange(range, put).replace(Regex("\\s+"), " ").trim(' ', ',', ';', '-')

    /** Süre yazılmışsa "her gün" demeye gerek yoktur; "cumaya kadar" ise tekrar değilse son gündür. */
    val daily get() = last == null

    /** @param first İlk çalmanın günü. */
    fun end(first: LocalDate): LocalDate = last ?: when (unit) {
        "gun" -> first.plusDays(count - 1L)
        "hafta" -> first.plusWeeks(count.toLong()).minusDays(1)
        "ay" -> first.plusMonths(count.toLong()).minusDays(1)
        else -> first.plusYears(count.toLong()).minusDays(1)
    }

    companion object {
        private const val L = "(?<![a-z0-9.,:])"
        private const val R = "(?![a-z0-9])"
        private val ONES = listOf("bir", "iki", "uc", "dort", "bes", "alti", "yedi", "sekiz", "dokuz")
        private val TENS = listOf("on", "yirmi", "otuz", "kirk", "elli", "altmis", "yetmis", "seksen", "doksan")
        private val NUM = "(\\d{1,3}|(?:(?:${TENS.joinToString("|")})\\s+)?(?:${ONES.joinToString("|")})|${TENS.joinToString("|")})"
        private val MONTHS = listOf("oca", "suba", "mart", "nisan", "mayis", "haziran", "temmuz", "agustos", "eylul", "ekim", "kasim", "arali")
        private val MONTH = "(${MONTHS.joinToString("|")})"
        private val DAYS = listOf("pazartesi", "sali", "carsamba", "persembe", "cuma", "cumartesi", "pazar")
        private val EVERY_DAY = Regex("(?:her|hafta\\s?ici|saatte|gunde|(?:sabah|aksam)lari|$)(?=\\s)")
        private const val EVERY = "(?:her\\s|hafta\\s?ici|gunde\\s+(?:bir|1)\\s|\\d{1,2}\\s+saatte\\s+bir|(?:iki|uc|dort|alti|sekiz)\\s+saatte\\s+bir|sabah\\s+aksam|sabahlari|aksamlari)"

        private val FOR = Regex(
            "$L$NUM\\s*(gun|hafta|ay|yil)(?:\\s+(?:boyunca|sureyle|suresince|sure\\s+ile|ust\\s+uste|arka\\s+arkaya|pes\\s+pese)|(?:lugune|ligina|ligine))$R|" +
                "$L$NUM\\s*(gun|hafta|ay|yil)(?=\\s+$EVERY)"
        )
        private val DATE = Regex("$L(\\d{1,2})[\\s.]+$MONTH(?:[gtk]?'?[aeiu]?)(?:\\s+(20\\d{2}))?(?:'?[ey]?[ae])?\\s+(?:kadar|dek|dahil(?:\\s+olmak\\s+uzere)?)$R")
        /** "31ine kadar", "ayın 5ine dek" */
        private val NTH = Regex("$L(?:ayin\\s+)?(\\d{1,2})'?(?:s?[iu]n[ae])\\s+(?:kadar|dek)$R")
        private val NTH_BETWEEN = Regex("$L(?:ayin\\s+)?(\\d{1,2})'?s?[iu](?:\\s+(?:ile|ve)\\s+|nd[ae]n\\s+)(\\d{1,2})'?s?[iu](?:\\s+aras(?:i|inda)|n[ae]\\s+(?:kadar|dek))$R(?=.*(?:her\\s?gun|her\\s))")
        /** "28 aralık 2 ocak arası her gün": başı ve sonu belli */
        private val BETWEEN = Regex("$L(\\d{1,2}\\s+$MONTH[a-z]{0,2})(\\s*(?:-|ile|ve)?\\s*(\\d{1,2})\\s+$MONTH[a-z]{0,2}\\s+aras(?:i|inda))$R(?=.*(?:her\\s?gun|her\\s))")
        private val NUMBERS = Regex("$L(\\d{1,2})[./](\\d{1,2})(?:[./](20\\d{2}))?'?(?:y?[ae])?\\s+kadar$R")
        private val WEEKDAY = Regex("$L(haftaya\\s+|gelecek\\s+(?:hafta\\s+)?|onumuzdeki\\s+)?(${DAYS.sortedByDescending { it.length }.joinToString("|")})(?:'?y?[ae])(?:\\s+gunune)?\\s+kadar$R")
        private val FROM_DAY = Regex("(?:${DAYS.joinToString("|")})n?[dt][ae]n\\s+$")
        private val NAMED = Regex("$L(?:(hafta)(?:\\s+|nin\\s+)?sonuna|(?:bu\\s+)?(ay)(?:in)?\\s+(?:sonuna|son\\s+gunune)|(?:$MONTH[a-z]{0,3}\\s+(?:ayi(?:nin)?\\s+)?sonuna)|(yil|sene|yilin|senenin)\\s+(?:sonuna|son\\s+gunune)|(yilbasi|yeni\\s+yil)(?:na|a)|(yarin)a)\\s+kadar$R")

        fun find(f: String, today: LocalDate): Span? {
            FOR.find(f)?.let { m ->
                val g = m.groupValues
                val n = number(g[1] + g[3])
                if (n in 1..999) return Span(m.range, null, n, g[2] + g[4])
            }
            fun until(m: MatchResult, day: LocalDate) = Span(m.range, day, 0, "")
            try {
                NTH_BETWEEN.find(f)?.let { m ->
                    fun next(n: Int, from: LocalDate) = (0L..12L).map { YearMonth.from(from).plusMonths(it) }.first { it.lengthOfMonth() >= n && it.atDay(n) >= from }.atDay(n)
                    val (a, b) = m.groupValues[1].toInt() to m.groupValues[2].toInt()
                    if (a in 1..31 && b in 1..31) next(a, today).let { from ->
                        return Span(m.range, next(b, from), 0, "", "%02d.%02d.%04d'dan itibaren ".format(java.util.Locale.ROOT, from.dayOfMonth, from.monthValue, from.year))
                    }
                }
                BETWEEN.find(f)?.let { m ->
                    return Span(m.groups[3]!!.range, day(m.groupValues[4].toInt(), MONTHS.indexOf(m.groupValues[5]) + 1, "", today), 0, "", "'dan itibaren ")
                }
                NTH.find(f)?.takeIf { EVERY_DAY.containsMatchIn(f) }?.let { m ->
                    val n = m.groupValues[1].toInt()
                    if (n in 1..31) return until(m, (0L..12L).map { YearMonth.from(today).plusMonths(it) }.first { it.lengthOfMonth() >= n && it.atDay(n) >= today }.atDay(n))
                }
                DATE.find(f)?.let { m ->
                    return until(m, day(m.groupValues[1].toInt(), MONTHS.indexOf(m.groupValues[2]) + 1, m.groupValues[3], today))
                }
                NUMBERS.find(f)?.let { m ->
                    val month = m.groupValues[2].toInt()
                    // "14.30'a kadar" saattir.
                    if (month in 1..12 && (m.groupValues[3].isNotEmpty() || m.groupValues[2].length == 2 && m.groupValues[1].toInt() > 24)) {
                        return until(m, day(m.groupValues[1].toInt(), month, m.groupValues[3], today))
                    }
                }
            } catch (_: DateTimeException) {
                return null
            }
            WEEKDAY.find(f)?.takeUnless { FROM_DAY.containsMatchIn(f.substring(0, it.range.first)) }?.let { m ->
                val day = DayOfWeek.of(DAYS.indexOf(m.groupValues[2]) + 1)
                val next = if (m.groupValues[1].isEmpty() || m.groupValues[1].startsWith("onu")) today.with(TemporalAdjusters.next(day))
                    else today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).plusWeeks(1).with(TemporalAdjusters.nextOrSame(day))
                return until(m, next)
            }
            NAMED.find(f)?.let { m ->
                val g = m.groupValues
                return until(m, when {
                    g[1].isNotEmpty() -> today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
                    g[2].isNotEmpty() -> YearMonth.from(today).atEndOfMonth()
                    g[3].isNotEmpty() -> YearMonth.of(today.year, MONTHS.indexOf(g[3]) + 1)
                        .let { if (it < YearMonth.from(today)) it.plusYears(1) else it }.atEndOfMonth()
                    g[6].isNotEmpty() -> today.plusDays(1)
                    else -> LocalDate.of(today.year, 12, 31)
                })
            }
            return null
        }

        private fun day(d: Int, month: Int, year: String, today: LocalDate): LocalDate =
            if (year.isNotEmpty()) LocalDate.of(year.toInt(), month, d)
            else LocalDate.of(today.year, month, d).let { if (it < today) it.plusYears(1) else it }

        private fun number(s: String): Int = s.toIntOrNull()
            ?: s.split(Regex("\\s+")).sumOf { w -> if (w in TENS) (TENS.indexOf(w) + 1) * 10 else ONES.indexOf(w) + 1 }
    }
}
