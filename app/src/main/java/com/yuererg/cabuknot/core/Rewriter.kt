package com.yuererg.cabuknot.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

/**
 * Aynı şeyin çok sayıdaki söylenişini, çözücünün bildiği tek yazıma çevirir:
 * "on beş dakkaya" -> "15 dakika sonra", "sekiz buçuğa" -> "8 bucuk'a", "aralığın 29unda" -> "29.12.2026".
 *
 * Yalnızca [fold] edilmiş metinle çalışır. Kullanıcının notunu değiştirmez; yer bilgisi [Mapped]'dedir.
 */
class Rewriter(now: LocalDateTime, private val original: String) {
    private val today: LocalDate = now.toLocalDate()
    private val clock = "%02d.%02d".format(java.util.Locale.ROOT, now.hour, now.minute)

    fun rewrite(folded: Mapped): Mapped {
        var m = folded
        for ((pattern, new) in TYPOS) m = m.replace(pattern, new)
        for (pattern in NOT_TIME) m = m.replace(pattern) { hide(it) }
        if (!OTHER_CLOCK.containsMatchIn(m.s)) m = m.replace(THIS_HOUR) { clock + "'de" }
        for ((pattern, new) in SPELLING) m = m.replace(pattern, new)
        m = numbers(m)
        for (pattern in NAMES) m = m.replace(pattern) { hide(it) }
        for ((pattern, new) in UNITS) m = m.replace(pattern, new)
        for ((pattern, new) in TALKED) m = m.replace(pattern, new)
        for ((pattern, new) in dates) m = m.replace(pattern, new)
        repeat(2) { for ((pattern, new) in dateShifts) m = m.replace(pattern, new) }
        m = rightDay(m)
        for ((pattern, new) in DAY_SETS) m = m.replace(pattern, new)
        for ((pattern, new) in CORRECTIONS) m = m.replace(pattern, new)
        // "13.00teki toplantıyı 16.00ya çektik": yeni saat geçerlidir, eskisi notta kalır.
        // "akşam 8 gibi ara babamı, dur 9 olsun"
        OLSUN.find(m.s)?.let { said ->
            val before = m.s.substring(0, said.range.first)
            EARLIER.findAll(before).lastOrNull()?.let { old -> m = m.replace(said.range, "").replace(old.groups[1]!!.range, said.groupValues[1] + said.groupValues[2]) }
        }
        MOVED.find(m.s)?.let { moved ->
            val time = moved.groups[1]!!.range
            m = m.replace(time, moved.groupValues[1].replace(DATIVE_END, "") + "'de $MOVED_MARK")
            val before = m.s.substring(0, time.first)
            TIME_IN_TEXT.findAll(before).toList().asReversed().forEach { m = m.replace(it.range, "#".repeat(it.value.length)) }
        }
        return m
    }

    /**
     * Cümlede birden çok gün geçiyorsa saatin hemen önündeki geçerlidir: "kargo bugün gelmeyecek yarın 11.00de al",
     * "cumartesi pazarı yanındaki fırından pazar 9.30da al". Ötekiler notta kalır.
     */
    private fun rightDay(sentence: Mapped): Mapped {
        var m = sentence
        for (pattern in BACKGROUND_DAY) m = m.replace(pattern) { hide(it) }
        if (REPEATED.containsMatchIn(m.s)) return m
        val near = DAY_AT_CLOCK.findAll(m.s).toList().ifEmpty { DAY_AT_PART.findAll(m.s).toList() }
        if (near.size != 1) return m
        val chosen = near[0].groups[1]!!.range
        for (other in ANY_DAY.findAll(m.s).toList().asReversed()) {
            if (other.range.first <= chosen.last && chosen.first <= other.range.last) continue
            val between = if (other.range.last < chosen.first) m.s.substring(other.range.last + 1, chosen.first) else m.s.substring(chosen.last + 1, other.range.first)
            // "12 mayıs salı", "salı ve perşembe": birlikte okunur.
            if (between.isBlank() || CLOCK_THEN_AND.containsMatchIn(between) || LIST_JOINER.matches(between)) continue
            m = m.replace(other.range, "#".repeat(other.value.length))
        }
        return m
    }

    /** Saat olmadığı belli olan sayıyı çözücüden gizler; notta olduğu gibi kalır. Grup varsa yalnızca grup gizlenir. */
    private fun hide(m: MatchResult): String {
        val part = m.groups.drop(1).firstOrNull { it != null }?.range ?: m.range
        return m.value.replaceRange(part.first - m.range.first, part.last + 1 - m.range.first, "#".repeat(part.last - part.first + 1))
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

    private fun numbers(sentence: Mapped): Mapped {
        var out = sentence
        for (m in NUMBER_WORDS.findAll(sentence.s).toList().asReversed()) {
            val places = NOT_SPACE.findAll(m.value).map { m.range.first + it.range.first..m.range.first + it.range.last }.toList()
            // "ikisinde uçak": "uçak" sayıyla başlasa da sayı değildir; yan yana gerçek sayılar tek tek alınır.
            val runs = mutableListOf<MutableList<IntRange>>()
            var open = false
            for (place in places) {
                val number = word(sentence.s.substring(place)) != null
                if (number && open) runs.last() += place else if (number) runs += mutableListOf(place)
                open = number
            }
            for (run in runs.asReversed()) numbers(sentence, run)?.let { out = out.replace(run.first().first..run.last().last, it) }
        }
        return out
    }

    private fun numbers(sentence: Mapped, places: List<IntRange>): String? {
        val s = sentence.s
        val out = StringBuilder()
        val words = places.map { word(s.substring(it)) ?: return null }
        val before = s.substring(0, places.first().first)
        val after = s.substring(places.last().last + 1)
        var i = 0
        while (i < words.size) {
            var end = i
            // "bir beste": buradaki "bir" sayının başı değildir.
            while (end < words.size - 1 && words[end].run { suffix.isEmpty() && !half && (values != listOf(1) || (end > i && words[end - 1].values.last() in 10..90 && words[end - 1].values.last() % 10 == 0)) }) end++
            val group = words.subList(i, end + 1)
            val last = group.last()
            val values = group.flatMap { it.values }
            if (values.size == 1 && !last.half && !single(values[0], last.suffix, if (i == 0) before else "", if (end == words.size - 1 || words[end].suffix in ABLATIVE) s.substring(places[end].last + 1) else "", sentence.original(places[end]))) {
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
        if (suffix.isEmpty()) return value != 1 || (LIKE_AFTER.containsMatchIn(after) && (before.isBlank() || DAY_LEAD.containsMatchIn(before))) || ONE_UNIT.containsMatchIn(after) || before.endsWith("saat ")
        if (suffix in ABLATIVE) {
            val shift = SHIFT_AFTER.find(after) ?: return timeBefore
            return shift.groupValues[1].isNotEmpty() || (value != 1 && value != 10 && !shift.value.trim().startsWith("sonra"))
        }
        if (suffix in OF_MONTH) return MONTH_BEFORE.containsMatchIn(before) || PART_OF.containsMatchIn(before)
        val past = PAST_TO_AFTER.find(after)
        // "ona 10 var": saat değil, kişi
        if (past != null && past.value.endsWith("var") && (value == 1 || value == 10) && !timeBefore) return false
        if (timeBefore || past != null) return true
        if (suffix in LOCATIVE) {
            if (WAKE_AFTER.containsMatchIn(after)) return true
            if (value == 5) return 'ş' in original.substring(place).lowercase()
            return value != 1 && value != 10
        }
        if (suffix in TO && UNTIL_AFTER.containsMatchIn(after)) return value != 10 || DAY_LEAD.containsMatchIn(before)
        return ABOUT_AFTER.containsMatchIn(after) && (before.isBlank() || DAY_LEAD.containsMatchIn(before) || value != 1 && value != 10)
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
        // "pazartesiden itibaren", "1 şubattan başlayarak": başlangıç günü tek yazıma çevrilir.
        rx("(haftaya\\s+|gelecek\\s+hafta\\s+)?($DAYS)(?:\\s+gunu)?n?[dt][ae]n\\s+$FROM_NOW") to { m ->
            val day = weekday(m.groupValues[2])
            text(if (m.groupValues[1].isNotEmpty()) week(1, day) else today.with(TemporalAdjusters.next(DayOfWeek.of(day + 1)))) + START
        },
        rx("(\\d{1,2})\\s+($MONTH_NAMES)'?[td][ae]n\\s+$FROM_NOW") to { m ->
            runCatching { text(next(MONTHS.indexOf(m.groupValues[2]) + 1, m.groupValues[1].toInt())) + START }.getOrNull()
        },
        rx("(yarin|obur\\s+gun|haftaya|gelecek\\s+hafta|yeni\\s+yil|yilbasi|ay\\s?basi)(?:n?[dt][ae]n|d[ae]n)\\s+$FROM_NOW") to { m ->
            text(when (m.groupValues[1].take(3)) {
                "yar" -> today.plusDays(1)
                "obu" -> today.plusDays(2)
                "yen", "yil" -> next(1, 1)
                "ay ", "ayb" -> YearMonth.from(today).plusMonths(1).atDay(1)
                else -> week(1, 0)
            }) + START
        },
        rx("(?:haftanin\\s+)?(?:tatil\\s+gunleri(?:nde)?|hafta\\s+sonlarinda)$R") to { "hafta sonlari" },
        rx("(?:mesai|is)\\s+gunlerinde$R") to { "hafta ici" },
        rx("her\\s+hafta\\s?basi(?:nda)?$R") to { "her pazartesi" },
        // "yarından sonra", "haftaya yarın", "bir dahaki cuma"
        rx("yarindan\\s+sonra(?:ki\\s+gun)?$R") to { text(today.plusDays(2)) },
        rx("haftaya\\s+(yarin|bugun)$R|(yarin|bugun)\\s+haftaya$R") to { m -> text(today.plusDays(if ("yarin" in m.value) 8 else 7)) },
        rx("bir\\s+dahaki\\s+($DAYS)(?:\\s+gunu)?$R") to { m -> text(today.with(TemporalAdjusters.next(DayOfWeek.of(weekday(m.groupValues[1]) + 1)))) },
        // "mart 14 16.30": ay önce söylenirse ardında saat olmalı
        rx("($MONTH_NAMES)\\s+(\\d{1,2})(?=\\s+(?:saat\\s+)?\\d{1,2}[.:]\\d{2}(?![.\\d]))") to { "${it.groupValues[2]} ${it.groupValues[1]}" },
        rx("(\\d{1,2})\\s+(?:(ocag|araligi?)a|(ekim|kasim|nisan|mayis|haziran|temmuz|agustos|eylul|subat|mart)['’]?[ae])(?=\\s+(?:saat\\s+)?\\d{1,2}[.:]\\d{2}(?![.\\d]))") to { m ->
            m.groupValues[1] + " " + m.groupValues[3].ifEmpty { if (m.groupValues[2][0] == 'o') "ocak" else "aralik" }
        },
        rx("hafta\\s?sonunda$R") to { "hafta sonu" },
        rx("(?:bu\\s+)?haftanin\\s+basinda$R") to { text(week(1, 0)) },
        rx("($DAYS|yarin)\\s+(sabahtan|aksamina|sabahina)$R(?!\\s+(?:aksam|once|sonra|\\d{1,2}'?\\s?y?[ae]$R))") to { "${it.groupValues[1]} ${if (it.groupValues[2] == "aksamina") "aksam" else "sabah"}" },
        rx("yarin\\s+degil\\s+(?=obur)") to { "" },
        rx("obur(?:ku|su)?\\s+gun(?:e|u|ku)?$R") to { "obur gun" },
        rx("(ertesi\\s+gun|bugun)(?:e)$R") to { it.groupValues[1] },
        // 2027-02-14, 31/12/2026, 5.1.27 09.00
        rx("(20\\d{2})[-./](\\d{1,2})[-./](\\d{1,2})$R") to { m -> date(m.groupValues[3], m.groupValues[2], m.groupValues[1]) },
        rx("(\\d{1,2})[-/](\\d{1,2})[-/](20\\d{2})$R") to { m -> date(m.groupValues[1], m.groupValues[2], m.groupValues[3]) },
        rx("(\\d{1,2})[./](\\d{1,2})[./](\\d{2})(?=\\s+$TIME_START)") to { m -> date(m.groupValues[1], m.groupValues[2], "20" + m.groupValues[3]) },
        rx("(20\\d{2})\\s+($MONTH_NAMES)\\s+(\\d{1,2})$R") to { "${it.groupValues[3]} ${it.groupValues[2]} ${it.groupValues[1]}" },
        rx("(\\d{1,2})\\.($ROMAN)\\.(20\\d{2})$R") to { m -> date(m.groupValues[1], "${ROMANS.indexOf(m.groupValues[2]) + 1}", m.groupValues[3]) },
        rx("(20\\d{2})\\s+(\\d{1,2}\\s+$MONTH_NAMES)$R") to { "${it.groupValues[2]} ${it.groupValues[1]}" },
        rx("(\\d{1,2})\\s+($MONTH_SHORT)\\.?(?=\\s+$TIME_START)") to { m ->
            "${m.groupValues[1]} ${MONTHS.first { it.startsWith(m.groupValues[2]) }}"
        },
        rx("($DAY_SHORT)\\.?(?=(?:\\s+|\\s*[-,]\\s*|\\s+ve\\s+)(?:$TIME_START|(?:$DAY_SHORT|$DAYS)$R))") to { m -> DAY_SHORTS.getValue(m.groupValues[1]) },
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
        rx("(\\d{1,2})\\s+hafta\\s+sonra(?:ki)?\\s+($DAYS)$R") to { m -> text(week(m.groupValues[1].toLong(), weekday(m.groupValues[2]))) },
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

    companion object {
        /** "16.00ya çektik" ile bulunan yeni saatin işareti; klavyeden yazılamaz. */
        private val OLSUN = Regex("\\s*,?\\s+(?:(?:dur|yok|hayir|ya\\s+da|dedim\\s+(?:ya|ama))\\s+(?:saat\\s+)?(\\d{1,2}(?:[.:]\\d{2}|\\s+bucuk)?)\\s+olsun|pardon\\s+(?:saat\\s+)?(\\d{1,2}(?:[.:]\\d{2}|\\s+bucuk))(?:\\s?'?[dt][ae])?(?:\\s+olsun)?)(?![a-z0-9])")
        private val EARLIER = Regex("(?<![a-z0-9.,:])(\\d{1,2}(?:[.:]\\d{2}|\\s+bucuk)?)(?='?\\s?(?:[dt][ae]|gibi|civari|dedim)(?![a-z0-9]))")
        const val MOVED_MARK = "\u0001"

        /** Tekrarın başlangıç gününün işareti: "28.12.2026'dan itibaren". */
        const val START = "'dan itibaren"
        const val FROM_NOW = "(?:itibaren|baslayarak|baslayip|beri\\s+degil)(?![\\p{L}\\p{N}])"

        private val compiled = HashMap<String, Regex>()

        /** Kalıplar bir kez derlenir; cümle her tuşta yeniden okunur. */
        fun rx(p: String): Regex = compiled.getOrPut(p) { Regex("$L(?:$p)") }

        const val L = "(?<![\\p{L}\\p{N}.,:/'])"
        const val R = "(?![\\p{L}\\p{N}])"
        const val DAYS = "(?:pazartesi|cumartesi|carsamba|persembe|cuma|sali|pazar)"
        const val MONTH_NAMES = "(?:ocak|subat|mart|nisan|mayis|haziran|temmuz|agustos|eylul|ekim|kasim|aralik)"
        const val MONTH_SHORT = "oca|sub|mar|nis|may|haz|tem|agu|eyl|eki|kas|ara"
        const val ROMAN = "xii|xi|x|ix|viii|vii|vi|v|iv|iii|ii|i"
        val ROMANS = listOf("i", "ii", "iii", "iv", "v", "vi", "vii", "viii", "ix", "x", "xi", "xii")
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
        val ABLATIVE = setOf("den", "dan", "ten", "tan")
        private const val HOW_LONG = "(?:\\d{1,3}|yarim|ceyrek|(?:$ONE)(?:\\s+(?:$ONE))?)(?:\\s+bucuk)?\\s*(?:saat|sa|dakika|dakka|dk|dak)"
        /** "üçten yarım saat sonra", "beşten önce" */
        val SHIFT_AFTER = Regex("^\\s+($HOW_LONG\\s+)?(?:once|evvel|sonra)(?![a-z])")
        private val TO = setOf("e", "a", "ye", "ya")
        /** "ikiye kadar bitir"; "ona kadar say" değil. */
        private const val COUNTING = "(?:say|indir|ogren|cik|dus|carp)[a-z]*$R"
        val UNTIL_AFTER = Regex("^\\s+kadar(?![a-z])(?!\\s+$COUNTING)")
        val WAKE_AFTER = Regex("^\\s+(?:kaldir|uyan|kalk)")
        val LIKE_AFTER = Regex("^\\s+(?:gibi|civari|sularinda)(?![a-z])")
        val DAY_LEAD = Regex("(?:pazartesi|sali|carsamba|persembe|cuma|cumartesi|pazar|yarin|bugun|gunu|ogle|oglen|gece)\\s+$")
        val TIME_BEFORE = Regex("(?<!\\p{L})(?:saat|sabah|ogle|oglen|ogleden\\s+sonra|ikindi|aksam|gece|karsi|karsi)\\s+$")
        val PART_OF = Regex("(?:sabahin|gecenin|aksamin|oglenin|oglen(?:in)?)\\s+$")
        val MONTH_BEFORE = Regex("$MONTH_OF\\s+$")
        val ONE_UNIT = Regex("^\\s+(?:saat|dakika|dakka|dk|saniye|gun|hafta|ay)(?:e|a|te|de|da|ta|ya)?(?!\\p{L})|^\\s+bucu")
        val PAST_TO_AFTER = Regex("^\\s+(?:bi\\s+)?(?:\\d{1,2}|ceyrek|(?:$ONE)(?:\\s+(?:$ONE))?)\\s+(?:dk\\s+|dakika\\s+)?(?:gec|kala|var)")
        val ABOUT_AFTER = Regex("^\\s+dogru")



        private const val MIN = "(?:dakikk?a|dakkika|dakka|dakk|dkk|dak|dk)"
        private const val COUNT = "(\\d|yarim|ceyrek|bucuk)"
        private const val AFTERWARDS =
            "(?:kadar\\s+sonra|gectikten\\s+sonra|gecince|gecsin|dolunca|bitince|muteakiben|sonrasina|sonrasinda|sonraya|sorna|snra|soora|sonra)"

        /** "2 günde bir 11.00": buradaki "bir" sıklığın parçasıdır. */
        private const val NOT_INTERVAL = "(?<!(?:saatte|dakikada|dakkada|dkda|gunde|haftada|gune|haftaya)\\s)"

        const val PARTS = "(?:sabah|ogleden\\s+sonra|ogleyin|oglen|ogle|ikindi|aksamustu|aksamuzeri|aksam|gece)"
        const val CASE = "(?:'?\\s?(?:deki|daki|teki|taki|de|da|te|ta|den|dan|ten|tan|ye|ya|yi|yu|e|a|i|u))?"
        const val CLK = "\\d{1,2}(?:[.:]\\d{2})?(?:\\s+bucuk)?$CASE$R"
        const val CLK_FULL = "\\d{1,2}[.:]\\d{2}$CASE$R"
        val THIS_HOUR = rx("bu\\s+saat(?:te|lerde)$R")
        /** Söz başka bir saatle birlikte geçiyorsa "bu saatte" zaman değildir: "bu saatte açık olmaz yarın 9.15te git" */
        val OTHER_CLOCK = Regex("\\d{1,2}(?:[.:]\\d{2}|'?[dt][ae]$R)")

        private const val ANY_DAY_P = "(?:(?:bu|gelecek|onumuzdeki|haftaya)\\s+(?:hafta\\s+)?)?(?:$DAYS(?:\\s+gunu)?|hafta\\s?sonu|bugun|yarin|obur\\s+gun|haftaya|\\d{1,2}\\s+$MONTH_NAMES|\\d{2}\\.\\d{2}\\.\\d{4})"
        val ANY_DAY = rx("$ANY_DAY_P$R")
        val DAY_AT_CLOCK = rx("($ANY_DAY_P)\\s+(?:$PARTS[iu]?\\s+)?(?:saat\\s+)?(?:$PARTS\\s+)?\\d{1,2}(?:[.:]\\d{2}|\\s+bucuk|'?[dt][ae]$R)")
        val DAY_AT_PART = rx("($ANY_DAY_P)\\s+$PARTS[iu]?$R")
        val CLOCK_THEN_AND = Regex("\\d\\s*(?:'?[dt][ae])?\\s*(?:,|ve)\\s*$")
        val LIST_JOINER = Regex("(?:\\s*,\\s*|\\s+ve\\s+|\\s+)(?:$DAYS(?:\\s*,\\s*|\\s+ve\\s+|\\s+))*|\\s+(?:degil|yerine).*|\\s*[-–]\\s*")
        val REPEATED = rx("(?:her|haric|disinda|gunleri|$DAYS(?:lari|leri))$R")

        /** Olumsuz ya da duyulmuş bir şeyin günü, ardından gelen saatin günü değildir: "müdür yarın izinliymiş 16.00da imzala" */
        private const val NOT_HAPPENING = "(?:[a-z]+(?:mayacak|meyecek|mayacagim|meyecegim|mayacagini|meyecegini|m[iu]yor[a-z]*|maz|mez|maziz|meyiz|emem|amam)|(?:kapali|izinli|yok)(?:ymis|mus|\\s+olacakmis))"
        val BACKGROUND_DAY: List<Regex> = listOf(
            // Cümlede tek gün varsa o, saatin günüdür; ancak başka bir gün de geçiyorsa elenir.
            rx("($ANY_DAY_P)(?=(?:\\s+(?!\\d)[^\\s\\d]+){0,5}?\\s+$NOT_HAPPENING\\s+(?=.*(?:$DAYS|yarin|bugun)$R)(?:.*\\s)?(?:$PARTS\\s+)?\\d{1,2}(?:[.:]\\d{2}|'?[dt][ae]$R))"),
            rx("((?:dun|gecen|evvelsi|onceki)\\s+(?:gun\\s+)?(?:$PARTS|hafta|ay|$DAYS))(?=\\s+[^\\d\\s])"),
            // "21.50de yarınki kıyafetleri ütüle"
            Regex("(?<=\\d\\s?'?[dt][ae]\\s)(?:.{0,40}\\s)?(yarinki)$R"),
            Regex("(?:sekizde|dokuzda|onda|yedide|altida|beste|dortte|ucte)\\s+(yarinki)$R"),
        )

        /** İçinde gün, ay ya da gün bölümü geçen adlar: 15 temmuz köprüsü, cuma pazarı, saat kulesi. */
        val NAMES: List<Regex> = listOf(
            rx("(\\d{1,2}\\s+$MONTH_NAMES)(?=(?:\\s+(?:canakkale|sehitler[i]?|sehitleri|demokrasi|zafer|kadinlar|anadolu|ogretmenler|meslek|imam|hatip|tip|fen))*\\s+" +
                "(?:mahalles|caddes|sokag|bulvar|meydan|park[iu]|lises|okulu|ilkokul|ortaokul|universites|hastanes|koprus|stadyum|anit|otogar|fakultes|kulturs|dugun\\s+salon)[a-z]*)"),
            rx("($DAYS)(?=\\s+(?:pazari(?:n[a-z]*)?|ilces[a-z]*|yaylas[a-z]*|carsi[a-z]*|bey[ea]?|usta(?:ya|yi)?|hanim[a-z]*|hutbes[a-z]*|anneleri[a-z]*|files[a-z]*|arabas[a-z]*|kosu\\s+grub[a-z]*|cantas[a-z]*)$R)"),
            // "nisan ile", "pazar ile": kişi adı
            rx("($DAYS)(?=\\s+ile\\s+(?!$DAYS))"),
            // yanında başka bir gün varsa: pazar kahvaltısı, pazar yürüyüşü
            rx("($DAYS|hafta\\s?sonu|hafta\\s?ici)(?=\\s+(?:kahvalti|yuruyus|keyfi|gezisi)[a-z]*\\s.*(?:$DAYS|yarin|bugun)$R)"),
            rx("(hafta\\s?sonu|hafta\\s?ici)(?=\\s+(?:tarifes|cantas)[a-z]*)"),
            rx("(?<!\\d\\s)(?<!ceyrek\\s)(?<!dakika\\s)(gece\\s+(?:hanim|bey)[a-z]*|(?:gece|sabah|aksam|ikindi)(?=\\s+(?:krem|bez|lamba(?!y)|yuruyus|mesai|gomle|kahves|kahveler|cay[iu]|elbise|vardiya|otobus|tren|gazete|haber|bulten|tarife|program|sefas|atel|plag|surub|maske|mod[ui]|kelebeg|gorus|okulu|lises|sporu|ucus|seans|kusag|nobet|bekci|kulub|sofra)[a-z]*))"),
            rx("(pazara)(?=\\s+(?:in|git|cik|ugra)[a-z]*$R)"),
            rx("(saat)(?=\\s+kules[a-z]*)"),
            rx("(gun)(?=\\s+(?:isig|batim|dogum|sonu)[a-z]*)"),
            rx("(00\\.00)(?=\\s+ekspres)"),
            // "geçen salı saat üçte": yazıyla söylenmiş geçmiş
            rx("(?:dun|gecen|evvelsi|evvelki)((?:\\s+(?:hafta|ay|yil|sene|gun|gece|saat|$DAYS|$PARTS))*\\s+$CLK)"),
        )
        val DATIVE_END = Regex("'?\\s?(?:ye|ya|e|a)$")
        val TIME_IN_TEXT = rx(CLK_FULL)
        val MOVED = rx("(\\d{1,2}(?:[.:]\\d{2})?'?(?:ye|ya|e|a))\\s+(?:cek(?:tik|ti|tiler|elim|ildi|ilmis|mis)|al(?:di|dik|dilar|mis|mislar|indi|inmis|alim)|ertele[a-z]*|kaydir[a-z]*)$R")

        /** Sık yapılan yazım kazaları; yalnızca zaman sözcükleri. */
        private fun typo(right: String, vararg wrong: String): Pair<Regex, (MatchResult) -> String?> =
            rx("(?:${wrong.joinToString("|")})$R") to { right }

        val TYPOS: List<Pair<Regex, (MatchResult) -> String?>> = listOf(
            // bitişik: yarın9da, cuma15.30, 31aralık18.00, 2saatsonra, 9bucukta
            Regex("(?<=\\d)(?=$MONTH_NAMES|bucu[kg]|saat)") to { null },
            rx("(yarin|bugun|saat|her\\s?gun|sabah|aksam|oglen|ogle|gece|ikindi|$DAYS)(\\d)") to { "${it.groupValues[1]} ${it.groupValues[2]}" },
            Regex("(\\d)($MONTH_NAMES)(\\d)?") to { listOf(it.groupValues[1], it.groupValues[2], it.groupValues[3]).filter { x -> x.isNotEmpty() }.joinToString(" ") },
            Regex("(\\d)(bucu[kg])") to { "${it.groupValues[1]} ${it.groupValues[2]}" },
            Regex("(saat|dakika)(?=sonra$R)") to { "${it.groupValues[1]} " },
            // 14..30, 16::45, 15.oo, 14.3o, 17 . 30, 18 : 15
            Regex("(\\d{1,2})[.:]{2,3}(\\d{2})(?!\\d)") to { "${it.groupValues[1]}.${it.groupValues[2]}" },
            Regex("(\\d{1,2})\\s+[.:]\\s+(\\d{2})(?!\\d)") to { "${it.groupValues[1]}.${it.groupValues[2]}" },
            Regex("(\\d{1,2}[.:])(?:oo|([0-5])o)(?![a-z0-9])") to { it.groupValues[1] + if (it.groupValues[2].isEmpty()) "00" else it.groupValues[2] + "0" },
            Regex("(\\d'?[dt])([ae])\\2+$R") to { it.groupValues[1] + it.groupValues[2] },
            // 3pm, 8:15 PM, 15h30, yarın 0830
            rx("(\\d{1,2})(?:[.:](\\d{2}))?\\s?([ap])\\.?m$R\\.?") to { m ->
                val h = m.groupValues[1].toInt()
                if (h !in 1..12) null else "%02d.%s".format(java.util.Locale.ROOT, h % 12 + if (m.groupValues[3] == "p") 12 else 0, m.groupValues[2].ifEmpty { "00" })
            },
            rx("(\\d{1,2})h(\\d{2})$R") to { "${it.groupValues[1]}.${it.groupValues[2]}" },
            rx("(yarin|bugun|$DAYS)\\s+([01]\\d|2[0-3])([0-5][05])(?=$CASE$R)") to { "${it.groupValues[1]} ${it.groupValues[2]}.${it.groupValues[3]}" },
            rx("saat\\s*:\\s*(?=\\d)") to { "saat " },
            rx("(?:tarih|zaman)\\s*:\\s*(?=\\d)") to { "" },
            rx("(\\d{1,2}[.:]\\d{2})\\s+(?:tr\\s+saatiyle|turkiye\\s+saatiyle|tsi|(?:gmt|utc)\\s?\\+\\s?3)$R") to { it.groupValues[1] },
            rx("(yok|degil|hayir|pardon)\\s+(onda|birde)$R") to { "${it.groupValues[1]} ${if (it.groupValues[2] == "onda") "10'da" else "13.00'te"}" },
            // sesle yazım: "16 20 de", "saat 9 00 da", "sekiz de"
            Regex("(?<![\\d.,:/])(?<!\\d\\s)([01]?\\d|2[0-3])\\s+([0-5]\\d)(?=\\s?'?(?:de|da|te|ta)$R)") to { "${it.groupValues[1]}.${it.groupValues[2]}" },
            rx("(?<!\\d\\s)(?<!(?:on|ceyrek|yirmi|bes)\\s)(saat|$PARTS)\\s+((?:$ONE)(?:\\s+(?:$ONE))?)\\s+(de|da|te|ta)$R") to { "${it.groupValues[1]} ${it.groupValues[2]}${it.groupValues[3]}" },
            rx("(sabah|aksam|ikindi|oglen|ogle)\\s+(?:de|da)$R(?=\\s+[a-z])") to { it.groupValues[1] },
            rx("yedi\\s+yirmi\\s+dort$R|7/24$R|7\\s+24$R") to { "gece gunduz" },
            Regex("gece\\s+yarisi(?=\\s+(?:da|dahil)$R.*(?:saatte|dakikada|arayla))") to { "gece" },
            rx("eee*\\s+") to { "" },
            typo("yarin", "yairn", "yarinn", "yrin", "yarni", "yarrin", "yrn", "yarn"),
            typo("bugun", "bugn", "bugnu", "bgun", "bgn", "bugunn"),
            typo("sabah", "sbh", "sabh", "sbah", "sbaah", "sabahh", "saabh"),
            typo("aksam", "aksma", "aksm", "askam", "aksamm", "akasm"),
            typo("gece", "geece", "gecee", "gce"),
            typo("oglen", "ogln", "oglenn"),
            typo("ikindi", "ikndi", "ikinci\\s+vakti"),
            typo("aksamustu", "aksam\\s+ustu"),
            typo("aksamuzeri", "aksam\\s+uzeri"),
            typo("her", "hr", "herr"),
            typo("her gun", "hergn", "hergunn", "her\\s+gn"),
            typo("hafta ici", "hfta\\s?ici", "hafat\\s?ici", "haftici", "is\\s+gunleri", "mesai\\s+gunleri"),
            typo("hafta sonlari", "haftsonlari", "hfta\\s?sonlari", "haftasonlari"),
            typo("pazartesi", "pzrtesi", "pazrtesi", "pazartsi", "pazartes", "pazarteis", "pztesi"),
            typo("carsamba", "crsmba", "carsmba", "crsamba", "carsanba", "carsambaa"),
            typo("persembe", "prsmbe", "persmbe", "prsembe", "persenbe"),
            typo("cumartesi", "cmrtesi", "cumrtesi", "cumartsi", "cmartesi"),
            typo("hatirlat", "htrlat", "hatrlat", "hatirlt"),
            typo("alarm", "alrm", "alram", "alarim"),
            typo("gerek", "grk"),
            Regex("(\\d|bir|bi|yarim|ceyrek)(\\s?)(?:sat|satt|saaat)(?=(?:te|e)?$R)") to { it.groupValues[1] + it.groupValues[2] + "saat" },
            rx("satt(?=\\s+\\d)") to { "saat" },
            Regex("dak(?:kiay|kiy|iay|kaiy)a$R") to { "dakikaya" },
            Regex("(?<=[a-z])iomus$R") to { "iyormus" },
        )

        private const val NUM_ANY = "\\d+(?:[.,:/]\\d+)*"
        /** Saat sanılabilecek ama fiyat, ölçü, adres, telefon, sürüm ya da geçmiş olan sayılar. */
        val NOT_TIME: List<Regex> = listOf(
            // ölçü, fiyat farkı
            rx("($NUM_ANY)(?=\\s*x\\s*\\d)"),
            rx("x\\s*($NUM_ANY)"),
            rx("($NUM_ANY)(?=\\s+yerine\\s+$NUM_ANY\\s?(?:tl|₺|lira|dolar|euro)$R)"),
            rx("(\\S+\\s+bucukluk)(?=\\s+(?:kola|su|ayran|gazoz|soda|pet|sise|damacana)$R)"),
            // telefon, ip, plaka, süre kodu
            Regex("(?<!\\d)0\\d{3}\\s?\\d{3}\\s?\\d{2}\\s?\\d{2}(?!\\d)"),
            Regex("(?<![\\d.])\\d{1,3}(?:\\.\\d{1,3}){3}(?![\\d.])"),
            rx("(\\d{2}\\s+[a-z]{1,3}\\s+\\d{2,5})(?=\\s+plaka)"),
            Regex("(?<!\\d)\\d{1,2}:\\d{2}(?::\\d{2}|\\.\\d{1,2})(?!\\d)"),
            // sayı + birim
            rx("($NUM_ANY)(?=\\s?(?:tl|₺|\\$|€|lira|kurus|usd|euro|eur|dolar|kilo|gram|santim|milimetre|metre|litre|derece|puan|punto|numara|bardak|su\\s+barda|yemek\\s+kasi|cay\\s+kasi|" +
                "nolu|kisi|adet|tane|sayfa|milyon)[a-z]{0,8}$R)"),
            rx("($NUM_ANY)(?=\\s?(?:kg|gr|mg|ml|cm|mm|m2|km|lt|inc|ghz|gb|mb|mah|btu|hpa|ph|km/s|dk/s|bin)$R)"),
            rx("(\\d{1,2}[.:]\\d{2})(?=\\s+(?:surum|guncelleme|maddes|numaras|olarak|skor)[a-z]*)"),
            rx("(?:capi|eni|boyu|orani?[a-z]*)\\s+($NUM_ANY)"),
            rx("($NUM_ANY\\s+yerine\\s+$NUM_ANY)(?=\\s+olarak)"),
            // ad + sayı
            rx("(?:no|sayfa|madde|bolum|oda|daire|kat|peron|koltuk|vagon|port)\\s*:?\\s*(\\d+(?:/\\d+)*)(?![.:]?\\d)$R"),
            rx("(?:fiyati?|ucreti?|surum[a-z]*|versiyon|python|android|ios|windows|olcegi|deterjani|" +
                "orani?|degeri|ortalamasi|kuru|skoru?|sag|sol|frekansi|toplam|tutar[a-z]*|net|suresi|recetesi|(?<![\\d#]\\s)(?:tl|lira|dolar|euro))\\s*:?\\s*" +
                "($NUM_ANY(?:'?[a-z]{1,5})?(?:\\s+(?:ve|ile|-)\\s+$NUM_ANY)?)$R"),
            // sayı + ne olduğu
            rx("(\\d{1,2}[.:]\\d{2}(?:\\s+(?:ile|ve|-)\\s+\\d{1,2}[.:]\\d{2})?)(?=\\s+(?:kism[a-z]*|dakikasi[a-z]*|saniye[a-z]*|arasindaki|sayili|oraninda|seviyesi[a-z]*|" +
                "suruyor|surer|eninde|boyunda|alarmini|alarminin|suyla|cizim|gno)$R)"),
            rx("(\\d{1,2}[./]\\d{1,2}[./]\\d{4})(?=\\s+(?:tarihli|tarihinde|dogumlu|dogum))"),
            // şifre, puan, ölçü, adres: ekle söylenmeyen ("14.55te" olmayan) sayı, adın değeridir
            rx("(?:sifre|parola|pin|kod|kilidi?|puan|not(?:u|um|umuz)|skor|derece(?:m|miz)|tansiyon|nabiz|ates|seker|kolesterol|hemoglobin|(?:vitamin|tahlil)[a-z]*\\s+(?:deger|sonuc)[a-z]*\\s+[a-z]+|deger|olcu(?!m)|genislig|derinlig|yukseklig|uzunlug|" +
                "eni|boyu(?!nca)|cap|ekran|monitor|oran|numara|vagon|koltuk|sure(?=\\s+\\d)|ayet|madde|surum|versiyon|firmware|fiyat|ucret|bedeli|tutar)[a-z]*" +
                "(?:\\s+(?!(?:saat|$TASK_VERBS)$R|(?:toplanti|randevu|sunum|egitim|kontrol|ders|sinav|degisim|guncelleme|bakim|olcum|gorusme)[a-z]*$R|[a-z]+m[ae]s[iu]$R)[a-z]+){0,2}?\\s*:?\\s+(\\d{1,2}[.:][0-5]\\d(?!\\s+saat)(?:\\s+(?:ve|ile|degil)\\s+[\\d.:]+)?)(?=$R(?!\\s?'?(?:[dt][ae]|y?[ae]|gibi)$R))(?!.*\\d{1,2}[.:]\\d{2}'?[dt][ae]$R)"),
            // "blok b daire 14.05": sonda kalan sayı
            rx("(?:blok|daire|kat|no|adres[a-z]*|bilet[a-z]*|kilosu|hat|suresi)(?:\\s+(?!$TASK_VERBS$R)[a-z]+){0,2}\\s+(\\d{1,2}[.:]\\d{2})(?=\\s*[.!]*$)"),
            rx("(\\d{1,2}[.:]\\d{2})(?=\\s+(?:inc|lts|mmol|plakali|uzerinden|numarali|santim|metre|cm|mm|(?:sokak|cadde)(?=\\s*$|\\s+(?:no|numara|kat|daire)$R)|tuttu|oldu(?!\\s+mu)|olmus|cikti|yazdi|kapida)$R)"),
            // geçmişe bağlı saatler: dün 14.00te, geçen salı 11.30da, az önce 09.45te, 09.00dan beri
            rx("(?:dun|gecen|evvelsi|evvelki|az\\s+once|demin)((?:\\s+(?:hafta|ay|yil|sene|gun|gece|saat|$DAYS(?:lari|leri)?|$PARTS))*\\s+$CLK(?:\\s+(?:gibi|sularinda))?)"),
            rx("(\\d{1,2}(?:[.:]\\d{2})?'?(?:den|dan|ten|tan))(?=\\s+beri$R)"),
            // "9.00da içtim 15.00te tekrar iç"
            rx("(\\d{1,2}[.:]\\d{2}'?[dt][ae])(?=\\s+[a-z]{2,}[dt][iu][mk]\\s.*\\d{1,2}[.:]\\d{2}'?[dt][ae]$R)"),
            // "banka 17.00de kapanıyor 16.15te git": sonraki saat asıl olandır
            rx("(\\d{1,2}[.:]\\d{2}'?[dt][ae])(?=\\s+(?:kapaniyor|bitiyor|basliyor)[a-z]*\\s(?!.*(?:bitiyor|bitecek|sona\\s+er)).*\\d{1,2}[.:]\\d{2}'?[dt][ae]$R)"),
        )

        /** Saatten sonra gelirse onun saat değil miktar olduğunu gösterenler: "üç buçuk kilo", "4 30 ölçüsünde" */
        private const val MEASURE = "(?:kilo|kg|gram|gr$R|litre|lt$R|metre|cm$R|mm$R|santim|milim|porsiyon|numara|lira|tl$R|kurus|dolar|euro|adet|tane|paket|kisi|dilim|sayfa|yas|beden|ayar$R|vites|derece|" +
            "puan|inc|ton$R|bardak|kasik|dakika|saat|saniye|gun$R|gunluk|hafta|ay$R|aylik|yil|motor|yag|celik|skor|kod|olcu|oran|oda|kat$R|daire|katli|kapasite|bin$R|milyon|yuz$R|degil|x$R|" +
            "gecti|gecm|var$R|hisse|cesit|tur$R|cift|sise|kasa|koli|kutu|parca|takim|duzine)"
        private const val LEAD = "(?:^|(?<=(?:$DAYS|yarin|bugun|gunu|haftaya|sabah|oglen|ogle|aksam|gece)\\s))"
        private const val FROM_CLOCK = "(?:saat\\s+)?(\\d{1,2})(?:[.:](\\d{2})|\\s+(bucuk))?"
        private const val LONG_WAY = "((?:\\d{1,3}|yarim|ceyrek)(?:\\s+bucuk)?\\s*(?:saat|dakika)(?:\\s+\\d{1,2}\\s*dakika)?)"
        private fun from(m: MatchResult) = "saat " + m.groupValues[1] + (if (m.groupValues[2].isNotEmpty()) "." + m.groupValues[2] else if (m.groupValues[3].isNotEmpty()) ".30" else "") + "'ten "

        /** Konuşurken eksiz ya da dolaylı söylenen saatler. */
        val TALKED: List<Pair<Regex, (MatchResult) -> String?>> = listOf(
            // 17.00'den önce, 5'ten 10 dk önce, 17.30'un yarım saat öncesine, 16.00 öncesine
            rx("$FROM_CLOCK\\s?'?[dt][ae]n\\s+(?:$LONG_WAY\\s+)?(?:once|evvel)(?:s[iu](?:n[ae]|nd[ae])?)?$R(?!\\s+davran)") to { from(it) + it.groupValues[4].ifEmpty { "30 dakika" } + " once" },
            rx("$FROM_CLOCK\\s?'?[dt][ae]n\\s+$LONG_WAY\\s+sonra(?:s[iu](?:n[ae]|nd[ae])?)?$R") to { from(it) + it.groupValues[4] + " sonra" },
            rx("$FROM_CLOCK\\s?'?(?:n?[iu]n)?\\s+(?:$LONG_WAY\\s+)?(once|sonra)s[iu](?:n[ae]|nd[ae])?$R") to { from(it) + it.groupValues[4].ifEmpty { "30 dakika" } + " " + it.groupValues[5] },
            rx("(?:saat\\s+)?(\\d{1,2})[.:](\\d{2})()\\s+(?:olmadan|gelmeden|bulmadan)$R(?:\\s+once$R)?") to { from(it) + "30 dakika once" },
            rx("saat\\s+(\\d{1,2})()(?:\\s+(bucuk))?\\s+(?:olmadan|gelmeden|bulmadan)$R(?:\\s+once$R)?") to { from(it) + "30 dakika once" },
            rx("(?:saat\\s+)?(\\d{1,2})'?\\s?(?:y?[ae])(?=\\s+kadar$R(?!\\s+$COUNTING))") to { "saat ${it.groupValues[1]}'e" },
            // "iki üç arası"
            rx("(\\d{1,2})\\s+(\\d{1,2})(?=\\s+aras(?:i|inda)$R)") to { m -> if (m.groupValues[2].toInt() != m.groupValues[1].toInt() + 1) null else "${m.groupValues[1]}-${m.groupValues[2]}" },
            // "yarın beş buçuk berber", "dört otuz eczane", "3 15 bankaya uğra"
            Regex("$LEAD(\\d{1,2})\\s+bucuk(?=\\s*$|\\s+(?!$MEASURE)[a-z])(?!\\s+[a-z]+(?:[dt][iu][mk]?|m[iu]s)$R)") to { m -> if (m.groupValues[1].toInt() > 23) null else "saat ${m.groupValues[1]} bucuk" },
            Regex("$LEAD(\\d{1,2})\\s+([0-5][05])(?=\\s*$|\\s+(?!$MEASURE)[a-z])(?!\\s+(?:\\S+\\s+)?(?:$MEASURE))") to { m -> if (m.groupValues[1].toInt() > 23) null else "${m.groupValues[1]}.${m.groupValues[2]}" },
        )

        private const val DAY_LIST = "(?:$DAYS|hafta\\s?sonu)(?:(?:\\s*,\\s*|\\s+ve\\s+|\\s+)(?:$DAYS))*"
        private fun mask(names: String): Int = if (names.startsWith("hafta")) Repeat.WEEKEND
            else Regex(DAYS).findAll(names).sumOf { 1 shl WEEKDAYS.indexOf(it.value) }

        /** Gün kümeleri "gunset31" biçimine çevrilir; sayı [Repeat.days] ile aynıdır. */
        val DAY_SETS: List<Pair<Regex, (MatchResult) -> String?>> = listOf(
            rx("(?:(hafta\\s?ici|her\\s?gun)\\s+)?($DAY_LIST)(?:\\s+(?:gunleri|gunu))?\\s+(?:haric(?:inde)?|disinda)$R(?:\\s+(her\\s?gun|hafta\\s?ici(?:\\s+her\\s?gun)?|her(?=\\s+$PARTS))$R)?") to { m ->
                val base = if ((m.groupValues[1] + m.groupValues[3]).contains("ici")) Repeat.WORKDAYS else Repeat.EVERY_DAY
                val left = base and mask(m.groupValues[2]).inv()
                if (left == 0) null else "gunset$left"
            },
            rx("($DAYS)(?:[td][ae]n\\s+|\\s*[-–]\\s*)($DAYS)(?:ye|ya|a|e)?(?:\\s+arasi)?$R(?:\\s+her\\s?gun$R)?") to { m ->
                val from = WEEKDAYS.indexOf(m.groupValues[1])
                val to = WEEKDAYS.indexOf(m.groupValues[2])
                if (from == to) null else "gunset" + (0..6).filter { (it - from + 7) % 7 <= (to - from + 7) % 7 }.sumOf { 1 shl it }
            },
            rx("hafta\\s?sonu(?=\\s+$PARTS(?:lari|leri)$R)") to { "hafta sonlari" },
            rx("($DAYS(?:(?:\\s*,\\s*|\\s+ve\\s+|\\s+)$DAYS)*)\\s+($PARTS)(?:lari|leri)$R") to { "her ${it.groupValues[1]} ${it.groupValues[2]}" },
            rx("(?<!\\d\\s)haftada\\s+(?:bir|1)\\s+(?=$DAYS)") to { "her " },
            rx("haftada\\s+\\d\\s+(?:gun|kez|kere|defa)\\s+(?=$DAYS)") to { "" },
            rx("her\\s+($PARTS\\s+$CLK)\\s+(?:ve\\s+)?her\\s+(?=$PARTS)") to { "her gun ${it.groupValues[1]} " },
            rx("hem\\s+($CLK)\\s+hem\\s+(?=\\d|$PARTS)") to { "${it.groupValues[1]} ve " },
        )

        private const val NOT = "\\s+(?:degil(?:\\s+de)?|yerine|yok\\s+pardon|(?:ay\\s+)?pardon|hayir|yok)\\s+"
        private const val LONG = "(?:\\d+|yarim|ceyrek)(?:\\s+bucuk)?\\s+(?:saat|dakika|gun|hafta)"
        /** "14.00 değil 15.30da": vazgeçilen zaman atılır. */
        val CORRECTIONS: List<Pair<Regex, (MatchResult) -> String?>> = listOf(
            rx("(?:$DAYS|yarin|bugun)(?:\\s+gunu)?\\s+(?:saat\\s+)?$CLK$NOT(?=(?:$DAYS|yarin|obur))") to { "" },
            rx("(?:bu\\s+)?$PARTS\\s+$CLK$NOT(?=(?:bu\\s+|yarin\\s+)?$PARTS)") to { "" },
            rx("(?:saat\\s+)?$CLK$NOT(?=(?:saat\\s+)?\\d{1,2}(?:[.:]\\d{2}|$CASE$R))") to { "" },
            rx("(?:her\\s+)?(?:$DAYS|yarin|bugun)(?:\\s+gunu)?$NOT(?=(?:her\\s+)?(?:$DAYS|yarin|obur))") to { "" },
            rx("(?:\\d{1,2}\\s+$MONTH_NAMES|\\d{2}\\.\\d{2}\\.\\d{4})(?:'?[dt][ae])?$NOT(?=\\d{1,2}\\s+$MONTH_NAMES)") to { "" },
            rx("(?:bu\\s+|(yarin\\s+))?$PARTS$NOT(?=(bu\\s+|yarin\\s+)?$PARTS)") to { if (it.groupValues[2].isEmpty()) it.groupValues[1] else "" },
            rx("hafta\\s?(?:sonu|ici)$NOT(?=hafta)") to { "" },
            rx("$LONG(?:te|de|da)\\s+bir$NOT(?=$LONG(?:te|de|da)\\s+bir)") to { "" },
            rx("$LONG(?:\\s+sonra)?$NOT(?=$LONG\\s+sonra)|$LONG\\s+sonra$NOT(?=yarin|bugun|$DAYS)") to { "" },
        )

        val SPELLING: List<Pair<Regex, (MatchResult) -> String?>> = listOf(
            Regex("([a-z])\\1{2,}") to { it.groupValues[1] },
            rx("(?:soyle\\s+)?$NOT_INTERVAL(?<!(?:on|yirmi)\\s)(?:bir|bi)\\s+(?=(?:\\d|yarim|ceyrek|on\\s|on\\s?bes|yirmi|iki\\s|uc\\s|bes\\s+dak|bes\\s+dk))") to { "" },
            rx("(?:^|(?<=(?:yarin|bugun|sabah|aksam|oglen)\\s))soyle\\s+(?=(?:$ONE|\\d|yarim))") to { "" },
            rx("(?:tam|duz)\\s+(?=(?:saat\\s+)?(?:\\d|$ONE))") to { "" },
            rx("saat\\s+tam\\s+") to { "saat " },
            rx("bi\\s+(?=(?:saat|dakika|dakka|dk|gun|hafta|ay)(?:e|a|te|de|da|ya)?$R)") to { "bir " },
            // sıra
            rx("sabaha\\s+karsi$R|sabah\\s+erken(?:den)?$R") to { "sabah" },
            rx("ikindi\\s+vakti$R") to { "ikindileyin" },
            rx("sabahin\\s+korunde$R") to { "sabah" },
            rx("(?:su\\s+andan|simdiden)\\s+itibaren$R\\s*") to { "" },
            rx("ogleye(?=\\s+(?:\\d|ceyrek|(?:$ONE))\\S*\\s+(?:kala|var))") to { "12'ye" },
            rx("ogleyi(?=\\s+(?:\\d|ceyrek|(?:$ONE))\\S*\\s+gec)") to { "12'yi" },
            rx("gece\\s+yarisina(?=\\s+\\S+(?:\\s+\\S+)?\\s+(?:kala|var))") to { "gece 12'ye" },
            rx("gece\\s+yarisini(?=\\s+\\S+(?:\\s+\\S+)?\\s+gec)") to { "gece 12'yi" },
            rx("her\\s+gece\\s+yarisi$R") to { "her gun 00.00" },
            rx("yarim\\s+gun(?=\\s+sonra)") to { "12 saat" },
            rx("gunasiri$R|(?:1|bir)\\s+gun\\s+ar[a]yla$R") to { "gun asiri" },
            rx("(\\S+)\\s+gun\\s+arayla$R") to { "${it.groupValues[1]} gunde bir" },
            rx("(\\S+)\\s+(gun|hafta)(?:e|ya)\\s+bir$R") to { "${it.groupValues[1]} ${it.groupValues[2]}${if (it.groupValues[2] == "gun") "de" else "da"} bir" },
            rx("(yarimsar|birer|ikiser|ucer|dorder|beser|altisar|sekizer|onar)(?=\\s+(?:saat|dakika|dk|gun))") to { SHARES.getValue(it.groupValues[1]) },
            rx("(?<!(?:\\d|iki|uc|dort|bes|alti|yedi|sekiz|dokuz|on|yirmi|otuz|her)\\s)gunde\\s+(?:bir|1)(?:\\s+(?:kez|kere|defa))?(?=\\s+(?:saat\\s+)?\\d{1,2}[.:]\\d{2})|her\\s+allahin\\s+gunu$R") to { "her gun" },
            rx("(?:butun|tum)\\s+hafta(?:\\s+boyunca)?(?=\\s+(?:saat\\s+)?\\d{1,2}[.:]\\d{2})") to { "her gun" },
            rx("hafta\\s?icleri(?:nde)?$R") to { "hafta ici her gun" },
            rx("her\\s+haftanin\\s+($DAYS)(?:s?[iu])(?:\\s+gunu)?$R") to { "her ${it.groupValues[1]}" },
            rx("her\\s+(\\d{1,2}|iki|uc|dort|bes|alti|sekiz|yarim|bir\\s+bucuk|iki\\s+bucuk)\\s+(saat|dakika|dk)(?:te|da|de)$R(?!\\s+bir$R)") to { "${it.groupValues[1]} ${if (it.groupValues[2] == "saat") "saatte" else "dakikada"} bir" },
            rx("(\\d{1,2}|iki|uc|dort|bes|alti|sekiz)\\s+saat\\s+ara\\s+ile$R") to { "${it.groupValues[1]} saatte bir" },
            rx("(\\d{1,3}|yarim|bir|iki|uc|on|on\\s+bes|yirmi|otuz)\\s+(dakika|dk|saat)(?:lik)?\\s+(?:alarm|sayac|zamanlayici|kronometre)\\s+(?:kur|baslat|ayarla)$R") to { "${it.groupValues[1]} ${it.groupValues[2]} sonra alarm kur" },
            rx("(\\d{1,2}|bir|iki|uc|yarim)\\s+(saat|dakika)(?:in|nin)\\s+sonunda$R|yarim\\s+saat(?:cik|\\s+falan)\\s+sonra$R") to { m -> if (m.groupValues[1].isEmpty()) "yarim saat sonra" else "${m.groupValues[1]} ${m.groupValues[2]} sonra" },
            rx("gunluk\\s+(?=(?:saat\\s+)?\\d{1,2}[.:]\\d{2})") to { "her gun " },
            rx("(?:ayda(?:\\s+(?:bir|1))?|aylik)\\s+(?=\\d{1,2}'?s?[iu]nd[ae])") to { "her ayin " },
            rx("ayin\\s+(\\d{1,2})'?(?:lari|leri)$R") to { "her ayin ${it.groupValues[1]}'i" },
            rx("her\\s+ayin\\s+ortasi(?:nda)?$R") to { "her ayin 15'i" },
            // 2.30 saatte bir, 2:30 saat sonra, 2 saat 30 dakikada bir
            rx("(\\d{1,2})[.:](?!25)([0-5]\\d)\\s*saat(te|\\s+arayla|lik)(?=$R)") to { "${it.groupValues[1].toInt() * 60 + it.groupValues[2].toInt()} dakika${if (it.groupValues[3] == "te") "da" else it.groupValues[3]}" },
            rx("(\\d{1,2})[.:](?!25)([0-5]\\d)\\s*saat(?=\\s+(?:sonra|once|icinde|gec|dol))") to { "${it.groupValues[1]} saat ${it.groupValues[2]} dakika" },
            rx("(\\d{1,2})[.:](?!25)([0-5]\\d)\\s*saat'?e$R") to { "${it.groupValues[1]} saat ${it.groupValues[2]} dakika sonra" },
            rx("gece\\s+yarisi(ndan)?$R") to { if (it.groupValues[1].isEmpty()) "00.00" else "00.00'dan" },
            rx("ogleden\\s+(?=(?:\\d+|bir|iki|yarim|$ONE)\\s+(?:saat|dakika|dk)\\s+(?:once|sonra))") to { "12.30'dan " },
            // yarımsaat, üç çeyrek saat, iki saat çeyrek
            rx("yarimsaat") to { "yarim saat" },
            rx("uc\\s+ceyrek\\s+saatte(?=\\s+bir)") to { "45 dakikada" },
            rx("uc\\s+ceyrek\\s+saat") to { "45 dakika" },
            Regex("(?<=saat)\\s+ceyrek(?=\\s+sonra)") to { " 15 dakika" },
            // 14;30
            rx("(\\d{1,2});(\\d{2})(?!\\d)") to { "${it.groupValues[1]}.${it.groupValues[2]}" },
            Regex("^(\\d{2}),([0-5]\\d)(?=\\s+\\p{L})") to { "${it.groupValues[1]}.${it.groupValues[2]}" },
        )

        private val SHARES = mapOf(
            "yarimsar" to "yarim", "birer" to "1", "ikiser" to "2", "ucer" to "3", "dorder" to "4", "beser" to "5", "altisar" to "6",
            "sekizer" to "8", "onar" to "10",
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
            rx("(\\d{1,2})\\s+bucuk\\s+saat(?=\\s+(?:arayla|aralikl))") to { "${it.groupValues[1].toInt() * 60 + 30} dakika" },
            // aralık: 45 dk arayla, 6 saatlik periyotla, yarım saatte bi
            Regex("(dakika|saat)\\s+(?:arayla|araliklarla|aralikla|arasiyla)$R") to { if (it.groupValues[1] == "saat") "saatte bir" else "dakikada bir" },
            Regex("(dakika|saat)lik\\s+(?:periyot|ara|aralik)[a-z]*$R") to { if (it.groupValues[1] == "saat") "saatte bir" else "dakikada bir" },
            Regex("$COUNT\\s*$MIN\\s?'?\\s?da$R(?=\\s+(?:bir|bi|1)$R)") to { "${it.groupValues[1]} dakikada" },
            Regex("(?<=saatte|dakikada|gunde|haftada)\\s+bi$R") to { " bir" },
            // sabahın 8'inde
            rx("(sabah|gece|aksam|ogle)(?:n?in)\\s+(\\d{1,2})'?s?[iu]nd[ae]$R") to { "${it.groupValues[1]} ${it.groupValues[2]}'de" },
            // 2 saat 30 dakikada bir
            rx("(\\d{1,2})\\s+saat\\s+(\\d{1,2})\\s+dakikada(?=\\s+(?:bir|1)$R)") to { "${it.groupValues[1].toInt() * 60 + it.groupValues[2].toInt()} dakikada" },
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
