package com.yuererg.cabuknot.core

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/**
 * Konuşurken söylenen zamanı yazıdaki düz haline çevirir: "yarım saat önce değil 1 saat önce", "8de ara ablamı yarın akşam",
 * "sabah vergi dairesi akşam da kuaför", "27si akşam". Cümlenin geri kalanına dokunmaz; değişen bir şey yoksa null döner.
 *
 * @param read Tek bir sözün saatini her zamanki yoldan okur ("akşam ara" → 19.00).
 */
internal class Tidy(nowMs: Long, private val zone: ZoneId, private val read: (String) -> Entry?) {
    private val today: LocalDate = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()

    fun find(text: String): String? {
        var out = text
        for (rule in listOf(::forms, ::dates, ::instead, ::moved, ::endings, ::also)) out = rule(out)
        return out.takeIf { it != text }
    }

    /** Alarm istenmediği belli olan cümle: "9daki alarmı iptal et", "5te çıkmayı düşünmüyorum" */
    fun nothing(text: String): Boolean {
        val f = fold(text).trim(' ', '.', '!')
        return DROP_ALARM.containsMatchIn(f) || CLOCK.findAll(f).count() == 1 && !NEVER.containsMatchIn(f) && NOT_DOING.containsMatchIn(f) && !DOES.containsMatchIn(f)
    }

    private fun swap(text: String, pattern: Regex, new: (MatchResult) -> String?): String {
        val f = fold(text)
        val b = StringBuilder(text)
        for (m in pattern.findAll(f).toList().asReversed()) new(m)?.let { b.replace(m.range.first, m.range.last + 1, it) }
        return b.toString()
    }

    /** Saatin söyleniş biçimleri. */
    private fun forms(text: String): String {
        var t = swap(text, SPACED) { m -> m.groupValues[1] + "." + m.groupValues[2] }
        t = swap(t, HALF_NOON) { "12.30da" }
        t = swap(t, MIDNIGHT) { m -> "gece 00.%02d".format(java.util.Locale.ROOT, number(m.groupValues[1]) ?: return@swap null) }
        t = swap(t, PAST_FIRST) { m -> (number(m.groupValues[1]) ?: return@swap null).let { "${m.groupValues[2]}.%02d".format(java.util.Locale.ROOT, it) + m.groupValues[3] } }
        t = swap(t, ROAD) { m -> "yol " + m.groupValues[1] }
        t = swap(t, AT_END) { m -> m.groupValues[1] + ", bitince " }
        return swap(t, TAKES) { m -> m.groupValues[1] + " " + m.groupValues[2] + " sürer" }
    }

    private fun number(w: String) = w.toIntOrNull() ?: mapOf("ceyrek" to 15, "bes" to 5, "on" to 10, "yirmi" to 20, "yirmi bes" to 25)[w]

    /** Günün söyleniş biçimleri. */
    private fun dates(text: String): String {
        fun say(d: LocalDate) = "%02d.%02d.%04d".format(java.util.Locale.ROOT, d.dayOfMonth, d.monthValue, d.year)
        var t = swap(text, NTH) { m -> m.groupValues[3].toInt().takeIf { it in 1..31 }?.let { if (m.groupValues[2].isEmpty()) "ayın $it'inde" else "${m.groupValues[2]}$it'inde" } }
        t = swap(t, MONTH_END) { m -> "${if (m.groupValues[1] == "subat") 28 else if (m.groupValues[1] in SHORT) 30 else 31} ${m.groupValues[1]}a kadar" }
        t = swap(t, MONTH_FIRST) { m -> "${m.groupValues[2]} ${m.groupValues[1]}a kadar" }
        t = swap(t, LAST_OF_MONTH) { m ->
            val day = weekday(m.groupValues[1])
            // Bugün o günün kendisiyse gelecek ayınki kastedilmiş olabilir; saat geçmediyse bugün.
            var d = today.with(TemporalAdjusters.lastInMonth(day))
            if (d < today) d = today.plusMonths(1).with(TemporalAdjusters.lastInMonth(day))
            if (d == today) null else say(d)
        }
        return swap(t, FIRST_AFTER) { m ->
            val first = today.with(TemporalAdjusters.next(weekday(m.groupValues[1])))
            say(first.with(TemporalAdjusters.next(weekday(m.groupValues[2]))))
        }
    }

    private fun weekday(w: String) = DayOfWeek.of(WEEK.split("|").indexOf(w) + 1)

    /** "A değil B": A silinir. İkisi aynı türden değilse dokunulmaz, "7de değil ama ..." başka şey anlatır. */
    private fun instead(text: String): String {
        var t = text
        for (p in INSTEAD) t = swap(t, p) { m -> m.groups.drop(1).filterNotNull().last().let { text(t, it.range) } }
        return swap(t, WAS_IT) { m -> m.groupValues[1] }
    }

    private fun text(t: String, r: IntRange) = t.substring(r)

    /** "perşembe 3teki randevuyu cumaya aldılar aynı saat", "bu akşam 7de arayacaktım vazgeçtim yarın öğlen arayayım" */
    private fun moved(text: String): String {
        val f = fold(text)
        if (NEVER.containsMatchIn(f)) return text
        GAVE_UP.find(f)?.let { m ->
            val rest = m.groups[1]!!
            if (CLOCK.containsMatchIn(f.substring(0, m.range.first)) && !CLOCK.containsMatchIn(rest.value)) return text.substring(rest.range)
        }
        if (CLOCK.findAll(f).count() > 1) return text
        val m = SHIFTED.findAll(f).singleOrNull() ?: return text
        val (old, new) = m.groups[1]!! to m.groups[2]!!
        if (old.value.take(4) == new.value.take(4) && old.value.length == new.value.length) return text
        // Yeni gün saatin yanına yazılır; saat sonda söylendiyse oraya.
        val out = StringBuilder(text)
        for (g in listOf(4, 3)) m.groups[g]!!.range.let { out.replace(it.first, it.last + 1, "") }
        val t = SAME.replaceFirst(out.toString().replace(Regex("\\s+"), " ").trim(), "")
        val clock = CLOCK.find(fold(t)) ?: return text
        return t.substring(0, clock.range.first) + new.value + " " + t.substring(clock.range.first)
    }

    /** Gün ya da bölüm en sona söylenmiş: "8de ara ablamı yarın akşam" → "yarın akşam 8de ara ablamı" */
    private fun endings(text: String): String {
        val f = fold(text)
        val m = LAST.find(f) ?: return text
        val day = m.groups[1]; val part = m.groups[2]
        if (day == null && part == null) return text
        val head = f.substring(0, m.range.first)
        if (NEVER.containsMatchIn(f)) return text
        val clocks = CLOCK.findAll(head).toList()
        if (part != null && PART_ANY.containsMatchIn(head) || day != null && DAY_ANY.containsMatchIn(head) && (clocks.size != 1 || part == null)) return text
        val anchors = clocks.map { it.range.first }.ifEmpty { listOfNotNull(MOMENT.find(head)?.range?.first?.takeIf { part == null }) }
        if (anchors.isEmpty()) return text
        val said = text.substring(m.range).trim()
        val b = StringBuilder(text.substring(0, m.range.first).trimEnd())
        for ((i, at) in anchors.withIndex().reversed()) {
            // Gün ilk saate yazılır, sonrakiler ondan alır; bölüm her saate.
            val put = listOfNotNull(day?.takeIf { i == 0 }?.let { text.substring(it.range) }, part?.let { text.substring(it.range) }).joinToString(" ")
            if (put.isNotEmpty()) b.insert(at, "$put ")
        }
        m.groups[3]?.let { b.append(' ').append(text.substring(it.range).trim()) }
        return if (said.isEmpty()) text else b.toString()
    }

    /** "salı sabah vergi dairesi akşam da kuaför": iki ayrı iş, bölümler kendi saatleriyle yazılır. */
    private fun also(text: String): String {
        val f = fold(text)
        val m = ALSO.find(f) ?: return text
        val head = f.substring(0, m.range.first)
        if (NEVER.containsMatchIn(f) || head.isBlank() || !CLOCK.containsMatchIn(head) && !MOMENT.containsMatchIn(head)) return text
        fun clock(part: String) = read("$part ara")?.takeIf { it.kind == Kind.ALARM }?.let { Instant.ofEpochMilli(it.alarmAt).atZone(zone) }
            ?.let { "%02d.%02dda ".format(java.util.Locale.ROOT, it.hour, it.minute) }
        val second = clock(m.groupValues[1]) ?: return text
        var out = text.substring(0, m.range.first) + second + text.substring(m.range.last + 1)
        if (!CLOCK.containsMatchIn(head)) MOMENT.find(head)?.let { x -> clock(x.value)?.let { out = out.replaceRange(x.range.first, x.range.last + 1, it.trim()) } ?: return text }
        return out
    }

    private companion object {
        const val L = "(?<![a-z0-9.,:/'])"
        const val R = "(?![a-z0-9])"
        const val WEEK = "pazartesi|sali|carsamba|persembe|cuma|cumartesi|pazar"
        const val MONTH = "ocak|subat|mart|nisan|mayis|haziran|temmuz|agustos|eylul|ekim|kasim|aralik"
        val SHORT = setOf("nisan", "haziran", "eylul", "kasim")
        const val PARTS = "(?:sabah|ogleden\\s+sonra|oglen|ogle|ikindi|aksamustu|aksam|gece)"
        const val DAYS = "(?:(?:haftaya\\s+)?(?:$WEEK)(?:\\s+gunu)?|yarin|bugun|obur\\s+gun)"
        const val NUM = "(?:\\d{1,3}|yarim|ceyrek|bir|iki|uc|dort|bes|alti|yedi|sekiz|dokuz|on\\s?bes|on|yirmi\\s?bes|yirmi|otuz)(?:\\s+bucuk)?"
        const val UNIT = "(?:saat|dakika|dakka|dk|gun|hafta)"
        const val HOUR = "(?:\\d{1,2}|bir|iki|uc|dort|bes|alti|yedi|sekiz|dokuz|on\\s?bir|on\\s?iki|on)"

        val NEVER = Regex("$L(?:her|hafta\\s?ici|hafta\\s?sonu|saatte|dakikada|gunde|arayla|(?:$WEEK)(?:lari|leri)|sabahlari|aksamlari|geceleri|fikir|dun|gecen)$R")
        val CLOCK = Regex("$L(?:$PARTS\\s+)?(?:saat\\s+)?(?:1?\\d|2[0-4])(?:[.:]\\d{2}(?:'?\\s?[dt][ae](?:ki)?)?|(?:\\s+bucuk)?'?\\s?[dt][ae](?:ki)?|(?:[.:]\\d{2})?'?y?[ae](?=\\s+(?:kur|al|cek)$R))$R")
        val MOMENT = Regex("$L(?:$PARTS|ikindide|ogle\\s+(?:arasinda|yemeginde)|is\\s+cikisi(?:nda)?)$R")
        val PART_ANY = Regex("$L(?:$PARTS)$R")
        val DAY_ANY = Regex("$L(?:(?:$WEEK)|yarin|bugun|\\d{1,2}\\s+(?:$MONTH)|\\d{1,2}'?s?[iu]nd[ae]|ayin)|\\d[.]\\d{2}[.]\\d{4}")
        /** 1 gün, 2 bölüm, 3 ardından gelebilecek "koşu için" */
        val LAST = Regex("(?<=\\s)(?:($DAYS)$R)?\\s*(?:($PARTS)$R)?(\\s+[a-z]+\\s+icin)?[\\s.!]*$")
        val ALSO = Regex("(?<=\\s)($PARTS|is\\s+cikisi)\\s+(?:de|da)\\s+(?=[a-z]{2})(?!(?:$PARTS|saat|$WEEK|cal[a-z]*|hatirlat|uyar|sessiz[a-z]*)$R)")

        val SPACED = Regex("(?:(?<=(?:gun|yarin|sabah|aksam|gece|oglen|saat|ici|$WEEK)\\s)|$L(?=\\d{1,2}\\s\\d\\d(?:'?\\s?[dt][ae]$R|\\s+dedi$R)))(\\d{1,2})\\s([0-5][05])(?=(?:'?\\s?[dt][ae])?$R)(?!\\s*(?:dk|dakika|dakka|tl|lira|kisi|adet|tane|kg|gun|saat|km|metre|soru|sayfa|kala|gece$R))")
        val HALF_NOON = Regex("${L}saat\\s+yarim(?:da)?$R(?!\\s+saat)")
        val MIDNIGHT = Regex("${L}gece\\s?yarisi(?:ni|na)?\\s+(\\d{1,2}|ceyrek|bes|on|yirmi)\\s+gece$R")
        val PAST_FIRST = Regex("$L(\\d{1,2}|ceyrek|bes|on|yirmi)\\s+gece\\s+(\\d{1,2})('?[dt][ae])$R")
        val TAKES = Regex("$L($NUM)\\s+(saat|dakika)(?:i|yi)\\s+bul(?:ur|uyor|abilir|abiliyor)$R")

        /** "4 saat sürecek yol" */
        val ROAD = Regex("$L($NUM\\s*(?:saat|dakika|dakka|dk))\\s+sur(?:ecek|er|uyor|en)\\s+yol$R")
        val AT_END = Regex("(bitecek|bitiyor|biter)(?:\\s+gibi)?\\s*,?\\s*(?:bitis\\s+saatinden|bitisinden)\\s+")
        val GAVE_UP = Regex("$L(?:vazgectim|vazgecildi|olmayacak|olmadi)\\s*,?\\s+((?:$DAYS\\s+)?(?:$PARTS)\\s+(?!\\d|saat).+)$")
        /** 1 eski gün, 2 yeni gün, 3 ve 4 cümleden çıkacak yerleri */
        val SHIFTED = Regex("(?=$L($WEEK|yarin).*?$L($WEEK)y?[ae]\\s+(?:al[dt]|al[iu]n|kayd|ertele|cek(?:il|ti)|tasi|kald[iu]))(?=$L((?:$WEEK|yarin)(?:\\s+gun(?:u|ku|unden))?(?:ki|[dt][ae]n)?\\s).*?$L((?:$WEEK)y?[ae]\\s)(?:al[dt]|al[iu]n|kayd|ertele|cek(?:il|ti)|tasi|kald[iu]))")
        val SAME = Regex("(?i)\\s*,?\\s*aynı\\s+saat(?:te)?(?=\\s|$)")

        /** "27si akşam 7de", "31i, ..." */
        val NTH = Regex("(?<!ayin\\s)(?<!ay\\s)(?<![iu]\\sve\\s)(?<!her\\s)$L((ayin\\s+)?)(\\d{1,2})'?s?[iu](?=\\s+(?:$PARTS$R|saat\\s|\\d{1,2}(?:[.:]\\d\\d|'?[dt][ae]))|\\s*,)")
        val MONTH_END = Regex("$L($MONTH)\\s+(?:ayi\\s+)?bit(?:ene|imine|ince?ye)\\s+(?:kadar|dek)$R")
        val MONTH_FIRST = Regex("$L($MONTH)\\s+(\\d{1,2})'?y?[ae]\\s+(?:kadar|dek)$R")
        val LAST_OF_MONTH = Regex("${L}ayin\\s+son\\s+($WEEK)(?:s?[iu]|gunu)?(?:nd[ae])?$R")
        val FIRST_AFTER = Regex("$L($WEEK)(?:d[ae]n|t[ae]n)\\s+sonraki\\s+(?:ilk\\s+)?($WEEK)$R")

        const val BUT = "(?:\\s*(?:da|de|gibi))?\\s+(?:degil|deil|dgl)\\s*,?\\s+(?:(?:de|da|pardon|tam|yok|yani)\\s+)*"
        private const val KALA = "$HOUR'?\\s?y?[iuae]\\s+$NUM\\s+(?:kala|var|gece)"
        private const val TO = "\\d{1,2}(?:[.:]\\d\\d)?'?y?[ae]"
        private const val AGO = "$NUM\\s*$UNIT\\s+(?:once|sonra|kala)"
        private const val NTHS = "obur\\s+gun|(?:(?:bu|haftaya|gelecek)\\s+)?(?:$WEEK)(?:s?[iu]|y?[ae]|d[ae]|gunu)?|\\d{1,2}'?s?[iu]nd[ae]|yarin|bugun"
        private const val EACH = "(?:gunde|haftada|ayda|saatte|\\d+\\s+gunde|yilda)\\s+bir"
        private const val READY = "is\\s+cikisi(?:nda)?|ogle\\s+arasinda|ogle\\s+yemeginde"
        val INSTEAD = listOf(KALA to KALA, KALA to "$HOUR'?[dt][ae]", TO to TO, AGO to AGO, NTHS to "(?:$NTHS)", EACH to EACH, READY to "(?:$READY|$PARTS|\\d)", "$READY|$PARTS" to "(?:$READY|ogle\\s|aksam\\s|yatmadan)")
            .map { (a, b) -> Regex("$L(?:$a)$BUT(?:$PARTS\\s+(?=\\d))?($b)") }
        /** "salıydı o": yalnızca "değil"den sonra anlamlıdır ama tek başına da gündür. */
        val WAS_IT = Regex("$L($WEEK)y?(?:d|m)[iu]s?\\s+o$R")

        val DROP_ALARM = Regex("\\d(?:[.:]\\d\\d)?'?\\s?[dt][ae]ki\\s+alarm(?:i|ini)?\\s+(?:iptal\\s+et|sil|kaldir|kapat)$")
        val NOT_DOING = Regex("[a-z]{2,}m[iu]yor(?:um|uz)?(?:\\s+[a-z]+){0,2}$|[a-z]{2,}(?:[ae]ca[gk][iu]m|[ae]ce[gk][iu]m)\\s+dedi\\s+[a-z]+m[ae]d[iu]$")
        val DOES by lazy { Regex("$L(?:(?:$TASK_VERBS|kur|uyar|durt|topla|hazirlan|cikar)(?:y?[iu]n)?)$R") }
    }
}
