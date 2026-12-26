package com.yuererg.cabuknot.core

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * Alarmın cümledeki başka bir andan hesaplandığı durumlar: "9da içtim, 8 saat sonra", "13te bitiyor, bitince 20 dk sonra",
 * "duruşma 8 ocakta, 1 hafta önce 3te", "15.00te orada olmam lazım, yol 40 dk". Emin değilse null döner, cümle eski yoldan okunur.
 *
 * @param read Tek bir cümle parçasını her zamanki yoldan okur.
 */
internal class Offsets private constructor(
    private val text: String, private val now: LocalDateTime, private val zone: ZoneId, private val read: (String) -> Entry?,
) {
    private val f = fold(text)

    private fun solve(): List<Entry>? {
        if (OFF.containsMatchIn(f)) return null
        return bedtime() ?: sequence() ?: countdown() ?: fromPast() ?: fromEnd() ?: arrival() ?: thisEvening() ?: fromDate()
    }

    // ---------------- Ortak ----------------

    private fun ms(at: LocalDateTime) = at.atZone(zone).toInstant().toEpochMilli()
    private fun local(ms: Long) = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), zone)

    private fun at(at: LocalDateTime, note: String = text) =
        if (at <= now) Entry(Kind.TODO, text, hint = "Bu saat geçti, alarm kurulmayacak") else Entry(Kind.ALARM, note, ms(at))

    private fun count(s: String): Double = s.replace(',', '.').toDoubleOrNull()
        ?: s.split(SPACE).sumOf { WORDS[it] ?: 0.0 }

    /** "1 saat 45 dk", "yarım saat", "çeyrek saat", "iki buçuk saat" -> dakika */
    private fun minutes(duration: String): Long = PIECE.findAll(duration).sumOf {
        val (n, half, unit) = it.destructured
        Math.round((count(n) + if (half.isNotEmpty()) 0.5 else 0.0) * if (unit.startsWith("s")) 60 else 1)
    }

    /** Cümlede yazılan gün sözü; saat onunla birlikte okunur. */
    private fun dayWords() = DAY.find(f)?.value?.let { "$it " }.orEmpty()

    /** Saat sözünü her zamanki kurallarla okur: "4te" öğleden sonradır, "yarın 8de" sabahtır. */
    private fun clockAt(clock: String, day: String = dayWords()): LocalDateTime? =
        read("$day$clock ara")?.takeIf { it.kind == Kind.ALARM }?.let { local(it.alarmAt) }

    // ---------------- "6 saat uyuyayım, 8de kalkacağım, kaçta yatayım" ----------------

    private fun bedtime(): List<Entry>? {
        if (!BEDTIME.containsMatchIn(f)) return null
        val clock = CLOCK.findAll(f).singleOrNull() ?: return null
        val sleep = DURATION.findAll(f).singleOrNull() ?: return null
        val wake = clockAt(clock.value) ?: return null
        return listOf(at(wake.minusMinutes(minutes(sleep.value)), "yat"))
    }

    // ---------------- "ilki 8de ikincisi 6 saat sonra" ----------------

    private fun sequence(): List<Entry>? {
        val m = SERIES.find(f) ?: return null
        if (CLOCK.findAll(f).count() != 1) return null
        val first = clockAt(m.groupValues[1]) ?: return null
        val second = first.plusMinutes(minutes(m.groupValues[2]))
        return listOf(at(first), at(second)).takeIf { all -> all.all { it.kind == Kind.ALARM } }
    }

    // ---------------- "8de, 15 dk kala ışıkları kur 5 dk kala telefonu kapat" ----------------

    private fun countdown(): List<Entry>? {
        val all = LEFT.findAll(f).toList()
        if (all.size < 2 || CLOCK.findAll(f).count() != 1) return null
        val clock = CLOCK.find(f)!!
        if (clock.range.last > all[0].range.first) return null
        val tasks = all.mapIndexed { i, m ->
            val end = if (i + 1 < all.size) all[i + 1].range.first else f.length
            text.substring(m.range.last + 1, end).trim(' ', ',', '.').removeSuffix(" ve")
        }
        // Her süreye ayrı bir iş düşmeli; "1 gün kala ve 3 saat kala haber ver" başka kuralın işi.
        if (tasks.any { !DOES.containsMatchIn(fold(it)) }) return null
        val event = clockAt(clock.value) ?: return null
        return all.mapIndexed { i, m -> at(event.minusMinutes(minutes(m.groupValues[1])), tasks[i]) }
            .takeIf { list -> list.all { it.kind == Kind.ALARM } }?.sortedBy { it.alarmAt }
    }

    // ---------------- Geçmiş dayanak: "9da içtim, 8 saat sonra" ----------------

    private fun fromPast(): List<Entry>? {
        if (!DONE.containsMatchIn(f) || REPEAT.containsMatchIn(f)) return null
        val lasts = LASTING.findAll(f).toList()
        if (lasts.size != 1) return null
        val long = minutes(lasts[0].groups.drop(1).firstNotNullOf { it }.value)
        val early = BEFORE_END.find(f)?.let { minutes(it.groupValues[1]) } ?: 0
        val clocks = CLOCK.findAll(f).toList()
        val anchor = when {
            // Saat fiilden önce söylenir; "koydum, 12.15te kapağını arala" işin kendi saatidir.
            clocks.size == 1 && DONE.find(f, clocks[0].range.last + 1) != null -> past(clocks[0]) ?: return null
            clocks.isEmpty() && JUST_NOW.containsMatchIn(f) -> now
            else -> return null
        }
        return listOf(at(anchor.plusMinutes(long - early)))
    }

    /** Geçmişte yapılan işin saati: bugünün en son geçmiş gelişi; "dün" yazıyorsa dün. */
    private fun past(clock: MatchResult): LocalDateTime? {
        val (part, hourText, minuteText, half) = clock.destructured
        val hour = hourText.toInt()
        val minute = if (half.isNotEmpty()) 30 else minuteText.toIntOrNull() ?: 0
        if (hour > 23 || minute > 59) return null
        val yesterday = YESTERDAY.containsMatchIn(f)
        val word = part.ifEmpty { PART.find(f)?.value.orEmpty() }
        val hours = when {
            hour > 12 -> listOf(hour)
            word.startsWith("sabah") -> listOf(hour)
            word.startsWith("aksam") || word == "ikindi" || word == "ogleden sonra" -> listOf(if (hour < 12) hour + 12 else hour)
            word.startsWith("gece") -> listOf(if (hour >= 8) (hour + 12) % 24 else hour)
            yesterday -> return null
            else -> listOf(hour, (hour + 12) % 24)
        }
        val day = if (yesterday) now.toLocalDate().minusDays(1) else now.toLocalDate()
        val all = hours.map { day.atTime(it, minute) }
        return all.filter { it <= now }.maxOrNull() ?: all.max().minusDays(1)
    }

    // ---------------- Bitiş dayanağı: "13te bitiyor, bitince 20 dk sonra" ----------------

    private fun fromEnd(): List<Entry>? {
        if (REPEAT.containsMatchIn(f)) return null
        val clocks = CLOCK.findAll(f).toList()
        if (clocks.size != 1) return null
        // "12de başlayan toplantının bitmesine 15 dk kala, toplantı 90 dakika"
        UNTIL_END.find(f)?.let { left ->
            val length = PIECE.findAll(f).filter { it.range.first !in left.range }.toList()
            if (!STARTS.containsMatchIn(f) || length.size != 1) return null
            val start = clockAt(clocks[0].value) ?: return null
            return listOf(at(start.plusMinutes(minutes(length[0].value) - minutes(left.groupValues[1]))))
        }
        val m = ENDS.find(f) ?: return null
        val (clock, verb, link, after) = m.destructured
        if (link.isEmpty() && after.isEmpty()) return null
        // "başlıyor, bitince" başlangıçtan sayılmaz: bağ fiille aynı kökten olmalı.
        if (link.isNotEmpty() && link.take(3) != verb.take(3)) return null
        val end = clockAt(clock) ?: return null
        val wait = if (after.isNotEmpty()) minutes(after) else if ("bitmez" in link) 15 else 30
        val rest = text.substring(m.range.last + 1).trim(' ', ',', '.')
        return listOf(at(end.plusMinutes(wait), if (rest.length < 3) text else rest))
    }

    // ---------------- Varışa göre çıkış: "15.00te orada olmam lazım, yol 40 dk" ----------------

    private fun arrival(): List<Entry>? {
        if (REPEAT.containsMatchIn(f) || DONE.containsMatchIn(f) || !TRAVEL.containsMatchIn(f)) return null
        val clock = CLOCK.findAll(f).singleOrNull() ?: return null
        if (!ARRIVE.containsMatchIn(f) || LEAVES.matchesAt(f, clock.range.last + 1)) return null
        val all = DURATION.findAll(f).toList()
        if (all.isEmpty()) return null
        // Her süre yol, hazırlık ya da pay olmalı; "toplantı 90 dakika" gibi bir süre varsa karışılmaz.
        var total = 0L
        for ((i, d) in all.withIndex()) {
            val from = maxOf(if (i == 0) 0 else all[i - 1].range.last + 1, f.lastIndexOf(',', d.range.first) + 1)
            val to = minOf(if (i + 1 == all.size) f.length else all[i + 1].range.first, f.indexOf(',', d.range.last).let { if (it < 0) f.length else it })
            val before = f.substring(from, d.range.first)
            val after = f.substring(d.range.last + 1, to)
            if (!SPENT_BEFORE.containsMatchIn(before) && !SPENT_AFTER.containsMatchIn(after)) return null
            total += minutes(d.value)
        }
        val part = if (clock.groupValues[1].isEmpty()) PART.find(f)?.value?.let { "$it " }.orEmpty() else ""
        val there = clockAt(part + clock.value) ?: return null
        return listOf(at(there.minusMinutes(total)))
    }

    // ---------------- "toplantı yarın 14te, bu akşam sunumu bitir" ----------------

    private fun thisEvening(): List<Entry>? {
        val m = TONIGHT.find(f) ?: return null
        val task = text.substring(m.groups[1]!!.range.first)
        if (CLOCK.containsMatchIn(fold(task)) || !DOES.containsMatchIn(fold(task))) return null
        return read(task)?.takeIf { it.kind == Kind.ALARM }?.let { listOf(it) }
    }

    // ---------------- Tarihli olaydan geriye ya da ileriye ----------------

    private class Event(val day: LocalDate, val range: IntRange, val weekly: Boolean)

    private fun events(skip: IntRange): List<Event> {
        val today = now.toLocalDate()
        fun free(r: IntRange) = r.first > skip.last || r.last < skip.first
        fun next(day: Int, month: Int) = runCatching { LocalDate.of(today.year, month, day).let { if (it < today) it.plusYears(1) else it } }.getOrNull()
        val out = mutableListOf<Event>()
        for (m in DATE.findAll(f)) {
            val (first, last, month) = m.destructured
            val n = MONTHS.indexOf(month) + 1
            // "1-3 ocak": geriye ilk günden, ileriye son günden sayılır.
            val day = next((if (last.isNotEmpty() && AFTER_NEXT.containsMatchIn(f)) last else first).toInt(), n) ?: continue
            out += Event(day, m.range, false)
        }
        for (m in MONTH_DAY.findAll(f)) {
            val n = m.groupValues.drop(1).first { it.isNotEmpty() }.toInt()
            if (n !in 1..28) continue
            out += Event(if (today.dayOfMonth <= n) today.withDayOfMonth(n) else today.plusMonths(1).withDayOfMonth(n), m.range, false)
        }
        for (m in WEEKDAY.findAll(f)) {
            val day = DayOfWeek.of(WEEKDAYS.indexOf(m.groupValues[1]) + 1)
            out += Event(today.with(TemporalAdjusters.next(day)), m.range, true)
        }
        TOMORROW.find(f)?.let { out += Event(today.plusDays(1), it.range, false) }
        return out.filter { free(it.range) }
    }

    private fun fromDate(): List<Entry>? {
        if (REPEAT.containsMatchIn(f) || TODAY.containsMatchIn(f)) return null
        val shifts = SHIFT.findAll(f).toList()
        val m = shifts.singleOrNull() ?: return null
        val back = !AFTER_NEXT.containsMatchIn(m.value) && !m.value.endsWith("sonra")
        // "1 gün önce de hatırlat": olayın alarmı da isteniyor.
        if (ALSO.matchesAt(f, m.range.last + 1) || ALSO_BEFORE.containsMatchIn(f.substring(0, m.range.first))) return null
        val event = events(m.range).singleOrNull() ?: return null
        // İleriye sayım bir ana bağlı olmalı: "3 gün sonra pazartesi oluyor" bugünden sayılır.
        if (m.value.endsWith("sonra") && !m.value.startsWith("ondan") && !(event.weekly && f.substring(event.range).endsWith("n") && f.substring(event.range.last + 1, maxOf(event.range.last + 1, m.range.first)).isBlank())) return null
        // "10 ocaktan 3 gün önce" tek bir tarihtir, çözücü bilir. Haftanın günü "-den N gün sonra" ise burada sayılır.
        val glued = event.range.last < m.range.first && f.substring(event.range.last + 1, m.range.first).isBlank() && FROM.containsMatchIn(f.substring(event.range))
        if (glued && !(event.weekly && !back)) return null

        val amount = m.groups[1]?.value?.let { count(it).toLong() } ?: 1L
        val unit = m.groupValues[2]
        val weekday = m.groups[3]?.value
        var day = when {
            weekday != null -> event.day.with(TemporalAdjusters.previous(DayOfWeek.of(WEEKDAYS.indexOf(weekday) + 1)))
            else -> {
                val step = if (back) -amount else amount
                when (unit) { "ay" -> event.day.plusMonths(step); "hafta" -> event.day.plusWeeks(step); else -> event.day.plusDays(step) }
            }
        }

        // Olayın günü ve bitişik saati çıkarılır; kalan, işin kendi zamanıdır.
        var from = event.range.first
        var to = event.range.last + 1
        val eventClock = CLOCK.matchAt(f, skipSpaces(to)) ?: CLOCK.findAll(f).firstOrNull { it.range.last < from && f.substring(it.range.last + 1, from).isBlank() }
            ?: CLOCK.findAll(f).firstOrNull { it.value.endsWith("ki") }
        val cut = BooleanArray(f.length)
        for (i in from until to) cut[i] = true
        for (r in listOfNotNull(eventClock?.range, m.range)) for (i in r) cut[i] = true
        var task = buildString { text.forEachIndexed { i, c -> if (!cut[i]) append(c) else if (i == 0 || !cut[i - 1]) append(' ') } }
        // Olay ayrı bir virgül parçasıysa nota girmez.
        val parts = task.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val tasked = parts.filter { val p = fold(it); DOES.containsMatchIn(p) || CLOCK.containsMatchIn(p) || PART.containsMatchIn(p) }
        if (tasked.isNotEmpty()) task = tasked.joinToString(", ")
        task = task.replace(SPACE, " ").trim()

        var t = fold(task)
        val night = m.value.contains("gece")
        val evening = m.value.contains("aksam")
        val spoken = CLOCK.find(t)
        if ((night || evening) && spoken != null && spoken.groupValues[1].isEmpty() && spoken.groupValues[2].toInt() in 6..11) {
            task = task.substring(0, spoken.range.first) + (if (night) "gece " else "akşam ") + task.substring(spoken.range.first)
        } else if (spoken == null) {
            val extra = when {
                SAME_HOUR.containsMatchIn(t) -> eventClock?.value
                night -> "gece"
                evening -> "akşam"
                m.value.contains("sabah") -> "sabah"
                PART.containsMatchIn(t) -> ""
                else -> return null
            } ?: return null
            task = "$extra $task"
        }
        t = fold(task)
        if (!DOES.containsMatchIn(t) && !CLOCK.containsMatchIn(t)) return null
        fun on(d: LocalDate) = read("%02d.%02d.%04d ".format(Locale.ROOT, d.dayOfMonth, d.monthValue, d.year) + task)
        var entry = on(day) ?: return null
        // Bugünün adıyla söylenen olay ("cuma günkü teslim") haftayadır.
        if (entry.kind != Kind.ALARM && event.weekly && day < now.toLocalDate()) { day = day.plusWeeks(1); entry = on(day) ?: return null }
        if (entry.kind != Kind.ALARM) return null
        return listOf(if (entry.text == "Hatırlatma") entry.copy(text = text, hint = null) else entry.copy(hint = null))
    }

    private fun skipSpaces(i: Int): Int {
        var j = i
        while (j < f.length && f[j] == ' ') j++
        return j
    }

    companion object {
        fun solve(text: String, nowMs: Long, zone: ZoneId, read: (String) -> Entry?): List<Entry>? =
            Offsets(text, LocalDateTime.ofInstant(Instant.ofEpochMilli(nowMs), zone), zone, read).solve()

        private const val L = "(?<![a-z0-9.,:/'])"
        private const val R = "(?![a-z0-9])"
        private const val DAYS = "(?:pazartesi|cumartesi|carsamba|persembe|cuma|sali|pazar)"
        private const val MONTH = "ocak|subat|mart|nisan|mayis|haziran|temmuz|agustos|eylul|ekim|kasim|aralik"
        private val MONTHS = MONTH.split("|")
        private val WEEKDAYS = listOf("pazartesi", "sali", "carsamba", "persembe", "cuma", "cumartesi", "pazar")
        private val WORDS = mapOf(
            "yarim" to 0.5, "ceyrek" to 0.25, "bir" to 1.0, "iki" to 2.0, "uc" to 3.0, "dort" to 4.0, "bes" to 5.0, "alti" to 6.0,
            "yedi" to 7.0, "sekiz" to 8.0, "dokuz" to 9.0, "on" to 10.0, "yirmi" to 20.0, "otuz" to 30.0, "kirk" to 40.0, "elli" to 50.0,
        )
        private const val W = "(?:yarim|ceyrek|bir|iki|uc|dort|bes|alti|yedi|sekiz|dokuz|on|yirmi|otuz|kirk|elli)"
        private const val N = "(\\d{1,3}(?:,\\d)?|$W(?:\\s+(?:bir|iki|bes))?)"
        private const val UNIT = "(saat|sa|dakika|dakka|dk|dak)"
        private val PIECE = Regex("$L$N(\\s+bucuk)?\\s*$UNIT$R")
        private const val ONE = "(?:\\d{1,3}(?:,\\d)?|$W(?:\\s+(?:bir|iki|bes))?)(?:\\s+bucuk)?\\s*(?:saat|sa|dakika|dakka|dk|dak)$R"
        /** "1 saat 45 dk" tek süredir. */
        private const val LONG = "(?:$ONE(?:\\s*\\d{1,2}\\s*(?:dakika|dakka|dk|dak)$R)?)"
        private val DURATION = Regex("$L$LONG")
        private val SPACE = Regex("\\s+")
        private const val PARTS = "(?:sabah|ogleden\\s+sonra|oglen|ogle|ikindi|aksam|gece)"
        private val PART = Regex("$L$PARTS$R")
        /** Gruplar: bölüm, saat, dakika, buçuk */
        private val CLOCK = Regex(
            "$L(?:($PARTS)\\s+)?(?:saat\\s+)?(\\d{1,2})(?:(?:[.:](\\d{2}))(?:'?\\s?[dt][ae](?:ki)?)?|(\\s+bucuk)?'?\\s?[dt][ae](?:ki)?)$R"
        )
        private const val CLK = "(?:(?:$PARTS)\\s+)?(?:saat\\s+)?\\d{1,2}(?:[.:]\\d{2}|\\s+bucuk)?'?\\s?[dt][ae]"
        private val DAY = Regex("$L(?:\\d{1,2}\\s+(?:$MONTH)|yarin|$DAYS)(?=(?:[dt][ae])?$R)")
        /** Vazgeçme, düzeltme: başka kuralların işi. */
        private val OFF = Regex("$L(?:degil|pardon|hayir|iptal\\s+(?:oldu|edildi)|vazgec[a-z]*)$R")
        private val REPEAT = Regex("$L(?:her|hafta\\s?(?:ici|sonu)|[a-z0-9]*\\s*saatte\\s+bir|dakikada\\s+bir|$DAYS(?:lari|leri))$R")
        private val DOES by lazy { Regex("$L(?:(?:$TASK_VERBS|kur|uyar|durt|kapat|ac|topla|hazirlan|cikar|koy|teyit\\s+et|bak)(?:y?[iu]n)?|[a-z]+(?:alim|elim))$R") }

        private val SERIES = Regex("$L(?:ilki|ilkini|birincisi|birincisini)\\s+($CLK)$R.*?$L(?:ikincisi(?:ni)?|sonrakini?|digerini?)\\s+($LONG)\\s+sonra$R")
        private val LEFT = Regex("$L($LONG)\\s+(?:kala|once(?:sinde)?)$R")

        /** İşi başlatan geçmiş fiil: "içtim", "koydum", "emzirildi" */
        private val DONE = Regex(
            "$L(?:ic|ye|al|koy|sur|birak|yap|olc|calistir|baslat|as|at|yik|tak|gir|emzir|emziril|ver|yak|pisir|bas|demle|mayala|yogur|sok|ac|kapat|cik|basla|degistir)(?:d[iu]|t[iu])(?:m|k)?$R"
        )
        /** İşten sonra geçecek süre: "8 saat sonra", "50 dakika pişecek", "park süresi 2 saat", "kat arası 4 saat" */
        private val LASTING = Regex(
            "$L($LONG)\\s+(?:sonra|dolunca|calisinca|gecince|pisecek|suruyor|surer|surecek|bekleyecek|kalacak|duracak)$R|" +
                "$L(?:suresi|arasi|ara)\\s+($LONG)|$L(\\d{1,2}\\s*saat)lik(?=\\s*(?:,|$))"
        )
        private val BEFORE_END = Regex("$L(?:dolmadan|bitmeden)\\s+($LONG)\\s+once$R")
        private val JUST_NOW = Regex("$L(?:simdi|az\\s+once|demin)$R")
        private val YESTERDAY = Regex("${L}dun$R")

        /** Gruplar: saat, fiil, bağ, bekleme */
        private val ENDS = Regex(
            "$L($CLK)\\s+(bitiyor|bitecek|biter|aciliyor|acilacak|basliyor|baslayacak)$R\\s*,?\\s*(?:(?:yarin|bugun)\\s+)?" +
                "(?:(bitince|biter\\s+bitmez|bittikten|bitiminde|acildiktan|basladiktan)$R\\s*)?(?:($LONG)\\s+sonra$R)?"
        )
        private val UNTIL_END = Regex("${L}bitmesine\\s+($LONG)\\s+kala$R")
        private val STARTS = Regex("$L(?:baslayan|basliyor|baslayacak)$R")

        private val BEDTIME = Regex("${L}kacta\\s+(?:yat|uyu)[a-z]*")
        private val TRAVEL = Regex("$L(?:yol|yolu|yola|yolculuk|metro|metrobus|otobus|yurume|yuruyerek|yurumek|trafik|trafikte)$R")
        private val ARRIVE = Regex(
            "$L(?:olmam|olmaliyim|olayim|olmamiz|olalim|varayim|varmam|varmaliyim|yetismem|yetismeliyim|gideyim|gitmek|randevu[a-z]*|seans[a-z]*|yemekteyiz|davetliyiz|kuafor[a-z]*|kapaniyor|basliyor)$R"
        )
        /** Saat çıkışın kendisiyse varış hesabı yapılmaz: "6da yola çık, yol 2 saat" */
        private val LEAVES = Regex("\\s+(?:yola\\s+)?(?:cik|hareket|kalk)[a-z]*")
        private val SPENT_BEFORE = Regex("$L(?:yol(?:u|a|culuk)?(?:\\s+da)?|metro|metrobus|otobus|yurume|yuruyerek|trafik|hazirlan[a-z]*|giyin[a-z]*|dus|sira|en\\s+az|bir\\s+de)\\s*$")
        private val SPENT_AFTER = Regex("^\\s*(?:(?:da|de)\\s+)?(?:yol|yurume|metro|once|onceden|oncesinde|erken|kala|sira|surer|suruyor|hazirlan|trafik)")

        private val TONIGHT = Regex("^(?=.*$L(?:yarin|$DAYS)$R)[^,]*\\d(?:[.:]\\d{2})?'?[dt][ae](?:\\s+[a-z]+)?\\s*,\\s*(bu\\s+(?:aksam|gece|oglen|ogle)$R.*)$")

        private val DATE = Regex("$L(\\d{1,2})(?:\\s*-\\s*(\\d{1,2}))?\\s+($MONTH)(?:'?(?:ta|te|da|de)(?:n|ki)?)?$R")
        /** "ayın 3ünde", "kira günü 5i" */
        private val MONTH_DAY = Regex("${L}ayin\\s+(\\d{1,2})'?[a-z]{0,5}$R|${L}gunu\\s+(\\d{1,2})'?s?[iu]$R")
        private val WEEKDAY = Regex("(?<!onceki\\s)$L($DAYS)(?:\\s+gun(?:ku|u|unden)|n?[dt][ae]n)?$R")
        private val TOMORROW = Regex("${L}yarin(?:ki)?$R")
        private val TODAY = Regex("${L}bugun(?!\\s+gibi)$R")
        private const val COUNT = "(\\d{1,2}|bir|iki|uc|dort|bes|alti)"
        /** Gün, hafta ya da ay kadar önce veya sonra; saat ve dakika kaymaları çözücünün işi. */
        private val SHIFT = Regex(
            "$L(?:(?:ondan|(?!$DAYS)[a-z]+[dt][ae]n|ilk\\s+gunden)\\s+)?(?:(?:son\\s+)?$COUNT\\s+(gun|hafta|ay)\\s+(?:once(?:sinden?|den)?|evvel|kala|erken|sonra)" +
                "|bir\\s+(?:gece|aksam|sabah)\\s+once(?:si(?:nde)?)?|(?:bir\\s+)?onceki\\s+(?:($DAYS)|aksam|gece)|sonraki\\s+gun)$R"
        )
        private val AFTER_NEXT = Regex("sonraki\\s+gun")
        private val ALSO = Regex("\\s+(?:de|da)$R")
        private val ALSO_BEFORE = Regex("$L(?:hem|ayrica|bir\\s+de)\\s*$")
        private val FROM = Regex("(?:[dt][ae]n|gunden)$")
        private val SAME_HOUR = Regex("${L}ayni\\s+saat(?:te)?$R")
    }
}
