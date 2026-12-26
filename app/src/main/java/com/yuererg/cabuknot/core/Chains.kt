package com.yuererg.cabuknot.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/**
 * Zincirin bir adımı. [at] doluysa belli saatlidir; [wait] sıfırdan büyükse önceki adım bitince (ilk adımda şu andan)
 * o kadar dakika sonradır; ikisi de boşsa önceki bitince sırası gelir.
 */
data class Step(val text: String, val wait: Long = 0, val at: Long = 0)

/**
 * "çamaşırı at, 1 saat sonra as, akşam katla": birbirini bekleyen işler.
 *
 * Sözcükler sırayla okunur. Yüklem bir işi bitirir; "sonra", "kuruyunca", "2 saat beklesin" gibi sözler sonraki işi
 * bekletir. "ekmek al süt al" listedir, "maçtan sonra köpeği gezdir" tek iştir; bölünmezler.
 */
internal class Chains(private val zone: ZoneId, private val read: (String) -> Entry?) {
    /** @param sure Arada gerçek bir bağ var. Yoksa ("koliyi bantla adresi yaz kargoya ver") bölmek ancak önerilir. */
    class Found(val steps: List<Step>, val sure: Boolean)

    private class Part(val words: List<IntRange>, val wait: Long, val linked: Boolean, val job: Boolean, val cut: Int)

    fun find(text: String, nowMs: Long): Found? {
        var m = Typo.fix(Mapped(fold(text)))
        // Ters söylenen sıra yapılacağı sıraya çevrilir.
        val turned = turn(text, m)
        val said = text
        @Suppress("NAME_SHADOWING")
        val text = turned ?: text
        if (turned != null) m = Typo.fix(Mapped(fold(turned)))
        if (NEVER.containsMatchIn(m.s)) return null
        val scan = Scan(m.s)
        val parts = scan.run() ?: return null
        if (parts.size !in 2..9) return null
        // "duvarı zımparala, sonra boya" zincirdir; "boyamadan önce zımparala", "perdeleri yıkayıp as" tek iş de olabilir.
        val sure = parts.drop(1).any { it.linked } && !(turned != null && BEFORE.containsMatchIn(fold(said)) && parts.size == 2)
        if (!sure && parts.size < 3 && !scan.soft && turned == null) return null
        val steps = steps(text, m, parts, nowMs) ?: return null
        if (!scan.listed && !real(steps)) return null
        // "çocukları okula bırakınca pazara geç": bir olaya bağlı tek iş de olabilir; saati sorulur, bölmek önerilir.
        val event = steps.size == 2 && scan.event && steps[1].wait == 0L && steps[1].at == 0L
        if (event && steps[0].text.none { it == ' ' }) return null
        // Öneri de yerinde olmalı: "bandını çıkarıp batikonla sil" saatli tek iştir.
        if (!sure && (steps.any { !does(it.text) } || steps.size == 2 && steps.any { it.at > 0 || it.wait > 0 })) return null
        return Found(steps, sure && !event)
    }

    /**
     * "as ama önce makineyi boşalt", "1 saat sonra as, şimdi makineyi çalıştır", "boyayı sürmeden önce duvarı
     * zımparala": sonra söylenen iş önce yapılır. Çevrilmiş cümleyi verir; sıra ters değilse null.
     */
    private fun turn(text: String, m: Mapped): String? {
        fun said(r: IntRange) = m.original(r).let { text.substring(it.first, it.last + 1).trim(' ', ',', '.', ';') }
        val but = BUT_FIRST.find(m.s) ?: LATER_NOW.find(m.s)
        if (but != null) {
            val first = but.groups[1]!!.range
            val then = but.groups[2]!!.range
            return said(then) + " sonra " + said(first)
        }
        val before = BEFORE.find(m.s) ?: return null
        val (object_, verb) = before.destructured
        val stem = verb.takeIf { it in VERBS } ?: return null
        val rest = before.groups[3]!!.range
        if (stem in INTRANSITIVE || stem == "ye" || stem == "ic" || THEN.containsMatchIn(m.s.substring(rest))) return null
        val words = object_.trim().split(' ').filter { it.isNotEmpty() }
        // Nesnesiz yalnızca ettirgen fiil: "parlatmadan önce"; "yatmadan önce" olaydır.
        if (if (words.isEmpty()) !(stem.endsWith("t") && stem.dropLast(1) in VERBS && stem.length > 3) else !ACCUSATIVE.containsMatchIn(words.last())) return null
        val v = before.groups[2]!!.range
        val day = words.firstOrNull()?.takeIf { it in DAYS }
        val from = if (day != null) day.length + 1 else 0
        val job = m.original(from..v.last)
        val head = if (day != null) said(0 until day.length) + " " else ""
        return head + said(rest) + " sonra " + text.substring(job.first, job.last + 1)
    }

    /** İlk adımda bir iş olmalı: "hocam (20 dk sonra ara)", "alarm kur (25 dk sonra)", "15.00te dersteyim (notları incele)" zincir değildir. */
    private fun real(steps: List<Step>): Boolean {
        if (steps.any { it.text == "Hatırlatma" }) return false
        return does(steps[0].text)
    }

    /** Söz bir iş mi anlatıyor: içinde bilinen bir fiil var, durum ya da hatırlatma sözü değil. */
    private fun does(step: String): Boolean {
        val words = WORD.findAll(fold(step)).map { it.value }.toList()
        if (words.any { STATE.matches(it) && it.dropLast(4).let { b -> b !in VERBS && b.dropLast(1) !in VERBS } } || REMINDS.containsMatchIn(fold(step))) return false
        if (words.any { THIRD.matches(it) }) return false
        return words.indices.any { k ->
            val x = words[k]
            if (x in NOT_DOING) return@any false
            stem(x) in VERBS || OWN.matches(x) && x !in NOT_OWN || NEED.matches(x) || CAUSE.find(x)?.let { x.removeRange(it.range) in VERBS } == true ||
                k == words.lastIndex && k > 0 && ACCUSATIVE.containsMatchIn(words[k - 1]) || x.length > 3 && x.endsWith("t") && x.dropLast(1) in VERBS || MADE.matches(x)
        }
    }

    private class Scan(val s: String) {
        val words = WORD.findAll(s).map { it.range }.toList()
        val out = ArrayList<Part>()
        var cur = ArrayList<IntRange>()
        var job = false
        var cut = 0 // son sözcükten atılacak ek: "yıkayıp" → "yıka"
        var wait = 0L
        var linked = false
        var event = false // "-ince", "-dikten": önceki söz iş gibi okundu
        var soft = false // "-ip": iki iş de olabilir, tek iş de
        var own = 0L // işin kendi süresi sonrakine geçer: "10 dk haşla, süz"
        val listed = FIRST.containsMatchIn(s) || THEN.findAll(s).count() > 1

        fun w(i: Int) = words.getOrNull(i)?.let { s.substring(it) }.orEmpty()
        fun breaks(i: Int) = i + 1 >= words.size || PUNCT.containsMatchIn(s.substring(words[i].last + 1, words[i + 1].first))

        fun close() {
            if (cur.isNotEmpty()) {
                out += Part(cur, wait, linked, job, cut)
                wait = own; own = 0; linked = false
            }
            cur = ArrayList(); job = false; cut = 0
        }

        /** Bağ: önceki iş kapanır, sonraki [minutes] bekler. */
        fun link(minutes: Long) {
            close()
            if (minutes > 0) wait = minutes
            linked = true
        }

        /** Bağdan önce işi olmayan sözler: "çamaşır (bitince)", "maçtan (sonra)", "market (sonra eczane)". false: zincir değil. */
        fun settle(event: Boolean): Boolean {
            if (cur.isEmpty() || job) return true
            if (event || w(words.indexOf(cur.last())).let { ABLATIVE.containsMatchIn(it) }) {
                if (out.isEmpty()) return false
                cur = ArrayList()
                return true
            }
            return listed
        }

        fun run(): List<Part>? {
            var i = 0
            while (i < words.size) {
                val span = SPAN.matchAt(s, words[i].first)
                if (span != null) {
                    var j = i
                    while (j < words.size && words[j].first <= span.range.last) j++
                    val minutes = length(span.value)
                    val rest = resting(j)
                    if (LATER.matches(w(j))) {
                        if (CLOCK_FROM.matches(w(i - 1))) return null // "15.00ten 20 dk sonra"
                        // "as 1 saat sonra": ardında başka iş yoksa süre kendinden öncekinindir.
                        if (job && out.isNotEmpty() && !hasJob(j + 1)) { wait = minutes; linked = true; i = j + 1; continue }
                        if (cur.isNotEmpty() && !job) {
                            if (ABLATIVE.containsMatchIn(w(i - 1)) && AFTER_JOB.matches(w(i - 1))) {
                                if (!converb(i - 1) && !did(i - 1)) { if (out.isEmpty()) return null; cur = ArrayList() }
                                link(minutes); i = j + 1; continue
                            }
                            if (ABLATIVE.containsMatchIn(w(i - 1))) { if (out.isEmpty()) return null; cur = ArrayList(); link(minutes); i = j + 1; continue }
                            // "çamaşırı 1 saat sonra as"
                            wait = minutes; linked = out.isNotEmpty(); i = j + 1; continue
                        }
                        link(minutes); i = j + 1
                        if (w(i) == "da" || w(i) == "de") i++
                        continue
                    }
                    if (rest > 0) {
                        aside()
                        if (!settle(false)) return null
                        link(minutes); i = rest
                        while (THEN_WORD.matches(w(i))) i++
                        continue
                    }
                    if (!NOT_OWN_SPAN.matches(w(j))) {
                        // "yağı koy 5 dk çalıştır": süre yeni işindir.
                        if (job && hasJob(j)) close()
                        own = minutes
                    }
                    while (i < j) cur += words[i++]
                    continue
                }
                // "öğleden sonra" saattir, bağ değil.
                if (w(i) in NOONS && w(i + 1) == "sonra") { cur += words[i++]; cur += words[i++]; continue }
                val then = THEN.matchAt(s, words[i].first)
                if (then != null) {
                    if (cur.isNotEmpty() && !job && AFTER_JOB.matches(w(i - 1)) && converb(i - 1)) Unit
                    else if (!settle(false)) return null
                    link(0)
                    while (i < words.size && words[i].first <= then.range.last) i++
                    if (w(i) == "da" || w(i) == "de") i++
                    continue
                }
                val word = w(i)
                if (cur.isEmpty() && word in LEAD && (word != "ilk" || w(i + 1) == "once" || w(i + 1) == "olarak")) { i++; continue }
                // "... fişi çek unutma"
                if (cur.isEmpty() && out.isNotEmpty() && FORGET.matches(word)) { i++; continue }
                // "kuruyana kadar bekle"
                if (UNTIL.matches(word) && w(i + 1) == "kadar" && WAITS.matches(w(i + 2))) {
                    if (!job && cur.isNotEmpty()) { if (out.isEmpty()) return null; cur = ArrayList() }
                    link(0); i += 3; continue
                }
                // "köz olunca": önceki işin ardından beklenen hal.
                if (word == "olunca" && !job && cur.size in 1..2 && out.isNotEmpty()) { cur = ArrayList(); link(0); i++; continue }
                // "muayeneye git çıkışta kaskoyu yenile"
                if (cur.isEmpty() && out.isNotEmpty() && word in ON_LEAVING) { link(0); i++; continue }
                // "kuruyunca", "gelir gelmez", "bitince"
                if (WHEN.containsMatchIn(word) && word !in NOT_WHEN) {
                    if (cur.size == 1 && out.isEmpty()) event = true
                    if (word != "bitince" && !job && cur.isNotEmpty() && stem(word) in VERBS && stem(word) !in INTRANSITIVE && hasObject(i)) {
                        cur += words[i]; cut = word.length - stem(word).length; job = true; event = true
                    } else if (!settle(true)) return null
                    if (cur.isEmpty() && out.isEmpty()) return null
                    link(0); i++; continue
                }
                // "soğusun", "havalansın": beklenen şey, adım değil.
                if (LET.matches(word) && word !in NOT_LET) {
                    if (!job && cur.isNotEmpty()) { if (out.isEmpty()) return null; cur = ArrayList() }
                    link(0); i++
                    continue
                }
                cur += words[i]
                // "yoğurup yarım saat dinlendirip", "perdeleri yıkayıp as"
                if (AND_THEN.containsMatchIn(word) && stem(word) in VERBS && !job) {
                    val timed = SPAN.matchesAt(s, words.getOrNull(i + 1)?.first ?: s.length) || THEN_WORD.matches(w(i + 1))
                    if (timed || followed(i)) {
                        cut = word.length - stem(word).length; job = true; close(); if (!timed) soft = true; i++; continue
                    }
                }
                val end = jobEnd(i)
                if (end >= 0) {
                    while (i < end) cur += words[++i]
                    job = true
                    if (breaks(i) || (THEN.matchAt(s, words[i + 1].first) == null && SPAN.matchAt(s, words[i + 1].first) == null && !WHEN.containsMatchIn(w(i + 1)) && hasJob(i + 1))) close()
                } else if (breaks(i) && listed && !job && i + 1 < words.size) close()
                i++
            }
            if (cur.isNotEmpty()) {
                if (job || listed) close() else return null
            }
            return out.takeIf { all -> all.count { it.job } >= 2 || (listed && all.size >= 2) }
        }

        /** "kuruması için (4 saat bekle)", "buzdolabında (4 saat beklet)": işi olmayan söz; "tezgahı silikonla" ise iştir. */
        fun aside() {
            if (job || cur.isEmpty()) return
            val n = words.indexOf(cur.last())
            val last = w(n)
            val purpose = last == "icin" && PURPOSE.containsMatchIn(w(n - 1))
            val place = cur.size <= 2 && LOCATIVE.containsMatchIn(last) && !(cur.size == 2 && ACCUSATIVE.containsMatchIn(w(n - 1)))
            if (out.isNotEmpty() && (purpose || place)) cur = ArrayList()
            else if (cur.size >= 2 && MADE.containsMatchIn(last) && ACCUSATIVE.containsMatchIn(w(n - 1))) job = true
        }

        /** [i] sözcüğünden önce belirtme durumunda nesne var mı; arada yalnızca yer yön sözü olabilir. */
        fun hasObject(i: Int): Boolean {
            var k = i - 1
            while (k >= 0 && words[k] in cur && CASED_PLACE.containsMatchIn(w(k))) k--
            return k >= 0 && words[k] in cur && ACCUSATIVE.containsMatchIn(w(k))
        }

        /** "-ip"li iş ayrı bir adım mı: ardında başka iş var. "alıp gel", "gidip al" tek iştir. */
        fun followed(i: Int): Boolean {
            val base = stem(w(i))
            if (base == "al" || base in INTRANSITIVE) return false
            if (out.isEmpty() && !(cur.size >= 2 && ACCUSATIVE.containsMatchIn(w(i - 1)))) return false
            val next = (i + 1 until words.size).firstOrNull { jobEnd(it) >= 0 || (it == words.lastIndex && w(it).length > 2 && !NOUN_END.containsMatchIn(w(it))) } ?: return false
            return w(next) !in ERRAND && !TOLD.containsMatchIn(w(next))
        }

        /** Süreden sonra bekleme bildiren söz: "(2 saat) güneşte kurusun", "(1 gün) kimse basmasın", "(4 saat) beklet". */
        fun resting(from: Int): Int {
            // "15 dakika daha pişir çıkar": süren iş beklemedir.
            if (w(from - 1) == "daha" && w(from) in ONGOING && hasJob(from + 1)) return from + 1
            for (k in from..minOf(from + 4, words.size - 1)) {
                val x = w(k)
                if (WAITS.matches(x) || (LET.matches(x) && x !in NOT_LET) || (NOT_DO.matches(x) && x.dropLast(2) in VERBS_OR_TOUCH)) return k + 1
                if (jobEnd(k) >= 0 || breaks(k)) return 0
            }
            return 0
        }

        /** "yıkadıktan", "sulayınca": belirtme durumundaki nesnesiyle birlikte o da bir iştir. */
        fun converb(i: Int): Boolean {
            val word = w(i)
            val base = stem(word)
            if (base !in VERBS || base in INTRANSITIVE || cur.size < 2) return false
            if (!hasObject(i)) return false
            cut = word.length - base.length
            job = true; event = true
            return true
        }

        /** "ağda yaptıktan 1 gün sonra": süre sayıldıysa nesnesi eksiz de olsa ilk iştir; "okuldan geldikten" olaydır. */
        fun did(i: Int): Boolean {
            val word = w(i)
            val base = stem(word)
            if (base !in VERBS || base in INTRANSITIVE || out.isNotEmpty() || cur.size < 2 || ABLATIVE.containsMatchIn(w(i - 1))) return false
            cut = word.length - base.length
            job = true
            return true
        }

        fun hasJob(from: Int): Boolean = (from until words.size).any { jobEnd(it) >= 0 || (it == words.lastIndex && it > from) }

        /** [i] sözcüğü bir işin yüklemiyse yüklemin son sözcüğü, değilse -1. */
        fun jobEnd(i: Int): Int {
            val x = w(i)
            if (NEED.matches(x) && NEEDED.matches(w(i + 1))) return i + 1
            if (OWN.matches(x) && x !in NOT_OWN) return i
            if (x in setOf("servis", "kontrol", "teslim", "iade", "test", "yok") && w(i + 1) in setOf("et", "edeyim", "al")) return -1
            // "aç karnına", "yaz tatili", "ara sıcak": buyruk değil.
            if (PHRASE[x]?.let { w(i + 1).startsWith(it) } == true) return -1
            // "söktür", "taktır", "tarat": sözlükteki fiilin ettirgeni.
            if (CAUSE.find(x)?.let { x.removeRange(it.range) in VERBS } == true || (x.length > 3 && x.endsWith("t") && x[x.length - 2] in "aeiu" && x.dropLast(1) in VERBS)) return i
            if (x in VERBS) {
                if (x in UNSURE && !breaks(i)) {
                    val before = w(i - 1)
                    if (i == 0 || (!CASED.containsMatchIn(before) && !LINK_WORD.matches(w(i + 1)))) return -1
                }
                return i
            }
            // Cümlenin son sözü, öncesinde iş varsa yüklemdir: sözlükte olmayan fiiller için.
            return if (i == words.lastIndex && out.isNotEmpty() && x.length > 2 && !NOUN_END.containsMatchIn(x)) i else -1
        }
    }

    // ---------------- Adımlar ----------------

    private fun steps(text: String, m: Mapped, parts: List<Part>, nowMs: Long): List<Step>? {
        var day: LocalDate? = null
        var last = nowMs
        val out = ArrayList<Step>()
        for ((i, p) in parts.withIndex()) {
            val range = m.original(p.words.first().first..p.words.last().last)
            val said = text.substring(range.first, range.last + 1 - p.cut).trim(' ', ',', '.', ';').replace(NOW, "").trim()
            val f = fold(said)
            if (!TIMED.containsMatchIn(f)) {
                out += Step(said, p.wait)
                continue
            }
            val own = OWN_DAY.containsMatchIn(f)
            val prefix = if (own || day == null || day == dayOf(nowMs)) "" else "%02d.%02d.%04d ".format(Locale.ROOT, day.dayOfMonth, day.monthValue, day.year)
            // "akşamdan ıslat": akşam.
            val asked = said.replace(FROM_EVE) { it.groupValues[1] }
            var e = read(prefix + asked) ?: read(asked)
            if (e == null) { out += Step(said, p.wait); continue }
            if (e.repeat != null) return null
            if (e.alarmAt <= last && i > 0 && !own) e = e.copy(alarmAt = e.alarmAt + DAY_MS)
            last = e.alarmAt
            day = dayOf(e.alarmAt)
            out += Step(e.text, 0, e.alarmAt)
        }
        return out
    }

    private fun dayOf(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    companion object {
        /**
         * Hiçbir adıma "Bitti" denmezse her adımın çalacağı an; saati olmayan adımda 0. Süreler [from]'dan sayılır,
         * böylece basmak unutulsa da alarm kaçmaz.
         */
        fun plan(steps: List<Step>, from: Long): List<Long> {
            var t = from
            return steps.map { step ->
                if (step.at > 0) t = maxOf(step.at, t) else t += step.wait * 60_000
                if (step.at > 0 || step.wait > 0) t else 0
            }
        }

        private const val DAY_MS = 86_400_000L
        private const val L = "(?<![a-z0-9.,:/'])"
        private const val R = "(?![a-z0-9])"
        private const val ONES = "(?:bir|iki|uc|dort|bes|alti|yedi|sekiz|dokuz|bi)"
        private const val TENS = "(?:on|yirmi|otuz|kirk|elli|altmis|yetmis|seksen|doksan)"
        private const val NUM = "(?:\\d{1,3}|yarim|ceyrek|$TENS(?:\\s?$ONES)?|$ONES)(?:\\s+bucuk)?"
        private const val UNIT = "(?:saat|sa|dakika|dakka|dakikada|dk|dak|gun|hafta|ay|gece)"
        private val SPAN = Regex("(?:(?:ondan|bundan|yaklasik|en\\s+az|tam)\\s+)*$NUM\\s*$UNIT(?:\\s+$NUM\\s*(?:dakika|dakka|dk|dak))?$R(?:\\s+(?:kadar|falan|filan|boyunca|daha)$R)?")
        private val LATER = Regex("sonra(?:sinda|sina)?|gecince|dolunca|icinde")
        private const val THEN_WORDS = "sonra(?:sinda|dan)?|ardindan|pesinden|pesine|arkasindan|arkasina|akabinde|muteakiben|ordan|oradan"
        private val THEN_WORD = Regex(THEN_WORDS)
        private val THEN = Regex("$L(?:(?:ve|hemen|ondan|bundan|daha|onun|bunun|en)\\s+)*(?:$THEN_WORDS|en\\s+son(?:unda|ra)?|son\\s+olarak)$R")
        private val WAITS = Regex("(?:bekle(?:t)?|dinlendir|mayalandir|sogut|kurut|demlendir|dinlen)(?:yip|ip|ince|yince|tikten|dikten)?|(?:bekle|dinlen|mayalan|sogu|kuru|demlen|dur|kal|beklet|dinlendir)(?:dikten|diktan|duktan|tikten|yinca|yince|ince|inca|unca)")
        /** "beklesin", "kurusun": emir üçüncü kişi */
        private val LET = Regex("[a-z]{2,}s[iu]n(?:l[ae]r)?")
        private val NOT_LET = setOf("basin", "misin", "musun", "kasin", "arasin", "olsun", "haluk", "husun", "yasin", "kesin", "tosun", "besin", "resin", "akasin", "disin", "masasin", "lisin")
        private val NOT_DO = Regex("[a-z]{2,}m[ae]")
        private val NOT_OWN_SPAN = Regex("once(?:sinden?)?|kala|var|erken|gec|surer|suruyor|surdu|onceki|icin")
        private val WHEN = Regex("[a-z]{2,}(?:[iu]nc[ae]|m[ae]z)$")
        private val NOT_WHEN = setOf("basinca", "dalinca", "yalniz", "olmaz", "vazgecilmez", "utanmaz", "ince", "once", "birinci", "guvence", "eglence", "dusunce", "yakinca", "temiz", "namaz", "beyaz", "boyunca", "olunca")
        private val AFTER_JOB = Regex("[a-z]{2,}(?:[dt][iu]kt[ae]n)")
        private val AND_THEN = Regex("[a-z]{1,}y?[iu]p$")
        private val FIRST = Regex("$L(?:once|ilk\\s+once|ilk\\s+olarak)\\s+")
        private val LEAD = setOf("once", "ilk", "ve", "sonra", "olarak", "da", "de")
        private val WORD = Regex("[a-z0-9'.:%/-]*[a-z0-9]")
        private val PUNCT = Regex("[,;.!\\n]|\\s-\\s|\\s*->\\s*")
        private val CLOCK_FROM = Regex("\\d.*[dt][ae]n")
        private val ABLATIVE = Regex("[dt][ae]n$")
        private val ACCUSATIVE = Regex("[iu]$")
        private val LINK_WORD = Regex("sonra|ardindan|pesinden|arkasindan|bitince|ondan|ve|\\d.*|yarim|bir|iki|uc|on|yirmi|otuz|aksam|sabah|yarin")
        private val CASED = Regex("[aeiu]$|[dt][ae]n$|[dt][ae]$")
        private val NEED = Regex("[a-z]{2,}m[ae]m")
        private val NEEDED = Regex("lazim|gerek(?:iyor|ir|li)?|sart")
        private val NOUN_END = Regex("(?:[dt][ae]n?|l[ae]r|[iu]yor|m[iu]s|[dt][iu]|[ae]cak|ecek|var|yok|olur)$")
        private val NOW = Regex("(?i)(?:^|(?<=\\s))(?:şimdi|simdi|birazdan)\\s+")
        /** "asacağım", "asıcam", "asayım", "asalım", "asarım", "asıyorum", "asmalıyım" */
        private val OWN = Regex("[a-z]{1,}(?:[ae]ca[gk][iu]m|[ae]ce[gk][iu]m|[iu]?c[ae]m|[ae]y[iu]m|[ae]l[iu]m|[aeiu]r[iu]m|[iu]yorum|m[ae]l[iu]y[iu]m)")
        private val STATE = Regex("[a-z]{2,}(?:[dt][ae]y[iu]m|[dt][ae]y[iu]z)|ol[a-z]*")
        private val NOT_DOING = setOf("umarim", "hocam", "istemiyorum", "gozden", "kuru")
        private val THIRD = Regex("[a-z]{2,}[iu]yor(?:lar)?")
        private val REMINDS = Regex("$L(?:al[ae]?rm|hatirlat|uyar|bildir|haber\\s+ver|en\\s+gec|soyle(?:\\s+b[iı]r?)?$)")
        private val NOT_OWN = setOf("yarim", "bakim", "adim", "karim", "yerim", "birim", "verim", "tarim", "yarisim", "arim", "elim", "dilim", "salim", "alim", "halim", "yayim", "uyum", "durum", "yorum", "kurum", "oturum", "bilim", "iklim", "resim", "selim", "ekim", "krem", "cam", "onarim", "gerilim", "tasarim", "yatirim", "indirim", "bildirim", "akim", "yapim", "bolum", "islem", "dolabim", "sutyenim")
        private val BUT_FIRST = Regex("^(.+?)[\\s,]+(?:ama|fakat|lakin)\\s+((?=(?:.*\\s)?(?:simdi|(?<![dt][ae]n\\s)(?<!saat\\s)(?<!dk\\s)(?<!dakika\\s)(?<!gun\\s)once)$R).+)$")
        /** "1 saat sonra as, şimdi makineyi çalıştır", "kuruyunca at, ilk katı şimdi sür" */
        private val LATER_NOW = Regex("^((?=(?:\\S+\\s+){0,3}(?:sonra|[a-z]+[iu]nc[ae])$R)[^,;]+)[,;]\\s*((?=(?:.*\\s)?simdi$R).+)$")
        private val BEFORE = Regex("^((?:[a-z0-9']+\\s+){0,3}?)([a-z]+?)m[ae]d[ae]n\\s+(?:hemen\\s+)?once\\s+(.+)$")
        private val DAYS = setOf("yarin", "bugun", "aksam", "sabah")
        private val INTRANSITIVE = setOf("cik", "gel", "git", "bit", "bat", "var", "in", "don", "kalk", "uyan", "yat", "bin", "otur", "gec", "dur", "kal", "ol", "kos", "uyu")
        private val ERRAND = setOf("gel", "git", "getir", "gotur", "don", "dur")
        private val ONGOING = setOf("pisir", "kaynat", "tut", "kavur", "kizart", "demle")
        private val NOONS = setOf("ogleden", "oglenden")
        private val ON_LEAVING = setOf("cikista", "donuste")
        private val PHRASE = mapOf("ac" to "karn", "yaz" to "tatil", "ara" to "sicak")
        private val CAUSE = Regex("(?<=[a-z]{2})[dt][iu]r$")
        private val UNTIL = Regex("[a-z]{2,}y?[ae]n[ae]")
        private val FORGET = Regex("unutma(?:y[iu]n(?:[iu]z)?)?|sakin")
        /** "atıp asmayı unutmuşum": anlatı, iş değil. */
        private val TOLD = Regex("(?:m[iu]s|[dt][iu])(?:[iu]m|[iu]z|n|k|l[ae]r)?$")
        private val PURPOSE = Regex("m[ae]s[iu]$")
        private val LOCATIVE = Regex("[a-z]{2,}(?:[dt][ae]|nd[ae])$")
        private val CASED_PLACE = Regex("(?:[dt][ae]n?|[ae]|y[ae]|n[ae])$")
        /** İsimden yapılan fiil: "silikonla", "vernikle" */
        private val MADE = Regex("[a-z]{3,}l[ae]$")
        private val FROM_EVE = Regex("(?i)(?<![\\p{L}])(akşam|aksam|sabah)(?:dan|tan)(?![\\p{L}])")
        val VERBS by lazy { TASK_VERBS.split("|").toSet() + MORE.split(" ") - setOf("lazim", "gerek", "gerekiyor", "var", "de", "in", "is", "ol", "bekle", "unutma", "ertele") }
        private val VERBS_OR_TOUCH by lazy { VERBS + setOf("elle", "dokun", "degdir", "bas", "ye", "yem", "ic", "ac", "sur", "kullan") }
        const val MORE = "toparlan hazirlan sur kis bas yak kapat soyle hallet baslat yakala cozdur haslat suz suzdur ut asala servis yagla unla sarj pisir cirp calkala surt getir gotur cikart indir kaldir yatir giydir dov cak sok soy ovala dondur geciktir gecir kes cek diz ser ort puskur puskurt pushla commitle derle zimparala lehimle havalandir demle daldir torbala buda degistir ye ov kuru kurula sars dizle kalayla cevir sondur soguk sogut paylastir susle bantla zimbala zipla yama yamala tikla topla ayikla dogra rendele kavur kizart erit karistir bulasik tara kopar budat sulat besle gezdir sev oksa tara yikat bindir indirt gozden sondurt bagla coz sok vidala perdahla boya cilala parlat sustur ceyrekle marine"
        /** Ad ya da sıfat da olabilen buyruklar: "yaz tatili", "ara sıcak", "aç karnına" */
        private val UNSURE = setOf("yaz", "ara", "at", "ek", "kes", "dal", "yuz", "don", "kir", "gec", "bas", "sar", "tut", "kur", "as", "ac", "it", "or", "sor", "ov", "kaz", "kazi", "bak", "kos", "dik", "tara", "sat", "bol", "koy", "tak", "gom", "ez", "sik", "cek", "yor", "ic", "bic", "sal", "kap", "tani", "ye", "kuru", "soguk", "gozden", "bulasik", "servis", "kis", "git", "gel", "cak", "sok", "yik", "buda", "dizle", "sev", "coz", "ser", "soy", "marine")
        private val TIMED = Regex("\\d{1,2}[.:]\\d{2}|\\d'?\\s?[dt][ae]$R|${L}saat\\s+\\S|$L(?:sabah|oglen|ogle|ogleden|ikindi|aksam|aksamdan|aksamustu|gece|yarin|pazartesi|sali|carsamba|persembe|cuma|cumartesi|pazar|haftaya|birde|ikide|ucte|dortte|beste|altida|yedide|sekizde|dokuzda|onda)$R|$L\\d{1,2}\\s+(?:ocak|subat|mart|nisan|mayis|haziran|temmuz|agustos|eylul|ekim|kasim|aralik)")
        private val OWN_DAY = Regex("$L(?:yarin|bugun|pazartesi|sali|carsamba|persembe|cuma|cumartesi|pazar|haftaya|obur\\s+gun|\\d{1,2}\\s+(?:ocak|subat|mart|nisan|mayis|haziran|temmuz|agustos|eylul|ekim|kasim|aralik))")
        private val NEVER = Regex("$L(?:her|arayla|hafta\\s?ici|saatte|dakikada|gunde|haftada|dedi|dediler|demis|demisti|degil|pardon|iptal|fikir|keske|olsa)$R")
        private val SUFFIX = Regex("(?:y?[iu]nc[ae]|y?[iu]p|[dt][iu]kt[ae]n)$")

        /** "yıkayıp" → "yıka", "edip" → "et". Uzunluk değişmeyecek biçimde: "ed" ile "et" aynı boydadır. */
        fun stem(w: String): String {
            val cut = SUFFIX.find(w)?.let { w.removeRange(it.range) } ?: return w
            return if (cut.endsWith("d") && cut.dropLast(1) + "t" in VERBS) cut.dropLast(1) + "t" else cut
        }

        private val VALUE = mapOf("bi" to 1, "bir" to 1, "iki" to 2, "uc" to 3, "dort" to 4, "bes" to 5, "alti" to 6, "yedi" to 7, "sekiz" to 8, "dokuz" to 9, "on" to 10, "yirmi" to 20, "otuz" to 30, "kirk" to 40, "elli" to 50, "altmis" to 60, "yetmis" to 70, "seksen" to 80, "doksan" to 90)
        private val PIECE = Regex("(\\d{1,3}|yarim|ceyrek|(?:$TENS\\s?)?$ONES|$TENS)(\\s+bucuk)?\\s*($UNIT)$R")

        fun length(s: String): Long = PIECE.findAll(s).sumOf { x ->
            val n = when (val w = x.groupValues[1]) {
                "yarim" -> 0.5
                "ceyrek" -> 0.25
                else -> w.toDoubleOrNull() ?: Regex("$TENS|$ONES").findAll(w).sumOf { VALUE.getValue(it.value) }.toDouble()
            } + if (x.groupValues[2].isNotEmpty()) 0.5 else 0.0
            Math.round(n * when (x.groupValues[3]) { "saat", "sa" -> 60.0; "gun", "gece" -> 1440.0; "hafta" -> 10080.0; "ay" -> 43200.0; else -> 1.0 })
        }
    }
}
