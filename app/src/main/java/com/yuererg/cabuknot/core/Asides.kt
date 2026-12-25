package com.yuererg.cabuknot.core

import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

/** "sessiz hatırlat", "bildirimle hatırlat": alarm çalmasın, yalnızca bildirim gelsin. */
internal object Silent {
    /** @return Sözün çıkarıldığı cümle; öyle bir söz yoksa null. */
    fun without(text: String): String? {
        val f = fold(text)
        val m = ASKED.find(f)
        if (m != null) return tidy(text.replaceRange(m.range, "hatırlat"))
        return ALONE.find(f)?.let { tidy(text.removeRange(it.range)) }
    }

    private fun tidy(s: String) = s.replace(Regex("\\s+"), " ").trim(' ', ',', ';', '-')

    private const val L = "(?<![a-z0-9])"
    private const val R = "(?![a-z0-9])"
    private const val REMIND = "hatirlat(?:ma(?:yla)?|ici)?(?:\\s+(?:kur|koy|ekle|ayarla|olsun|yap|gonder))?"
    private const val SEND = "(?:gonder|at|yolla|ver|gelsin|olsun|goster|cikar|kur|koy|ekle|ayarla)"
    private val ASKED = Regex(
        "$L(?:sessiz(?:ce)?(?:\\s+(?:bir|sekilde|modda|olarak))?\\s+$REMIND|" +
            "hatirlat(?:ma)?\\s+sessiz(?:ce|\\s+olsun)?|" +
            "(?:ses|zil)\\s+(?:cikarmadan|calmadan)\\s+$REMIND|" +
            "sessiz(?:\\s+bir)?\\s+(?:alarm|bildirim|uyari)(?:\\s+(?:$SEND|olarak|ile))?(?:\\s+$REMIND)?|" +
            "(?:(?:sadece|yalnizca|sirf|tek)\\s+)?bildirim(?:le|\\s+ile|\\s+olarak|\\s+seklinde)(?!\\s+ilgili)(?:\\s+(?:$REMIND|haber\\s+ver|uyar|gelsin))?|" +
            "(?:sadece|yalnizca|sirf)\\s+bildirim(?:\\s+$SEND)?(?:\\s+yeter(?:li)?)?|" +
            "bana\\s+bildirim\\s+$SEND|bildirim\\s+(?:gelsin|yeter(?:li)?)|" +
            "alarm\\s+calmasin(?:\\s+(?:sadece\\s+|yalnizca\\s+)?bildirim(?:\\s+gelsin)?)?)$R"
    )
    /** Tek başına "sessiz": yalnızca başta zamandan önce ya da en sonda. "telefon sessiz" ayrı bir iştir. */
    private val ALONE = Regex(
        "^sessiz(?=\\s+(?:\\d|saat\\s|yarin|bugun|her\\s|sabah|ogle|aksam|gece\\s))|" +
            "(?<!telefon)(?<!telefonu)(?<!telefonlar)(?<!ortam)(?<!cok)(?<!oda)(?<!mod)(?<!modu)[\\s,]+sessiz(?:\\s+(?:olsun|kalsin))?\\s*[.!]*$"
    )
}

/** "10 gün boyunca", "5 ocağa kadar her gün": tekrarın ne zaman biteceği. */
internal class Span private constructor(private val range: IntRange, private val last: LocalDate?, private val count: Int, private val unit: String) {
    fun without(text: String) = text.removeRange(range).replace(Regex("\\s+"), " ").trim(' ', ',', ';', '-')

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
        private const val EVERY = "(?:her\\s|hafta\\s?ici|gunde\\s+(?:bir|1)\\s|\\d{1,2}\\s+saatte\\s+bir|(?:iki|uc|dort|alti|sekiz)\\s+saatte\\s+bir|sabah\\s+aksam|sabahlari|aksamlari)"

        private val FOR = Regex(
            "$L$NUM\\s*(gun|hafta|ay|yil)(?:\\s+(?:boyunca|sureyle|suresince|sure\\s+ile|ust\\s+uste|arka\\s+arkaya|pes\\s+pese)|(?:lugune|ligina|ligine))$R|" +
                "$L$NUM\\s*(gun|hafta|ay|yil)(?=\\s+$EVERY)"
        )
        private val DATE = Regex("$L(\\d{1,2})[\\s.]+$MONTH(?:[gt]?'?[aeiu]?)(?:\\s+(20\\d{2}))?(?:'?[ey]?[ae])?\\s+kadar$R")
        private val NUMBERS = Regex("$L(\\d{1,2})[./](\\d{1,2})(?:[./](20\\d{2}))?'?(?:y?[ae])?\\s+kadar$R")
        private val WEEKDAY = Regex("$L(haftaya\\s+|gelecek\\s+(?:hafta\\s+)?|onumuzdeki\\s+)?(${DAYS.sortedByDescending { it.length }.joinToString("|")})(?:'?y?[ae])(?:\\s+gunune)?\\s+kadar$R")
        private val NAMED = Regex("$L(?:(hafta)(?:\\s+|nin\\s+)?sonuna|(?:bu\\s+)?(ay)(?:in)?\\s+sonuna|(?:$MONTH[a-z]{0,3}\\s+(?:ayi(?:nin)?\\s+)?sonuna)|(yil|sene|yilin|senenin)\\s+sonuna|(yilbasi)na|(yarin)a)\\s+kadar$R")

        fun find(f: String, today: LocalDate): Span? {
            FOR.find(f)?.let { m ->
                val g = m.groupValues
                val n = number(g[1] + g[3])
                if (n in 1..999) return Span(m.range, null, n, g[2] + g[4])
            }
            fun until(m: MatchResult, day: LocalDate) = Span(m.range, day, 0, "")
            try {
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
            WEEKDAY.find(f)?.let { m ->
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
