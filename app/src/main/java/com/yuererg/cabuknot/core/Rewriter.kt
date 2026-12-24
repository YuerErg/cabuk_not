package com.yuererg.cabuknot.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

/**
 * Aynı şeyin çok sayıdaki söylenişini, çözücünün bildiği tek yazıma çevirir:
 * "on beş dakkaya" -> "15 dakika sonra", "sekiz buçuğa" -> "8 bucuk'a", "aralığın 29unda" -> "29.12.2026".
 *
 * Yalnızca [fold] edilmiş metinle çalışır. Kullanıcının notunu değiştirmez; yer bilgisi [Mapped]'dedir.
 */
class Rewriter(private val today: LocalDate, private val original: String) {

    fun rewrite(folded: String): Mapped {
        var m = Mapped(folded)
        for ((pattern, new) in SPELLING) m = m.replace(pattern, new)
        m = m.replace(NUMBER_WORDS) { numbers(m, it) }
        for ((pattern, new) in UNITS) m = m.replace(pattern, new)
        for ((pattern, new) in dates) m = m.replace(pattern, new)
        repeat(2) { for ((pattern, new) in dateShifts) m = m.replace(pattern, new) }
        return m
    }

    // ---------------- Yazıyla sayılar ----------------

    private class Word(val values: List<Int>, val half: Boolean, val suffix: String)

    /** "yirmibeşte" -> [20, 5] + "te", "onbuçukta" -> [10] buçuk + "ta" */
    private fun word(s: String): Word? {
        fun walk(rest: String, values: List<Int>): Word? {
            if (values.isNotEmpty()) {
                HALF_WORD.matchEntire(rest)?.let { return Word(values, true, it.groupValues[2].ifEmpty { it.groupValues[1].drop(1) }) }
                if (rest.isEmpty() || rest in SUFFIXES) return Word(values, false, rest)
            }
            for ((name, value) in VALUES) if (rest.startsWith(name)) walk(rest.drop(name.length), values + value)?.let { return it }
            return null
        }
        return walk(s, emptyList())
    }

    private fun numbers(sentence: Mapped, m: MatchResult): String? {
        val s = sentence.s
        val out = StringBuilder()
        val places = NOT_SPACE.findAll(m.value).map { m.range.first + it.range.first..m.range.first + it.range.last }.toList()
        val words = places.map { word(s.substring(it)) ?: return null }
        val before = s.substring(0, m.range.first)
        val after = s.substring(m.range.last + 1)
        var i = 0
        while (i < words.size) {
            var end = i
            // "bir beste": buradaki "bir" sayının başı değildir.
            while (end < words.size - 1 && words[end].suffix.isEmpty() && !words[end].half && words[end].values != listOf(1)) end++
            val group = words.subList(i, end + 1)
            val last = group.last()
            val values = group.flatMap { it.values }
            if (values.size == 1 && !last.half && !single(values[0], last.suffix, if (i == 0) before else "", if (end == words.size - 1) after else "", sentence.original(places[end]))) {
                if (words.size == 1) return null
                out.append(' ').append(s.substring(places[i]))
            } else {
                val parts = combine(values)
                val clock = parts.size == 2 && parts[0].toInt() in 0..23 && parts[1].length == 2 && parts[1].toInt() in 0..59 &&
                    !last.half && last.suffix in LOCATIVE
                out.append(' ').append(if (clock) parts.joinToString(".") else parts.joinToString(" "))
                if (last.half) out.append(" bucuk")
                if (last.suffix.isNotEmpty()) out.append('\'').append(last.suffix)
            }
            i = end + 1
        }
        return out.substring(1)
    }

    /** 20, 1, 40, 5 -> "21", "45"; 0, 7 -> "07" */
    private fun combine(v: List<Int>): List<String> {
        val out = mutableListOf<String>()
        var i = 0
        while (i < v.size) {
            var n = v[i++]
            if (n == 0) {
                if (i < v.size && v[i] < 10) out += "0" + v[i++] else out += "00"
                continue
            }
            if (n in 2..9 && i < v.size && v[i] == 100) { n *= 100; i++ }
            if (n >= 100 && i < v.size && v[i] in 10..90) n += v[i++]
            if (n % 10 == 0 && i < v.size && v[i] in 1..9) n += v[i++]
            out += n.toString()
        }
        return out
    }

    /**
     * Tek başına duran sayı sözcüğü çoğu zaman saat değildir: "bir film", "onda kaldı", "ona sor", "Beste".
     */
    private fun single(value: Int, suffix: String, before: String, after: String, place: IntRange): Boolean {
        val timeBefore = TIME_BEFORE.containsMatchIn(before)
        if (suffix.isEmpty()) return value != 1 || ONE_UNIT.containsMatchIn(after) || before.endsWith("saat ")
        if (suffix in OF_MONTH) return MONTH_BEFORE.containsMatchIn(before)
        val past = PAST_TO_AFTER.find(after)
        // "ona 10 var": saat değil, kişi
        if (past != null && past.value.endsWith("var") && (value == 1 || value == 10) && !timeBefore) return false
        if (timeBefore || past != null) return true
        if (suffix in LOCATIVE) {
            if (value == 5) return 'ş' in original.substring(place).lowercase()
            return value != 1 && value != 10
        }
        return ABOUT_AFTER.containsMatchIn(after) && value != 1 && value != 10
    }

    // ---------------- Tarihler ----------------

    private fun text(d: LocalDate) = "%02d.%02d.%04d".format(java.util.Locale.ROOT, d.dayOfMonth, d.monthValue, d.year)
    private fun next(month: Int, day: Int): LocalDate =
        LocalDate.of(today.year, month, day).let { if (it < today) it.plusYears(1) else it }
    private fun nextBy(of: (Int) -> LocalDate): LocalDate = of(today.year).let { if (it < today) of(today.year + 1) else it }
    private fun holiday(d: LocalDate) = d.monthValue * 100 + d.dayOfMonth in HOLIDAYS
    private fun workday(d: LocalDate) = d.dayOfWeek.value <= 5 && !holiday(d)
    private fun workdayFrom(d: LocalDate, step: Long): LocalDate {
        var x = d
        while (!workday(x)) x = x.plusDays(step)
        return x
    }
    private fun month(name: String): YearMonth {
        val n = MONTHS.indexOfFirst { name.startsWith(it.take(3)) } + 1
        val ym = YearMonth.of(today.year, n)
        return if (ym < YearMonth.from(today)) ym.plusYears(1) else ym
    }
    private fun monthOf(word: String): YearMonth = when {
        word.startsWith("gelecek") || word.startsWith("onumuzdeki") || word.startsWith("obur") -> YearMonth.from(today)
            .plusMonths(if (word.startsWith("obur")) 2 else 1)
        word.startsWith("bu ") || word.startsWith("ay") -> YearMonth.from(today)
        else -> month(word)
    }
    private fun week(plus: Long, day: Int): LocalDate =
        today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).plusWeeks(plus).plusDays(day.toLong())
    private fun weekday(name: String) = WEEKDAYS.indexOfFirst { name.startsWith(it) && !(it == "cuma" && name.startsWith("cumar")) &&
        !(it == "pazar" && name.startsWith("pazart")) }

    private val dates: List<Pair<Regex, (MatchResult) -> String?>> = listOf(
        rx("yarin\\s+degil\\s+(?=obur)") to { "" },
        rx("obur(?:ku|su)?\\s+gun(?:e|u|ku)?$R") to { "obur gun" },
        rx("(ertesi\\s+gun|bugun)(?:e)$R") to { it.groupValues[1] },
        // 2027-02-14, 31/12/2026, 5.1.27 09.00
        rx("(20\\d{2})[-./](\\d{1,2})[-./](\\d{1,2})$R") to { m -> date(m.groupValues[3], m.groupValues[2], m.groupValues[1]) },
        rx("(\\d{1,2})[-/](\\d{1,2})[-/](20\\d{2})$R") to { m -> date(m.groupValues[1], m.groupValues[2], m.groupValues[3]) },
        rx("(\\d{1,2})[./](\\d{1,2})[./](\\d{2})(?=\\s+$TIME_START)") to { m -> date(m.groupValues[1], m.groupValues[2], "20" + m.groupValues[3]) },
        rx("(20\\d{2})\\s+(\\d{1,2}\\s+$MONTH_NAMES)$R") to { "${it.groupValues[2]} ${it.groupValues[1]}" },
        rx("(\\d{1,2})\\s+($MONTH_SHORT)\\.?(?=\\s+$TIME_START)") to { m ->
            "${m.groupValues[1]} ${MONTHS.first { it.startsWith(m.groupValues[2]) }}"
        },
        rx("($DAY_SHORT)\\.?(?=\\s+$TIME_START)") to { m -> DAY_SHORTS.getValue(m.groupValues[1]) },
        // aralığın 29unda, gelecek ayın 7sinde, ocağın ilk pazartesisi, ayın son iş günü
        rx("(?<!her\\s)$MONTH_OF\\s+(\\d{1,2})(?:'?\\s?[a-z]{1,7})?$R") to { m ->
            val ym = monthOf(m.groupValues[1])
            val day = m.groupValues[2].toInt()
            if (day !in 1..ym.lengthOfMonth()) null else {
                val d = ym.atDay(day)
                text(if (d >= today) d else if (m.groupValues[1].startsWith("ay")) nextWithDay(day) else d.plusYears(1)) +
                    if (m.value.endsWith("den") || m.value.endsWith("dan")) "'dan" else ""
            }
        },
        rx("(?<!her\\s)$MONTH_OF\\s+(ilk|ikinci|ucuncu|dorduncu|son)\\s+($DAYS)(?:s?[iu])?(?:nda|nde|ndan|nden)?$R") to { m ->
            val ym = monthOf(m.groupValues[1])
            val day = DayOfWeek.of(weekday(m.groupValues[3]) + 1)
            val n = listOf("ilk", "ikinci", "ucuncu", "dorduncu").indexOf(m.groupValues[2]) + 1
            fun of(y: YearMonth) = y.atDay(1).with(if (n == 0) TemporalAdjusters.lastInMonth(day) else TemporalAdjusters.dayOfWeekInMonth(n, day))
            text(of(ym).let { if (it < today) of(ym.plusMonths(if (m.groupValues[1].startsWith("ay")) 1 else 12)) else it })
        },
        rx("$MONTH_OF\\s+(ilk|son)\\s+(is\\s+)?gunu(?:nde)?$R") to { m ->
            var ym = monthOf(m.groupValues[1])
            fun of(y: YearMonth): LocalDate {
                val work = m.groupValues[3].isNotEmpty()
                return if (m.groupValues[2] == "ilk") y.atDay(1).let { if (work) workdayFrom(it, 1) else it }
                else y.atEndOfMonth().let { if (work) workdayFrom(it, -1) else it }
            }
            if (of(ym) < today) ym = ym.plusMonths(if (m.groupValues[1].startsWith("ay")) 1 else 12)
            text(of(ym))
        },
        rx("(gelecek\\s+|onumuzdeki\\s+)?ay(?:in)?\\s+(basi|ortasi|sonu)(?:nda)?(?=\\s+$TIME_START)") to { m ->
            val ym = YearMonth.from(today).plusMonths(if (m.groupValues[1].isEmpty()) 0 else 1)
            fun of(y: YearMonth) = when (m.groupValues[2]) { "basi" -> y.atDay(1); "ortasi" -> y.atDay(15); else -> y.atEndOfMonth() }
            text(of(ym).let { if (it < today) of(ym.plusMonths(1)) else it })
        },
        // haftalar
        rx("obur\\s+($DAYS)$R") to { m ->
            val day = DayOfWeek.of(weekday(m.groupValues[1]) + 1)
            text(today.with(TemporalAdjusters.next(day)).plusWeeks(if (today.dayOfWeek == day) 1 else 1))
        },
        rx("(\\d{1,2})\\s+hafta\\s+sonraki\\s+($DAYS)$R") to { m -> text(week(m.groupValues[1].toLong(), weekday(m.groupValues[2]))) },
        rx("(?:onumuzdeki|gelecek)\\s+haftadan\\s+sonraki\\s+($DAYS)$R") to { m -> text(week(2, weekday(m.groupValues[1]))) },
        rx("(?:onumuzdeki|gelecek)\\s+hafta\\s?sonu$R") to { text(week(1, 5)) },
        rx("hafta\\s?basi(?:nda)?$R") to { text(today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))) },
        rx("hafta\\s?ortasi(?:nda)?$R") to { text(today.with(TemporalAdjusters.next(DayOfWeek.WEDNESDAY))) },
        // özel günler
        rx("(?:yilbasi|yeni\\s+yil)\\s+(?:gecesi|aksami)$R") to { text(next(12, 31)) + " gece" },
        rx("yilbasi\\s+sabahi$R") to { text(next(1, 1)) + " sabah" },
        rx("yilbasi(?:nda|ndan|na)?(?=$R(?:\\s+$TIME_START|\\s+(?:$SHIFT)))") to { m -> text(next(1, 1)) + if (m.value.endsWith("ndan")) "'dan" else "" },
        rx("(?:senenin|yilin)\\s+son\\s+gunu(?:nde)?$R") to { text(next(12, 31)) },
        rx("yeni\\s+yilin\\s+ilk\\s+gunu(?:nde)?$R") to { text(next(1, 1)) },
        special("sevgililer\\s+gunu") { next(2, 14) },
        special("kadinlar\\s+gunu") { next(3, 8) },
        special("anneler\\s+gunu") { nextBy { LocalDate.of(it, 5, 1).with(TemporalAdjusters.dayOfWeekInMonth(2, DayOfWeek.SUNDAY)) } },
        special("babalar\\s+gunu") { nextBy { LocalDate.of(it, 6, 1).with(TemporalAdjusters.dayOfWeekInMonth(3, DayOfWeek.SUNDAY)) } },
        special("ogretmenler\\s+gunu") { next(11, 24) },
        special("zafer\\s+bayrami") { next(8, 30) },
        special("cumhuriyet\\s+bayrami") { next(10, 29) },
        rx("seneye\\s+bugun$R") to { text(today.plusYears(1)) },
        rx("(?:seneye|gelecek\\s+(?:sene|yil))\\s+(\\d{1,2})\\s+($MONTH_NAMES)$R") to { m ->
            runCatching { text(LocalDate.of(today.year + 1, MONTHS.indexOf(m.groupValues[2]) + 1, m.groupValues[1].toInt())) }.getOrNull()
        },
        rx("(\\d{1,2})\\s+($MONTH_NAMES)('?[td][ae]n)(?=\\s+(?:$SHIFT))") to { m ->
            runCatching { text(next(MONTHS.indexOf(m.groupValues[2]) + 1, m.groupValues[1].toInt())) + "'dan" }.getOrNull()
        },
        rx("(?<!sonraki\\s)(?<!onceki\\s)ilk\\s+is\\s+gunu(?:nde)?$R") to { text(workdayFrom(today.plusDays(1), 1)) },
    )

    private fun nextWithDay(day: Int): LocalDate =
        (0L..12L).map { YearMonth.from(today).plusMonths(it) }.first { it.lengthOfMonth() >= day && it.atDay(day) >= today }.atDay(day)

    /** "14.02.2027'dan 2 gun once", "...'dan onceki gun", "...'dan sonraki ilk is gunu" */
    private val dateShifts: List<Pair<Regex, (MatchResult) -> String?>> = listOf(
        rx("$FULL'?(?:s?[iu]n)?(?:[td][ae]n)?\\s+(?:(\\d{1,3})\\s+(gun|hafta)|(bir)\\s+(gun|hafta))\\s+(once|sonra)$R") to { m ->
            val n = m.groupValues[4].ifEmpty { "1" }.toLong() * if ((m.groupValues[5] + m.groupValues[7]) == "hafta") 7 else 1
            shift(m) { it.plusDays(if (m.groupValues[8] == "once") -n else n) }
        },
        rx("$FULL'?[td][ae]n\\s+(onceki|sonraki|ertesi)\\s+(ilk\\s+is\\s+)?gun(?:u)?$R") to { m ->
            shift(m) { d ->
                val back = m.groupValues[4] == "onceki"
                val x = d.plusDays(if (back) -1 else 1)
                if (m.groupValues[5].isEmpty()) x else workdayFrom(x, if (back) -1 else 1)
            }
        },
    )

    private fun shift(m: MatchResult, move: (LocalDate) -> LocalDate): String? {
        val (d, mo, y) = m.destructured
        return runCatching { text(move(LocalDate.of(y.toInt(), mo.toInt(), d.toInt()))) }.getOrNull()
    }

    private fun special(name: String, day: () -> LocalDate): Pair<Regex, (MatchResult) -> String?> =
        rx("$name(?:nde|nda|nden|ndan|ne|na)?$R") to { m -> text(day()) + if (m.value.endsWith("n")) "'dan" else "" }

    private fun date(d: String, m: String, y: String) = "%02d.%02d.%s".format(java.util.Locale.ROOT, d.toInt(), m.toInt(), y)

    private companion object {
        private val compiled = HashMap<String, Regex>()

        /** Kalıplar bir kez derlenir; cümle her tuşta yeniden okunur. */
        fun rx(p: String): Regex = compiled.getOrPut(p) { Regex("$L(?:$p)") }

        const val L = "(?<![\\p{L}\\p{N}.,:/'])"
        const val R = "(?![\\p{L}\\p{N}])"
        const val DAYS = "(?:pazartesi|cumartesi|carsamba|persembe|cuma|sali|pazar)"
        const val MONTH_NAMES = "(?:ocak|subat|mart|nisan|mayis|haziran|temmuz|agustos|eylul|ekim|kasim|aralik)"
        const val MONTH_SHORT = "oca|sub|mar|nis|may|haz|tem|agu|eyl|eki|kas|ara"
        const val DAY_SHORT = "pzt|pts|pzts|sal|crs|car|prs|per|cum|cmt|cts|pzr|paz"
        const val MONTH_OF =
            "((?:gelecek\\s+|onumuzdeki\\s+|obur\\s+|bu\\s+)?ayin|ocagin|subatin|martin|nisanin|mayisin|haziranin|temmuzun|agustosun|eylulun|ekimin|kasimin|araligin)"
        const val FULL = "(\\d{2})\\.(\\d{2})\\.(\\d{4})"
        const val SHIFT = "\\d{1,3}\\s+(?:gun|hafta)|bir\\s+(?:gun|hafta)|onceki|sonraki|ertesi"
        /** Kısaltma ancak arkasından saat geliyorsa gün ya da aydır: "per 15te", "28 ara 13.00" */
        const val TIME_START = "(?:\\d|saat|sabah|ogle|aksam|ikindi|gece)"
        val DAY_SHORTS = mapOf(
            "pzt" to "pazartesi", "pts" to "pazartesi", "pzts" to "pazartesi", "sal" to "sali", "crs" to "carsamba", "car" to "carsamba",
            "prs" to "persembe", "per" to "persembe", "cum" to "cuma", "cmt" to "cumartesi", "cts" to "cumartesi", "pzr" to "pazar", "paz" to "pazar",
        )
        val MONTHS = listOf("ocak", "subat", "mart", "nisan", "mayis", "haziran", "temmuz", "agustos", "eylul", "ekim", "kasim", "aralik")
        val WEEKDAYS = listOf("pazartesi", "sali", "carsamba", "persembe", "cuma", "cumartesi", "pazar")
        /** Tarihi değişmeyen resmî tatiller; dinî bayramlar her yıl kaydığı için yoktur. */
        val HOLIDAYS = setOf(101, 423, 501, 519, 715, 830, 1029)

        val VALUES = listOf(
            "sifir" to 0, "bir" to 1, "iki" to 2, "uc" to 3, "dort" to 4, "dord" to 4, "bes" to 5, "alti" to 6, "yedi" to 7,
            "sekiz" to 8, "dokuz" to 9, "on" to 10, "yirmi" to 20, "otuz" to 30, "kirk" to 40, "elli" to 50, "altmis" to 60,
            "yetmis" to 70, "seksen" to 80, "doksan" to 90, "yuz" to 100,
        )
        val LOCATIVE = setOf("de", "da", "te", "ta", "deki", "daki", "teki", "taki")
        val OF_MONTH = setOf(
            "inde", "unde", "inda", "unda", "sinde", "sinda", "sunda", "ine", "une", "ina", "una", "sine", "sina", "inden", "sinden", "unden",
        )
        val SUFFIXES = LOCATIVE + OF_MONTH + setOf("e", "a", "ye", "ya", "i", "u", "yi", "yu", "den", "dan", "ten", "tan")
        val HALF_WORD = Regex("bucu(k|ga|gu)(ta|tan|taki|lu|luk)?")
        val NOT_SPACE = Regex("\\S+")
        const val ONE = "sifir|bir|iki|uc|dor[td]|bes|alti|yedi|sekiz|dokuz|on|yirmi|otuz|kirk|elli|altmis|yetmis|seksen|doksan|yuz"
        const val NUMBER_WORD = "(?:$ONE)+(?:bucu(?:k|ga|gu)(?:ta|tan|taki)?)?[a-z]{0,5}"
        val NUMBER_WORDS = rx("$NUMBER_WORD(?:\\s+$NUMBER_WORD)*$R")
        val TIME_BEFORE = Regex("(?<!\\p{L})(?:saat|sabah|ogle|oglen|ogleden\\s+sonra|ikindi|aksam|gece|karsi|karsi)\\s+$")
        val MONTH_BEFORE = Regex("$MONTH_OF\\s+$")
        val ONE_UNIT = Regex("^\\s+(?:saat|dakika|dakka|dk|saniye|gun|hafta|ay)(?:e|a|te|de|da|ta|ya)?(?!\\p{L})|^\\s+bucu")
        val PAST_TO_AFTER = Regex("^\\s+(?:bi\\s+)?(?:\\d{1,2}|ceyrek|(?:$ONE)(?:\\s+(?:$ONE))?)\\s+(?:dk\\s+|dakika\\s+)?(?:gec|kala|var)")
        val ABOUT_AFTER = Regex("^\\s+dogru")



        private const val MIN = "(?:dakikk?a|dakkika|dakka|dakk|dkk|dak|dk)"
        private const val COUNT = "(\\d|yarim|ceyrek|bucuk)"
        private const val AFTERWARDS =
            "(?:kadar\\s+sonra|gectikten\\s+sonra|gecince|gecsin|dolunca|bitince|muteakiben|sonrasina|sonrasinda|sonraya|sorna|snra|soora|sonra)"

        /** "2 günde bir 11.00": buradaki "bir" sıklığın parçasıdır. */
        private const val NOT_INTERVAL = "(?<!(?:saatte|dakikada|dakkada|dkda|gunde|haftada)\\s)"

        val SPELLING: List<Pair<Regex, (MatchResult) -> String?>> = listOf(
            Regex("([a-z])\\1{2,}") to { it.groupValues[1] },
            rx("(?:soyle\\s+)?$NOT_INTERVAL(?:bir|bi)\\s+(?=(?:\\d|yarim|ceyrek|on\\s|on\\s?bes|yirmi|iki\\s|uc\\s|bes\\s+dak|bes\\s+dk))") to { "" },
            rx("soyle\\s+(?=(?:$ONE|\\d|yarim))") to { "" },
            rx("(?:tam|duz)\\s+(?=(?:saat\\s+)?(?:\\d|$ONE))") to { "" },
            rx("saat\\s+tam\\s+") to { "saat " },
            rx("bi\\s+(?=(?:saat|dakika|dakka|dk|gun|hafta|ay)(?:e|a|te|de|da|ya)?$R)") to { "bir " },
            // sıra
            rx("sabaha\\s+karsi$R|sabah\\s+erken(?:den)?$R") to { "sabah" },
            rx("ikindi\\s+vakti$R") to { "ikindi" },
            rx("gece\\s+yarisi(ndan)?$R") to { if (it.groupValues[1].isEmpty()) "00.00" else "00.00'dan" },
            rx("ogleden\\s+(?=(?:\\d+|bir|iki|yarim|$ONE)\\s+(?:saat|dakika|dk)\\s+(?:once|sonra))") to { "12.30'dan " },
            // yarımsaat, üç çeyrek saat, iki saat çeyrek
            rx("yarimsaat") to { "yarim saat" },
            rx("uc\\s+ceyrek\\s+saat") to { "45 dakika" },
            Regex("(?<=saat)\\s+ceyrek(?=\\s+sonra)") to { " 15 dakika" },
            // 14;30
            rx("(\\d{1,2});(\\d{2})(?!\\d)") to { "${it.groupValues[1]}.${it.groupValues[2]}" },
            Regex("^(\\d{2}),([0-5]\\d)(?=\\s+\\p{L})") to { "${it.groupValues[1]}.${it.groupValues[2]}" },
        )

        val UNITS: List<Pair<Regex, (MatchResult) -> String?>> = listOf(
            // birimler: 7dksonra, 15 dkya, 1s, 4 sa.
            Regex("$COUNT\\s*$MIN(?=sonra)") to { "${it.groupValues[1]} dakika " },
            Regex("$COUNT\\s*$MIN\\s?'?\\s?y[ae]+$R(?=\\s+kadar$R)") to { "${it.groupValues[1]} dakika icinde" },
            Regex("$COUNT\\s*$MIN\\s?'?\\s?y[ae]+$R(?:\\s+kalmaz$R)?") to { "${it.groupValues[1]} dakika sonra" },
            Regex("$COUNT\\s*$MIN(?![a-z0-9])\\.?") to { "${it.groupValues[1]} dakika" },
            Regex("(\\d)\\s*(?:saniye|sn)\\s?'?\\s?y[ae]$R") to { "${it.groupValues[1]} saniye sonra" },
            Regex("(\\d)s(?=\\s+(?:\\d+\\s+dakika\\s+)?$AFTERWARDS$R)") to { "${it.groupValues[1]} saat" },
            Regex("$COUNT\\s*saat\\s?'?\\s?e$R(?=\\s+kadar$R)") to { "${it.groupValues[1]} saat icinde" },
            Regex("$COUNT\\s*(?:saat|sa)\\s?'?\\s?e$R(?!\\s+(?:bol|cikar|dusur|indir))") to { "${it.groupValues[1]} saat sonra" },
            Regex("$COUNT\\s*(?:saat|sa)(?![a-z0-9])\\.?") to { "${it.groupValues[1]} saat" },
            Regex("(?<=dakika|saat|saniye)\\s+$AFTERWARDS$R") to { " sonra" },
            // 1 hafta 2 gün, bir buçuk hafta, iki güne sabah 9
            rx("(\\d{1,2})\\s+hafta\\s+(\\d{1,2})\\s+gun(?=\\s+sonra)") to { "${it.groupValues[1].toInt() * 7 + it.groupValues[2].toInt()} gun" },
            rx("(\\d{1,2})\\s+bucuk\\s+hafta(?=\\s+sonra)") to { "${Math.round(it.groupValues[1].toInt() * 7 + 3.5)} gun" },
            rx("(\\d{1,3})\\s+(gun|hafta|ay)\\s+sonrasi(?:na)?$R") to { "${it.groupValues[1]} ${it.groupValues[2]} sonra" },
            rx("(\\d{1,3})\\s+(gun|hafta|ay)(?:e|a|ya)$R(?=\\s+(?:$TIME_START|hatirlat|alarm))") to { "${it.groupValues[1]} ${it.groupValues[2]} sonra" },
            // 10-15 dk sonra: sonraki sayı
            rx("\\d{1,2}(?:\\s*[-–]\\s*|\\s+)(\\d{1,2})(?=\\s+(?:dakika|saat)\\s+sonra)") to { it.groupValues[1] },
            rx("(\\d{1,2})\\s?[-–]\\s?\\d{1,2}(?=\\s+(?:gibi|civari|sularinda)$R)") to { it.groupValues[1] },
            rx("(?:her\\s+)?(?:(yarim|ceyrek)|(\\d{1,2})\\s+bucuk)\\s+saatte(?=\\s+(?:bir|bi|1)$R)") to { m ->
                val minutes = when (m.groupValues[1]) { "yarim" -> 30; "ceyrek" -> 15; else -> m.groupValues[2].toInt() * 60 + 30 }
                "$minutes dakikada"
            },
            rx("3\\s+ceyrek\\s+saat") to { "45 dakika" },
            // "yarın 10 da": günden sonra gelen ayrı "da" ektir
            rx("(yarin|bugun|obur\\s+gun|$DAYS)\\s+(\\d{1,2})\\s+(de|da)$R") to { "${it.groupValues[1]} ${it.groupValues[2]}'${it.groupValues[3]}" },
            // günde iki kere 9 ve 21'de; her ayın son günü
            rx("gunde\\s+(?:\\d{1,2}|bir)\\s+(?:kez|kere|defa|sefer)$R") to { "her gun" },
            rx("her\\s+ay(?:in)?\\s+(?:(ilk)|son)\\s+gunu(?:nde)?$R") to { if (it.groupValues[1].isEmpty()) "her ayin 31'i" else "her ayin 1'i" },
            rx("her\\s+ay\\s+(?:(basi)|sonu)(?:nda)?$R") to { if (it.groupValues[1].isEmpty()) "her ayin 31'i" else "her ayin 1'i" },
            // aralık: 45 dk arayla, 6 saatlik periyotla, yarım saatte bi
            Regex("(dakika|saat)\\s+(?:arayla|araliklarla|aralikla|arasiyla)$R") to { if (it.groupValues[1] == "saat") "saatte bir" else "dakikada bir" },
            Regex("(dakika|saat)lik\\s+(?:periyot|ara|aralik)[a-z]*$R") to { if (it.groupValues[1] == "saat") "saatte bir" else "dakikada bir" },
            Regex("$COUNT\\s*${MIN}da$R") to { "${it.groupValues[1]} dakikada" },
            Regex("(?<=saatte|dakikada|gunde|haftada)\\s+bi$R") to { " bir" },
            // saatler
            Regex("(?<=\\d)\\s+bucu(?:k(ta|tan|taki|luk)|(g)[au])$R") to { m ->
                " bucuk'" + (if (m.groupValues[2].isNotEmpty()) "a" else if (m.groupValues[1] == "luk") "ta" else m.groupValues[1])
            },
            Regex("(?<=\\d)(\\s*'?\\s?(?:[iuea]|y[iuea]))\\s+bir?\\s+(?=(?:\\d{1,2}|ceyrek)\\s+(?:gec|kala|var))") to { it.groupValues[1] + " " },
            Regex("(?<=[iuea]\\s)(\\d{1,2})\\s+dakika\\s+(?=(?:gece|kala|var)$R)") to { it.groupValues[1] + " " },
            Regex("(?<=\\d\\s|ceyrek\\s)(gece|kala)(?:ya|ye|da|de)$R") to { it.groupValues[1] },
            Regex("(?<=\\s)(\\d{1,2})\\s+(te|ta)$R") to { "${it.groupValues[1]}'${it.groupValues[2]}" },
            Regex("^(\\d{1,2})\\s+(te|ta)$R") to { "${it.groupValues[1]}'${it.groupValues[2]}" },
        )
    }
}
