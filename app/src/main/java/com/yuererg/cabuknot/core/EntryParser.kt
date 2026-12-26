package com.yuererg.cabuknot.core

import java.text.Normalizer
import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** Yazılan cümleden çıkan sonuç. [hint] doluysa kullanıcıya gösterilecek kısa açıklamadır. */
data class Entry(
    val kind: Kind, val text: String, val alarmAt: Long = 0, val hint: String? = null, val repeat: Repeat? = null,
    /** Saat belli değilse önerilen saatler (günün dakikası); biri seçilince cümleye eklenir. */
    val options: List<Int> = emptyList(),
    /** Seçilen saat Günüm'e bu adla eklenebilir; [shift] kadar çıkarılır. */
    val momentName: String? = null, val shift: Int = 0,
    /** "sessiz hatırlat": yalnızca bildirim gelir. */
    val silent: Boolean = false,
    /** Nasıl hatırlatılacağı cümlede yazıyor; artık sorulmaz. */
    val wantsAlarm: Boolean = false,
    /** Zincirin adımları; boşsa tek iştir. [alarmAt] ilk çalacak adımındır. */
    val steps: List<Step> = emptyList(),
    /** Uzun notun içinde geçen ilk saat; alarm kendiliğinden kurulmaz, önerilir. */
    val later: Long = 0,
)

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
class EntryParser(private val zone: ZoneId = ZoneId.systemDefault(), /** Kapalıysa cümle adımlara bölünmez. */ private val chains: Boolean = true) {

    /** Cümlenin tek sonucu; birden çok saat varsa ilk çalacak olan. */
    fun parse(raw: String, nowMs: Long = System.currentTimeMillis()): Entry = parseAll(raw, nowMs).first()

    /** "her gün 9.00 ve 21.00 ilaç" iki ayrı alarmdır; çoğu cümleden tek sonuç çıkar. */
    fun parseAll(raw: String, nowMs: Long = System.currentTimeMillis()): List<Entry> {
        val whole = Normalizer.normalize(raw, Normalizer.Form.NFC)
        if (long(whole)) return listOf(page(whole.trim(), nowMs))
        val edge = Talk.edge(whole)
        // Anlam çekirdekten okunur; alarm kurulmayan not ise yazıldığı gibi, satırlarıyla kalır.
        return read(edge.core, nowMs).map { if (it.kind == Kind.ALARM) it.copy(text = OLSUN_END.replace(it.text, "").ifBlank { it.text }) else it }.map { e ->
            if (e.steps.isNotEmpty() || e.kind != Kind.ALARM && e.text == edge.core) e.copy(text = whole.trim())
            else if (edge.tail.isEmpty()) e else e.copy(text = e.text + edge.tail)
        }
    }

    /** Not cümle değil sayfa mı: üç ve daha çok satır ya da uzun bir yazı. */
    private fun long(text: String): Boolean {
        if (text.isBlank()) return false
        val lines = text.lines().count { it.isNotBlank() }
        return lines >= 3 || lines == 2 && text.length > 140 || text.length > 300
    }

    /** Uzun not yazıldığı gibi kalır; saat arayan kurallar satırları birleştirip tarihi silmesin. */
    private fun page(text: String, nowMs: Long): Entry {
        val parts = text.split(LINE_OR_SENTENCE).filter { it.isNotBlank() }
        val idea = IDEA.containsMatchIn(fold(text.take(300))) || parseAll(parts.first().take(300), nowMs, nested = false).first().kind == Kind.IDEA
        val later = parts.asSequence().filter { it.length <= 300 && TIMELY.containsMatchIn(fold(it)) }.take(8).firstNotNullOfOrNull { p -> read(p, nowMs).first().takeIf { it.kind == Kind.ALARM && it.repeat == null && it.steps.isEmpty() }?.alarmAt }
        return Entry(if (idea) Kind.IDEA else Kind.TODO, text, later = if (idea) 0 else later ?: 0)
    }

    /** Bölünebilecek ama emin olunmayan cümlenin adımları: "perdeleri yıkayıp as". Öneri yoksa null. */
    fun offer(raw: String, nowMs: Long = System.currentTimeMillis()): List<Step>? {
        val whole = Normalizer.normalize(raw, Normalizer.Form.NFC)
        val f = fold(whole)
        if (long(whole) || IDEA.containsMatchIn(f) || NOTE.containsMatchIn(f)) return null
        return chain(Talk.edge(whole).core, nowMs)?.takeIf { !it.sure }?.steps
    }

    private fun read(text: String, nowMs: Long): List<Entry> {
        val f = fold(text)
        if (IDEA.containsMatchIn(f) || NOTE.containsMatchIn(f)) return parseAll(text, nowMs, nested = false)
        picked(text, nowMs)?.let { return it }
        val asked = Manner.find(text) ?: return spanned(text, nowMs)
        return spanned(asked.rest, nowMs).map { e ->
            // Sözün yerine konan "uyandır" notta tek başına kalmasın: "alarmla uyandır işe geç kalmayayım"
            val note = if ("uyandır" in asked.rest && fold("uyandır") !in f.replace("uyandir", "")) e.text.replaceFirst("uyandır", "").replace(SPACES, " ").trim().ifEmpty { e.text } else e.text
            if (e.kind == Kind.ALARM) e.copy(silent = asked.silent, text = REMIND_END.replace(note, "").ifEmpty { note }, wantsAlarm = true)
            else e.copy(kind = Kind.TODO, text = text, hint = e.hint ?: NEED_CLOCK, silent = false, wantsAlarm = true)
        }
    }

    /** "yemekten yarım saat sonra ilaç 19:20": saat düğmeden seçilmiştir. "Yarım saat sonra" artık şu andan sayılmaz. */
    private fun picked(text: String, nowMs: Long): List<Entry>? {
        val m = PICKED.matchEntire(text) ?: return null
        val (head, h, min) = m.destructured
        val said = spoken(fold(head))
        if (ANY_CLOCK.containsMatchIn(said.s)) return null
        val found = moments().find(said.s)
        if (found == null) {
            // "duştan yarım saat sonra krem sür": bilinen bir vakit değil ama saati soruldu.
            val f = fold(head)
            val span = EVENT_SPAN.find(f) ?: return null
            if (parseAll(head, nowMs, nested = true).first().options.isEmpty()) return null
            val e = spanned(head.replaceRange(span.range, "$h.$min"), nowMs).singleOrNull() ?: return null
            return if (e.kind == Kind.ALARM) listOf(e.copy(text = head, hint = null)) else null
        }
        if (found is Found.Clock || !SPAN.containsMatchIn(said.s.substring(found.range))) return null
        val now = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(nowMs), zone)
        val e = byMoment(head, said, Found.Clock(found.range, h.toInt() * 60 + min.toInt(), "", 0), now).first()
        return if (e.kind == Kind.ALARM) listOf(e.copy(text = e.text.ifBlank { head }, hint = null)) else null
    }

    /** "10 gün boyunca", "5 ocağa kadar her gün": bitişi ayrılır, kalan cümle her zamanki gibi okunur. */
    private fun spanned(text: String, nowMs: Long): List<Entry> {
        chained(text, nowMs)?.let { return listOf(it) }
        Tidy(nowMs, zone) { parseAll(it, nowMs, nested = true).singleOrNull() }.let { tidy ->
            if (tidy.nothing(text)) return listOf(Entry(Kind.TODO, text))
            // Alarm kurulmayan not yazıldığı gibi kalır.
            tidy.find(text)?.let { t -> return spanned(t, nowMs).map { if (it.kind == Kind.ALARM || it.text != t) it else it.copy(text = text) } }
        }
        Bounds(nowMs, zone, { parseAll(it, nowMs, nested = false) }) { spanned(it, nowMs) }.find(text)?.let { return it }
        Offsets.solve(text, nowMs, zone) { parseAll(it, nowMs, nested = true).singleOrNull() }?.let { return it }
        rhythm(text, nowMs)?.let { return listOf(it) }
        Roles(zone) { said -> parseAll(said, nowMs, nested = true).singleOrNull()?.takeIf { it.kind == Kind.ALARM } }.find(text)?.takeIf { all -> all.none { it.kind == Kind.ALARM && it.alarmAt <= nowMs } }?.let { return it }
        Talk.ahead(text)?.let { a ->
            val base = spanned(a.rest, nowMs)
            if (base.size == 1 && base[0].kind == Kind.ALARM) {
                val all = a.minutes.mapNotNull { Talk.shift(base[0], it, nowMs, zone) }
                if (all.isNotEmpty()) return all.sortedBy { it.alarmAt }
            }
        }
        Talk.dayBefore(text)?.let { d ->
            val first = spanned(d.first, nowMs)
            val timed = first.size == 1 && first[0].kind == Kind.ALARM && first[0].repeat == null
            // "başvuru 5 ocakta kapanıyor, iki gün önce 10da bak": olayın yalnızca günü belli.
            val event = if (timed) first[0].alarmAt else Clauses.DAY_SAID.find(fold(d.first))?.let { parseAll(it.value + " 12.00 ara", nowMs, nested = true).singleOrNull() }?.alarmAt ?: 0
            if (event > 0) {
                val day = java.time.Instant.ofEpochMilli(event).atZone(zone).toLocalDate().minusDays(d.days)
                val own = parseAll("%02d.%02d.%04d ".format(Locale.ROOT, day.dayOfMonth, day.monthValue, day.year) + d.second, nowMs, nested = true)
                if (own.size == 1 && own[0].kind == Kind.ALARM) {
                    val second = if (own[0].text == NO_NAME) own[0].copy(text = first[0].text) else own[0]
                    if (!timed) return listOf(second.copy(text = if (d.alone) d.first.trim(' ', ',') else d.first.trim(' ', ',') + ", " + second.text))
                    return if (d.alone) listOf(second) else listOf(second, first[0]).sortedBy { it.alarmAt }
                }
            }
        }
        Clauses.split(text)?.let { two -> clauses(two, nowMs)?.let { return listOf(it) } }
        Talk.pair(text)?.let { (a, b) ->
            val both = listOf(a, b).flatMap { parseAll(it, nowMs, nested = true) }
            if (both.size == 2 && both.all { it.kind == Kind.ALARM } && both[0].alarmAt != both[1].alarmAt) return both.sortedBy { it.alarmAt }
        }
        Talk.chain(text)?.let { c ->
            val first = spanned(c.first, nowMs)
            if (first.size == 1 && first[0].kind == Kind.ALARM && first[0].repeat == null) {
                return listOf(first[0], Entry(Kind.ALARM, c.second.trim(' ', ',', '.'), first[0].alarmAt + c.minutes * 60_000))
            }
            if (c.linked) return listOf(Entry(Kind.TODO, text, hint = NEED_CLOCK))
        }
        fun plain() = parseAll(text, nowMs, nested = false)
        val today = java.time.Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val span = Span.find(fold(text), today) ?: return plain()
        val rest = span.without(text)
        fun repeats(s: String) = parseAll(s, nowMs, nested = false).takeIf { all -> all.all { it.kind == Kind.ALARM && it.repeat != null } }
        val entries = repeats(rest) ?: (if (span.daily) fromThatDay(rest, nowMs) ?: repeats("her gün $rest") else null) ?: return plain()
        return entries.map { e ->
            val first = java.time.Instant.ofEpochMilli(e.alarmAt).atZone(zone).toLocalDate()
            val end = span.end(first)
            if (end < first) return listOf(Entry(Kind.TODO, text, hint = "Bitiş günü ilk alarmdan önce, alarm kurulmayacak"))
            e.copy(repeat = e.repeat!!.copy(until = end.toEpochDay()))
        }
    }

    private fun chain(text: String, nowMs: Long) =
        Chains(zone) { said -> parseAll(said, nowMs, nested = true).singleOrNull()?.takeIf { it.kind == Kind.ALARM } }.find(text, nowMs)

    /** "çamaşırı at, 1 saat sonra as": yalnızca arada gerçek bir bağ varsa. */
    /** "kızın servisi 7.20de geliyor her hafta içi 6.45te uyandır": tekrar işin saatine kurulur, olayınkine değil. */
    private fun rhythm(text: String, nowMs: Long): Entry? {
        val f = fold(text)
        val m = RHYTHM.findAll(f).singleOrNull() ?: return null
        val rest = (text.substring(0, m.range.first) + text.substring(m.range.last + 1)).replace(Regex("\\s+"), " ").trim()
        // "hafta içi 8e kadar açık, salı 6da uğra": tekrar olaya ait.
        if (OTHER_DAY.containsMatchIn(fold(rest))) return null
        val one = Roles(zone) { said -> parseAll(said, nowMs, nested = true).singleOrNull()?.takeIf { it.kind == Kind.ALARM } }.find(rest)?.singleOrNull()?.takeIf { it.kind == Kind.ALARM && !NARRATED.containsMatchIn(fold(it.text)) } ?: return null
        val at = java.time.Instant.ofEpochMilli(one.alarmAt).atZone(zone)
        val every = parseAll("${m.value} %02d.%02d ara".format(Locale.ROOT, at.hour, at.minute), nowMs, nested = true).singleOrNull()?.takeIf { it.repeat != null } ?: return null
        return one.copy(alarmAt = every.alarmAt, repeat = every.repeat)
    }

    private fun chained(text: String, nowMs: Long): Entry? {
        if (!chains) return null
        val steps = chain(text, nowMs)?.takeIf { it.sure }?.steps ?: return null
        // "çay soğuyunca renk değiştiren kaşık": fikir
        if (parseAll(text, nowMs, nested = false).first().kind == Kind.IDEA) return null
        val first = Chains.plan(steps, nowMs).firstOrNull { it > nowMs } ?: return Entry(Kind.TODO, text, steps = steps)
        return Entry(Kind.ALARM, text, first, steps = steps)
    }

    /** "düğün cumartesi 7de başlıyor, 5te hazırlan": işin saati, gerekiyorsa olayın gününde. Olay notta kalır. */
    private fun clauses(two: Clauses.Two, nowMs: Long): Entry? {
        fun alone(s: String) = parseAll(s, nowMs, nested = true).singleOrNull()?.takeIf { it.kind == Kind.ALARM }
        fun note(task: String) = if (task == NO_NAME || Clauses.ONLY_TELL.matches(fold(task))) two.fact.trim(' ', ',') else two.fact.trim(' ', ',') + two.joint + task
        if (two.before > 0) {
            val said = Clauses.lastEvent(two.fact)
            val event = alone(said) ?: alone("$said hatırlat") ?: return null
            val at = event.alarmAt - two.before * 60_000
            if (event.repeat != null || at <= nowMs) return null
            return Entry(Kind.ALARM, note(two.task.trim(' ', ',')), at)
        }
        val said = Clauses.DAY_SAID.find(fold(two.fact))?.value?.takeIf { !two.ownDay }
        val day = said?.let { alone("$it 12.00 ara") }?.let { java.time.Instant.ofEpochMilli(it.alarmAt).atZone(zone).toLocalDate() }
        val prefix = if (day == null) "" else "%02d.%02d.%04d ".format(Locale.ROOT, day.dayOfMonth, day.monthValue, day.year)
        val first = alone(prefix + two.task) ?: return null
        fun minute(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(zone).let { it.hour * 60 + it.minute }
        val event = if ((two.ownDay && first.repeat == null) || !Clauses.certain(two.fact)) null else alone(two.fact) ?: alone(two.fact + " hatırlat")
        val side = if (event == null) "" else Clauses.side(two.task, minute(event.alarmAt), minute(first.alarmAt))
        return (if (side.isEmpty()) first else alone(prefix + Clauses.withSide(two.task, side)) ?: first).let { it.copy(text = note(it.text)) }
    }

    /** "yarın akşam 8'de on gün boyunca": günü yazılmışsa her gün, o günden başlar. */
    private fun fromThatDay(rest: String, nowMs: Long): List<Entry>? {
        if (!DAY_BETWEEN.containsMatchIn(fold(rest))) return null
        val all = parseAll(rest, nowMs, nested = false)
        return if (all.all { it.kind == Kind.ALARM && it.repeat == null }) all.map { it.copy(repeat = Repeat(days = Repeat.EVERY_DAY)) } else null
    }

    private fun parseAll(raw: String, nowMs: Long, nested: Boolean): List<Entry> {
        val text = Normalizer.normalize(raw, Normalizer.Form.NFC).trim()
        val spoken = spoken(fold(text))
        val f = spoken.s
        IDEA.find(f)?.let { m -> return listOf(Entry(Kind.IDEA, text.substring(spoken.original(m.range).last + 1).trim().ifEmpty { text })) }
        NOTE.find(f)?.let { m -> return listOf(Entry(Kind.TODO, text.substring(spoken.original(m.range).last + 1).trim().ifEmpty { text })) }
        if (Ideas.story(f) || (!nested && Ideas.invention(f))) return listOf(Entry(Kind.IDEA, text))
        val now = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(nowMs), zone)
        if (!ANY_CLOCK.containsMatchIn(f)) {
            // "maaş yatınca bot al": yatan kullanıcı değil. "öğle uykusundan kalkınca" sabah değil.
            val found = moments().find(f)?.takeUnless { it !is Found.Sun && (Usual.owned(f.substring(0, it.range.last + 1)) || NAP.containsMatchIn(f)) }
            if (found != null && Context.describes(f, found.range)) return listOf(Entry(if (soundsLikeIdea(f)) Kind.IDEA else Kind.TODO, text))
            // "8 saatte bir tok karnına", "sabah aç karnına": vakit zaten belliyse söz nota kalır.
            // "her gece yatmadan önce": tekrarda "gece" saati belli etmez, kişiye bağlı an sorulur. "sabah aç karnına" ise bellidir.
            val settled = found != null && (INTERVAL.containsMatchIn(Rewriter(now, text).rewrite(spoken).s) || ((found is Found.Ask || f.substring(found.range).endsWith("karnina")) &&
                plainRead(text, spoken, now).let { it.kind == Kind.ALARM && (f.substring(found.range).endsWith("karnina") || it.repeat == null || it.hint?.startsWith("Saat yazmadın") != true) }))
            if (found is Found.Ask && soundsLikeIdea(f)) return listOf(Entry(Kind.IDEA, text))
            if (found != null && !settled) return byMoment(text, spoken, found, now)
        }

        // "duştan 10 dk sonra krem sür": şu andan 10 dakika sonra değil.
        if (!ANY_CLOCK.containsMatchIn(f)) Talk.AFTER_EVENT.find(f)?.let { m ->
            val late = Talk.minutes(m.groupValues[2], m.groupValues[3], m.groupValues[4])
            val said = text.substring(spoken.original(m.range))
            val usual = Usual.times(m.groupValues[1] + " ")?.map { (it + late.toInt()).mod(1440) } ?: listOf(30L, 60L, 120L).map { now.plusMinutes(it) }.map { (it.hour * 60 + (it.minute + 4) / 5 * 5) % 1440 }
            return listOf(Entry(Kind.TODO, text, hint = "“$said” saat kaçta? Seç ya da yaz", options = usual))
        }
        val sentence = Rewriter(now, text).rewrite(spoken)
        fun read(m: Mapped): Entry = try {
            // "pazartesiden itibaren her gün 9.00": tekrar o günden başlar.
            val start = START_DAY.find(m.s)
            val e = Reading(text, if (start == null) m else m.replace(START_DAY) { "" }, now).entry()
            if (start == null) e
            else if (e.kind != Kind.ALARM || e.repeat == null) Reading(text, m, now).entry()
            else {
                val (d, mo, y) = start.destructured
                val first = LocalDate.of(y.toInt(), mo.toInt(), d.toInt()).atStartOfDay()
                val clock = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(e.alarmAt), zone).toLocalTime()
                val at = if (e.repeat.everyMin > 0) first.toLocalDate().atTime(MyDay.current.minute("sabah") / 60, MyDay.current.minute("sabah") % 60)
                    else e.repeat.next(first.toLocalDate().atTime(clock), first.minusMinutes(1))
                if (at > now) e.copy(alarmAt = at.atZone(zone).toInstant().toEpochMilli()) else e
            }
        } catch (_: DateTimeException) {
            Entry(Kind.TODO, text, hint = "Böyle bir tarih yok, alarm kurulmayacak")
        }

        // Ayrı işler ayrı ayrı okunur; her birinin notunda yalnızca kendi işi kalır.
        if (!nested) Jobs.split(sentence.s)?.let { parts ->
            val texts = parts.map { part -> part.keep.joinToString(" ") { text.substring(sentence.original(it)) }.replace(SPACES, " ").trim() }
            // "bu akşam 7de market, 9da çamaşır, 11de bulaşık": akşam sonrakiler için de geçerli.
            val evening = Regex("(?:bu )?(?:aksam|gece) ").containsMatchIn(fold(texts[0]))
            val jobs = texts.mapIndexed { i, s ->
                parseAll(if (i > 0 && evening && Regex("^(?:saat )?(?:[6-9]|1[01])(?:'?[dt][ae]| bucuk)").containsMatchIn(fold(s))) "akşam $s" else s, nowMs, nested = true)
            }
            if (jobs.all { it.size == 1 && it[0].kind == Kind.ALARM } && jobs.map { it[0].alarmAt }.toSet().size == jobs.size) return jobs.map { it[0] }.sortedBy { it.alarmAt }
        }

        val several = severalParts(sentence) ?: severalMixed(sentence) ?: severalDelays(sentence) ?: severalDates(sentence) ?: severalTimes(sentence)
        if (several != null) {
            val entries = several.map { read(it) }
            if (entries.all { it.kind == Kind.ALARM } && entries.map { it.alarmAt }.toSet().size == entries.size) {
                return entries.sortedBy { it.alarmAt }
            }
        }
        val entry = read(sentence)
        // "bulaşık yıkarken müzik aç": saati bilinmeyen anda susulmaz, sorulur; seçilince Günüm'e eklenebilir.
        if (entry.kind == Kind.TODO && (entry.hint == null || entry.hint == NEED_CLOCK) && !ANY_CLOCK.containsMatchIn(f) && !soundsLikeIdea(f)) Context.event(f)?.let { event ->
            val said = text.substring(spoken.original(event))
            val soon = Usual.times(f.substring(event)) ?: listOf(30L, 60L, 120L).map { now.plusMinutes(it) }.map { (it.hour * 60 + (it.minute + 4) / 5 * 5) % 1440 }
            return listOf(Entry(Kind.TODO, text, hint = "“$said” saat kaçta? Seç ya da yaz", options = soon, momentName = said))
        }
        return listOf(if ((entry.kind == Kind.TODO || (entry.hint?.startsWith("Saat yazmadın") == true && !Ideas.planned(f))) && soundsLikeIdea(f)) Entry(Kind.IDEA, text) else entry)
    }

    /**
     * Başında "fikir" yazmasa da öneri gibi kurulan cümle: "balkona küçük bir masa koysak güzel olur".
     * Saat ya da belli bir gün yazılmışsa uygulanmaz. "doktora gitsem iyi olur" kendine verilen iştir, fikir değildir.
     */
    private fun soundsLikeIdea(f: String) = Ideas.like(f) || (!IDEA_NOT.containsMatchIn(f) && IDEA_LIKE.any { it.containsMatchIn(f) })

    private fun plainRead(text: String, spoken: Mapped, now: LocalDateTime) =
        try { Reading(text, Rewriter(now, text).rewrite(spoken), now).entry() } catch (_: DateTimeException) { Entry(Kind.TODO, text) }

    /** "uyanınca", "iftardan 10 dk önce": söz, geldiği saatle değiştirilip cümle öyle okunur. */
    private fun byMoment(text: String, spoken: Mapped, found: Found, now: LocalDateTime): List<Entry> {
        val f = spoken.s
        // "iftar vakti trafik kilitleniyor", "güneş batınca hava soğudu": anlatım, iş değil.
        if (MOMENT_TOLD.containsMatchIn(f)) return listOf(Entry(Kind.TODO, text))
        fun read(minute: Int, before: String = ""): Entry {
            val h = minute / 60
            val clock = before + (if (h in 5..11) "sabah " else "") + "%02d.%02d".format(Locale.ROOT, h, minute % 60)
            val sentence = Rewriter(now, text).rewrite(spoken.replace(found.range, clock))
            return try { Reading(text, sentence, now).entry() } catch (_: DateTimeException) { Entry(Kind.TODO, text) }
        }
        val said = text.substring(spoken.original(found.range))
        // "sahurda" ya da "iftara alarm kur": söylenen tek şey vakitse not onun adını alır.
        fun Entry.named() = if (this.kind == Kind.ALARM && this.text == NO_NAME) copy(text = momentTitle(found, said)) else this
        return listOf(when (found) {
            is Found.Clock -> read(found.minute, if (found.friday && !WEEKDAY.containsMatchIn(f.replaceRange(found.range, ""))) "cuma " else "").let {
                val clock = clockText(LocalTime.of(found.minute / 60, found.minute % 60))
                if (it.kind == Kind.ALARM) it.copy(hint = "“$said” için $clock seçildi").named() else it
            }
            is Found.Ask -> read(found.options.first()).let {
                // İş gibi durmuyorsa saat sormanın da anlamı yok.
                if (it.kind != Kind.ALARM) it else Entry(
                    Kind.TODO, text, hint = "“$said” saat kaçta? Seç ya da yaz", options = found.options,
                    momentName = Moments.GROUP_NAMES[found.group], shift = found.shift,
                )
            }
            is Found.Sun -> {
                val week = if (found.friday && !WEEKDAY.containsMatchIn(f.replaceRange(found.range, ""))) "cuma " else ""
                val e = read((Sky.usual(found.time, now.toLocalDate()).first() + found.shift).mod(1440), week)
                if (e.kind != Kind.ALARM) e else {
                    val day = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(e.alarmAt), zone).toLocalDate()
                    Entry(
                        Kind.TODO, text, hint = "“$said” saat kaçta? Seç ya da yaz", options = Sky.usual(found.time, day).map { (it + found.shift).mod(1440) },
                        momentName = if (found.time == SkyTime.SABAH_SONU) null else sunTitle(found, fold(said)).capitalizeTr(), shift = found.shift,
                    )
                }
            }
        })
    }

    private fun sunTitle(found: Found.Sun, f: String): String = when {
        "iftar" in f -> "iftar"
        "terav" in f -> "teravih"
        found.friday -> "cuma namazı"
        "namaz" in f -> mapOf(
            SkyTime.SABAH to "sabah", SkyTime.SABAH_SONU to "sabah", SkyTime.OGLE to "öğle", SkyTime.IKINDI to "ikindi",
            SkyTime.AKSAM to "akşam", SkyTime.YATSI to "yatsı",
        )[found.time].orEmpty() + " namazı"
        else -> SKY_TITLES.getValue(found.time)
    }

    private fun momentTitle(found: Found, said: String): String {
        val f = fold(said)
        val (name, shift) = when (found) {
            is Found.Clock -> found.name.replaceFirst("ogleden sonra", "öğleden sonra") to found.shift
            is Found.Sun -> sunTitle(found, f) to found.shift
            is Found.Ask -> said to 0
        }
        return (if (shift == 0) name else "$name, " + (if (shift < 0) "${-shift} dk önce" else "$shift dk sonra")).trim().capitalizeTr()
    }

    /**
     * Konuşurken söylenen ekleri çözücünün bildiği yalın hale getirir: "iftardan 15 dk öncesine alarm kur",
     * "3'ten sonrasına", "iftara alarm kur", "yemek saati için hatırlatıcı koy".
     */
    private fun spoken(folded: String): Mapped = Apart.join(Talk.plain(Typo.fix(Mapped(folded))))
        .replace(RIGHT_AROUND) { m -> m.groupValues[1] + " 15 dakika " + m.groupValues[2] }
        .replace(FROM_AROUND) { m -> m.groupValues[1] + m.groupValues[2] + " " + m.groupValues[3] }
        .replace(LEFT_TO) { "kala" }
        .replace(HOUR_AROUND) { m ->
            val (hour, minute, amount, way) = m.destructured
            "saat $hour${if (minute.isEmpty()) "" else ".$minute"}'ten ${amount.ifEmpty { "30 dakika" }} $way"
        }
        .replace(HOUR_FOR) { m -> "saat " + m.groupValues[1] }
        .replace(ONCE_A_YEAR) { "her yil" }
        .replace(NOT_THAT_DAY) { "" }
        .replace(MOMENT_UNTIL) { m ->
            // "iftara kadar sofrayı kur": iftardan önce.
            val said = m.groupValues[1]
            listOf(2, 1).filter { said.takeLast(it) in CASE_TO }.map { said.dropLast(it) }
                .flatMap { listOf(it, if (it.endsWith("g")) it.dropLast(1) + "k" else it) }
                .firstOrNull { it.length > 3 && it !in PART_NAMES && it != "oglen" && moments().knows(it) }?.let { name ->
                    val thick = name.last { it in "aeiou" }.let { it == 'a' || it == 'o' || it == 'u' }
                    name + (if (name.last() in "fstkchp") "t" else "d") + (if (thick) "an" else "en") + " once"
                }
        }
        .replace(WAKE_AT) { m -> "sabah saat ${m.groupValues[1]}'de" }
        .replace(WAKE_FOR) { m ->
            // "sabah namazına kaldır", "sahura uyandır"
            listOf(2, 1).filter { m.value.takeLast(it) in CASE_TO }.map { m.value.dropLast(it) }.firstOrNull { it.length > 3 && moments().knows(it) }?.let { "$it vakti" }
        }
        .replace(FOR_ALARM) { m ->
            // "iftara", "yemeğe", "öğle ezanı için": ancak bilinen bir vaktin adıysa.
            val said = m.groupValues[1]
            val names = if (m.groupValues[2].isNotEmpty()) listOf(said) else listOf(2, 1).flatMap { cut ->
                val name = said.dropLast(cut)
                if (said.takeLast(cut) !in CASE_TO) emptyList() else listOf(name, if (name.endsWith("g")) name.dropLast(1) + "k" else name)
            }
            names.firstOrNull { it.length > 2 && moments().knows(it) }?.let { "$it vakti" }
        }

    private var known: Pair<MyDay, Moments>? = null
    private fun moments(): Moments = known?.takeIf { it.first == MyDay.current }?.second
        ?: Moments(MyDay.current).also { known = MyDay.current to it }

    /** "sabah akşam 9.30da", "her gün sabah öğlen akşam" */
    private fun severalParts(m: Mapped): List<Mapped>? {
        val found = PART_LIST.find(m.s) ?: return null
        val clock = found.groupValues[4]
        val daily = EVERY_ANY.containsMatchIn(m.s)
        // "sabah akşam yemeği için et çıkar" iki vakit değildir.
        if (clock.isEmpty() && PART_NOUN.matchesAt(m.s, found.range.last + 1)) return null
        val parts = found.groupValues.subList(1, 4).filter { it.isNotEmpty() }
        val every = if (daily) "" else "her gun "
        return parts.map { m.replace(found.range, (every + it + clock).trim()) }
    }

    /** "30 dk sonra ve saat 18.00de", "29 aralık 10.00 ve 31 aralık 16.00", "10u 20 geçe bir de 4e çeyrek kala" */
    private fun severalMixed(m: Mapped): List<Mapped>? {
        val all = WHOLE_TIME.findAll(m.s).toList()
        for (first in all.indices) {
            var last = first
            while (last + 1 < all.size && MIX_JOINER.matches(m.s.substring(all[last].range.last + 1, all[last + 1].range.first))) last++
            if (last == first) continue
            val group = all.subList(first, last + 1)
            return group.map { m.replace(group.first().range.first..group.last().range.last, it.value) }
        }
        return null
    }

    /** "15 dk ve 30 dk sonra", "yarım saate bir de 1 saate" */
    private fun severalDelays(m: Mapped): List<Mapped>? = SEVERAL_DELAYS.find(m.s)?.let { found ->
        listOf(1, 2).map { m.replace(found.range, found.groupValues[it] + " sonra") }
    }

    /** "28 aralık ve 30 aralık 10.00", "bu salı ve perşembe 15.00" */
    private fun severalDates(m: Mapped): List<Mapped>? {
        SEVERAL_DATES.find(m.s)?.let { found -> return listOf(1, 2).map { m.replace(found.range, found.groupValues[it]) } }
        return THESE_DAYS.find(m.s)?.let { found ->
            WEEKDAY_NAME.findAll(found.value).map { m.replace(found.range, "bu " + it.value) }.toList()
        }
    }

    /** "9.00 ve 21.00", "sabah 8 akşam 8", "bugün 15te yarın 9da", "10.30 14.30 22.30" */
    private fun severalTimes(m: Mapped): List<Mapped>? {
        val all = MOMENT.findAll(m.s).filter { !UNIT.matchesAt(m.s, it.range.last + 1) }.toList()
        for (first in all.indices) {
            if (NOT_TIME_BEFORE.containsMatchIn(m.s.substring(0, all[first].range.first))) return null
            var last = first
            while (last + 1 < all.size && joined(m.s, all[last], all[last + 1])) last++
            val group = all.subList(first, last + 1)
            val end = group.last()
            // Sonuncusu mutlaka saate benzemeli: "2 ve 3 numara" değil.
            if (group.size < 2 || !(clear(end)) || BETWEEN.matchesAt(m.s, end.range.last + 1)) continue
            // "12.05 14.00" gün ve saattir.
            if (group.size == 2 && m.s.substring(group[0].range.last + 1, end.range.first).isBlank() && group[0].groupValues[4].toIntOrNull() in 1..12) {
                return null
            }
            val hours = group.map { it.groupValues[3].toInt() }
            if (hours.any { it > 24 }) continue
            // Biri 12'den büyükse hepsi 24 saatliktir: "8'de ve 20'de"
            val literal = hours.any { it > 12 } && group.all { it.groupValues[2].isEmpty() }
            var day = ""
            var part = ""
            return group.map { g ->
                val hour = g.groupValues[3].toInt()
                day = g.groupValues[1].ifEmpty { day }
                part = g.groupValues[2].ifEmpty { if (hour > 12) "" else part }
                val minute = g.groupValues[4].ifEmpty { if (g.groupValues[5].isNotEmpty()) "30" else "" }
                val time = when {
                    literal -> "%02d.%s".format(Locale.ROOT, hour, minute.ifEmpty { "00" })
                    g.groupValues[4].isNotEmpty() -> "${g.groupValues[3]}.$minute"
                    minute.isNotEmpty() -> "saat $hour bucuk"
                    else -> "saat $hour"
                }
                m.replace(group.first().range.first..end.range.last, listOf(day, part, time).filter { it.isNotEmpty() }.joinToString(" "))
            }
        }
        return null
    }

    private fun clear(m: MatchResult) = m.groupValues[2].isNotEmpty() || m.groupValues[4].isNotEmpty() || m.groupValues[6].isNotEmpty()

    private fun joined(s: String, a: MatchResult, b: MatchResult): Boolean {
        val between = s.substring(a.range.last + 1, b.range.first)
        if (JOINER.matches(between)) return true
        val newMoment = b.groupValues[1].isNotEmpty() || b.groupValues[2].isNotEmpty()
        return between.isBlank() && clear(a) && clear(b) && (newMoment || (a.groupValues[6].isNotEmpty() && b.groupValues[6].isNotEmpty()) || (a.groupValues[4].isNotEmpty() && b.groupValues[4].isNotEmpty()))
    }

    private inner class Reading(val text: String, val sentence: Mapped, val now: LocalDateTime) {
        val f = sentence.s

        val cuts = mutableListOf<IntRange>()

        /** "7.30'a alarm kur", "yarın 9'da ilacı hatırlat" */
        val command = ALARM_COMMAND.containsMatchIn(f) || REMIND_COMMAND.containsMatchIn(f)

        fun entry(): Entry {
            if (MOVING_HOLIDAY.containsMatchIn(f) && findTime(f, dry = true) != null) {
                return Entry(Kind.TODO, text, hint = "Bayramın tarihini yaz: 9 mart 10.00 gibi")
            }
            if (NTH_WEEKDAY.containsMatchIn(f)) return Entry(Kind.TODO, text, hint = "Bu tekrar yok; her ayın 5'i gibi yaz")
            shifted()?.let { return it }
            val every = INTERVAL.find(f)
            val later = relativeMatch(f)
            // "6 saatte bir şurup, 5 gün sonra kontrol": önce gelen geçerlidir.
            if (every != null && later != null && every.range.first < later.range.first) repeating()?.let { return it }
            relative()?.let { return it }
            repeating()?.let { return it }

            val date = findDate()
            val rest = if (date == null) f else mask(f, date.range)
            val time = findTime(rest) ?: usualTime(rest, date != null)
            if (time == null && HOW_OFTEN.find(f)?.let { !Context.describes(f, it.range) } == true) return needTime()
            if (time == null) return Entry(
                Kind.TODO, text, hint = if ((date != null && date.sure) || VAGUE.containsMatchIn(f)) NEED_CLOCK else null,
            )
            val hint = when {
                time.guessed -> "Saat yazmadın, ${clockText(time.time)} seçildi"
                YEARLY.containsMatchIn(f) && date == null -> "Her yıl için günü de yaz: 14 mart 10.00 gibi"
                else -> null
            }
            // "bu sabah 9.15" yarın sabah değildir; geçtiyse geçmiştir.
            val thisPart = THIS_PART.containsMatchIn(f) && !time.nextDay
            if (date == null) return alarm(if (time.today || thisPart) time.on(now.toLocalDate()) else time.next(now), hint, fixed = thisPart)
            if (!date.keep) cuts += date.range
            YEARLY.find(f)?.let { m ->
                cuts += m.range
                val yearly = Repeat(yearDay = Repeat.yearDay(if (time.nextDay) date.day.plusDays(1) else date.day))
                val anchor = time.on(date.day)
                return alarm(if (anchor > now) anchor else yearly.next(anchor, now), hint, yearly)
            }
            // "bugün 9da" saat 10'da yazıldıysa akşam dokuzdur.
            val said = time.on(date.day)
            val at = if (said <= now && !date.weekly && date.day == now.toLocalDate()) time.next(now).takeIf { it.toLocalDate() == date.day } ?: said else said
            // "salı 9.00" salı günü saat 10'da yazıldıysa gelecek salı demektir.
            if (at <= now && date.weekly) return alarm(at.plusWeeks(1), hint)
            return alarm(
                at, hint,
                // Yılı yazılmamış ve az önce geçmiş bir gün büyük ihtimalle geçmişi anlatır.
                fixed = (at == said && at < now.plusDays(270)) || YEAR.containsMatchIn(f),
            )
        }

        /** "15.00'ten 20 dk önce", "akşam 8'den yarım saat sonra", "uçak 19.30'da 2 saat öncesine" */
        fun shifted(): Entry? {
            val m = SHIFTED.find(f) ?: return null
            val (hours, half, minutes, way) = m.destructured
            val amount = Math.round((number(hours) + if (half.isNotEmpty()) 0.5 else 0.0) * 60 + number(minutes))
            if (amount <= 0) return null
            val before = !way.startsWith("sonra")
            val rest = mask(f, m.range)
            val date = findDate()
            val restNoDate = if (date == null) rest else mask(rest, date.range)
            val kept = cuts.toList()
            val time = findTime(restNoDate)
            // "15 dakika önce aradı": bağlandığı bir saat yok, geçmişi anlatıyor.
            if (time == null) return if (before) Entry(Kind.TODO, text) else null
            val timeEnd = lastTime!!.last
            val between = if (timeEnd < m.range.first) f.substring(timeEnd + 1, m.range.first) else "-"
            val attached = ABLATIVE_END.containsMatchIn(f.substring(0, timeEnd + 1)) && between.isBlank()
            // "15.00 teslimatından 10 dakika sonra"
            if (!before && !attached && !ABLATIVE_WORD.matches(between)) {
                cuts.clear(); cuts += kept
                return null
            }
            if (attached) cuts += lastTime!! else { cuts.clear(); cuts += kept }
            cuts += m.range
            if (date != null && !date.keep) cuts += date.range
            val base = if (date != null) time.on(date.day) else time.next(now)
            var at = base.plusMinutes(if (before) -amount else amount)
            if (date == null && at <= now) at = at.plusDays(1)
            return alarm(at, fixed = true, exact = true)
        }

        /** @param fixed Gün açıkça yazılmış ya da süre verilmiş: geçmiş zamanlı fiil olsa da ("masa ayırttım") ileridedir. */
        fun alarm(whenDue: LocalDateTime, said: String? = null, repeat: Repeat? = null, fixed: Boolean = false, exact: Boolean = false): Entry {
            var at = whenDue
            var hint = said
            if (told(fixed, repeat != null)) {
                return Entry(Kind.TODO, text, hint = "Yapılacak bir iş gibi durmuyor, alarm kurulmayacak")
            }
            val second = if (hint == null && CLOCK.findAll(f).count { !RANGE_END.matchesAt(f, it.range.last + 1) } > 1 &&
                CLOCK.containsMatchIn(fold(remaining())) && !RANGE_ANY.containsMatchIn(f)
            ) "Birden çok saat var, ilki alındı" else hint
            if (at <= now) return Entry(Kind.TODO, text, hint = "Bu saat geçti, alarm kurulmayacak")
            if (!exact) early(at, repeat)?.let { minutes ->
                val clock = clockText(at.toLocalTime())
                at = at.minusMinutes(minutes)
                if (repeat != null) at = repeat.next(at, now)
                hint = "Son saat $clock, $minutes dakika önce çalar"
                // Alarmın saati artık son saat değildir; o yüzden notta da yazar.
                cuts.remove(lastTime)
            }
            return Entry(Kind.ALARM, remaining(), at.atZone(zone).toInstant().toEpochMilli(), second ?: hint, repeat)
        }

        /** "17.00'ye kadar öde", "en geç 17.00'de": son anda çalması işe yaramaz. Kaç dakika önce çalacağını verir. */
        fun early(at: LocalDateTime, repeat: Repeat?): Long? {
            val clock = lastTime ?: return null
            if (repeat != null && (repeat.everyMin > 0 || at.toLocalTime() < LocalTime.of(0, 30))) return null
            val before = f.substring(0, clock.first)
            val after = f.substring(clock.last + 1)
            val latest = LATEST.containsMatchIn(before)
            if (!latest && !UNTIL.matchesAt(after, 0)) return null
            // "10.00'dan 12.00'ye kadar" aralıktır, "17.00'ye kadar çalış" o saatte biter.
            if (RANGE_FROM.containsMatchIn(fold(text)) || (!latest && LASTS.containsMatchIn(after))) return null
            return if (repeat != null) 30 else listOf(30L, 10L).firstOrNull { at.minusMinutes(it) > now }
        }

        /** Olmuş, iptal edilmiş ya da başkasının anlattığı bir şey mi? */
        fun told(fixed: Boolean, repeats: Boolean): Boolean {
            if (Rewriter.MOVED_MARK in f) return false
            val after = f.substring((lastTime?.last ?: -1) + 1)
            if (QUESTION.containsMatchIn(f) || HOPE.containsMatchIn(f)) return true
            // "sekreter yarın gel dedi" iş olabilir, "çıkacağını söyledi" haberdir.
            if (NEWS.containsMatchIn(after)) return true
            val task = TASK.containsMatchIn(LATE_REGRET.replace(after, ""))
            if (CANCELLED.containsMatchIn(if (task) after else f)) return true
            if (!task && GIVEN_UP.containsMatchIn(if (after.isBlank()) f else after)) return true
            if (!task && SAID_BY.containsMatchIn(after) && !HEALTH.containsMatchIn(f)) return true
            if (task || PLAN.containsMatchIn(f)) return false
            if (CANNOT.containsMatchIn(after)) return true
            if (HOURS_TOLD.containsMatchIn(f)) return true
            if (fixed) return false
            val rest = FILLER.replace(fold(remaining()), "")
            // "makineyi çalıştırdım 12.15te kapağını arala": saatten önceki fiil geçmişi, sonraki işi anlatır.
            val verbs = if (after.isBlank()) rest else FILLER.replace(after, "")
            return HOURS.containsMatchIn(f) || TOLD_END.containsMatchIn(rest) || PAST_ME.containsMatchIn(verbs) || PAST_IT.containsMatchIn(verbs) ||
                (repeats && HAPPENS.containsMatchIn(rest))
        }

        /** "10 dk sonra", "yarım saate", "3 gün sonra 15.00", "birazdan" */
        fun relative(): Entry? {
            SOON.find(f)?.let { m ->
                if (findTime(mask(f, m.range), dry = true) != null) return null
                cuts += m.range
                return alarm(now.plusMinutes(15), "15 dakika sonrası seçildi", fixed = true)
            }
            WITHIN.find(f)?.let { m ->
                val (hours, half, minutes) = m.destructured
                val amount = Math.round((number(hours) + if (half.isNotEmpty()) 0.5 else 0.0) * 60 + number(minutes))
                if (amount > 0 && findTime(mask(f, m.range), dry = true) == null) return alarm(now.plusMinutes(amount), fixed = true)
            }
            val m = relativeMatch(f) ?: return null
            cuts += m.range
            val (big, hours, half, minutes, seconds) = m.destructured
            if (big.isNotEmpty() && hours.isEmpty() && minutes.isEmpty() && seconds.isEmpty()) {
                // "3 gün sonra 15.00": gün buradan, saat cümlenin kalanından gelir.
                val date = later(now, big).toLocalDate()
                val rest = mask(f, m.range)
                val time = findTime(rest) ?: usualTime(rest, true)
                return alarm(if (time != null) time.on(date) else later(now, big), fixed = true)
            }
            val h = number(hours) + if (half.isNotEmpty()) 0.5 else 0.0
            val ms = Math.round(h * 3_600_000) + Math.round(number(minutes) * 60_000) + Math.round(number(seconds) * 1000)
            if (ms <= 0) return Entry(Kind.TODO, text)
            return alarm(later(now, big).plus(ms, ChronoUnit.MILLIS), fixed = true)
        }

        /** "her gün 9.00", "salı ve perşembe günleri 14.00", "6 saatte bir", "her ayın 15'i 10.00" */
        fun repeating(): Entry? {
            INTERVAL.find(f)?.let { m ->
                val (count, unit, plain) = m.destructured
                val minutes = when {
                    plain.startsWith("gun") -> 2 * 1440 // gün aşırı
                    plain.contains("hafta") -> 7 * 1440
                    plain.isNotEmpty() -> 60
                    else -> Math.round(
                        number(count) * when {
                            unit.startsWith("saat") -> 60
                            unit.startsWith("gun") -> 1440
                            unit.startsWith("hafta") -> 7 * 1440
                            else -> 1
                        }
                    ).toInt()
                }
                if (minutes !in 1..366 * 1440) return null
                val repeat = if (minutes == 1440 && !unit.startsWith("saat")) Repeat(days = Repeat.EVERY_DAY) else Repeat(everyMin = minutes)
                val night = NIGHT_TOO.find(f)
                val every = if (minutes < 240) repeat.copy(night = night != null) else repeat
                var rest = mask(f, m.range)
                if (night != null) {
                    rest = mask(rest, night.range)
                    cuts += night.range
                }
                val date = findDate(rest)
                val time = findTime(if (date == null) rest else mask(rest, date.range))
                cuts += m.range
                if (date != null && time != null) cuts += date.range
                val start = if (time == null) null else STARTING.matchAt(f, lastTime!!.last + 1)
                val hint = when {
                    every.night -> "Gece de çalar"
                    every.quiet().on -> "${Quiet.current.label} arası çalmaz"
                    else -> null
                }
                return when {
                    time == null && minutes >= 1440 && !unit.startsWith("saat") -> needTime()
                    time == null -> alarm(every.next(now.plusMinutes(minutes.toLong()), now), hint, every)
                    // "11.00'den başlayarak 2 saatte bir"
                    start != null -> {
                        cuts += lastTime!!
                        cuts += start.range
                        val first = if (date != null) time.on(date.day) else time.next(now)
                        alarm(every.next(first, first.minusMinutes(1)), hint, every)
                    }
                    // "6 saatte bir 8.00": bugünün 8.00'inden sayılır.
                    minutes < 1440 -> alarm(every.next(time.on(now.toLocalDate()), now), hint, every)
                    date != null -> alarm(time.on(date.day).let { if (it <= now) it.plusWeeks(1) else it }, hint, every)
                    else -> alarm(time.next(now), hint, every)
                }
            }
            MONTHLY.find(f)?.let { m ->
                val day = m.groupValues[1].toInt()
                if (day !in 1..31) throw DateTimeException("gün yok")
                return repeatAt(Repeat(monthDay = day), m.range)
            }
            DAY_SET.find(f)?.let { m ->
                EVERY_PART.find(f)?.let { every -> cuts += every.range }
                return repeatAt(Repeat(days = m.groupValues[1].toInt()), m.range)
            }
            for ((pattern, days) in DAY_GROUPS) pattern.find(f)?.let { 
                EVERY_PART.find(f)?.let { every -> cuts += every.range } // "hafta içi her sabah 7"
                return repeatAt(Repeat(days = days), it.range)
            }
            WEEKDAY_LIST.findAll(f).forEach { m ->
                val names = WEEKDAY_NAME.findAll(m.groupValues[2]).map { WEEKDAYS.indexOf(it.value) }.toSet()
                val marked = m.groupValues[1].isNotEmpty() || m.groupValues[3].isNotEmpty() || PLURAL.containsMatchIn(m.groupValues[2])
                if (marked || names.size > 1) return repeatAt(Repeat(days = names.sumOf { 1 shl it }), m.range)
            }
            // "her sabah 7", "akşamları 8'de": yalnızca "her" çıkarılır, gün bölümü saatle birlikte okunur.
            EVERY_PART.find(f)?.let { return repeatAt(Repeat(days = Repeat.EVERY_DAY), it.range) }
            if (PLURAL_PART.containsMatchIn(f)) return repeatAt(Repeat(days = Repeat.EVERY_DAY), null)
            return null
        }

        fun repeatAt(repeat: Repeat, range: IntRange?): Entry {
            val rest = if (range == null) f else mask(f, range)
            val time = findTime(rest) ?: usualTime(rest, true) ?: return needTime()
            if (range != null) cuts += range
            // "her cuma gece 1" cumayı izleyen gecedir.
            val shifted = if (time.nextDay && repeat.days != 0) {
                Repeat(days = (repeat.days shl 1 and 127) or (repeat.days shr 6))
            } else repeat
            val at = shifted.next(time.time.atDate(now.toLocalDate()), now)
            return alarm(at, if (time.guessed) "Saat yazmadın, ${clockText(time.time)} seçildi" else null, shifted)
        }

        fun needTime() = Entry(Kind.TODO, text, hint = "Tekrar için saat de yaz: her gün 9.00 gibi")

        /** Tarih, saat ve "hatırlat", "alarm kur" gibi sözler çıkarıldıktan sonra kalan not. */
        fun remaining(): String {
            val gone = BooleanArray(text.length)
            for (cut in cuts) for (i in sentence.original(cut)) gone[i] = true
            var left = buildString {
                text.forEachIndexed { i, c -> if (!gone[i]) append(c) else if (i > 0 && !gone[i - 1]) append(' ') }
            }.replace(SPACES, " ").trim()
            LEAD.find(fold(left))?.let { if (LEAD_TIME.containsMatchIn(f)) left = left.substring(it.value.length) }
            // "anneme ilacını hatırlat": iş zaten birine hatırlatmak.
            val forOther = FOR_OTHER.containsMatchIn(fold(left))
            if (!forOther && (command || WARN_ME.containsMatchIn(fold(left)) || TELL_BEFORE.containsMatchIn(f))) for (pattern in listOfNotNull(TELL.takeIf { TELL_BEFORE.containsMatchIn(f) }, ALARM_COMMAND, REMIND_COMMAND, FOR_ME)) {
                pattern.find(fold(left))?.let { left = left.removeRange(it.range).replace(SPACES, " ").trim() }
            }
            left = left.trim(' ', ',', ';', '-', '–', ':', '|', '.')
            return if (left.isEmpty() || fold(left) == "alarm") NO_NAME else left
        }

        /** @param s Tekrar sözü gizlenmiş cümle: "3.5 saatte bir" 3 Mayıs değildir. */
        fun findDate(s: String = f): FoundDate? {
            val today = now.toLocalDate()
            FULL_DATE.find(s)?.let { m ->
                val (d, mo, y) = m.destructured
                return FoundDate(withWeekday(m.range), LocalDate.of(y.toInt(), mo.toInt(), d.toInt()))
            }
            // "12.05 14.00": iki sayı varsa ilki gün ve aydır. Tek başına 12.05 saattir.
            SHORT_DATE.find(s)?.let { m ->
                val day = m.groupValues[1].toInt()
                val month = m.groupValues[2].toInt()
                if (month in 1..12 && day in 1..31 && findTime(mask(s, m.range), dry = true) != null) {
                    return FoundDate(withWeekday(m.range), upcoming(today, day, month))
                }
            }
            DAY_OF_MONTH.find(s)?.let { m ->
                val day = m.groupValues[1].toInt()
                if (day !in 1..31) throw DateTimeException("gün yok")
                val date = (0L..12L).map { YearMonth.from(today).plusMonths(it) }
                    .first { it.lengthOfMonth() >= day && it.atDay(day) >= today }.atDay(day)
                return FoundDate(m.range, date)
            }
            MONTH_DATE.find(s)?.let { m ->
                val month = MONTHS.indexOf(m.groupValues[2]) + 1
                val day = m.groupValues[1].toInt()
                val year = m.groupValues[3].toIntOrNull()
                val date = if (year != null) LocalDate.of(year, month, day) else upcoming(today, day, month)
                return FoundDate(withWeekday(m.range), date)
            }
            WEEKEND_ONCE.find(s)?.let { m ->
                return FoundDate(m.range, today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY)), weekly = true)
            }
            WEEKDAY.find(s)?.let { m ->
                val day = DayOfWeek.of(WEEKDAYS.indexOf(m.groupValues[2]) + 1)
                val prefix = m.groupValues[1]
                val date = when {
                    prefix.contains("hafta") ->
                        today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).with(TemporalAdjusters.nextOrSame(day))
                    prefix.startsWith("gelecek") || prefix.startsWith("onumuzdeki") -> today.with(TemporalAdjusters.next(day))
                    else -> today.with(TemporalAdjusters.nextOrSame(day))
                }
                return FoundDate(m.range, date, weekly = true, sure = prefix.isNotEmpty(), keep = until(m.range))
            }
            DAY_WORD.find(s)?.let { m ->
                val word = m.groupValues[1]
                val plus = when {
                    word.startsWith("bugun") -> 0L
                    word.startsWith("yarindan") -> 2L
                    word.startsWith("yarin") || word == "yrn" || word.startsWith("ertesi") -> 1L
                    word.contains("hafta") -> 7L
                    else -> 2L
                }
                return FoundDate(m.range, today.plusDays(plus), keep = until(m.range))
            }
            return null
        }

        /** "cumaya kadar": tarih cümlenin anlamına bağlı, nottan çıkarılmaz. */
        fun until(range: IntRange) = UNTIL.matchesAt(f, range.last + 1)

        /** "12 mayıs salı": yanındaki gün adı da tarihin parçasıdır. */
        fun withWeekday(range: IntRange): IntRange =
            WEEKDAY_AFTER.matchAt(f, range.last + 1)?.let { range.first..it.range.last } ?: range

        /** Yılı yazılmamış tarih; 29 Şubat gibi günler için geçerli olan ilk yıl aranır. */
        fun upcoming(today: LocalDate, day: Int, month: Int): LocalDate =
            (today.year..today.year + 8).firstNotNullOfOrNull { y ->
                runCatching { LocalDate.of(y, month, day) }.getOrNull()?.takeIf { it >= today }
            } ?: throw DateTimeException("gün yok")

        /** Saat yazılmamış ama "yarın akşam", "bu sabah", "akşama" denmişse o bölümün alışılmış saati. */
        fun usualTime(s: String, dated: Boolean): FoundTime? {
            // "sabah yıldızı pastanesinden yarın ikindi": ad olmayan bölüm öncelikli.
            val all = PART_ALONE.findAll(s).toList().sortedBy { PART_THING.matchesAt(s, it.range.last + 1) }
            for (m in all) {
                val word = m.groupValues[1]
                val dative = m.groupValues[2].isNotEmpty()
                val thisDay = word.startsWith("bu ")
                // "akşamüstü", "sabahleyin", "öğleden sonra" bir işin adı olamaz.
                val adverb = word.endsWith("leyin") || part(word) in ADVERBS
                if (!adverb && PART_NOUN.matchesAt(s, m.range.last + 1)) continue // "akşam yemeği"
                // Tarihsiz ve eksizse daha dikkatli bakılır: "gece lambası al", "gece gürültü yapıyor"
                if (!dated && !dative && !thisDay && !word.endsWith("leyin") &&
                    (PART_THING.matchesAt(s, m.range.last + 1) || (!adverb && HAPPENS.containsMatchIn(s)))
                ) continue
                // "geceleri çalışan eczane bul", "gece terliği al"
                if (Context.describes(s, m.range) || (!dated && !dative && !adverb && !thisDay && Context.names(s, m.range))) continue
                val part = part(word)
                val minute = MyDay.current.minute(if (part == "aksamuzeri") "aksamustu" else if (part.startsWith("ogle") && part != "ogleden sonra") "ogle" else part)
                val (h, min) = minute / 60 to minute % 60
                cuts += m.range
                return FoundTime(h, min, part, spoken = false, literal = true, guessed = true, today = thisDay)
            }
            WORK_END.find(s)?.let { m ->
                cuts += m.range
                val noon = m.value.startsWith("ogle")
                return FoundTime(if (noon) 12 else 18, if (noon) 30 else 0, "", spoken = false, literal = true, guessed = true)
            }
            return null
        }

        /** @param dry Yalnızca saat var mı diye bakılır, nottan bir şey çıkarılmaz. */
        /** "akşam yemeği 8.30" akşamdır ama "akşam yemeği için 11.30da kasaba uğra" değildir. */
        fun partElsewhere(s: String, hour: Int): String {
            val m = PART.find(s) ?: return ""
            // "öğleden sonra bakmaz yarın 9.00da ol": araya başka gün girdiyse o bölüm bu saatin değildir.
            val clockAt = lastTime?.first ?: 0
            val clockEnd = lastTime?.last ?: 0
            if (clockEnd in 1 until m.range.first && DAY_BETWEEN.containsMatchIn(f.substring(clockEnd + 1, m.range.first))) return ""
            if (clockAt > m.range.last && DAY_BETWEEN.containsMatchIn(f.substring(m.range.last + 1, clockAt))) return ""
            return if (PART_NOUN.matchesAt(s, m.range.last + 1) && (hour !in 5..10 || !MEAL.matchesAt(s, m.range.last + 1))) "" else m.groupValues[1]
        }

        var lastTime: IntRange? = null

        fun findTime(s: String, dry: Boolean = false): FoundTime? {
            val before = cuts.toList()
            val time = searchTime(s)
            if (dry) {
                cuts.clear()
                cuts += before
            }
            return time
        }

        private fun searchTime(s: String): FoundTime? {
            for (m in CLOCK.findAll(s)) {
                val hourText = m.groupValues[2]
                val hour = hourText.toInt()
                val minute = m.groupValues[3].toInt()
                if (hour > 24 || minute > 59 || (hour == 24 && minute > 0)) continue
                if ((m.groupValues[4].isEmpty() && UNIT.matchesAt(s, m.range.last + 1)) || NOT_TIME_BEFORE.containsMatchIn(s.substring(0, m.range.first))) continue
                // "14.30-15.30" aralığında ilk saat alınır ama aralık notta kalır.
                val range = RANGE_END.matchesAt(s, m.range.last + 1) || BETWEEN_NEXT.matchesAt(s, m.range.last + 1)
                return found(s, m, hour % 24, minute, m.groupValues[1], spoken = false, literal = hourText.length > 1, keep = range)
            }
            BETWEEN_HOURS.find(s)?.let { m -> // "14-15 arası", "akşam 7 ile 8 arasında"
                val hour = m.groupValues[2].toInt()
                if (hour in 0..23) return found(s, m, hour, 0, m.groupValues[1], keep = true, suffix = 9)
            }
            for (m in SAAT_DIGITS.findAll(s)) { // "saat 1530", "saat 15 30"
                val hour = m.groupValues[2].toInt()
                val minute = m.groupValues[3].toInt()
                if (hour > 23 || minute > 59 || UNIT.matchesAt(s, m.range.last + 1)) continue
                return found(s, m, hour, minute, m.groupValues[1], literal = m.groupValues[2].length > 1)
            }
            for (m in PAST_TO.findAll(s)) { // "8'i 10 geçe", "sekize çeyrek kala"
                val (part, said, minuteText, way) = m.destructured
                val hourText = said.trim(' ', '\'')
                val hour = INFLECTED[hourText.replace(SPACES, " ")] ?: hourText.takeWhile { it.isDigit() }.toIntOrNull() ?: continue
                if (hour > 23 || (way == "var" && Regex("on[au]|bir[ei]").matches(hourText) && !m.value.contains("saat"))) continue // "ona 10 var"
                val minute = if (minuteText == "ceyrek") 15 else number(minuteText).toInt()
                if (minute !in 1..59) continue
                val past = way.startsWith("gec")
                val real = if (past) hour else if (hour == 1) 12 else (hour + 23) % 24
                return found(s, m, real, if (past) minute else 60 - minute, part, suffix = 9)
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
                if (m.groupValues[2] == "bir" && m.groupValues[4].isEmpty()) continue // "gece bir film izle"
                return found(s, m, hour, if (m.groupValues[3].isEmpty()) 0 else 30, m.groupValues[1])
            }
            for (m in HALF_HOUR.findAll(s)) {
                val hour = hour(m.groupValues[2]) ?: continue
                return found(s, m, hour, 30, m.groupValues[1], suffix = 3)
            }
            for (m in AT_HOUR.findAll(s)) {
                if (FRACTION.matchesAt(s, m.range.last + 1)) continue // "3'te 1"
                val hour = hour(m.groupValues[2]) ?: continue
                return found(s, m, hour, 0, "", suffix = 3)
            }
            for (m in WORD_AT_HOUR.findAll(s)) { // "yedide ara"
                if (FRACTION.matchesAt(s, m.range.last + 1)) continue
                // "Beste'yi ara" ile "beşte ara" karışmasın.
                if (m.value == "beste" && 'ş' !in text.substring(sentence.original(m.range)).lowercase()) continue
                return found(s, m, INFLECTED.getValue(m.value.replace(SPACES, " ")), 0, "", suffix = 9)
            }
            for (m in ABOUT_HOUR.findAll(s)) { // "8 gibi ara"
                val hour = hour(m.groupValues[2]) ?: continue
                return found(s, m, hour, 0, "", keep = UNTIL.matchesAt(s, m.range.last + 1), suffix = 9)
            }
            return null
        }

        fun found(
            s: String, m: MatchResult, hour: Int, minute: Int, part: String,
            spoken: Boolean = true, literal: Boolean = false, keep: Boolean = false, suffix: Int = 4,
        ): FoundTime {
            // "15.00'e kadar", "15.00'ten sonra": saat cümlenin anlamına bağlı, nottan çıkarılmaz.
            val ending = m.groupValues.getOrElse(suffix) { "" }.trim(' ', '\'')
            val removable = ending.isEmpty() || ending in LOCATIVE || (ending in DATIVE && !UNTIL.matchesAt(s, m.range.last + 1))
            lastTime = m.range
            if (!keep && removable) cuts += m.range
            // Gün bölümü saate bitişik değilse de geçerlidir: "akşam mehmeti ara 8.30"
            val dayPart = part.ifEmpty { partElsewhere(mask(s, m.range), hour) }
            // "7'de uyandır" akşam 7 değildir.
            val waking = dayPart.isEmpty() && !literal && hour in 4..11 && WAKE.containsMatchIn(f)
            return FoundTime(hour, minute, if (waking) "sabah" else part(dayPart), spoken, literal || hour == 0)
        }
    }

    private class FoundDate(
        val range: IntRange, val day: LocalDate, val weekly: Boolean = false, val sure: Boolean = true,
        val keep: Boolean = false,
    )

    /**
     * @param spoken "saat 8", "8'de" gibi konuşma dili; dakikalı yazım (8.00) değil.
     * @param literal "09.30", "15.00" gibi 24 saatlik olduğu belli yazım.
     */
    private class FoundTime(
        val hour: Int, val minute: Int, val part: String, val spoken: Boolean, val literal: Boolean,
        /** Saat yazılmadı, gün bölümünden seçildi. */
        val guessed: Boolean = false,
        val today: Boolean = false,
    ) {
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
        val time: LocalTime = LocalTime.of(hour24, minute)

        /** "yarın gece 2" yarını izleyen gecedir. */
        val nextDay = night || (part.startsWith("aksam") && hour24 == 0)

        fun on(day: LocalDate): LocalDateTime = time.atDate(if (nextDay) day.plusDays(1) else day)

        /** Gün yazılmadıysa sıradaki. "saat 8" sabah 10'da yazıldıysa akşam 8'dir. */
        fun next(now: LocalDateTime): LocalDateTime {
            val options = mutableListOf(time)
            if (spoken && part.isEmpty() && !literal && hour in 7..11) options += time.plusHours(12)
            return options.flatMap { t -> listOf(t.atDate(now.toLocalDate()), t.atDate(now.toLocalDate().plusDays(1))) }
                .filter { it > now }.min()
        }
    }

    companion object {
        private val NARRATED = Regex("[iu]yor(?:lar)?$")
        private val OTHER_DAY = Regex("(?<![a-z0-9])(?:pazartesi|sali|carsamba|persembe|cuma|cumartesi|pazar(?!\\s+kurul)|yarin|bugun|kadar)(?![a-z])")
        /** Uzun notta yalnızca saati olabilecek satırlar çözülür; her harfte bütün sayfayı okumak yazmayı yavaşlatırdı. */
        private val TIMELY = Regex("[0-9][.:][0-9]{2}|saat|[0-9]\\s*'?(?:da|de|ta|te)(?![a-z])|yarin|bugun|aksam|sabah|oglen|ocak|subat|mart|nisan|mayis|haziran|temmuz|agustos|eylul|ekim|kasim|aralik|sonra")
        private val LINE_OR_SENTENCE = Regex("\\n|(?<=[a-zçğıöşü0-9][.!?])\\s+(?=[^0-9])")
        private val RHYTHM = Regex("(?<![a-z0-9])(?:her\\s?gun\\s+hafta\\s?ici|(?:her\\s+)?hafta\\s?ici(?:\\s+her\\s+gun)?|hafta\\s?sonlari|her\\s?(?:gun|sabah|aksam)|her\\s+(?:pazartesi|sali|carsamba|persembe|cuma|cumartesi|pazar)|(?:pazartesi|sali|carsamba|persembe|cuma|cumartesi|pazar)(?:l[ae]r[iu]|\\s+(?:gunleri|sabahlari|aksamlari)))(?![a-z0-9])")
        private val REMIND_END = Regex("\\s+hat[ıi]rlat\\s*$", RegexOption.IGNORE_CASE)
        private val START_DAY = Regex("(\\d{2})\\.(\\d{2})\\.(\\d{4})${Rewriter.START}\\s*")
        /** Ne kadar sık olduğu belli, saati belli değil. */
        private val HOW_OFTEN = Regex(
            "(?<![a-z0-9])(?:(?:gunde|haftada|ayda|yilda)\\s+(?:\\d{1,2}|bir|iki|uc|dort|bes|alti|birkac|bir\\s+kac)(?:\\s+(?:kez|kere|defa|gun|sefer))|(?:haftada|ayda|yilda)\\s+(?:bir|1)|" +
                "arada\\s+(?:bir|sirada)|ara\\s+sira|zaman\\s+zaman|sik\\s+sik|duzenli\\s+olarak)(?![a-z0-9])"
        )
        private const val NO_NAME = "Hatırlatma"
        private val PICKED = Regex("\\s*(\\S.*\\S)\\s+([01]?\\d|2[0-3]):([0-5]\\d)\\s*")
        private val EVENT_SPAN = Regex("(?<![a-z0-9])[a-z]+(?:[dt][ae]n|[iu]nc[ae])\\s+(?:[a-z0-9]+\\s+){0,2}[a-z0-9]+\\s*(?:saat|sa|dakika|dakka|dk|dak)\\s+(?:sonra|once|evvel)(?![a-z])")
        private val SPAN = Regex("(?:saat|sa|dakika|dakka|dk|dak)(?![a-z])")
        private val SKY_TITLES = mapOf(
            SkyTime.SAHUR to "sahur", SkyTime.IMSAK to "imsak", SkyTime.SABAH to "sabah ezanı", SkyTime.GUNES to "gün doğumu",
            SkyTime.SABAH_SONU to "sabah namazı", SkyTime.OGLE to "öğle ezanı", SkyTime.IKINDI to "ikindi ezanı", SkyTime.AKSAM to "akşam ezanı",
            SkyTime.GUNBATIMI to "gün batımı", SkyTime.YATSI to "yatsı ezanı",
        )
        const val NEED_CLOCK = "Alarm için saat de yaz: 9.30 gibi"
        private const val L = "(?<![\\p{L}\\p{N}.,:/₺\\$€£%])"
        private const val R = "(?![\\p{L}\\p{N}])"
        private const val WORD_NUM = "(?:on\\s+bir|on\\s+iki|on\\s+bes|yirmi\\s+bes|kirk\\s+bes|bir|iki|uc|dort|bes|alti|yedi|" +
            "sekiz|dokuz|on|yirmi|otuz|kirk|elli)"
        private const val NUM = "(?:\\d{1,4}(?:[.,]\\d{1,2})?|$WORD_NUM)"
        private const val HOUR = "(\\d{1,2}|$WORD_NUM)"
        private const val PART_NAME = "(?:sabah|ogleden\\s+sonra|ogleyin|oglen|ogle|ikindi|aksamustu|aksamuzeri|aksam|gece)"
        private const val PART_WORDS = "(?:bu\\s+)?$PART_NAME(?:lari|leri|leyin|si|i)?(?:nda|nde)?"
        private val LOCATIVE = setOf("de", "da", "te", "ta", "deki", "daki", "teki", "taki")
        private val DATIVE = setOf("e", "a", "ye", "ya")
        private const val ENDING = "(?:deki|daki|teki|taki|de|da|te|ta|den|dan|ten|tan|ye|ya|yi|yu|e|a|i|u)"
        /** Saatten sonraki ek: 15.00'te, 15.00te, 15.00 te */
        private const val SUFFIX = "(\\s?'\\s?$ENDING|$ENDING|\\s(?:de|da|te|ta))?$R(?:\\s+(?:gibi|civari|civarinda|sularinda|suralarinda|dolaylarinda|dogru)$R)?"

        private val NUMBERS = mapOf(
            "bir" to 1, "iki" to 2, "uc" to 3, "dort" to 4, "bes" to 5, "alti" to 6, "yedi" to 7, "sekiz" to 8,
            "dokuz" to 9, "on" to 10, "on bir" to 11, "on iki" to 12, "on bes" to 15, "yirmi" to 20,
            "yirmi bes" to 25, "otuz" to 30, "kirk" to 40, "kirk bes" to 45, "elli" to 50,
        )
        private val MONTHS = listOf(
            "ocak", "subat", "mart", "nisan", "mayis", "haziran", "temmuz", "agustos", "eylul", "ekim", "kasim", "aralik",
        )
        private val WEEKDAYS = listOf("pazartesi", "sali", "carsamba", "persembe", "cuma", "cumartesi", "pazar")

        private const val SPOKEN_AMOUNT = "(?:\\d{1,3}|yarim|ceyrek|on\\s+bes|yirmi\\s+bes|kirk\\s+bes|bir|iki|uc|dort|bes|on|yirmi|otuz|kirk|elli)(?:\\s+bucuk)?\\s*(?:saat|sa|dakika|dakka|dk|dak)"
        private const val AROUND_END = "(?:y[ae]|s[iu](?:n[ae]|nd[ae])?)$R(?:\\s+icin$R)?"
        private const val SET_ALARM = "(?=\\s+(?:bir?\\s+)?(?:alarm|alrm|alram|hatirlatici)\\s+(?:kur|koy|ekle|ayarla))"
        private val FROM_AROUND = Regex("([a-z0-9]'?[dt][ae]n)(\\s+$SPOKEN_AMOUNT)?\\s+(once|sonra)$AROUND_END")
        /** "yemekten hemen sonra": acele, yarım saat beklemez. */
        private val RIGHT_AROUND = Regex("([a-z0-9]'?[dt][ae]n)\\s+hemen\\s+(once|sonra)")
        private val HOUR_AROUND = Regex("$L(?:saat\\s+)?(\\d{1,2})(?:[.:](\\d{2}))?\\s?'?[dt][ae]n\\s+(?:($SPOKEN_AMOUNT)\\s+(?=(?:once|sonra)$R)|(?=(?:once|sonra)\\s+(?:bir?\\s+)?(?:alarm|alrm|alram|hatirla)))(once|sonra)")
        private val LEFT_TO = Regex("(?<=[a-z]\\s)kalaya$R")
        private val HOUR_FOR = Regex("$L(?:saat\\s+)?(\\d{1,2}(?:[.:]\\d{2})?)(?:\\s?'?(?:y?[ae])|\\s+icin)$SET_ALARM")
        private val FOR_ALARM = Regex("$L((?:(?:sabah|ogle|ikindi|aksam|yatsi|cuma|gun)\\s+)?[a-z]+)(\\s+(?:icin|(?:saati|vakti|zamani)(?:ne|\\s+icin)?))?$SET_ALARM")
        /** "bu cuma değil haftaya cuma": söylenip geri alınan gün. */
        private val NOT_THAT_DAY = Regex("$L(?:(?:bu|haftaya)\\s+)?(?:bugun|yarin|$DAYS)(?:\\s+(?:sabah|aksam|gece|ogle|oglen)[iu]?)?\\s+degil\\s+(?=(?:(?:bu|haftaya|gelecek|onumuzdeki)\\s+)?(?:bugun|yarin|obur|haftaya|$DAYS))")
        private val ONCE_A_YEAR = Regex("${L}yilda\\s+(?:bir|1)(?:\\s+(?:kez|kere|defa))?(?=\\s+\\d{1,2}\\s+[a-z]{4,})")
        private val MOMENT_UNTIL = Regex("$L(?<![dt][ae]n\\s)((?:(?:sabah|ogle|ikindi|aksam|yatsi|cuma)\\s+)?[a-z]+)\\s+kadar$R(?!.*$L(?:uyu|calis|bekle|dinlen|otur|kal|yat|dur|sur|acik|kapali|devam|oruc))")
        /** "beni 8'e kaldır" */
        private val WAKE_AT = Regex("(?<![a-z0-9.,:]|sabah\\s|saat\\s|aksam\\s|gece\\s)([4-9]|1[01])\\s?'?(?:y?[ae])(?=\\s+(?:beni\\s+|bizi\\s+)?(?:kaldir|uyandir)$R)")
        private val WAKE_FOR = Regex("$L(?:(?:sabah|ogle|ikindi|aksam|yatsi|cuma)\\s+)?[a-z]+[ae](?=\\s+(?:beni\\s+|bizi\\s+)?(?:kaldir|uyandir|kalk|uyan)$R)")
        private val CASE_TO = setOf("a", "e", "ya", "ye", "na", "ne")

        private val SPACES = Regex("\\s+")
        private val IDEA = Regex("^fikir(?!\\s+(?:alisveris|ayrilig|ayrilik|birlig|defter|belirt|al$R|almak|sor$R|danis|sahib))(?:\\s*[\\-:!]\\s*|\\s+|$)")
        /** "olur", "artar", "kazanırız", "biter", "kaybetmeyiz", "şaşırmam" */
        private const val RESULT = "[a-z]*(?:[aeiu]r|[aeiu]r[iu]m|[aeiu]r[iu]z|[aeiu]rlar|[aeiu]rler|maz|mez|mam|mem|m[ae]y[iu]z)"
        private const val WISH = "(?!(?:sarimsak|imsak|yuksek|tirsak|aksam|dirsek)$R)(?:[a-z]{2,}(?:sak|sek|sam|sem)|[a-z]*olsa(?:lar)?)$R"
        private val IDEA_LIKE = listOf(
            // "... taksak dağınıklık biter", "... olsa çok ilginç olur"
            Regex("$L$WISH\\s+(?:\\S+\\s+){0,7}?$RESULT(?:\\s+(?:aslinda|bence|gibi|sanki))?\\s*[.!]*$"),
            // "... yeşil olsa", "... paketler yapsak", "... eklesek mi", "... assak nasıl olur"
            Regex("$L(?:\\S+\\s+){2,}$WISH(?:\\s+(?:mi|nasil(?:\\s+olur)?|ya|bence|aslinda|keske))?\\s*[?.!]*$"),
            Regex("$L(?:aklima\\s+(?:bir\\s+)?(?:fikir|sey)\\s+geldi|bir\\s+fikrim\\s+var)$R"),
            // "el yapımı fincan seti alabiliriz aslında"
            Regex("[a-z]+(?:abiliriz|ebiliriz)\\s+(?:aslinda|bence|belki)\\s*[.!]*$"),
        )
        /** Kendine verilen iş, koşullu iş ya da günü belli plan: "alsam iyi olur", "gelirse haber ver", "yarın gitsek" */
        private val IDEA_NOT = Regex(
            "$L[a-z]+(?:sam|sem|sak|sek)\\s+(?:cok\\s+)?(?:iyi|fena)\\s+(?:olur|olacak|olmaz|olmazdi)$R|" +
                "$L(?:lazim|gerekiyor|unutma|unutmayalim|bugun|yarin|bu\\s+(?:sabah|aksam|gece|hafta)|haftaya|$DAYS)$R|" +
                "\\d[.:]\\d{2}|\\d'?[dt][ae]$R|$L[a-z]+(?:[aeiu]rsa|[aeiu]rse|mazsa|mezse)$R"
        )
        private val NOTE = Regex("^not\\s*:\\s*")
        private val YEARLY = Regex("$L(?:(?:her|butun)\\s+(?:yil|sene)(?:nin|in)?|yilda\\s+(?:bir|1)(?:\\s+(?:kez|kere|defa))?|her(?=\\s+\\d{1,2}\\s+(?:ocak|subat|mart|nisan|mayis|haziran|temmuz|agustos|eylul|ekim|kasim|aralik)))$R")
        /** "en geç 17.00'de", "en geç yarın 17.00'ye kadar" */
        private val LATEST = Regex("${L}en\\s+gec\\s+(?:\\S+\\s+){0,3}$")
        private val RANGE_FROM = Regex("(?:\\d|$L(?:bir|iki|uc|dort|bes|alti|yedi|sekiz|dokuz|on|bucuk))'?\\s?[dt][ae]n\\s+(?:\\S+\\s+){0,3}?kadar$R")
        private val OLSUN_END = Regex("[,\\s]+(?:dur|yok|hayır|hayir|pardon|dedim\\s+ya)\\s+(?:saat\\s+)?\\d{1,2}(?:[.:]\\d{2}|\\s+buçuk|\\s+bucuk)?(?:'?[dt][ae])?(?:\\s+olsun)?\\s*$", RegexOption.IGNORE_CASE)
        private val NAP = Regex("$L(?:ogle|ikindi|ogleden\\s+sonra)\\s+uyku[a-z]*\\s+(?:uyan|kalk)")
        private val LASTS = Regex("$L(?:uyu|calis(?!tir)|bekle|dinlen|otur|kal(?!dir|em)|yat(?!ir)|dur(?!dur)|sur(?!ucu)|acik|kapali|devam|oruc|ac\\s+kal|tut|nobet|izle|izin|mesai|ders|kurs)[a-z]*")
        private val SOON = Regex("$L(?:(?:cok\\s+)?az\\s+sonra|birazdan|biraz\\s+sonra|az[i]?cik\\s+sonra|birkac\\s+dakika(?:ya|\\s+sonra)|(?:kisa|az)\\s+bir\\s+(?:sure|zaman)\\s+sonra)$R")

        private val ALARM_COMMAND = Regex("$L(?:icin\\s+|diye\\s+)?(?:bir?\\s+)?(?:alarm|alrm|alram|hatirlatici)\\s+(?:kur|kurar\\s+misin|kursana|koy|ekle|ayarla)$R[.!?]*")
        private val REMIND_COMMAND = Regex("(?:$L)(?:diye\\s+)?(?:hatirlat|htrlat|hatrlat|hatirlatir\\s+misin|hatirlatsana|bana\\s+haber\\s+ver|beni\\s+uyar|telefon\\s+otsun|bildirim\\s+gelsin)$R[.!?]*")
        private val WARN_ME = Regex("${L}beni\\s+uyar$R")
        /** "10 dk önce haber ver" bana; "çıktık diye haber ver" başkasına. */
        private val TELL = Regex("${L}haber\\s+ver$R[.!?]*")
        private val TELL_BEFORE = Regex("${L}once\\s+haber\\s+ver$R")
        private val LEAD = Regex("^(?:ya|sey|hey)\\s+")
        private val LEAD_TIME = Regex("^(?:ya|sey|hey)\\s+(?:bana|yarin|bugun|bu\\s|sabah|aksam|saat|\\d)")
        private val FOR_OTHER = Regex("^(?!bana$R)[a-z']+[ea]\\s+(?:\\S+\\s+)*?(?!\\S*(?:c[ae]g[iu]|m[ae]m[iu]|m[ae]n[iu]))\\S+[iu][mn][iu]\\s+hatirlat$R")
        private val FOR_ME = Regex("${L}bana$R")

        private const val DAYS = "(?:pazartesi|cumartesi|carsamba|persembe|cuma|sali|pazar)"
        private val WEEKDAY_NAME = Regex(DAYS)
        private val PLURAL = Regex("(?:leri|lari)$R")
        private val WEEKDAY_LIST = Regex(
            "$L(her\\s+(?:hafta\\s+)?)?($DAYS(?:leri|lari)?(?:(?:\\s*,\\s*|\\s+ve\\s+|\\s+)$DAYS(?:leri|lari)?)*)$R(?:\\s+(?:gunu$R|(gunleri)$R))?"
        )
        private val DAY_GROUPS = listOf(
            Regex("$L(?:her\\s+)?hafta\\s?ici(?:\\s+her\\s?gun)?$R") to Repeat.WORKDAYS,
            Regex("$L(?:her\\s+hafta\\s?sonu|hafta\\s?sonlari)$R") to Repeat.WEEKEND,
            Regex("$L(?:haftanin\\s+)?her\\s?gun(?:u)?$R") to Repeat.EVERY_DAY,
        )
        private val EVERY_PART = Regex("${L}her(?=\\s+$PART_NAME$R)")
        private val PLURAL_PART = Regex("$L$PART_NAME(?:lari|leri)$R")
        private val INTERVAL = Regex(
            "$L(?:(?:her\\s+)?($NUM|yarim)\\s*(saatte|dakikada|dakkada|dk'?\\s?da|gunde|haftada)\\s+(?:bir|1)|" +
                "(haftada\\s+bir|(?:her\\s+)?saatte\\s+bir|gun\\s+asiri|(?:her\\s+)?saat\\s?basi(?!\\s+(?:ucret|fiyat|\\d))|her\\s+saat|her\\s+hafta(?!\\s*(?:ici|sonu|$DAYS))))$R(?:\\s+(?:kez|kere|defa)$R)?"
        )
        private val MONTHLY = Regex("${L}her\\s+ay(?:in)?\\s+(\\d{1,2})(?:\\.|\\s?'?\\s?[iu][a-z]{0,4}|\\s?'?\\s?s[iu][a-z]{0,4})?$R(?:\\s+gunu$R)?")
        private val DAY_OF_MONTH = Regex("$L(?:bu\\s+)?ayin\\s+(\\d{1,2})(?:\\.|\\s?'?\\s?[iu][a-z]{0,4}|\\s?'?\\s?s[iu][a-z]{0,4})?$R(?:\\s+gunu$R)?")

        private val RELATIVE = Regex(
            "$L(?:($NUM\\s*(?:gun|hafta|ay|yil|sene)|haftaya)\\s+)?" +
                "(?:($NUM|yarim|ceyrek)(\\s+bucuk)?\\s*(?:saat|sa)$R\\s*(?:ve\\s+)?)?" +
                "(?:($NUM|yarim)\\s*(?:dakika|dakka|dak|dk)$R\\.?\\s*(?:ve\\s+)?)?" +
                "(?:($NUM)\\s*(?:saniye|sn)$R\\.?\\s*)?" +
                "sonra(?:ya|sina)?$R"
        )
        /** "yarım saate ara", "10 dakikaya çık" */
        private val RELATIVE_DATIVE = Regex(
            "$L()(?:($NUM|yarim|ceyrek)(\\s+bucuk)?\\s*(?:saate$R|saat\\s+(?=$NUM\\s*(?:dakikaya|dk'?ya)$R)))?" +
                "(?:($NUM)\\s*(?:dakikaya|dakkaya|dk\\s?'?ya)$R)?()"
        )
        private val FULL_DATE = Regex("$L(\\d{1,2})[./](\\d{1,2})[./](\\d{4})(?:\\s?'?(?:de|da|te|ta|e|a|ye|ya))?$R")
        private val SHORT_DATE = Regex("$L(\\d{1,2})[./](\\d{1,2})(?![.,:/]?\\d)(?:'?(?:de|da|te|ta))?$R(?!\\s*[\\-–])")
        private val MONTH_DATE =
            Regex("$L(\\d{1,2})\\s+(${MONTHS.joinToString("|")})(?:\\s+(20\\d{2}))?(?:\\s?'?(?:de|da|te|ta|a|e))?$R(?:\\s+gunu$R)?")
        private val WEEKDAY_AFTER = Regex("\\s*,?\\s+$DAYS$R(?:\\s+gunu$R)?")
        private val WEEKDAY = Regex(
            "$L(bu\\s+|gelecek\\s+(?:hafta\\s+)?|onumuzdeki\\s+(?:hafta\\s+)?|haftaya\\s+)?($DAYS)(?:ye|ya|yi|a)?$R(?:\\s+gunu$R)?" +
                // "cuma namazı", "pazar alışverişi": gün değil, işin adı
                "(?!\\s+(?:namaz|alisveris|yeri|arabasi|cantasi))"
        )
        private val WEEKEND_ONCE = Regex("$L(?:bu\\s+)?hafta\\s?sonu$R")
        private val DAY_WORD = Regex(
            "$L(bugune|bugun|yarindan\\s+sonraki\\s+gun|yarinki|yarina|yarin|yrn|ertesi\\s+gun|obur(?:su)?\\s+gun|" +
                "haftaya\\s+bugun|haftaya|gelecek\\s+hafta|onumuzdeki\\s+hafta)$R"
        )
        private val UNTIL = Regex("\\s+kadar$R")

        private val PART = Regex("$L($PART_WORDS)$R")
        private val CLOCK = Regex("$L(?:($PART_WORDS)\\s+)?(?:saat\\s+)?(\\d{1,2})[.:](\\d{2})(?![.,:/]?\\d)$SUFFIX")
        private val SAAT = Regex("$L(?:($PART_WORDS)\\s+)?saat\\s+$HOUR(?![.,:/]\\d)(\\s+bucuk)?$SUFFIX")
        private val PART_HOUR = Regex("$L($PART_WORDS)\\s+$HOUR(?![.,:/]\\d)(\\s+bucuk)?$SUFFIX")
        private val PART_ALONE = Regex("$L((?:bu\\s+)?$PART_NAME(?:lari|leri|leyin|si|i)?)(a|ye|e)?$R(?:\\s+(?:gibi|dogru|sularinda|civari|vakti)$R)?")
        private val MOMENT_TOLD = Regex("(?!(?:simdi|kendi|hadi)\\s*[.!]*$)$L[a-z]{2,}(?:[iu]yor|[dt][iu]|m[iu]s|maz|mez)\\s*[.!]*$")
        /** Zaman söylüyor ama saati belli etmiyor. */
        private val VAGUE = Regex(
            "$L(?:gec\\s+(?:saat|vakit)(?:te|lerde|ler)?|erkenden|gun\\s+(?:icinde|icerisinde|ortasinda|agarirken)|ilerleyen\\s+(?:saat|vakit)lerde|kuslukta?|kusluk\\s+vakti|" +
                "alacakaranlikta|hava\\s+(?:kararinca|aydinlaninca)|karanlik\\s+cokunce|mesai\\s+(?:saatlerinde|icinde)|(?:is|calisma)\\s+saatlerinde|bugun\\s+(?:bir\\s+ara|daha\\s+sonra|icinde)|" +
                "safakta|bir\\s+ara)$R"
        )
        private val ANY_CLOCK = Regex("\\d{1,2}[.:]\\d{2}|\\d'?\\s?(?:de|da|te|ta|ye|ya|e|a)$R|saat\\s+\\d|\\d\\s+bucuk(?!\\s+saat)")
        /** Gün bölümüyle kurulan adlar: "gece lambası", "akşam haberleri", "sabah programı" */
        private val PART_THING = Regex(
            "\\s+(?:(?!(?:lamba|kahve|mama|corba|canta)y[iu]$R)(?:alarm|gazete|lamba|krem|cay|kahve|elbise|haber|uyku|plag|sefa|aras|spor|tarife|okul|vardiya|otobus|bulten|pazar|nobet|surub|grub|" +
                "gunes|bekci|program|namaz|bez|yuruyus|maske|serinlig|corba|yildiz|tatil|tren|atel|seans|kulub|lise|mod|kusag|surus|sofra|yaris|servis|ucus|simid|kelebeg|" +
                "rutin|serum|esinti|donerci|ortu|atistirmalig|menu|sut|yayin|harita|ceket|canta|isig|okuma|mesai|ezan|gomleg|moda|hava|kosu)[a-z]*?[iu](?:n[a-z]*)?$R|" +
                "gorus|hanim|bey[ea]?$R|ile$R|vakti\\s+roman|tarifeli|kahvalti[ls]|gunduz|\\d|#+\\s+beri|okulu$R)"
        )
        private val PART_NOUN = Regex(
            "\\s+(?:yemeg|kahvaltis|kahvalti$R|namaz|lambas|kremi|nobet|haber|okulu|sporu|servisi|vardiya|elbise|kadar$R|karsi$R)"
        )
        private val SAAT_DIGITS = Regex("$L(?:($PART_WORDS)\\s+)?saat\\s+(\\d{1,2})\\s?([0-5][05])$SUFFIX")
        private const val SAID =
            "(?:on\\s+bir[ei]|on\\s+iki(?:ye|yi)|bir[ei]|iki(?:ye|yi)|uc[eu]|dord[eu]|bes[ei]|alti(?:ya|yi)|yedi(?:ye|yi)|sekiz[ei]|dokuz[au]|on[au])"
        private val PAST_TO = Regex(
            "$L(?:($PART_WORDS)\\s+)?(?:saat\\s+)?(\\d{1,2}\\s?'?\\s?(?:ye|ya|yi|yu|e|a|i|u)|$SAID)\\s+(\\d{1,2}|$WORD_NUM|ceyrek)\\s+" +
                "(gece|geciyor|kala|var)$R(?:\\s+(?:gibi|civari)$R)?"
        )
        private val INFLECTED: Map<String, Int> = buildMap {
            val stems = listOf("bir", "iki", "uc", "dort", "bes", "alti", "yedi", "sekiz", "dokuz", "on", "on bir", "on iki")
            stems.forEachIndexed { i, stem ->
                val soft = if (stem == "dort") "dord" else stem
                for (end in listOf("e", "a", "i", "u", "ye", "ya", "yi")) put(soft + end, i + 1)
                for (end in listOf("de", "da", "te", "ta")) put(stem + end, i + 1)
            }
        }
        /** "onda" ve "birde" başka anlamlara da geldiği için yoktur; "saat onda" yazılabilir. */
        private val WORD_AT_HOUR =
            Regex("$L(?:on\\s+birde|on\\s+ikide|ikide|ucte|dortte|beste|altida|yedide|sekizde|dokuzda)$R")
        private val ABOUT_HOUR = Regex("$L()(\\d{1,2})(?:\\s+(?:gibi|civari|civarinda|sularinda|suralarinda|dolaylarinda)|'?(?:ye|ya|e|a)\\s+(?:dogru|alarm))$R")
        private val NOT_TIME_BEFORE =
            Regex("$L(?:surum|versiyon|sayfa|madde|bolum|no|fiyat|fiyati|oda|(?<!alarm\\s)(?<!alrm\\s)(?<!hatirlatici\\s)kur|toplam|tutar|net|ucret|ucreti|kuru|orani|skor|skoru|android|ios|(?<![\\d#]\\s)(?:tl|lira|dolar|euro))\\s*:?\\s*(?:\\d+[.:]\\d+\\s+(?:ve|ile)\\s+)?$")
        private val HALF_HOUR = Regex(
            "$L(?:($PART_WORDS)\\s+)?$HOUR\\s+bucuk(\\s?'?\\s?$ENDING|(?=\\s+(?:gibi|civar|sulari|dolayla)))$R" +
                "(?:\\s+(?:gibi|civari|civarinda|sularinda|dolaylarinda|dogru)$R)?"
        )
        private val AT_HOUR = Regex("$L()(\\d{1,2})('?(?:deki|daki|teki|taki|de|da|te|ta))$R")

        private val UNIT = Regex(
            "\\s*(?:[₺\\$€£%°]|(?:tl|liraya|liradan|liralik|lira|kurus|dolar|euro|eur|usd|kg|kilo|gr|gram|g|lt|litre|l|ml|metre|m|cm|mm|km|mb|gb|" +
                "derece|puan|sayili|dakikasi[a-z]*|seviyesi[a-z]*|suruyor|surer|oraninda|x(?=\\s*\\d)|tane|adet|dk|dak|dakika|sn|saniye|saat|gun)$R)"
        )
        private val RANGE_END = Regex("\\s*[\\-–]\\s*\\d")
        private val COUNT_BEFORE = Regex("(?:\\d|yarim|bucuk|bir|iki|uc|dort|bes)\\s*$")
        private const val AMOUNT = "(?:($NUM|yarim|ceyrek)(\\s+bucuk)?\\s*saat\\s*)?(?:($NUM)\\s*dakika\\s*)?"
        private const val AMOUNT_ALL = "(?:(?:$NUM|yarim|ceyrek)(?:\\s+bucuk)?\\s*saat(?:\\s+$NUM\\s*dakika)?|$NUM\\s*dakika)"
        private val SHIFTED = Regex("$L(?=\\S+\\s+(?:bucuk\\s+)?(?:saat|dakika))$AMOUNT(once(?:sine|si|den)?|kala|sonra(?:sina)?)$R")
        private val ABLATIVE_END = Regex("(?:den|dan|ten|tan)$")
        /** "15 dk içinde", "bir saate kadar" */
        private val WITHIN = Regex("$L(?=\\S+\\s+(?:bucuk\\s+)?(?:saat|dakika))${AMOUNT}icinde$R")
        private val SEVERAL_DELAYS =
            Regex("$L($AMOUNT_ALL)(?:\\s+sonra)?\\s*(?:,|ve|bir\\s+de)\\s+($AMOUNT_ALL)\\s+sonra$R")
        private val SEVERAL_DATES by lazy {
            val d = "\\d{1,2}(?:\\s+(?:${MONTHS.joinToString("|")}))(?:\\s+20\\d{2})?(?:'?(?:ta|da|te|de))?"
            Regex("$L($d|\\d{2}\\.\\d{2}\\.\\d{4})\\s*(?:,|ve)\\s+($d|\\d{2}\\.\\d{2}\\.\\d{4})$R")
        }
        private val THESE_DAYS by lazy { Regex("${L}bu\\s+$DAYS\\s*(?:,|ve)\\s+$DAYS$R") }
        private val MOMENT by lazy {
            Regex(
                "$L(?:(bugun|yarin|obur\\s+gun|$DAYS)\\s+)?(?:($PART_WORDS)\\s+)?(?:saat\\s+)?(\\d{1,2})(?:[.:]([0-5]\\d))?(\\s+bucuk)?" +
                    "(\\s?'?(?:de|da|te|ta))?$R"
            )
        }
        private val JOINER = Regex("\\s*,\\s*|\\s+(?:ve|ile|bir\\s+de)\\s+")
        private val BETWEEN = Regex("\\s+aras")
        private val BETWEEN_NEXT = Regex("\\s+(?:ile|ve)\\s+\\d{1,2}(?:[.:]\\d{2})?\\s+aras")
        private val BETWEEN_HOURS =
            Regex("$L(?:($PART_WORDS)\\s+)?(?:saat\\s+)?(\\d{1,2})\\s*(?:[\\-–]|ile|ve)\\s*\\d{1,2}\\s+aras(?:i|inda)$R")
        private val NTH_WEEKDAY = Regex("${L}her\\s+ayin\\s+(?:ilk|ikinci|ucuncu|dorduncu|son)\\s")
        private val WORK_END = Regex("$L(?:is\\s+cikisi(?:nda)?|mesai\\s+(?:bitimi|cikisi)(?:nde|nda)?|ogle\\s+arasi(?:nda)?)$R")
        private val ADVERBS = setOf("aksamustu", "aksamuzeri", "ogleden sonra")
        /** Dinî bayramların günü her yıl değişir; yanlış güne alarm kurmaktansa sorulur. */
        private val MOVING_HOLIDAY = Regex("$L(?:arife|ramazan\\s+bayrami|kurban\\s+bayrami|bayram(?:da|dan|a|in)?$R(?!\\s+(?:abi|amca|bey|usta|hoca)))")

        /** "3 saatte bir ilaç gece de": yalnızca aralıklı tekrarın yanında aranır. */
        private val NIGHT_TOO = Regex(
            "$L(?:(?:kesintisiz|butun|tum|gun\\s+boyu)\\s+)?(?:ve\\s+)?(?:" +
                "gece(?:leri|leyin)?(?:\\s+(?:vakti|saatleri(?:nde)?|uykusunda))?\\s+(?:de|da|dahil|bile)(?:\\s+(?:alarm\\s+)?(?:cals[iu]n|cal|calacak|devam(?:\\s+etsin)?|otsun|uyandir))?|" +
                "(?:gece\\s+gunduz|gunduz\\s+gece)(?:\\s+(?:demeden|araliksiz))?|gun\\s+boyu\\s+ve\\s+gece|gece\\s+boyunca(?:\\s+da)?|" +
                "gece(?:yi)?\\s+(?:atlama(?:dan)?|demeden|durma(?:dan|sin)|kesintisiz|ara\\s+vermeden|aksatmadan|susmasin|sessize\\s+almadan|uyandir(?:arak)?)|" +
                "sabaha\\s+kadar(?:\\s+da)?|uy(?:urken|kuda|ku\\s+saatinde)\\s+(?:de|da)|uyku\\s+saatleri\\s+dahil|24\\s+saat(?:\\s+boyunca)?(?!\\s+(?:sonra|once|icinde)))$R"
        )

        private val DAY_SET = Regex("${L}gunset(\\d{1,3})$R")
        private val STARTING = Regex("\\s+(?:baslayarak|baslayip|itibaren)$R")
        private val ABLATIVE_WORD = Regex("\\s+[a-z]+(?:den|dan|ten|tan)\\s+")
        private val THIS_PART = Regex("${L}bu\\s+(?:sabah|oglen|ogle|aksam|ikindi)$R")
        private val YEAR = Regex("$L(?:20\\d{2}|\\d{1,2}\\.\\d{1,2}\\.20\\d{2})$R")
        private val EVERY_ANY = Regex("$L(?:her\\s?gun|hafta\\s?ici|gunset\\d+)$R")
        private val PART_LIST = Regex(
            "$L($PART_NAME)(?:\\s*,\\s*|\\s+ve\\s+|\\s+)($PART_NAME)(?:(?:\\s*,\\s*|\\s+ve\\s+|\\s+)($PART_NAME))?$R(\\s+(?:saat\\s+)?\\d{1,2}(?:[.:]\\d{2})?(?:'?[dt][ae])?$R)?"
        )
        private val WHOLE_TIME by lazy {
            val clock = "\\d{1,2}(?:[.:][0-5]\\d|\\s+bucuk|(?='?[dt][ae]$R))(?:'?[dt][ae])?$R"
            Regex(
                "$L(?:$AMOUNT_ALL\\s+sonra$R|\\d{1,2}\\s+(?:${MONTHS.joinToString("|")})\\s+(?:$PART_NAME\\s+)?(?:saat\\s+)?$clock|" +
                    "(?:her\\s+)?(?:\\d{1,2}\\s?'?\\s?(?:ye|ya|yi|yu|e|a|i|u))\\s+(?:\\d{1,2}|ceyrek)\\s+(?:gece|kala)$R|" +
                    "$PART_NAME\\s+(?:saat\\s+)?$clock|saat\\s+$clock)"
            )
        }
        private val MIX_JOINER = Regex("\\s*,\\s*|\\s+ve\\s+|\\s+bir\\s+de\\s+|\\s+")

        /** İptal, vazgeçme, olumsuzluk. */
        private val CANCELLED = Regex(
            "$L(?:gerek\\s+(?:yok|kalmadi)|alarm\\s+kurma|iptal\\s+(?:edildi|edilmis|oldu|olmus|ettik|ettim|ettiler)|(?:toplanti|randevu|ders|kurs|bulusma|mac)[a-z]*\\s+iptal(?=\\s*$)|" +
                "ertele(?:dik|diler|ndi|nmis|mis|misler)|kaldirdi(?:lar)?|kaldirildi|vazgec(?:tik|tim|tiler)|rafa\\s+kalkti|durduruldu|aktarildi|haftaya\\s+birakildi|iptal\\s+etmis(?:ler)?|yatmis|[a-z]+s[iu]\\s+yok(?=\\s*$)|dersi\\s+yok(?=\\s*$)|degilmis|diye\\s+(?:bir\\s|yazmis)|sansliyiz|acaba|keske|" +
                "emin\\s+degilim|kesin\\s+degil|mi\\s+yoksa|m[iu]s[iu]n\\s+diye\\s+sor[a-z]*|ertelenir|iptal\\s+olur|hava\\s+karariyor|(?!bulunmaktadir|gerekmektedir|beklenmektedir)[a-z]+(?:mektedir|maktadir))$R"
        )
        /**
         * "uyanmayacağım izinliyim": yalnızca saatten sonra ve cümlenin sonundaysa vazgeçmedir.
         * "telefon çekmiyor 18.00'de servisi ara" ise yapılacak bir iştir.
         */
        private val GIVEN_UP = Regex(
            "$L(?:(?!unutma)[a-z]{2,}(?:mayaca[gk]|meyece[gk])[a-z]*|(?!unutmuyor)[a-z]{2,}m[iu]yor(?:um|uz|lar)?|" +
                "dondurdum|biraktim|kestik|kestim)$R(?:\\s+[a-z]+)?\\s*$"
        )
        private val DAY_BETWEEN = Regex("$L(?:bugun|yarin|$DAYS)$R")
        private val MEAL = Regex("\\s+(?:yeme[kg]|kahvalti)")
        private val TASK = Regex("$L(?:[a-z]+(?:ma|me)liy[iu][mz]|(?:$TASK_VERBS|yetis(?:tir)?|ulastir)(?:y?[iu]n(?:[iu]z)?)?|[a-z]+(?:alim|elim|sana|sene|(?<!ma)(?<!me)y[ae]y[iu]m|(?<!may)acagim|(?<!mey)ecegim))$R")
        /** "çöpü çıkar geçen hafta unuttum": pişmanlık, işin önüne geçmez. */
        private val LATE_REGRET = Regex("$L(?:dun|gecen|bugun\\s+hic)$R.*$")
        /** Cevap bekleyen soru: "müsait misin", "tren 16.20de mi kalkacak" */
        private val QUESTION = Regex("(?:(?<!\\sv)(?<!\\sb)[aeiu]r|acak|ecek|[iu]yor|musait|yogun|\\d'?[dt][ae])\\s+m[iu](?!(?<=[aeiu]r\\sm[iu])s[iu]n)(?:y[iu][mz]|d[iu]r|s[iu]n(?:iz)?)?(?:\\s+[a-z]+(?:acak|ecek|[iu]yor|[iuae]r))?\\s*[?]*$")
        /** "umarım 18.00de trafik açılır" */
        private val HOPE = Regex("^(?:umarim|insallah)$R.*(?:[aeiu]r|maz|mez|biliriz|[aeiu]r[iu]z)\\s*$|$L(?:keske|acaba)$R")
        private val NEWS = Regex("$L[a-z]+(?:d[iu]g|t[iu]g|acag|eceg)[iu]n[iu](?:\\s+[a-z]+){0,3}\\s+(?:soyledi|yazdi|bildirdi|anlatti|aktardi|soylemis|yazmis|dedi)(?:ler)?\\s*$")
        /** "elektrik kesildi", "fatura ödendi", "seferi durduruldu" */
        private val PAST_IT = Regex("$L(?!(?:kendi|efendi|hindi|simdi|ikindi|kedi|vadi|cadi|kadi)$R)(?:uyudu|erdi|bitti|surdu|cikti|yapti|gecti|dustu)$R|$L(?!(?:kendi|efendi|hindi|simdi|ikindi)$R)[a-z]{2,}(?:ildi|uldu|indi|undu|andi|endi|atildi|landi|lendi|landik|erdi|irdi|uyudu|bitti|surdu|cikti|yapti|gecti|patladi|dustu|basladi|erteledi|vazgectik|kalkti|kapatti)$R(?!\\s+m[iu]$R)")
        private val CANNOT = Regex("$L(?:[a-z]{2,}(?:eme|ama)(?:m|yiz|yacagim|yecegim)|hazir\\s+olmaz)$R")
        private val SAID_BY = Regex("$L(?<!tl\\s)(?<!lira\\s)(?:dedi(?!\\s+ki)|dediler|demis|demisti|demistim)$R")
        private val HEALTH = Regex("$L(?:doktor|eczaci|hemsire|diyetisyen|veteriner|fizyoterapist)")
        /** Gün açıkça yazılmış olsa da bilgi olan: "31 aralıkta bankalar öğleden sonra kapalıymış" */
        private val HOURS_TOLD = Regex("$L(?:[a-z]{2,}(?<!l)[aeiu]rm[iu]s|kapaliymis|acikmis|(?:kapan|kalk|acil)[iu]yormus|(?:kapali|acik)(?=\\s*$))")
        /** Çalışma saati bilgisi. */
        private val HOURS = Regex(
            "$L(?:mesai\\s+saatleri|kapali(?!\\s+carsi)|acik|kapaniyor(?:mus)?|aciliyor(?:mus)?|hizmet\\s+ver|servis\\s+veriyor|poliklinikte|muayene\\s+ediyor|" +
                "calisiyor(?:mus)?|kabul\\s+et|kargoya\\s+verilmekte|hareket\\s+ediyor(?:mus)?|[a-z]+[iu]yormus|tl\\s+olmus(?=(?:\\s+\\S+)?\\s*$))"
        )
        /** Yapılacak iş: öneri, gelecek zaman, emir. Uzun mesajda sonda geçmiş zaman olsa da bunlar varsa alarm kurulur. */
        private val PLAN = Regex(
            "$L(?:[a-z]+(?:alim|elim|acagim|ecegim|acagiz|ecegiz|acaksin|eceksin|acak|ecek|acaktir|ecektir|iyorum|iyoruz|uyorum|uyoruz|[aeiu]r[iu]z)|" +
                "al|ara|git|gel|bak|yap|kapat|ac|koy|ver|cik|in|gonder|yolla|ode|iste|sor|ugra|hazirla|unutma|uyandir|kalk|kontrol\\s+et|teslim\\s+et|bekle|iptal\\s+et)$R"
        )
        /** "treni kaçırdım", "su verdik" */
        private val PAST_ME = Regex("$L(?!(?:adim|yardim|kadim|findik|sandik|artik|[a-z]*stik)$R)[a-z]{2,}(?:(?:[aeioulrnmyvz]d|[pcktsfh]t)[iu]m|(?:[aeioulrnmyvz]d|[pckth]t)[iu]k)$R")
        /** "her sabah ekmek çıkarıyor", "15 dakikada bir kalkıyor" */
        private val HAPPENS = Regex("$L[a-z]+[iu]yor(?:mus)?$R")
        private val FILLER = Regex("(?:\\s+(?:galiba|sanirim|herhalde|hala|artik))+$|[^\\p{L}\\p{N}]+$")
        private val TOLD_END = Regex(
            "$L(?:(?!(?:adim|yardim|kadim)$)[a-z]*(?:[aeioulrnmyvz]d|[pcktsfh]t)[iu]m|(?!(?:findik|sandik|artik|[a-z]*stik)$)[a-z]*(?:[aeioulrnmyvz]d|[pckth]t)[iu]k|" +
                "(?!(?:yemis|gumus|kumis|altmis|yetmis|komis|gecmis|dervis)$)[a-z]+(?<!gelecek)(?<!gelecekler)m[iu]s(?:ti|tu|tir|tur)?(?:[mk]|tim|tik)?|" +
                "geldi|gelmedi|aradi|aramadi|edildi|oldu|olmadi|bitti|verildi|vermedi|kaldi|kalmadi|ertelendi|ertelediler|kacti|gitti|basladi|" +
                "vardi|yatti|satildi|tuttu|kapali|acik|oluyor)$"
        )
        private val RANGE_ANY = Regex("\\d\\s*[\\-–]\\s*\\d")
        private val WAKE = Regex("$L(?:uyandir|uyan|kalk)|$L(?:beni|bizi|cocu[a-z]*|kizi[a-z]*|oglu[a-z]*)$R.*${L}kaldir|(?:\\d|bucuk)'?[dt][ae]\\s+kaldir|${L}kaldir(?:iver)?\\s+(?:beni|bizi)")
        private val FRACTION = Regex("\\s+(?:\\d|biri?$R)")

        private fun number(s: String): Double = when (val t = s.replace(SPACES, " ")) {
            "" -> 0.0
            "yarim" -> 0.5
            "ceyrek" -> 0.25
            else -> NUMBERS[t]?.toDouble() ?: t.replace(',', '.').toDouble()
        }

        /** "3 gün", "2 hafta", "1 ay" sonrası. */
        private fun later(now: LocalDateTime, s: String): LocalDateTime {
            if (s.isEmpty()) return now
            if (s == "haftaya") return now.plusDays(7)
            val unit = listOf("gun", "hafta", "ay", "yil", "sene").first { s.endsWith(it) }
            val n = number(s.removeSuffix(unit).trim())
            return when (unit) {
                "gun" -> now.plusDays(Math.round(n))
                "hafta" -> now.plusDays(Math.round(n * 7))
                "ay" -> now.plusMonths(Math.round(n))
                else -> now.plusMonths(Math.round(n * 12))
            }
        }

        private fun relativeMatch(f: String): MatchResult? {
            fun MatchResult.real() = (1..5).any { groupValues[it].isNotEmpty() }
            return RELATIVE.findAll(f).firstOrNull { it.real() }
                ?: RELATIVE_DATIVE.findAll(f).firstOrNull { it.real() && !UNTIL_SPLIT.matchesAt(f, it.range.last + 1) }
        }
        private val UNTIL_SPLIT = Regex("\\s+(?:bol|cikar|dusur|indir)")

        private fun clockText(t: LocalTime) = "%02d.%02d".format(Locale.ROOT, t.hour, t.minute)

        /** "bu akşam", "akşamları", "akşamı" -> "aksam" */
        private fun part(s: String): String {
            val plain = s.replace(SPACES, " ").removePrefix("bu ")
            return PART_NAMES.firstOrNull { plain.startsWith(it) }.orEmpty()
        }
        private val PART_NAMES = listOf(
            "sabah", "ogleden sonra", "ogle", "ikindi", "aksamustu", "aksamuzeri", "aksam", "gece",
        )

        private fun hour(s: String): Int? = (NUMBERS[s.replace(SPACES, " ")] ?: s.toIntOrNull())?.takeIf { it in 0..23 }

        /** "akşam 2 yumurta al" saat değil adettir. */
        private fun plausible(part: String, hour: Int): Boolean {
            val p = part(part)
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
            val sentence = Rewriter(LocalDateTime.now(), text).rewrite(Mapped(fold(text)))
            val m = relativeMatch(sentence.s)
            return if (m != null && !m.value.contains("gun")) text.replaceRange(sentence.original(m.range), delay) else (text.trim() + " " + delay).trim()
        }
    }
}
