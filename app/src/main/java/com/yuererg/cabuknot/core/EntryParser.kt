package com.yuererg.cabuknot.core

import java.text.Normalizer
import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** Yazılan cümleden çıkan sonuç. [hint] doluysa kullanıcıya gösterilecek kısa açıklamadır. */
data class Entry(val kind: Kind, val text: String, val alarmAt: Long = 0, val hint: String? = null)

/**
 * Büyük/küçük harf ve Türkçe karakter farkını yok eder: "IŞIK", "ışık" ve "isik" aynı olur.
 * Harf sayısı değişmez; böylece sadeleştirilmiş metinde bulunan yer asıl metinde de aynı yerdir.
 */
fun fold(s: String): String = buildString(s.length) {
    for (c in s) append(
        when (c) {
            'İ', 'I', 'ı', 'î', 'Î' -> 'i'
            'Ş', 'ş' -> 's'
            'Ğ', 'ğ' -> 'g'
            'Ü', 'ü', 'û', 'Û' -> 'u'
            'Ö', 'ö' -> 'o'
            'Ç', 'ç' -> 'c'
            'â', 'Â' -> 'a'
            '’', '‘', 'ʼ', '`', '´' -> '\''
            '\u00A0', '\t', '\n' -> ' '
            else -> c.lowercaseChar()
        }
    )
}

/**
 * "yarın 9.30 toplantı", "1 saat 30 dk sonra fırın", "akşam 8'de ara" gibi cümleleri ayırır.
 *
 * Kalıplar [fold] ile sadeleştirilmiş metinde aranır. `\b` ve `\w` bilerek kullanılmaz: Türkçe harflerde
 * bilgisayardaki Java ile Android farklı davranır, testler telefondaki sonucu göstermezdi.
 */
class EntryParser(private val zone: ZoneId = ZoneId.systemDefault()) {

    fun parse(raw: String, nowMs: Long = System.currentTimeMillis()): Entry {
        val text = Normalizer.normalize(raw, Normalizer.Form.NFC).trim()
        val f = fold(text)
        IDEA.find(f)?.let { m ->
            return Entry(Kind.IDEA, text.substring(m.value.length).trim().ifEmpty { text })
        }
        val now = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(nowMs), zone)
        return try {
            Reading(text, f, now).entry()
        } catch (_: DateTimeException) {
            Entry(Kind.TODO, text, hint = "Böyle bir tarih yok, alarm kurulmayacak")
        }
    }

    private inner class Reading(val text: String, val f: String, val now: LocalDateTime) {
        val cuts = mutableListOf<IntRange>()

        fun entry(): Entry {
            val relative = RELATIVE.findAll(f).firstOrNull { m -> (1..5).any { m.groups[it] != null } }
            if (relative != null) {
                cuts += relative.range
                val (days, hours, half, minutes, seconds) = relative.destructured
                val whole = days.isNotEmpty() && hours.isEmpty() && minutes.isEmpty() && seconds.isEmpty()
                if (whole) {
                    // "3 gün sonra 15.00": gün buradan, saat cümlenin kalanından gelir.
                    val date = now.toLocalDate().plusDays(dayCount(days))
                    val time = findTime(mask(f, relative.range))
                    return alarm(if (time != null) time.on(date) else now.toLocalTime().atDate(date))
                }
                val h = number(hours) + if (half.isNotEmpty()) 0.5 else 0.0
                val ms = (if (days.isEmpty()) 0L else dayCount(days) * 86_400_000L) +
                    Math.round(h * 3_600_000) + Math.round(number(minutes) * 60_000) + Math.round(number(seconds) * 1000)
                if (ms <= 0) return Entry(Kind.TODO, text)
                return alarm(now.plus(ms, ChronoUnit.MILLIS))
            }

            val date = findDate()
            val time = findTime(if (date == null) f else mask(f, date.range))
            if (time == null) return Entry(
                Kind.TODO, text, hint = if (date != null && date.sure) "Alarm için saat de yaz: 9.30 gibi" else null,
            )
            if (date == null) return alarm(time.next(now))
            cuts += date.range
            val at = time.on(date.day)
            return when {
                at > now -> alarm(at)
                // "salı 9.00" salı günü saat 10'da yazıldıysa gelecek salı demektir.
                date.weekly -> alarm(at.plusWeeks(1))
                else -> Entry(Kind.TODO, text, hint = "Bu saat geçti, alarm kurulmayacak")
            }
        }

        fun alarm(at: LocalDateTime): Entry {
            val once = if (EVERY.containsMatchIn(f)) "Tekrarlamaz, bir kez çalar" else null
            return Entry(Kind.ALARM, remaining(), at.atZone(zone).toInstant().toEpochMilli(), once)
        }

        /** Tarih ve saat çıkarıldıktan sonra kalan not. */
        fun remaining(): String {
            val sb = StringBuilder(text)
            cuts.sortedByDescending { it.first }.forEach { sb.replace(it.first, it.last + 1, " ") }
            return sb.toString().replace(SPACES, " ").trim(' ', ',', ';', '-', '–', ':', '|').ifEmpty { "Hatırlatma" }
        }

        fun findDate(): FoundDate? {
            val today = now.toLocalDate()
            FULL_DATE.find(f)?.let { m ->
                val (d, mo, y) = m.destructured
                return FoundDate(m.range, LocalDate.of(y.toInt(), mo.toInt(), d.toInt()))
            }
            MONTH_DATE.find(f)?.let { m ->
                val month = MONTHS.indexOf(m.groupValues[2]) + 1
                val day = m.groupValues[1].toInt()
                val year = m.groupValues[3].toIntOrNull()
                if (year != null) return FoundDate(m.range, LocalDate.of(year, month, day))
                // 29 Şubat gibi günler için geçerli olan ilk yıl aranır.
                for (y in today.year..today.year + 8) {
                    val date = runCatching { LocalDate.of(y, month, day) }.getOrNull() ?: continue
                    if (date >= today) return FoundDate(m.range, date)
                }
                throw DateTimeException("gün yok")
            }
            WEEKDAY.find(f)?.let { m ->
                val day = DayOfWeek.of(WEEKDAYS.indexOf(m.groupValues[2]) + 1)
                val prefix = m.groupValues[1]
                val date = when {
                    prefix.startsWith("haftaya") ->
                        today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).with(TemporalAdjusters.nextOrSame(day))
                    prefix.startsWith("gelecek") || prefix.startsWith("onumuzdeki") -> today.with(TemporalAdjusters.next(day))
                    else -> today.with(TemporalAdjusters.nextOrSame(day))
                }
                return FoundDate(m.range, date, weekly = true, sure = prefix.isNotEmpty())
            }
            DAY_WORD.find(f)?.let { m ->
                val word = m.groupValues[1]
                val plus = when {
                    word.startsWith("bugun") -> 0L
                    word.startsWith("yarin") -> 1L
                    word.startsWith("haftaya") -> 7L
                    else -> 2L
                }
                return FoundDate(m.range, today.plusDays(plus))
            }
            return null
        }

        fun findTime(s: String): FoundTime? {
            for (m in CLOCK.findAll(s)) {
                val hourText = m.groupValues[2]
                val hour = hourText.toInt()
                val minute = m.groupValues[3].toInt()
                if (hour > 24 || minute > 59 || (hour == 24 && minute > 0)) continue
                if (UNIT.matchesAt(s, m.range.last + 1)) continue
                // "14.30-15.30" aralığında ilk saat alınır ama aralık notta kalır.
                val range = RANGE_END.matchesAt(s, m.range.last + 1)
                return found(s, m, hour % 24, minute, m.groupValues[1], spoken = false, literal = hourText.length > 1, keep = range)
            }
            for (m in SAAT.findAll(s)) {
                if (COUNT_BEFORE.containsMatchIn(s.substring(0, m.range.first))) continue // "2 saat 15 dk sürer"
                if (UNIT.matchesAt(s, m.range.last + 1)) continue
                val hour = hour(m.groupValues[2]) ?: continue
                return found(s, m, hour, if (m.groupValues[3].isEmpty()) 0 else 30, m.groupValues[1])
            }
            for (m in PART_HOUR.findAll(s)) {
                if (UNIT.matchesAt(s, m.range.last + 1)) continue
                val hour = hour(m.groupValues[2]) ?: continue
                if (!plausible(m.groupValues[1], hour)) continue
                return found(s, m, hour, if (m.groupValues[3].isEmpty()) 0 else 30, m.groupValues[1])
            }
            for (m in HALF_HOUR.findAll(s)) {
                val hour = hour(m.groupValues[2]) ?: continue
                return found(s, m, hour, 30, "", suffix = 3)
            }
            for (m in AT_HOUR.findAll(s)) {
                if (FRACTION.matchesAt(s, m.range.last + 1)) continue // "3'te 1"
                val hour = hour(m.groupValues[2]) ?: continue
                return found(s, m, hour, 0, "", suffix = 3)
            }
            return null
        }

        fun found(
            s: String, m: MatchResult, hour: Int, minute: Int, part: String,
            spoken: Boolean = true, literal: Boolean = false, keep: Boolean = false, suffix: Int = 4,
        ): FoundTime {
            // "15.00'e kadar", "15.00'ten sonra": saat cümlenin anlamına bağlı, nottan çıkarılmaz.
            val ending = m.groupValues.getOrElse(suffix) { "" }.trim(' ', '\'')
            if (!keep && (ending.isEmpty() || ending in setOf("de", "da", "te", "ta"))) cuts += m.range
            // Gün bölümü saate bitişik değilse de geçerlidir: "akşam mehmeti ara 8.30"
            val dayPart = part.ifEmpty { PART.find(s)?.groupValues?.get(1).orEmpty() }.removePrefix("bu").trim()
            return FoundTime(hour, minute, dayPart, spoken, literal || hour == 0)
        }
    }

    private class FoundDate(val range: IntRange, val day: LocalDate, val weekly: Boolean = false, val sure: Boolean = true)

    /**
     * @param spoken "saat 8", "8'de" gibi konuşma dili; dakikalı yazım (8.00) değil.
     * @param literal "09.30", "15.00" gibi 24 saatlik olduğu belli yazım.
     */
    private class FoundTime(val hour: Int, val minute: Int, val part: String, val spoken: Boolean, val literal: Boolean) {
        private val night = part == "gece" && (hour == 12 || hour in 0..5)

        /** Gün bölümü ve alışılmış kullanımla 24 saatlik karşılığı. */
        private val hour24 = when {
            hour > 12 || hour == 0 -> hour
            part == "gece" -> if (hour == 12) 0 else if (hour >= 8) hour + 12 else hour
            part.startsWith("aksam") -> if (hour == 12) 0 else hour + 12
            part == "ogleden sonra" || part == "ikindi" -> if (hour in 1..11) hour + 12 else hour
            part.startsWith("ogle") -> if (hour in 1..5) hour + 12 else hour
            part == "sabah" -> hour
            literal || hour == 12 -> hour
            hour in 1..6 -> hour + 12 // "3'te", "3.30" denince gece değil öğleden sonra anlaşılır
            else -> hour
        }
        private val time = LocalTime.of(hour24, minute)

        /** Belirli bir günde. "yarın gece 2" yarını izleyen gecedir. */
        fun on(day: LocalDate): LocalDateTime =
            time.atDate(if (night || (part.startsWith("aksam") && hour24 == 0)) day.plusDays(1) else day)

        /** Gün yazılmadıysa sıradaki. "saat 8" sabah 10'da yazıldıysa akşam 8'dir. */
        fun next(now: LocalDateTime): LocalDateTime {
            val options = mutableListOf(time)
            if (spoken && part.isEmpty() && !literal && hour in 7..11) options += time.plusHours(12)
            return options.flatMap { t -> listOf(t.atDate(now.toLocalDate()), t.atDate(now.toLocalDate().plusDays(1))) }
                .filter { it > now }.min()
        }
    }

    companion object {
        private const val L = "(?<![\\p{L}\\p{N}.,:/₺\\$€£%])"
        private const val R = "(?![\\p{L}\\p{N}])"
        private const val WORD_NUM = "(?:on\\s+bir|on\\s+iki|on\\s+bes|yirmi\\s+bes|kirk\\s+bes|bir|iki|uc|dort|bes|alti|yedi|" +
            "sekiz|dokuz|on|yirmi|otuz|kirk|elli)"
        private const val NUM = "(?:\\d{1,4}(?:[.,]\\d{1,2})?|$WORD_NUM)"
        private const val HOUR = "(\\d{1,2}|$WORD_NUM)"
        private const val PART_WORDS = "(?:bu\\s+)?(?:sabah|ogleden\\s+sonra|ogleyin|oglen|ogle|ikindi|aksamustu|aksamuzeri|aksam|gece)"
        private const val ENDING = "(?:de|da|te|ta|den|dan|ten|tan|ye|ya|yi|yu|e|a|i|u)"
        /** Saatten sonraki ek: 15.00'te, 15.00te, 15.00 te */
        private const val SUFFIX = "(\\s?'\\s?$ENDING|$ENDING|\\s(?:de|da|te|ta))?$R(?:\\s+(?:gibi|civari|civarinda|sularinda)$R)?"

        private val NUMBERS = mapOf(
            "bir" to 1, "iki" to 2, "uc" to 3, "dort" to 4, "bes" to 5, "alti" to 6, "yedi" to 7, "sekiz" to 8,
            "dokuz" to 9, "on" to 10, "on bir" to 11, "on iki" to 12, "on bes" to 15, "yirmi" to 20,
            "yirmi bes" to 25, "otuz" to 30, "kirk" to 40, "kirk bes" to 45, "elli" to 50,
        )
        private val MONTHS = listOf(
            "ocak", "subat", "mart", "nisan", "mayis", "haziran", "temmuz", "agustos", "eylul", "ekim", "kasim", "aralik",
        )
        private val WEEKDAYS = listOf("pazartesi", "sali", "carsamba", "persembe", "cuma", "cumartesi", "pazar")

        private val SPACES = Regex("\\s+")
        private val IDEA = Regex("^fikir(?:\\s*[\\-:]\\s*|\\s+|$)")
        private val EVERY = Regex("${L}her\\s+(?:gun|sabah|aksam|gece|hafta|ay|${WEEKDAYS.joinToString("|")})$R")

        private val RELATIVE = Regex(
            "$L(?:($NUM\\s*(?:gun|hafta)|haftaya)\\s+)?" +
                "(?:($NUM|yarim|ceyrek)(\\s+bucuk)?\\s*(?:saat|sa)$R\\s*(?:ve\\s+)?)?" +
                "(?:($NUM|yarim)\\s*(?:dakika|dakka|dak|dk)$R\\.?\\s*(?:ve\\s+)?)?" +
                "(?:($NUM)\\s*(?:saniye|sn)$R\\.?\\s*)?" +
                "sonra(?:ya|sina)?$R"
        )
        private val FULL_DATE = Regex("$L(\\d{1,2})[./](\\d{1,2})[./](\\d{4})(?:'?(?:de|da|te|ta))?$R")
        private val MONTH_DATE =
            Regex("$L(\\d{1,2})\\s+(${MONTHS.joinToString("|")})(?:\\s+(20\\d{2}))?(?:\\s?'?(?:de|da|te|ta))?$R(?:\\s+gunu$R)?")
        private val WEEKDAY = Regex(
            "$L(bu\\s+|gelecek\\s+|onumuzdeki\\s+|haftaya\\s+)?(${WEEKDAYS.sortedByDescending { it.length }.joinToString("|")})$R(?:\\s+gunu$R)?"
        )
        private val DAY_WORD = Regex("$L(bugun|yarin|obur\\s+gun|haftaya)$R")

        private val PART = Regex("$L($PART_WORDS)$R")
        private val CLOCK = Regex("$L(?:($PART_WORDS)\\s+)?(?:saat\\s+)?(\\d{1,2})[.:](\\d{2})(?![.,:/]?\\d)$SUFFIX")
        private val SAAT = Regex("$L(?:($PART_WORDS)\\s+)?saat\\s+$HOUR(?![.,:/]\\d)(\\s+bucuk)?$SUFFIX")
        private val PART_HOUR = Regex("$L($PART_WORDS)\\s+$HOUR(?![.,:/]\\d)(\\s+bucuk)?$SUFFIX")
        private val HALF_HOUR = Regex("$L()$HOUR\\s+bucuk(\\s?'?\\s?ta)$R")
        private val AT_HOUR = Regex("$L()(\\d{1,2})('?(?:de|da|te|ta))$R")

        private val UNIT = Regex(
            "\\s*(?:[₺\\$€£%°]|(?:tl|lira|kurus|dolar|euro|eur|usd|kg|kilo|gr|gram|g|lt|litre|l|ml|metre|m|cm|mm|km|mb|gb|" +
                "derece|puan|tane|adet|dk|dak|dakika|sn|saniye|saat|gun)$R)"
        )
        private val RANGE_END = Regex("\\s*[\\-–]\\s*\\d")
        private val COUNT_BEFORE = Regex("(?:\\d|yarim|bucuk|bir|iki|uc|dort|bes)\\s*$")
        private val FRACTION = Regex("\\s+(?:\\d|bir$R)")

        private fun number(s: String): Double = when (val t = s.replace(SPACES, " ")) {
            "" -> 0.0
            "yarim" -> 0.5
            "ceyrek" -> 0.25
            else -> NUMBERS[t]?.toDouble() ?: t.replace(',', '.').toDouble()
        }

        private fun dayCount(s: String): Long {
            if (s == "haftaya") return 7
            val n = number(s.removeSuffix("gun").removeSuffix("hafta").trim())
            return Math.round(if (s.endsWith("hafta")) n * 7 else n)
        }

        private fun hour(s: String): Int? = (NUMBERS[s.replace(SPACES, " ")] ?: s.toIntOrNull())?.takeIf { it in 0..23 }

        /** "akşam 2 yumurta al" saat değil adettir. */
        private fun plausible(part: String, hour: Int): Boolean {
            val p = part.removePrefix("bu").trim()
            return when {
                p == "sabah" -> hour in 4..11
                p.startsWith("aksam") -> hour in 4..11 || hour in 16..23
                p == "gece" -> hour in 8..12 || hour in 0..4 || hour in 20..23
                else -> hour in 11..17 || hour in 1..5
            }
        }

        /** Tarih olarak okunan yer saat diye yeniden okunmasın; konumlar kaymasın diye aynı uzunlukta doldurulur. */
        private fun mask(s: String, range: IntRange) = s.replaceRange(range, "|".repeat(range.last - range.first + 1))

        /** Hazır süre düğmeleri: cümledeki eski süreyi değiştirir, üst üste eklemez. */
        fun withDelay(text: String, delay: String): String {
            val m = RELATIVE.findAll(fold(text)).firstOrNull { r -> (1..5).any { r.groups[it] != null } }
            return if (m != null) text.replaceRange(m.range, delay) else (text.trim() + " " + delay).trim()
        }
    }
}
