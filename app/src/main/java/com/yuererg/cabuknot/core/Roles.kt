package com.yuererg.cabuknot.core

/**
 * Cümlede birden çok saat varsa her birinin görevi: iş mi, olay mı, bilgi mi, vazgeçilen mi?
 * "şube 6ya kadar açık, 5 gibi çıkayım" → 6 bilgi, 5 iş. "saat 2 dedim ama 3 olsun" → 2 vazgeçilen, 3 iş.
 *
 * Bütün saatler önce listelenir, sonra aralarındaki sözlere bakılarak görev verilir. Saatin kendisini hesaplamak
 * çözücünün işidir: burada her iş için yalnızca "yarın akşam 7" gibi tek zamanlı bir söz kurulur. Emin olunmayan
 * cümlede null döner, eski yol geçerlidir.
 */
internal class Roles(private val read: (String) -> Entry?) {
    enum class Form { AT, OF, UNTIL, FROM, TO, BARE }

    /** @param at Sadeleştirilmiş metindeki yeri; gün ve gün bölümü de içindedir. */
    private class Moment(val at: IntRange, var day: String, var part: String, var clock: String, val form: Form, val clockAt: Int) {
        var off = false
        var moved = false
        var shift = 0L
        var verb = " ara"
        val said get() = listOf(day, part, clock).filter { it.isNotEmpty() }.joinToString(" ")
    }

    private class Job(val moment: Moment, val body: String)

    fun find(text: String): List<Entry>? {
        val m = digits(Typo.fix(Mapped(fold(text))))
        val s = m.s
        if (NEVER.containsMatchIn(s) || KALA_FIRST.containsMatchIn(s) || EITHER.containsMatchIn(s)) return null
        val all = moments(s)
        val days = looseDays(s, all)
        if (all.isEmpty() || all.size > 6 || (all.all { it.form == Form.BARE } && !FIX_WORDS.containsMatchIn(s))) return null
        val fixed = correct(s, all, days)
        val live = all.filter { !it.off }
        // "daire 5teki teyzeye 4te": 5 saat değil, "10-6 arası açık": aralık; tek saat kalsa da iş onundur.
        val passed = NUMBERED.containsMatchIn(s) || OPEN_HOURS.containsMatchIn(s) || measured
        if (live.size == 1 && !fixed && !passed) return over(text, s, live[0])
        if (live.isEmpty()) return null
        // "2den 10 dakika önce", "ondan 1 hafta önce" başka yerde hesaplanır.
        val rest = StringBuilder(s).also { b -> for (x in all) for (k in x.at) if (x.day.contains("sonra")) b.setCharAt(k, '#') }
        if (RELATIVE.containsMatchIn(rest) && live.all { it.shift == 0L }) return null
        share(s, all, days)
        if (live.size == 1) {
            if (TOLD_BACK.containsMatchIn(s)) return null
            val one = live[0]
            return listOf(entry(one, clean(text, m, all, listOf(0..s.length - 1), s), s) ?: return null)
        }
        return assign(text, m, all, live, days)
    }

    /** "toplantı 3te bitti tutanağı yaz": saat olmuş bir şeyin saatidir, alarm kurulmaz. */
    private fun over(text: String, s: String, x: Moment): List<Entry>? {
        if (x.form == Form.OF && AHEAD_OF.containsMatchIn(s.substring(x.at.last + 1)) && ACTS.containsMatchIn(s.substring(x.at.last + 1))) {
            val e = read(x.said + " ara")?.takeIf { it.repeat == null && it.kind == Kind.ALARM } ?: return null
            return listOf(Entry(Kind.ALARM, text, e.alarmAt - 30 * 60_000))
        }
        if (x.form != Form.AT || x.day.isNotEmpty() && x.day != "bugun") return null
        val m = JUST_AFTER.find(s.substring(x.at.last + 1)) ?: return null
        if (ACTS.containsMatchIn(m.groupValues[1])) return null
        val told = m.groupValues[2]
        return if (PAST.containsMatchIn(told) && told !in setOf("dedi", "vardi", "varmis") && happened(told)) listOf(Entry(Kind.TODO, text)) else null
    }

    // ---------------- Saatleri bulma ----------------

    /** "beşte" → "5'te", "on bir buçukta" → "11 bucukta" */
    private fun digits(m: Mapped) = m
        .replace(NEW_YEAR) { "31 aralik aksam" }
        .replace(SPACED) { x -> "${x.groupValues[1]}.${x.groupValues[2]}" }
        // "birde ekmek al" saat değil, "bir de"dir; ancak "on ikide ... birde" sırasında saattir.
        .let { t -> val many = WORD_AT.findAll(t.s).count() > 1; t.replace(WORD_AT) { x -> if (x.value.startsWith("bir") && !many && !t.s.substring(0, x.range.first).endsWith("saat ")) null else hour(x.groupValues[1])?.let { "$it'${x.groupValues[2]}" } } }
        .replace(WORD_HALF) { x -> hour(x.groupValues[1])?.let { "$it bucuk${x.groupValues[2]}" } }

    /** "ölçü 2.40a 60": eski yol bunu saat sanır; öteki saat tek başına kalsa da iş onundur. */
    private var measured = false

    private fun moments(s: String): List<Moment> {
        val out = ArrayList<Moment>()
        for (x in MOMENT.findAll(s)) {
            val g = x.groupValues
            val day = g[1].trim(); val part = g[2].trim()
            val special = g[3].isNotEmpty()
            val raw = if (special) g[3].trim() else g[4]
            val tail = if (special) "" else g[5]
            val after = s.substring(x.range.last + 1)
            val ahead = s.substring(0, x.range.first)
            if (PLACE.containsMatchIn(ahead) && day.isEmpty() && part.isEmpty()) continue // "daire 5teki", "sokak no 8de"
            if (!special) {
                val h = raw.substringBefore('.').substringBefore(':').substringBefore(' ').toIntOrNull() ?: continue
                if (h > 24 || (raw.length > 2 && raw[raw.length - 3] in ".:" && raw.takeLast(2).toInt() > 59)) continue
                val dotted = '.' in raw || ':' in raw
                val bare = tail.isEmpty()
                val sure = "saat" in x.value || part.isNotEmpty() || GIBI.containsMatchIn(after.take(12)) || SAID_SO.containsMatchIn(after) ||
                    day.isNotEmpty() && NEXT_DAY.containsMatchIn(after) // "pazartesi 2 salı 3 çarşamba 4te"
                if (bare && !dotted && !sure) continue
                if (bare && dotted && MEASURE.containsMatchIn(after) || bare && ASPECT.containsMatchIn(after)) continue
                if (UNIT_NEXT.containsMatchIn(after) && bare) continue
                // "1e 2 oranında", "2.20ye 3.40 halı": yönelme eki ancak taşınan ya da kurulan saatte.
                if (TO.matches(tail) && !KADAR.containsMatchIn(after) && !SET_TO.containsMatchIn(after)) { if (dotted) measured = true; continue }
            }
            val form = when {
                special -> Form.AT
                DASH_AFTER.containsMatchIn(after) || DASH_BEFORE.containsMatchIn(ahead) -> Form.UNTIL // "08.00-21.00"
                tail.endsWith("ki") || tail.contains("ki") && tail.length > 3 -> Form.OF
                tail.endsWith("n") -> Form.FROM
                TO.matches(tail) -> if (KADAR.containsMatchIn(after)) Form.UNTIL else Form.TO
                tail.isEmpty() && (part.isNotEmpty() && OWNED.containsMatchIn(after) || OWNED_CASE.containsMatchIn(after)) -> Form.OF // "akşam 5 servisini kaçırma"
                tail.isEmpty() && !GIBI.containsMatchIn(after.take(12)) -> Form.BARE
                else -> Form.AT
            }
            val clock = when {
                special -> raw
                "bucuk" in raw -> "saat " + raw.substringBefore(' ') + " bucukta"
                '.' in raw || ':' in raw -> "saat " + raw.replace(':', '.') + "'de"
                else -> "saat $raw" + "'de"
            }
            val tonight = part.startsWith("bu ")
            out += Moment(x.range, if (tonight && day.isEmpty()) "bugun" else dayName(day), PART_END.replace(part.removePrefix("bu "), ""), clock, form, x.range.first)
        }
        // "salı aynı saatte": saat bir öncekinden gelir.
        for (x in SAME.findAll(s)) if (out.none { it.at.first <= x.range.last && x.range.first <= it.at.last }) {
            val before = out.filter { it.at.last < x.range.first }.maxByOrNull { it.at.last } ?: continue
            out += Moment(x.range, dayName(x.groupValues[1].trim()), before.part, before.clock, Form.AT, x.range.first)
        }
        return out.sortedBy { it.at.first }
    }

    private class Day(val at: IntRange, val name: String)

    private fun looseDays(s: String, all: List<Moment>) = LOOSE_DAY.findAll(s)
        .filter { d -> all.none { it.at.first <= d.range.last && d.range.first <= it.at.last } }
        // "pazara git", "cumaya yetişir": gün değil yer ya da hedef olabilir.
        .filter { d -> !DAY_TO.containsMatchIn(d.value) || s.substring(d.range.last + 1).let { SET_TO.containsMatchIn(it) || it.isBlank() } }
        .map { Day(it.range, dayName(it.groupValues[1].trim())) }.toList()

    // ---------------- Düzeltmeler ----------------

    /** Vazgeçilen saatleri kapatır. @return Cümlede bir düzeltme bulundu. */
    private fun correct(s: String, all: List<Moment>, days: List<Day>): Boolean {
        var any = false
        // "ders 1deydi 1 saat öne çekilmiş", "saat 2 dedim ama 3 olsun"
        fun take(old: Moment, new: Moment) {
            old.off = true; any = true
            if (new.day.isEmpty()) new.day = old.day
            if (new.part.isEmpty() && new.day == old.day) new.part = old.part
        }
        // "sabah 7de uyanayım 6da değil"
        for ((i, x) in all.withIndex()) if (i > 0 && i == all.lastIndex && NOT.containsMatchIn(s.substring(x.at.last + 1))) { x.off = true; any = true }
        for (i in 0 until all.size - 1) {
            val a = all[i]; val b = all[i + 1]
            if (b.off) continue
            val gap = s.substring(a.at.last + 1, b.at.first)
            val after = s.substring(b.at.last + 1)
            when {
                NOT.containsMatchIn(gap) && NOT.find(gap)!!.range.first <= 2 -> take(a, b)
                OOPS.containsMatchIn(gap) -> take(a, b)
                CANCEL.containsMatchIn(gap) && i + 2 == all.size -> take(a, b)
                SO_BE.containsMatchIn(after) && b.form == Form.BARE -> take(a, b)
                MOVED.containsMatchIn(after) && (b.form == Form.TO || b.form == Form.BARE)  -> { take(a, b); b.moved = true }
                WAS.containsMatchIn(gap) && !NEW_TASK.containsMatchIn(gap) && all.size == 2 -> take(a, b)
            }
        }
        // "1de götür, 1 değil 11de": aynı saatin öncekileri de geçersizdir.
        for (x in all.filter { it.off }) all.filter { !it.off && it.at.last < x.at.first && it.clock.filter(Char::isDigit) == x.clock.filter(Char::isDigit) }.forEach { it.off = true }

        // Yalnızca gün değişmiş: "4 ocak 11deydi 5 ocağa alındı", "28 aralık 9da, düzeltiyorum 29 aralık"
        val live = all.filter { !it.off }
        if (live.size == 1) {
            val one = live[0]
            for (d in days) {
                if (d.at.first < one.at.first) {
                    val gap = s.substring(d.at.last + 1, one.at.first)
                    if (NOT.containsMatchIn(gap) && NOT.find(gap)!!.range.first <= 2 && one.day.isNotEmpty()) any = true
                    continue
                }
                val gap = s.substring(one.at.last + 1, d.at.first)
                val after = s.substring(d.at.last + 1)
                if (OOPS.containsMatchIn(gap) || NOT.find(gap)?.let { it.range.first <= 2 } == true || MOVED.containsMatchIn(after) || (WAS.containsMatchIn(gap) && !NEW_TASK.containsMatchIn(gap))) {
                    one.day = d.name; any = true
                }
            }
            // "14.00teki görüşme yarım saat ertelendi", "1deydi 1 saat öne çekilmiş"
            SHIFT.find(s)?.let { x ->
                val minutes = Chains.length(x.groupValues[1].replace(",5", " bucuk"))
                one.shift = if (EARLIER.containsMatchIn(x.value)) -minutes else minutes
                any = true
            }
        }
        return any
    }

    // ---------------- Günü ve bölümü paylaştırma ----------------

    private fun share(s: String, all: List<Moment>, days: List<Day>) {
        val named = all.any { it.day.isNotEmpty() }
        // "7de kalk 8de çık, pazartesi için", "... yarın": sondaki gün hepsinindir.
        val last = days.lastOrNull()?.takeIf { it.at.first > all.last().at.last }
        val trailing = last?.takeIf { TRAIL.matches(s.substring(it.at.last + 1)) && (!named || ALL_OF.containsMatchIn(s.substring(all.last().at.last + 1, it.at.first))) }
        if (trailing != null) all.forEach { if (it.day.isEmpty()) it.day = trailing.name }
        var day = ""
        var part = ""
        for (x in all) {
            days.lastOrNull { it.at.last < x.at.first && it.at.first > (all.lastOrNull { p -> p.at.last < x.at.first }?.at?.last ?: -1) }?.let { d ->
                if (x.day.isEmpty()) x.day = d.name
            }
            if (x.day.isEmpty()) x.day = day else if (x.day != day) { day = x.day; part = "" }
            // "bu akşam 7de market, 9da çamaşır"
            PARTS_LOOSE.findAll(s.substring((all.lastOrNull { p -> p.at.last < x.at.first }?.at?.last ?: -1) + 1, x.at.first)).lastOrNull()?.let { if (x.part.isEmpty()) x.part = it.groupValues[1] }
            if (x.part.isEmpty() && EVENING.containsMatchIn(part) && LATE.containsMatchIn(x.clock)) x.part = part
            if (x.part.isEmpty() && part == "gece" && EARLY.containsMatchIn(x.clock)) x.part = part
            if (x.part.isNotEmpty()) part = x.part
        }
    }

    // ---------------- Görev verme ----------------

    private enum class Role { TASK, FACT, PAST, NAME, SUBJECT, EMPTY }

    private fun assign(text: String, m: Mapped, all: List<Moment>, live: List<Moment>, days: List<Day>): List<Entry>? {
        val s = m.s
        fun hidden(from: Int, to: Int): String {
            // Günler ve kapanan saatler iş sözü değildir.
            val c = s.substring(from, to).toCharArray()
            for (d in days) for (k in d.at) if (k in from until to) c[k - from] = ' '
            for (x in all) if (x.off) for (k in x.at) if (k in from until to) c[k - from] = ' '
            return String(c)
        }
        val lead = hidden(0, live[0].at.first)
        val nameFirst = NAME.matches(FILLER.replace(lead, " ").trim())
        val roles = arrayOfNulls<Role>(live.size)
        val body = Array(live.size) { 0..-1 }
        var from = if (nameFirst) 0 else -1
        for ((i, x) in live.withIndex()) {
            val start = x.at.last + 1
            val end = live.getOrNull(i + 1)?.at?.first ?: s.length
            val gap = hidden(start, end)
            val act = ACTS.findAll(gap).lastOrNull { it.value != "de" && real(gap, it) }
            val told = TOLD.findAll(gap).lastOrNull { happened(it.value) }
            val cut = maxOf(act?.range?.last ?: -1, told?.range?.last ?: -1)
            val comma = gap.indexOf(',')
            val rest = FILLER.replace(gap.substring(cut + 1), " ").trim(' ', ',', ';', '.')
            val leftover = i + 1 < live.size && rest.isNotEmpty()
            // Kalan sözler sonraki saatin adı mı, bunun mu?
            val passes = leftover && (cut >= 0 || nameFirst || (comma in 0..2))
            val own = if (passes) cut + 1 else gap.length
            val words = FILLER.replace(gap.substring(0, own), " ").trim(' ', ',', ';', '.')
            body[i] = (if (from >= 0) from else x.at.first) until start + own
            // "pazartesi sınav 10da, pazar ...": virgül, adı önde söylenen olayı bitirir.
            val listed = JOIN_ONLY.matches(gap) && i + 1 < live.size && (from < 0 || gap.any { it.isLetter() })
            roles[i] = when {
                listed -> Role.EMPTY
                // "çekiliş 8de, 7ye kadar fişleri gir": iş, o saatten önce bitmeli.
                x.form == Form.UNTIL && i == live.lastIndex && i > 0 && act != null && !OWN_FUTURE.containsMatchIn(act.value) && told == null && KADAR.containsMatchIn(gap) -> { x.shift -= 30; Role.TASK }
                x.form == Form.UNTIL || x.moved && live.size > 1 -> Role.FACT
                i < live.lastIndex && (UNTIL_IT.containsMatchIn(gap) || HE_SAID.containsMatchIn(gap)) -> Role.FACT
                SO_THAT.containsMatchIn(gap) -> Role.FACT // "6da kalkacağım o yüzden"
                RANGED.containsMatchIn(s.substring(start)) || (i > 0 && RANGED.containsMatchIn(s.substring(live[i - 1].at.last + 1))) -> Role.FACT
                x.form == Form.FROM -> Role.FACT
                PAST_OF.containsMatchIn(gap) || (told != null && PAST.containsMatchIn(told.value) && act == null) -> Role.PAST
                x.form == Form.OF -> if (OF_TASK.containsMatchIn(gap.substring(0, own)) && act != null && live.size == i + 1) Role.FACT else Role.FACT
                CANCELLED.containsMatchIn(gap) -> Role.FACT
                MUST_START.containsMatchIn(gap) -> Role.FACT
                WILL_DO.containsMatchIn(gap) -> Role.TASK
                i < live.lastIndex && REASON.containsMatchIn(gap) -> Role.FACT
                act != null && (told == null || act.range.first > told.range.first || OWN_WILL.containsMatchIn(act.value)) -> Role.TASK
                told != null -> Role.FACT
                words.isNotEmpty() -> Role.NAME
                from >= 0 -> Role.SUBJECT
                else -> Role.EMPTY
            }
            from = if (passes) start + own else -1
        }
        if (kindsAllListed(roles)) {
            // "9 ve 21de": listeyi çözücü biliyor. "salıya 3te cumaya 5te hatırlat aidatı": günler ayrıysa burada.
            if (live.map { it.day }.toSet().size < 2) return null
            val note = clean(text, m, all, listOf(0..s.length - 1), s)
            order(live.sortedBy { read(it.said + it.verb)?.alarmAt ?: 0 })
            val each = live.map { entry(it, note, s) ?: return null }
            return each.takeIf { e -> e.map { it.alarmAt }.toSet().size == e.size }?.sortedBy { it.alarmAt }
        }
        // "10 14 ve 18de göz damlası": işi yazılmayan saat, sonrakinin işini paylaşır.
        for (i in live.size - 2 downTo 0) if (roles[i] == Role.EMPTY && live[i].form == Form.AT && roles[i + 1] in setOf(Role.TASK, Role.NAME)) { roles[i] = roles[i + 1]; body[i] = body[i + 1] }
        val times = live.map { it.verb = verb(s.substring(it.at.last + 1, live.firstOrNull { n -> n.at.first > it.at.last }?.at?.first ?: s.length)); read(it.said + it.verb)?.alarmAt ?: return null }
        // Sonra söylenen iş daha erkense öncekine hazırlıktır: "pazar 1de piknik, cumartesi 5te köfteyi yoğur"
        if (!ONLY.containsMatchIn(s) && !DROP.containsMatchIn(s)) for (i in live.indices) if (roles[i] == Role.NAME || roles[i] == Role.SUBJECT || (roles[i] == Role.TASK && SOFT.containsMatchIn(s.substring(body[i])))) {
            if ((i + 1 until live.size).any { roles[it] == Role.TASK && precedes(live[it], times[it], live[i], times[i]) && !ALSO.containsMatchIn(s.substring(live[it].at.last + 1)) }) roles[i] = Role.FACT
        }
        // "6.30da uyan havaalanı servisi yedide": hazırlığın ardından gelen adsız iş olaydır.
        if (!ALL_OF.containsMatchIn(s)) for (i in live.indices) if (roles[i] == Role.SUBJECT) {
            if (live.indices.any { roles[it] == Role.TASK && PREPARES.containsMatchIn(s.substring(body[it])) && times[i] - times[it] in 1..4 * 3_600_000L }) roles[i] = Role.FACT
        }
        // Olay anlatıldıktan sonra gelen son saat iştir; fiili sözlükte olmasa da: "... gelecek, 6da fırını yak"
        if (roles.last() == Role.NAME && !ALSO.containsMatchIn(s.substring(live.last().at.last + 1)) &&
            (THAT_DAY.containsMatchIn(s.substring(0, live.last().at.first)) || live.indices.any { roles[it] == Role.FACT && !THERE_IS.containsMatchIn(s.substring(body[it])) }) && WORDS.findAll(FILLER.replace(s.substring(live.last().at.last + 1), " ")).count() > 1) roles[live.size - 1] = Role.TASK
        // "20.30da başlayacak 23.00te bitecek"
        for (i in 1 until live.size) if (roles[i] == Role.FACT && ENDS.containsMatchIn(s.substring(live[i].at.last + 1)) && STARTS.containsMatchIn(s.substring(live[i - 1].at.last + 1, live[i].at.first))) return null
        // "toplantı 4te, alarm 3.45te olsun"
        live.indices.singleOrNull { ALARM_AT.containsMatchIn(s.substring(0, live[it].at.first)) }?.let { a -> for (i in live.indices) roles[i] = if (i == a) Role.TASK else Role.FACT }
        if (roles.none { it == Role.TASK } && (STORY.containsMatchIn(s) || roles.any { it == Role.PAST })) return null
        val kinds = roles.requireNoNulls()
        // Olayı anlatan saatin ardındaki iş, saati o olaydan önce: "8deki diziden önce 7de yemeği bitir"
        val tasks = kinds.indices.filter { kinds[it] == Role.TASK }
        var chosen = when {
            kinds.any { it == Role.EMPTY } -> return null
            tasks.isNotEmpty() -> kinds.indices.filter { kinds[it] == Role.TASK || kinds[it] == Role.NAME || (kinds[it] == Role.SUBJECT && (it > tasks.first() ||
                // "ev sahibine 1de, emlakçıya 1.10da, avukata 1.20de dön"
                CASED.containsMatchIn(FILLER.replace(s.substring(body[it].first, live[it].at.first), " ").trimEnd()))) }
            kinds.any { it == Role.NAME || it == Role.SUBJECT } -> kinds.indices.filter { kinds[it] == Role.NAME || kinds[it] == Role.SUBJECT || (kinds[it] == Role.FACT && live[it].form == Form.AT) }
            kinds.all { it == Role.FACT } && live.all { it.form == Form.AT } -> kinds.indices.toList()
            else -> return null
        }
        if (chosen.isEmpty()) return null
        // "... 4.45te eve dön diye dürt beni": hatırlatılması istenen tek saat budur.
        if (!ALL_OF.containsMatchIn(s)) chosen.filter { TELL_ME.containsMatchIn(s.substring(body[it])) }.singleOrNull()?.let { one ->
            if (chosen.all { it == one || roles[it] != Role.TASK || SOFT.containsMatchIn(s.substring(body[it])) } && one != chosen.first()) chosen = listOf(one)
        }
        val picked = pick(s, chosen, body) ?: return null
        order(picked.map { live[it] })
        if (DEBUG) println("$s\n  " + live.indices.joinToString(" | ") { "${live[it].said} ${live[it].form} ${kinds[it]} [${s.substring(body[it])}]" } + " → $picked")
        val out = picked.map { i ->
            val alone = picked.size == 1
            val x = live[i]
            val note = if (alone && !DROP.containsMatchIn(s)) clean(text, m, all.filter { it === x || it.off }, listOf(0..s.length - 1), s) else clean(text, m, all, listOf(body[i]), s)
            // "yemek 8de hazır olsun diye 6da": işin saati olaydan hemen öncedir.
            if (alone && x.part.isEmpty()) live.filter { it !== x && it.day == x.day }.takeIf { all -> minute(x)?.let { t -> all.none { e -> minute(e)?.let { kotlin.math.abs(it - t) <= 180 } == true } } == true }?.firstOrNull()?.let { e -> before(e, x) }
            entry(x, note, s.substring(x.at.last + 1, live.getOrNull(i + 1)?.at?.first ?: s.length)) ?: return null
        }
        if (out.map { it.alarmAt }.toSet().size != out.size) return null
        return out.sortedBy { it.alarmAt }
    }

    /** İş, olaydan önce mi: bölümü yazılmayan "7.30da", "yarın sabah 9da"nın yanında sabahtır. */
    private fun precedes(task: Moment, t: Long, event: Moment, e: Long): Boolean {
        if (t < e) return true
        if (task.part.isNotEmpty() || task.day.isNotEmpty() && task.day != event.day) return false
        return ((e - t) / 60_000).mod(720L) in 1..180
    }

    private fun kindsAllListed(roles: Array<Role?>) = roles.size > 1 && roles.dropLast(1).all { it == Role.EMPTY }

    /** "toplantı", "kendi", "şimdi" geçmiş zaman değildir: "-dı" ancak bilinen bir fiilin ardında sayılır. */
    private fun happened(w: String): Boolean {
        if (!ENDS_DI.containsMatchIn(w)) return true
        val stem = PAST_TENSE.matchEntire(w)?.groupValues?.get(1) ?: return false
        return stem in Chains.VERBS || stem.length > 3 && VERB_MAKER.containsMatchIn(stem) || stem.removeSuffix("il").removeSuffix("ul").removeSuffix("in").removeSuffix("n") in Chains.VERBS || w in setOf("vardi", "bitti", "gecti", "dedi")
    }

    /** Emir gibi görünen ad: "ara", "yaz", "servis" */
    private fun real(gap: String, m: MatchResult): Boolean {
        val w = m.value.trim()
        if (w !in DOUBTFUL) return true
        val rest = gap.substring(m.range.last + 1).trim(' ', '.', '!')
        return rest.isEmpty() || rest.startsWith(",") || gap.substring(0, m.range.first).trimEnd().let { it.isNotEmpty() && it.last() in "aeiu" }
    }

    /** "sadece sonuncuyu hatırlat", "marketi iptal et" */
    private fun pick(s: String, chosen: List<Int>, body: Array<IntRange>): List<Int>? {
        ONLY.find(s)?.let { x ->
            val w = x.groupValues[1]
            return when {
                w.startsWith("son") -> listOf(chosen.last())
                w.startsWith("ilk") -> listOf(chosen.first())
                else -> chosen.filter { w.take(maxOf(3, w.length - 2)) in s.substring(body[it]) }.takeIf { it.size == 1 }
            }
        }
        DROP.find(s)?.let { x ->
            val w = x.groupValues[1]
            val key = w.take(maxOf(3, w.length - 2))
            val left = chosen.filterNot { i -> key in s.substring(body[i].first, minOf(body[i].last + 1, x.range.first.coerceAtLeast(body[i].first))) }
            return left.takeIf { it.size < chosen.size && it.isNotEmpty() }
        }
        return chosen
    }

    /** Birden çok işte saatler söylendiği sırayla ilerler: "yarın 3te düğün 7de nişan", "cuma 9da rapor cuma 3te sunum". */
    private fun order(jobs: List<Moment>) {
        for (i in 1 until jobs.size) {
            val a = jobs[i - 1]; val b = jobs[i]
            val t = read(a.said + a.verb)?.alarmAt ?: continue
            val u = read(b.said + b.verb)?.alarmAt ?: continue
            if (a.day != b.day) { if (u < t && b.day in WEEK_NAMES && a.day.isNotEmpty() && t - u < 7 * DAY_MS && b.day == today()) b.shift += 7 * 1440; continue }
            if (b.part.isNotEmpty()) continue
            val h = b.clock.filter(Char::isDigit).take(if (DOTTED.containsMatchIn(b.clock)) b.clock.filter(Char::isDigit).length - 2 else 2).toIntOrNull() ?: continue
            if (u < t && a.day.isNotEmpty() && h in 7..11 && u + DAY_MS / 2 > t) b.part = "aksam"
            else if (u < t && b.day == today() && b.day in WEEK_NAMES) b.shift += 7 * 1440
            else if (u - DAY_MS / 2 in t..t + DAY_MS / 24) b.part = "sabah"
        }
    }

    private fun today() = read("bugun 23.59 ara")?.let { WEEK_NAMES[java.time.Instant.ofEpochMilli(it.alarmAt).atZone(java.time.ZoneId.systemDefault()).dayOfWeek.value - 1] }

    private fun before(event: Moment, task: Moment) {
        val e = minute(event) ?: return
        val t = minute(task) ?: return
        if (!event.sure()) return
        // "gece 2de başlayacak maç için 1.55te uyandır"
        if (event.part == "gece" && e < 360 && t % 720 < e) { task.part = "gece"; return }
        val side = Clauses.side(task.clock.removePrefix("saat ").removeSuffix("'de"), e, t)
        if (side.isNotEmpty()) task.part = fold(side).trim()
    }

    private fun Moment.sure() = part.isNotEmpty() || DOTTED.containsMatchIn(clock) || (clock.filter(Char::isDigit).toIntOrNull() ?: 0) > 12

    private fun minute(x: Moment): Int? = read(x.said + " ara")?.let { java.time.Instant.ofEpochMilli(it.alarmAt).atZone(java.time.ZoneId.systemDefault()).let { t -> t.hour * 60 + t.minute } }

    private fun entry(x: Moment, note: String, own: String): Entry? {
        val e = read(x.said + verb(own)) ?: return null
        if (e.repeat != null || e.kind != Kind.ALARM) return null
        return Entry(Kind.ALARM, note.ifBlank { return null }, e.alarmAt + x.shift * 60_000)
    }

    private fun verb(body: String) = if (WAKE.containsMatchIn(body)) " kalk" else if (SLEEP.containsMatchIn(body)) " yat" else " ara"

    /** Notta kalacak söz: seçilen parçalar, içlerindeki saatler ve düzeltme sözleri çıkmış hali. */
    private fun clean(text: String, m: Mapped, drop: List<Moment>, keep: List<IntRange>, s: String): String {
        val gone = BooleanArray(text.length)
        val moments = drop.map { it.at }
        for (x in drop) for (k in m.original(x.at)) gone[k] = true
        if (drop.any { it.off }) for (x in FIX_WORDS.findAll(s)) for (k in m.original(x.range)) gone[k] = true
        for (x in REMIND.findAll(s) + DROP.findAll(s)) for (k in m.original(x.range)) gone[k] = true
        // İki saatin arasında yalnızca bağ kaldıysa o da çıkar: "9 (ve) pazar 6da", "10da (değil de) 11.30da"
        val marks = moments.sortedBy { it.first }
        for ((a, b) in marks.zipWithNext()) if (a.last < b.first && BETWEEN.matches(s.substring(a.last + 1, b.first))) for (k in a.last + 1 until b.first) if (s[k].isLetter()) for (j in m.original(k..k)) gone[j] = true
        for (a in marks) TAIL.find(s.substring(a.last + 1))?.let { x -> for (k in x.range) for (j in m.original(a.last + 1 + k..a.last + 1 + k)) if (text[j].isLetter()) gone[j] = true }
        val out = StringBuilder()
        for (r in keep) if (!r.isEmpty()) for (k in m.original(r)) if (!gone[k]) out.append(text[k]) else if (out.isNotEmpty() && out.last() != ' ') out.append(' ')
        return out.toString().replace(Regex("\\s+"), " ").replace(Regex("\\s+([,;.])"), "$1").replace(Regex("(?i)^(?:de|da|ve|ama|şey|hani)\\s+"), "").trim(' ', ',', ';', '.')
    }

    companion object {
        var DEBUG = false
        private const val L = "(?<![a-z0-9.,:/'])"
        private const val R = "(?![a-z0-9])"
        private const val WEEK = "(?:pazartesi|cumartesi|carsamba|persembe|cuma|sali|pazar)"
        private const val MONTHS = "(?:ocak|ocag|subat|mart|nisan|mayis|haziran|temmuz|agustos|eylul|ekim|kasim|aralik|aralig)"
        private const val DAY = "(?:(?:(?:haftaya|gelecek\\s+hafta|bu)\\s+)?$WEEK(?:n?[dt][ae]|y?[ae]|ki)?(?:\\s+gunu)?|yarin(?:ki|a)?|bugun(?:ku)?|obur\\s+gun|\\d{1,2}\\s+$MONTHS(?:'?[dt][ae]|'?[ae]|'?[iu]n)?(?:\\s+$WEEK)?|(?:ayin\\s+)?\\d{1,2}'?s?[iu]nd[ae]|yilbasinda|\\d{1,2}\\s+gun\\s+sonra)"
        private const val PART = "(?:(?:bu\\s+)?(?:sabahi|sabah|ogleden\\s+sonra|oglen|ogle|ikindi|aksamustu|aksami|aksam|gecesi|gece))"
        private val PART_END = Regex("(?<=sabah|aksam)i$|(?<=gece)si$")
        private val PARTS_LOOSE = Regex("$L(sabah|ogleden\\s+sonra|oglen|aksam|gece)$R(?!\\s+namaz)")
        private const val SUFFIX = "(?:'?\\s?(?:[dt][ae](?:ki(?:n[a-z]*|ler[a-z]*)?|n|y?mis|yd[iu])?|yd[iu]|y?mis|y?[ae]))"
        private const val DAY_MS = 86_400_000L
        private val WEEK_NAMES = listOf("pazartesi", "sali", "carsamba", "persembe", "cuma", "cumartesi", "pazar")
        private val NEW_YEAR = Regex("${L}yilbasi\\s+aksami$R")
        private val SPACED = Regex("$L(\\d{1,2})\\s([0-5]\\d)(?=\\s?'?[dt][ae]$R)")
        private val EITHER = Regex("$L(?:iptal\\s+olur|m[iu]\\s.*$L(?:m[iu]|yoksa)|[a-z]*[ae]l[iu]m\\s+m[iu]|saat\\s+\\d{1,2}(?:[\\s,]+\\d{1,2})+|en\\s+gec|ya\\s+(?:sabah|aksam|bugun)|kirk|elli|otuz|(?<!\\d\\s)$MONTHS\\s+\\d{1,2}'?[dt][ae])$R|\\d[.]\\d{2}[.]\\d{4}|\\d[.]\\d[.]\\d{4}")
        private val PLACE = Regex("$L(?:no|numara|daire|kat|sokak|oda|blok|kapi|salon|peron|madde|hat)\\s+$")
        private val NEXT_DAY = Regex("^\\s+$WEEK$R")
        private val DASH_AFTER = Regex("^\\s*[-–]\\s*\\d")
        private val DASH_BEFORE = Regex("\\d\\s*[-–]\\s*$")
        private val JOIN_ONLY = Regex("\\s*(?:,|ve|ile|hem|hem\\s+de|bir\\s+de|bi\\s+de)?\\s*")
        private val ALSO = Regex("^\\s*(?:de|da)\\s")
        private val ENDS = Regex("^\\s*(?:bit|sona\\s+er|kapan|in(?:iyor|ecek))")
        private val STARTS = Regex("$L(?:basl|acil|kalk|yak|in)[a-z]*\\s*$")
        private val ALARM_AT = Regex("$L(?:alarm|alarmi)\\s+$")
        /** Başkasının anlattığı: "kapandığını söyledi", "memnunmuş" */
        private val STORY = Regex("$L[a-z]+(?:m[iu]s|[dt][iu]g[iu]n[iu]|[dt][iu]g[iu]nd[ae]n)$R|$L(?:dun|gecen|eskiden)$R|$L[a-z]+y?[iu]p\\s|$L(?:m[iu]|vard[iu]m|kapali|acik)$R")
        private val WORDS = Regex("[a-z]{2,}")
        private val TOLD_BACK = Regex("$L(?:dun|gecen|[a-z]+[dt][iu]g[iu]n[iu])$R")
        private val NUMBERED = Regex("$L(?:no|numara|daire|kat|sokak|oda|blok|kapi|salon|peron|hat)\\s+\\d{1,2}'?[dt]")
        private val OPEN_HOURS = Regex("\\d\\s*-\\s*\\d{1,2}(?:[.:]\\d\\d)?\\s+(?:aras|acik)")
        private val JUST_AFTER = Regex("^\\s*((?:[a-z]+\\s+){0,2}?)([a-z]+?(?:(?<!yor)m[iu]s(?=\\s*(?:bile|zaten)?\\s*$)|[dt][iu]))$R")
        private val THAT_DAY = Regex("${L}o\\s+(?:gun|sabah|aksam|gece)$R")
        private val THERE_IS = Regex("${L}var\\s*$")
        private val CANCELLED = Regex("${L}iptal(?!\\s+et)$R")
        private val CASED = Regex("[a-z]{2,}(?:[aeiu]|y[aeiu]|n[aeiu])$")
        /** 1 gün, 2 bölüm, 3 "7ye 10 kala", 4 saat, 5 ek */
        private val MOMENT = Regex("$L(?:($DAY)\\s*,?\\s+(?:(?:de|da)\\s+)?)?(?:($PART)\\s+)?(?:(?:saat\\s+)?(\\d{1,2}\\s?'?y?[aeiu]?\\s+(?:\\d{1,2}|on|bes|yirmi|ceyrek|bucuk)\\s+(?:gece|kala)|\\d{1,2}'?y?[ae]\\s+ceyrek\\s+kala)$R|(?:saat\\s+)?(\\d{1,2}(?:[.:]\\d{2}|\\s+bucuk)?)($SUFFIX)?$R)")
        private val SAME = Regex("$L($DAY)\\s*,?\\s+(?:de\\s+|da\\s+)?ayni\\s+saat(?:te|e)?$R")
        private val LOOSE_DAY = Regex("$L($DAY)$R")
        /** "5 ocağa", "4 ocakta" → "5 ocak" */
        private fun dayName(d: String): String = NTH.matchEntire(d)?.let { "ayin " + it.groupValues[1] + "'inde" } ?: DATED.matchEntire(d)?.let { x -> x.groupValues[1] + " " + MONTH_NAMES.first { it.startsWith(x.groupValues[2].take(3)) } } ?: DAY_END.replace(d, "")
        private val NTH = Regex("(\\d{1,2})'?s?[iu]nd[ae]")
        private val DATED = Regex("(\\d{1,2})\\s+([a-z]{3,})\\S*(?:\\s+$WEEK)?")
        private val MONTH_NAMES = listOf("ocak", "subat", "mart", "nisan", "mayis", "haziran", "temmuz", "agustos", "eylul", "ekim", "kasim", "aralik")
        private val VERB_MAKER = Regex("(?:l[ae][nst]?|bil|t[iu]r|d[iu]r)$")
        private val ENDS_DI = Regex("[dt][iu][mk]?$")
        private val PAST_TENSE = Regex("([a-z]*?(?:[fstkchp](?=t)|[aeiulrmnyzv](?=d)))[dt][iu][mk]?")
        private val DAY_END = Regex("(?<=(?:pazartesi|cumartesi|carsamba|persembe|cuma|sali|pazar))(?:n?[dt][ae]|y?[ae]|ki)?(?:\\s+gunu)?$|(?<=yarin)(?:ki|a)$|(?<=bugun)ku$|(?<=yilbasi)nda$")
        private val TO = Regex("'?\\s?y?[ae]")
        private val KADAR = Regex("^\\s+(?:kadar|dek)$R")
        private val GIBI = Regex("^\\s+(?:gibi|civari|sularinda)$R")
        private val SAID_SO = Regex("^\\s+(?:dedim|demistim|diyordum|olsun|olacak|olur|degil|dedi|yap$R|daha\\s+iyi)")
        private val MEASURE = Regex("^\\s*(?:'?l[iu]k|'?luk|tl|lira|kg|gr|gram|metre|cm|mm|lt|litre|boy|yonunde|oran|en$R|yarcap|puan|imdb|numara|kat$R|m$R)")
        private val ASPECT = Regex("^\\s+(?:yon|oran)")
        private val UNIT_NEXT = Regex("^\\s*(?:saat|dakika|dk|gun|hafta|ay|yil|kisi|tane|adet|kez|kere|defa|numara|ders|nolu)$R")
        private const val NUMBER_WORDS = "on\\s?bir|on\\s?iki|on\\s?uc|on\\s?dort|on\\s?bes|on\\s?alti|on\\s?yedi|on\\s?sekiz|on\\s?dokuz|yirmi\\s+bir|yirmi\\s+iki|yirmi\\s+uc|yirmi|bir|iki|uc|dort|bes|alti|yedi|sekiz|dokuz|on"
        private val WORD_AT = Regex("$L($NUMBER_WORDS)([dt][ae](?:ki|n)?)$R(?!(?<=onda)\\s+(?:kal|var|ol|bul|dur))")
        private val WORD_HALF = Regex("$L($NUMBER_WORDS)\\s+bucuk([dt][ae](?:ki)?)?$R")
        private val HOURS = listOf("bir", "iki", "uc", "dort", "bes", "alti", "yedi", "sekiz", "dokuz", "on", "onbir", "oniki", "onuc", "ondort", "onbes", "onalti", "onyedi", "onsekiz", "ondokuz", "yirmi", "yirmibir", "yirmiiki", "yirmiuc")
        private fun hour(w: String): Int? = (HOURS.indexOf(w.replace(Regex("\\s+"), "")) + 1).takeIf { it > 0 }

        private val NEVER = Regex("$L(?:her|hafta\\s?ici|hafta\\s?sonlari|(?<!ayni\\s)saatte|dakikada|gunde|haftada|ayda|itibaren|boyunca|haric|gunleri|$WEEK(?:lari|leri)|(?:sabah|aksam|gece|ogle)(?:lari|leri))$R")
        /** Süreyle kurulan zamanlar başka yerde hesaplanır. */
        private val RELATIVE = Regex("$L(?:saat|sa|dakika|dakka|dk|dak|gun|hafta|ay|gece)\\s+(?:once[a-z]*|evvel[a-z]*|sonra[a-z]*|kala|erken(?:den)?|geriye)$R|(?:[dt][ae]n|m[ae]d[ae]n)\\s+(?:hemen\\s+)?(?:once|sonra)$R(?!\\s*,?\\s+(?:saat\\s+)?\\d|\\s+degil)|$L(?:bir\\s+)?onceki$R|$L[dt][ae]n\\s+sonraki")
        private val KALA_FIRST = Regex("$L(?:ceyrek|\\d{1,2}|on|bes)\\s+kala\\s+(?:saat\\s+)?\\d")
        private val SET_TO = Regex("^\\s*(?:\\d{1,2}\\S*\\s+)?(?:al[iu]n|ald[iu]|cek|kay|ertel[ei](?!me)|kals|almis|gect|koy|tasin|aldir|kald|kalm|kur|alarm|hatirlat|cagir|davet|randevu|yetis|al$R)")
        private val DAY_TO = Regex("(?:pazartesiy|cumartesiy|carsambay|persembey|cumay|saliy|pazar|yarin)[ae]$")
        private val OWNED = Regex("^\\s+[a-z]{3,}(?:s?[iu]n[iae]|[iu])$R")
        private val OWNED_CASE = Regex("^\\s+[a-z]{3,}[iu]n(?:[iae]|[iu]n)$R")
        /** "noter 5te kapanmadan vekaleti çıkar" */
        private val UNTIL_IT = Regex("^\\s*[a-z]+m[ae]d[ae]n$R")
        /** "12de ara dedi ben 1de arayayım", "10da sunumu istiyor ben" */
        private val HE_SAID = Regex("$L(?:dedi|diyor|diyo|istiyor|istedi)\\s+(?:ama\\s+)?(?:ben|biz)$R")
        private val OWN_WILL = Regex("[ae]y[iu]m\\s*$")
        private val BETWEEN = Regex("[\\s,]*(?:$L(?:ve|bir\\s+de|bi\\s+de|de|da|hem|ile|degil|dgil|deil|dedim|ya|yani|yok)$R[\\s,]*)+")
        private val TAIL = Regex("^\\s+(?:gibi|civari|sularinda)$R")
        /** "maçın 9da başlaması lazım" */
        private val MUST_START = Regex("^\\s*[a-z]+m[ae]s[iu]\\s+(?:lazim|gerek[a-z]*|bekleniyor)$R")
        /** İşi emir vermeden söyleyenler: "arasam iyi olur", "fırlamalı", "ayrılmam gerekiyor", "çıkıyoruz", "çıkılacak" */
        private val WILL_DO = Regex("$L[a-z]+(?:s[ae]m\\s+iyi\\s+olur|s[ae]k\\s+iyi\\s+olur|m[ae]l[iu](?:y[iu]m|y[iu]z)?|m[ae]m(?:[iu]z)?\\s+(?:lazim|gerek[a-z]*|sart)|(?:cik|gid|kalk|yola\\s+cik)[iu]yoruz|(?:cik|gid|kalk)[iu]lacak)$R")
        /** "4teki randevuya kadar", "14.00teki toplantıdan önce" */
        private val AHEAD_OF = Regex("^\\s+(?:[a-z]+\\s+){0,2}[a-z]+(?:[dt][ae]n\\s+once|y?[ae]\\s+kadar)$R")
        private val OWN_FUTURE = Regex("c[ae][gk][iu]m\\s*$")
        private val PREPARES = Regex("$L(?:uyan|kalk|hazirlan|giyin|yola\\s+cik|evden\\s+cik)(?:[ae]y[iu]m|[ae]l[iu]m|m[ae]m\\s+lazim)?$R")
        private val SO_THAT = Regex("$L(?:o\\s+yuzden|bu\\s+yuzden|o\\s+nedenle|onun\\s+icin)$R")
        private val RANGED = Regex("^\\s*(?:-|ile)\\s*\\d\\S*\\s+aras")
        /** Buyruk değil, niyet: "kalkacağım", "içicez", "kalkarım" */
        private val SOFT = Regex("[a-z]{2,}(?:[ae]ca[gk][iu]m|[ae]ce[gk][iu]m|[iu]?c[ae][mz]|[aeiu]r[iu][mz])$R|m[ae]m\\s+(?:lazim|gerek[a-z]*)$R|m[ae]l[iu]y[iu][mz]$R")
        private val TELL_ME = Regex("$L(?:diye\\s+(?:durt|uyar|hatirlat|cal)|hatirlat|uyar|durt|unutturma|haber\\s+ver)$R")
        private val SLEEP = Regex("$L(?:yat|uyu)$R")
        private val EARLY = Regex("(?<!\\d)[1-5](?:'de|\\s+bucukta|\\.\\d\\d)?$")

        private const val YES = "(?:yok(?:\\s+ya)?|hayir|pardon|dur|neyse|aman|duzeltiyorum|vazgectim|bosver|daha\\s+dogrusu|dogrusu|yanlis\\s+\\S+|yani|ya\\s+da\\s+(?:dur|neyse))"
        private val OOPS = Regex("(?:^|[\\s,.]+)$YES(?:[\\s,.]+$YES)*[\\s,.]*(?:$PART\\s+)?$|$L(?:dedim|demistim|diyordum|sandim|demek\\s+istedim)(?:\\s+ama)?\\s*,?\\s*(?:(?:sen|siz|biz|yine|de)\\s+)*$|$L(?:vazgectim|yanlis\\s+hatirlamisim|duzeltiyorum)[\\s,]+$")
        private val NOT = Regex("^[\\s,]*(?:degil|degildi|dgil|deil|degl)$R")
        private val CANCEL = Regex("$L(?:iptal(?!\\s+et)|yerine)$R")
        private val SO_BE = Regex("^\\s+(?:olsun|olacak|yap$R|daha\\s+iyi)")
        private val MOVED = Regex("^\\s*(?:'?[dt][ae]\\s+)?(?:al[iu]n|ald[iu]|cek|kay|ertel[ei](?!me)|kals|almis|gect|gecti|koy|tasin|aldir|kal[dm]|yapal|al$R)")
        /** "4 ocaktaydı", "11deydi", "demiştim", "vardı", "gelecekti" */
        private val WAS = Regex("$L(?:[a-z]*(?:[dt][ae]yd[iu]|[iu]rd[iu]|ecekt[iu]k?|acakt[iu]k?|acaktim|ecektim|m[iu]st[iu]m)|vard[iu])$R|^'?yd[iu]")
        private val NEW_TASK = Regex("$L(?:ve|ayrica|bir\\s+de)$R")
        private val SHIFT = Regex("$L((?:yarim|ceyrek|\\d{1,3}(?:,\\d)?|bir|iki|uc|on|yirmi)(?:\\s+bucuk)?\\s*(?:saat|sa|dakika|dk))\\s+(?:ertele(?:n|di|t)[a-z]*|gecik[a-z]*|geriye?\\s+at[a-z]*|erkene\\s+(?:cek|al)[a-z]*|ileri(?:ye)?\\s+(?:at|al)[a-z]*|oteye\\s+al[a-z]*|one\\s+(?:cek|al)[a-z]*|rotar[a-z]*)")
        private val EARLIER = Regex("$L(?:one|geri|erkene)")
        private val FIX_WORDS = Regex("$L$YES$R|$L(?:dedim|demistim|diyordum)(?:\\s+ama)?$R|$L(?:degil|olsun|yerine|iptal(?!\\s+et))$R")

        private val TRAIL = Regex("\\s*(?:icin|gunu|$PART|dukkanda|oluyor|bunlar|(?:hepsi|ikisi|ucu)(?:n[iu]|ne)?(?:\\s+(?:de|da))?(?:\\s+[a-z]+)?)?[\\s.!]*")
        private val ALL_OF = Regex("$L(?:hepsi|ikisi|ucu|bunlar)(?:ni|nu|i)?$R")
        private val EVENING = Regex("aksam$|gece$")
        private val LATE = Regex("(?<!\\d)(?:[6-9]|1[01])(?:'de|\\s+bucukta|\\.\\d\\d)?$")

        private val FILLER = Regex("$L(?:de|da|ve|ise|bir\\s+de|bi\\s+de|sonra|ayrica|ama|sen|ben|biz|saat|hem|gibi|civari|kanka|bana|beni|lutfen|sadece|hatirlat|kadar)$R")
        /** "dişçi", "müşteri sunumu": eylemsiz kısa ad */
        private val NAME = Regex("[a-z]{3,}(?:\\s+[a-z0-9]{2,}){0,3}")
        private val ACTS by lazy {
            Regex("$L(?:$TASK_VERBS|${Chains.MORE.split(" ").filter { it !in NOUNS }.joinToString("|")}|yat|uyu|[a-z]{2,}(?:t[iu]r|d[iu]r)|kapat|soyle|hallet|baslat|getir|gotur|kaldir|uyandir|kur|uyar|durt|yetis|giyin|koyul|cikar|gir|don|say|birak|alarm\\s+(?:\\S+\\s+)?(?:olsun|calsin)|calsin|cal|" +
                "[a-z]+(?:[ae]ca[gk][iu]m|[ae]ce[gk][iu]m|[iu]?c[ae]m|[ae]y[iu]m|[ae]l[iu]m|m[ae]l[iu]y[iu]m|m[ae]l[iu]y[iu]z|[ae]r[iu]m|[iu]r[iu]m)|[a-z]+m[ae]m\\s+(?:lazim|gerek[a-z]*)|(?:orada|kapida|hazir|terminalde|adliyede)\\s+ol(?:ay[iu]m)?)$R")
        }
        private val NOUNS = setOf("servis", "soguk", "gozden", "bulasik", "marine", "kuru", "sars", "sarj", "ceyrekle", "dizle")
        private val DOUBTFUL = setOf("ara", "yaz", "var", "ol", "ek", "in", "ye", "at", "dal", "is", "de", "gec", "yuz", "don", "kes", "bol", "kir", "sac", "kur", "bas", "ay", "gerek", "say", "ac", "gir", "tat", "ic", "it", "sat", "as", "kos", "sar")
        /** Olayı anlatan yüklem: "başlıyor", "açık", "gelecek", "var", "bitti" */
        private val TOLD = Regex("$L(?:[a-z]+(?:[iu]yo(?:r(?:lar|mus|uz)?|z)?|[ae]ca[kg](?:lar|mis|larmis|iz)?|[ae]ce[kg](?:ler|mis|lermis|iz)?|m[iu]s(?:lar|ler)?|[aeiulrmnyzv]d[iu][mk]?|[fstkchp]t[iu][mk]?)|(?:gel|git|gid|ol|bit|kalk|var|in|ac|kapan|kapat|cik|gec|don|basl[iu])c[ae][kz]|(?:bit|gec|don|gid)er|baslar|gelir|iner|kurulur|dagilir|toplanir|varir|kapanir|acilir|kalkar|olur|var|yok|acik(?:mis)?|kapali|tatil|dedi|duruyor)$R")
        private val PAST = Regex("(?:m[iu]s(?:lar|ler)?|[dt][iu][mk]?)$")
        /** "attığım maile", "içtiğim hapın" */
        private val PAST_OF = Regex("^\\s*[a-z]+(?:[dt][iu]g[iu]m(?:[iu]z)?)$R")
        private val OF_TASK = Regex("^$")
        private val REASON = Regex("$L(?:hazir\\s+olsun\\s+diye|olsun\\s+diye|diye|icin|once)\\s*,?\\s*$|^[\\s,]*(?:$PART\\s+)?(?:baslayan|baslayacak(?!\\s*$)|kalkacak(?!\\s*$)|kapanan|acilan|kalkan|biten|olan)$R")
        private val ONLY = Regex("$L(?:sadece|yalnizca|yalniz)\\s+([a-z]+)\\s+(?:hatirlat|kur|uyar|alarm)")
        private val DROP = Regex("$L([a-z]{3,}[iu])\\s+(?:iptal\\s+et|sil|bosver|cikar\\s+listeden)\\s*$")
        private val WAKE = Regex("$L(?:kalk|uyan|uyandir|kaldir|kalkar|kalkay)")
        private val DOTTED = Regex("\\d\\.\\d")
        private val REMIND = Regex("$L(?:hatirlat|unutturma|alarm\\s+kur)$R")
    }
}
