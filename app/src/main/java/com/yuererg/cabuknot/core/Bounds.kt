package com.yuererg.cabuknot.core

import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/**
 * Tekrarın sınırları: başı, sonu ve gün içi bitiş saati. Sınır sözü cümleden ayrılır, kalanı [parse] ile
 * her zamanki gibi okunur, sonra sınır sonuca işlenir. Uygulanamıyorsa null: cümle olduğu gibi okunur.
 */
internal class Bounds(
    private val now: Long, private val zone: ZoneId,
    private val whole: (String) -> List<Entry>, private val parse: (String) -> List<Entry>,
) {
    private val moment = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), zone)
    private val today = moment.toLocalDate()

    fun find(text: String): List<Entry>? = try {
        val f = fold(text)
        yearly(text, f) ?: weekends(text, f) ?: hours(text, f) ?: shifted(text, f) ?: dayRange(text, f) ?: period(text, f) ?:
            fromThere(text, f) ?: firstOne(text, f) ?: notToday(text, f) ?: coming(text, f) ?: since(text, f)
    } catch (_: DateTimeException) {
        null
    }

    private fun cut(text: String, range: IntRange, put: String = " ") =
        text.replaceRange(range, put).replace(Regex("\\s+"), " ").trim(' ', ',', ';', '-')

    private fun local(ms: Long) = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), zone)
    private fun millis(at: LocalDateTime) = at.atZone(zone).toInstant().toEpochMilli()
    private fun alarms(s: String) = parse(s).takeIf { all -> all.all { it.kind == Kind.ALARM } }
    private fun repeating(s: String) = alarms(s)?.takeIf { all -> all.all { it.repeat != null && it.repeat.everyMin == 0 } }

    /** Tekrar yoksa "her gün" sayılır. */
    private fun daily(s: String) = repeating(s)
        ?: alarms(s)?.takeIf { all -> all.all { it.repeat == null } }?.map { it.copy(repeat = Repeat(days = Repeat.EVERY_DAY)) }

    /** İlk çalmayı [start] gününe (ya da sonrasına) taşır; [end] varsa son gündür. */
    private fun bounded(text: String, all: List<Entry>, start: LocalDate, end: LocalDate? = null): List<Entry> = all.map { e ->
        val repeat = e.repeat!!.copy(until = end?.toEpochDay() ?: e.repeat.until)
        var at = local(e.alarmAt)
        if (at.toLocalDate() < start || at <= moment) {
            val from = maxOf(start.atStartOfDay().minusMinutes(1), moment)
            at = repeat.next(start.atTime(at.toLocalTime()), from)
        }
        if (repeat.over(at, zone)) return listOf(Entry(Kind.TODO, text, hint = "Bitiş günü ilk alarmdan önce, alarm kurulmayacak"))
        e.copy(alarmAt = millis(at), repeat = repeat)
    }.sortedBy { it.alarmAt }

    /** "senede bir 1 haziranda": "her yıl" demektir. */
    private fun yearly(text: String, f: String): List<Entry>? {
        val m = YEARLY.find(f) ?: return null
        return alarms(cut(text, m.range, "her yıl"))?.takeIf { all -> all.all { it.repeat != null } }
    }

    /** "her hafta hem cumartesi hem pazar": iki ayrı alarm değil, iki günlü tek tekrar. */
    private fun weekends(text: String, f: String): List<Entry>? {
        val m = BOTH.find(f) ?: return null
        val (a, b) = m.groups[1]!!.range to m.groups[2]!!.range
        return repeating(cut(text, m.range, "her ${text.substring(a)} ve ${text.substring(b)}"))
    }

    // ---------------- Aralıklı tekrarın gün içi sınırı ----------------

    private class Clock(val hour: Int, val minute: Int, val part: String) {
        /** [after] anından sonraki ilk gelişi. Bölümsüz "6" hem sabah hem akşam altı olabilir. */
        fun after(after: LocalDateTime): LocalDateTime {
            val hours = when {
                part == "aksam" || part == "ogleden sonra" -> listOf(if (hour < 12) hour + 12 else hour)
                part == "gece" -> listOf(if (hour == 12) 0 else if (hour in 6..11) hour + 12 else hour)
                part.startsWith("ogle") -> listOf(if (hour in 1..4) hour + 12 else hour)
                part == "sabah" || hour == 0 || hour > 12 -> listOf(hour % 24)
                else -> listOf(hour, (hour + 12) % 24)
            }
            return (0L..1L).flatMap { d -> hours.map { after.toLocalDate().plusDays(d).atTime(it, minute) } }.filter { it > after }.min()
        }

        /** Başlangıç saati: bölümsüz 1-6 öğleden sonradır. */
        fun on(day: LocalDate): LocalDateTime =
            if (part.isEmpty() && hour in 1..6) day.atTime(hour + 12, minute) else after(day.atStartOfDay().minusMinutes(1))
    }

    private fun clock(part: String, number: String): Clock? {
        val n = number.split('.', ':')
        val hour = n[0].toIntOrNull() ?: HOUR_WORDS[n[0].replace(Regex("\\s+"), " ")] ?: return null
        val minute = n.getOrNull(1)?.toInt() ?: 0
        return if (hour > 24 || minute > 59) null else Clock(hour % 24, minute, part)
    }

    /** "yarım saatte bir su iç akşam 6ya kadar", "yarın 9dan 17ye kadar 2 saatte bir", "bir saat boyunca" */
    private fun hours(text: String, f: String): List<Entry>? {
        // "her gün 9dan 5e kadar saat başı": her gün yinelenen aralık tutulamaz, eskisi gibi okunur.
        if (!OFTEN.containsMatchIn(f) || DAILY.containsMatchIn(f)) return null
        val cuts = mutableListOf<IntRange>()
        var start: Clock? = null
        var end: Clock? = null
        var lasting = 0L
        val range = RANGE.find(f)
        if (range != null) {
            val g = range.groupValues
            start = clock(g[1], g[2]) ?: return null
            end = clock(g[3], g[4]) ?: return null
            cuts += range.range
        } else {
            FROM.find(f)?.let { m ->
                start = clock(m.groupValues[1], m.groupValues[2]) ?: return null
                cuts += m.range
            }
            val until = UNTIL.find(f)
            val part = UNTIL_PART.find(f)
            when {
                until != null -> {
                    end = clock(until.groupValues[1], until.groupValues[2]) ?: return null
                    cuts += until.range
                }
                part != null -> {
                    val minute = MyDay.current.minute(if (part.groupValues[1] == "aksam") "aksam" else "ogle")
                    end = Clock(minute / 60, minute % 60, "sabah")
                    cuts += part.range
                }
                else -> {
                    val m = LASTING.find(f) ?: return null
                    lasting = Talk.minutes(m.groupValues[1], m.groupValues[2], m.groupValues[3])
                    cuts += m.range
                }
            }
        }
        var day = today
        var dated = false
        var rest = f
        for (cut in cuts) rest = rest.replaceRange(cut, "|".repeat(cut.last - cut.first + 1))
        Clauses.DAY_SAID.find(rest)?.let { m ->
            val said = parse(text.substring(m.range) + " 23.59 ara").singleOrNull()?.takeIf { it.kind == Kind.ALARM } ?: return null
            day = local(said.alarmAt).toLocalDate()
            dated = true
            cuts += m.range
        }
        var left = text
        for (cut in cuts.sortedByDescending { it.first }) left = left.replaceRange(cut, " ")
        val base = parse(left.replace(Regex("\\s+"), " ").trim(' ', ',', ';', '-')).singleOrNull() ?: return null
        val repeat = base.repeat?.takeIf { base.kind == Kind.ALARM && it.everyMin > 0 } ?: return null
        if (lasting in 1..repeat.everyMin) return null // "10 dakikada bir, 2 dakika boyunca" işin süresidir
        if (dated && start == null && day != today) return listOf(Entry(Kind.TODO, text, hint = "Kaçtan başlayacağını da yaz"))
        var from = start?.on(day)
        var last = end?.after(from ?: moment)
        // Bugünkü aralık bitmişse yarınkidir.
        if (from != null && last != null && !dated && last <= moment) {
            from = from.plusDays(1)
            last = end!!.after(from)
        }
        // Söylenen aralık geceyi de kapsıyorsa ("sabah 7'den", "gece 12'ye kadar", "24 saat boyunca") sessiz saat uygulanmaz.
        val said = listOfNotNull(start?.on(day), end?.after(start?.on(day) ?: moment))
        val night = repeat.frequent && (repeat.night || lasting >= 1440 || said.any { Quiet.current.covers(it.toLocalTime()) })
        val ring = repeat.copy(night = night)
        val at = if (from != null) ring.next(from, maxOf(from.minusMinutes(1), moment))
            else if (night) ring.next(moment.plusMinutes(repeat.everyMin.toLong()), moment) else local(base.alarmAt)
        if (lasting > 0) last = (from ?: moment).plusMinutes(lasting)
        if (last == null) return null
        val limited = ring.copy(untilMin = millis(last) / 60_000)
        if (at > last) return listOf(Entry(Kind.TODO, text, hint = "Bitiş saati ilk alarmdan önce, alarm kurulmayacak"))
        return listOf(base.copy(alarmAt = millis(at), repeat = limited, hint = if (night) "Gece de çalar" else base.hint))
    }

    /** "her cuma 17.00den önce", "her gün 5ten 10 dk önce": tekrar düşmez, saatten geriye sayılır. */
    private fun shifted(text: String, f: String): List<Entry>? {
        if (!REPEATED.containsMatchIn(f)) return null
        val m = SHIFTED.find(f) ?: return null
        val (number, ending, amount, half, unit, way) = m.destructured
        val before = way != "sonra"
        if (!before && amount.isEmpty()) return null
        val minutes = if (amount.isEmpty()) 30L else Talk.minutes(amount, half, unit)
        val at = text.substring(m.groups[1]!!.range) + "'" + (if (ending.startsWith("t")) "te" else "de")
        val all = repeating(cut(text, m.range, at)) ?: return null
        return all.map { Talk.shift(it, if (before) minutes else -minutes, now, zone) ?: return null }.sortedBy { it.alarmAt }
    }

    // ---------------- Başı ve sonu olan tekrar ----------------

    private fun weekday(name: String) = DayOfWeek.of(DAY_NAMES.indexOf(name) + 1)

    /** "salıdan cumaya kadar her gün": her hafta değil, yalnızca o günler. */
    private fun dayRange(text: String, f: String): List<Entry>? {
        val m = DAY_RANGE.find(f) ?: return null
        if (!EACH_DAY.containsMatchIn(f)) return null
        val all = repeating(cut(text, m.range)) ?: return null
        val start = today.with(TemporalAdjusters.nextOrSame(weekday(m.groupValues[1])))
        return bounded(text, all, start, start.with(TemporalAdjusters.nextOrSame(weekday(m.groupValues[2]))))
    }

    /** "bu haftaya özel cumartesi pazar", "haftaya hafta içi her gün", "bu ay her cumartesi" */
    private fun period(text: String, f: String): List<Entry>? {
        val m = PERIOD.find(f) ?: return null
        val word = m.groupValues[1]
        val all = repeating(cut(text, m.range)) ?: return null
        val next = !word.startsWith("bu")
        if (!word.contains("hafta")) {
            val month = YearMonth.from(today).plusMonths(if (next) 1 else 0)
            return bounded(text, all, if (next) month.atDay(1) else today, month.atEndOfMonth())
        }
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).plusWeeks(if (next) 1 else 0)
        val start = maxOf(monday, today)
        val days = all.fold(0) { sum, e -> sum or e.repeat!!.days }
        // "haftaya her salı": tek gün bir haftaya sığmaz, yalnızca başlangıçtır.
        if (next && Integer.bitCount(days) == 1) return bounded(text, all, start)
        val end = (6L downTo 0L).map { monday.plusDays(it) }.firstOrNull { days and (1 shl (it.dayOfWeek.value - 1)) != 0 } ?: return null
        return bounded(text, all, start, end)
    }

    // ---------------- Başlangıç ----------------

    private fun date(day: String, month: String): LocalDate {
        val m = MONTH_NAMES.indexOfFirst { month.startsWith(it) } + 1
        return LocalDate.of(today.year, m, day.toInt()).let { if (it < today) it.plusYears(1) else it }
    }

    /** "dersler 11 ocakta başlıyor, o günden itibaren her gün 7de kalk" */
    private fun fromThere(text: String, f: String): List<Entry>? {
        val m = FROM_THERE.find(f) ?: return null
        val said = DATE.findAll(f.substring(0, m.range.first)).toList().singleOrNull() ?: return null
        val rest = text.substring(m.range.last + 1).trim(' ', ',', '.')
        val all = daily(rest) ?: return null
        return bounded(text, all, date(said.groupValues[1], said.groupValues[2]))
    }

    /** "her çarşamba halı saha ama ilk maç 6 ocakta" */
    private fun firstOne(text: String, f: String): List<Entry>? {
        val m = FIRST.find(f) ?: return null
        val all = repeating(cut(text, m.range)) ?: return null
        return bounded(text, all, date(m.groupValues[1], m.groupValues[2]))
    }

    /** "bugün hariç her gün": yarından başlar. */
    private fun notToday(text: String, f: String): List<Entry>? {
        val m = NOT_TODAY.find(f) ?: return null
        return bounded(text, repeating(cut(text, m.range)) ?: return null, today.plusDays(1))
    }

    /** "önümüzdeki 5 gün sabah 10da": ilk alarmdan başlayarak beş gün. */
    private fun coming(text: String, f: String): List<Entry>? {
        val m = COMING.find(f) ?: return null
        val count = Talk.minutes(m.groupValues[1], "", m.groupValues[2]) / 1440
        if (count !in 2..366 || !CLOCKED.containsMatchIn(f.removeRange(m.range))) return null
        val all = daily(cut(text, m.range)) ?: return null
        return all.map { it.copy(repeat = it.repeat!!.copy(until = local(it.alarmAt).toLocalDate().plusDays(count - 1).toEpochDay())) }
    }

    /** "yarından itibaren akşam 8de vitamin": "itibaren" sürüp gideceğini söyler. */
    private fun since(text: String, f: String): List<Entry>? {
        val m = SINCE.find(f) ?: return null
        if (Span.find(f, today) != null) return null // "yarından itibaren 3 gün boyunca": süresi belli
        if (!CLOCKED.containsMatchIn(f.removeRange(m.range)) || Clauses.DAY_SAID.containsMatchIn(f.removeRange(m.range))) return null
        return whole(text).takeIf { all -> all.all { it.kind == Kind.ALARM && it.repeat == null } }
            ?.map { it.copy(repeat = Repeat(days = Repeat.EVERY_DAY)) }
    }

    private companion object {
        const val L = "(?<![a-z0-9.,:])"
        const val R = "(?![a-z0-9])"
        const val DAYS = "(?:pazartesi|cumartesi|carsamba|persembe|cuma|sali|pazar)"
        val DAY_NAMES = listOf("pazartesi", "sali", "carsamba", "persembe", "cuma", "cumartesi", "pazar")
        val MONTH_NAMES = listOf("oca", "suba", "mart", "nisan", "mayis", "haziran", "temmuz", "agustos", "eylul", "ekim", "kasim", "arali")
        val MONTH = "(${MONTH_NAMES.joinToString("|")})[a-z]{0,2}"
        const val PART = "(?:(sabah|ogleden\\s+sonra|oglen|ogle|aksam|gece)\\s+)?(?:saat\\s+)?"
        val HOUR_WORDS = mapOf(
            "bir" to 1, "iki" to 2, "uc" to 3, "dort" to 4, "dord" to 4, "bes" to 5, "alti" to 6, "yedi" to 7, "sekiz" to 8,
            "dokuz" to 9, "on" to 10, "on bir" to 11, "on iki" to 12,
        )
        val NUMBER = "(\\d{1,2}(?:[.:]\\d{2})?|${HOUR_WORDS.keys.sortedByDescending { it.length }.joinToString("|")})"
        const val AMOUNT = "(\\d{1,3}|yarim|ceyrek|bir|iki|uc|dort|bes|on|on\\s+bes|yirmi|otuz|kirk\\s+bes)(\\s+bucuk)?\\s*(saat|dakika|dk|gun|hafta)"

        val YEARLY = Regex("${L}senede\\s+(?:bir|1)$R")
        val BOTH = Regex("${L}her\\s+(?:hafta\\s+)?hem\\s+($DAYS)\\s+hem\\s+(?:de\\s+)?($DAYS)$R")

        val OFTEN = Regex("$L(?:(?:saatte|dakikada|dakkada|dk'?\\s?da)\\s+(?:bir|1)|saat\\s?basi|her\\s+saat)$R")
        val DAILY = Regex("$L(?:her\\s?gun|her\\s+(?:sabah|aksam|gece|oglen|ogle|hafta|$DAYS)|hafta\\s?(?:ici|sonu)|(?:sabah|aksam|gece|$DAYS)(?:lari|leri))$R")
        val RANGE = Regex("$L$PART$NUMBER'?\\s?[dt][ae]n\\s+$PART$NUMBER'?\\s?y?[ae]$R(?:\\s+kadar$R)?")
        val FROM = Regex("$L$PART$NUMBER'?\\s?[dt][ae]n\\s+(?:itibaren|baslayarak|baslayip)$R")
        val UNTIL = Regex("$L$PART$NUMBER'?\\s?y?[ae]\\s+kadar$R(?!\\s+say)")
        val UNTIL_PART = Regex("$L(aksam|oglen|ogle)a\\s+kadar$R|${L}(ogle)ye\\s+kadar$R")
        val LASTING = Regex("$L$AMOUNT(?<!gun)(?<!hafta)\\s+boyunca$R")

        val REPEATED = Regex("$L(?:her|hafta\\s?ici|hafta\\s?sonlari|$DAYS(?:lari|leri)|(?:sabah|aksam|gece|ogle)(?:lari|leri))$R")
        val SHIFTED = Regex("$L(\\d{1,2}(?:[.:]\\d{2})?)'?\\s?([dt])[ae]n\\s+(?:$AMOUNT\\s+)?(once|evvel|sonra)$R")

        val DAY_RANGE = Regex("$L($DAYS)(?:\\s+gunu)?n?[dt][ae]n\\s+($DAYS)(?:y?[ae])\\s+kadar$R")
        val EACH_DAY = Regex("${L}her\\s?(?:gun|sabah|aksam|gece|oglen|ogle)$R")
        val PERIOD = Regex(
            "$L(?:sadece\\s+|yalnizca\\s+)?(bu\\s+haftaya|bu\\s+hafta|haftaya|gelecek\\s+hafta|onumuzdeki\\s+hafta|bu\\s+aya|bu\\s+ay|gelecek\\s+ay|onumuzdeki\\s+ay)" +
                "(?:\\s+(?:ozel|mahsus|boyunca))?$R(?!\\s+(?:sonu|basi|ortasi|icinde|bugun|yarin|sonra))" +
                "(?!\\s+$DAYS(?:\\s+gunu)?(?:n?[dt][ae]n|y?[ae])$R)" // "haftaya salıdan itibaren" tek bir gündür
        )

        val DATE = Regex("$L(\\d{1,2})\\s+$MONTH(?:'?[dt][ae])?$R")
        val FROM_THERE = Regex("$L(?:o\\s+gunden|o\\s+tarihten)\\s+(?:itibaren|sonra)$R")
        val FIRST = Regex("(?:\\s*,)?\\s*$L(?:(?:ama|fakat|ve)\\s+)?ilk(?:i|\\s+[a-z]+)?\\s+(\\d{1,2})\\s+$MONTH(?:'?[dt][ae])$R")
        val NOT_TODAY = Regex("${L}bugun\\s+haric$R")
        val COMING = Regex("$L(?:onumuzdeki|gelecek)\\s+(\\d{1,3}|bir|iki|uc|dort|bes|on)\\s*(gun|hafta)(?:\\s+boyunca)?$R(?!\\s+(?:icinde|sonra))")
        val SINCE = Regex(
            "$L(?:yarindan|bugunden|$DAYS(?:\\s+gunu)?n?[dt][ae]n|\\d{1,2}\\s+$MONTH'?[dt][ae]n)\\s+(?:itibaren|baslayarak)$R"
        )
        val CLOCKED = Regex("\\d{1,2}[.:]\\d{2}|\\d'?\\s?[dt][ae]$R|saat\\s+\\S")
    }
}
