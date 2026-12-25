package com.yuererg.cabuknot.core

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Konuşurken ve aceleyle yazarken çıkan söyleyişleri çözücünün bildiği biçime getirir: "çeyrek kala beşte",
 * "salıları hariç", "31'ine kadar", "5te, yok 6da". Yalnızca [fold] edilmiş metinle çalışır, not değişmez.
 */
internal object Talk {
    private const val L = "(?<![a-z0-9.,:/'])"
    private const val R = "(?![a-z0-9])"
    private const val DAYS = "(?:pazartesi|cumartesi|carsamba|persembe|cuma|sali|pazar)"
    private const val MONTHS = "(?:ocak|subat|mart|nisan|mayis|haziran|temmuz|agustos|eylul|ekim|kasim|aralik)"
    private const val ONES = "on\\s+bir|on\\s+iki|bir|iki|uc|dort|bes|alti|yedi|sekiz|dokuz|on"
    private val HOURS = listOf("bir", "iki", "uc", "dort", "bes", "alti", "yedi", "sekiz", "dokuz", "on", "on bir", "on iki")
    private const val LONG = "(?:\\d{1,3}|yarim|ceyrek|bir|iki|uc|dort|bes|on|on\\s+bes|yirmi|otuz|kirk\\s+bes)(?:\\s+bucuk)?\\s*(?:saat|sa|dakika|dakka|dk|dak)"
    private const val TELL = "(?:haber|uyar|hatirlat|durt|cal|caldir|alarm|bildirim|soyle|de$R)"

    private fun rule(p: String, new: (MatchResult) -> String?) = Regex("$L(?:$p)") to new

    private val RULES: List<Pair<Regex, (MatchResult) -> String?>> = listOf(
        // bitişik: yarınakşam9da, yarinsaat2de, ogledensonra2
        rule("(yarin|bugun|$DAYS)(sabah|oglen|ogle|ikindi|aksam|gece|saat)(?=$R|\\d)") { "${it.groupValues[1]} ${it.groupValues[2]}" },
        rule("ogleden\\s?sonra(?=\\d)") { "ogleden sonra " }, rule("ogledensonra$R") { "ogleden sonra" },
        rule("geceyarisi(?=n?[iudk]?)") { "gece yarisi" }, rule("hatirlat(?:iver(?:sene)?|irsin(?:iz)?|abilir\\s+misin)$R") { "hatirlat" }, rule("yillik\\s+olarak$R") { "her yil" },
        rule("hafta\\s?sonlari(?=\\s+(?:haric|disinda)$R)") { "hafta sonu" },
        // "on bir çeyrekte"
        rule("(?:saat\\s+)?(?<!uc\\s)($ONES|\\d{1,2})\\s+ceyrekte$R") { "${hour(it.groupValues[1])}.15'te" },
        // "28i ve 30u saat 17de"
        rule("(\\d{1,2})'?[iu]\\s+ve\\s+(\\d{1,2})'?[iu](?=\\s+(?:saat\\s+)?\\d)") { "ayin ${it.groupValues[1]}'i ve ayin ${it.groupValues[2]}'i" },
        // "düğün 9 ocakta, iki gün önce saat 6da"
        rule("(\\d{1,2}\\s+$MONTHS)(?:'?[dt][ae])?(?:\\s*,|\\s+[a-z]+(?:iyor|uyor|ecek|acak)|\\s+var)?\\s+((?:\\d{1,2}|bir|iki|uc)\\s+(?:gun|hafta)\\s+(?:once|evvel))$R") { "${it.groupValues[1]}'dan ${it.groupValues[2].replace("evvel", "once").replace("iki", "2").replace("uc", "3")}" },
        rule("(?:saat\\s+)?\\d{1,2}(?:[.:]\\d{2})?'?[dt][ae](?=\\s+(?:calan|aldigim)\\s)") { hide(it.value) },
        rule("(\\d{1,2}[.:]\\d{2})\\s+iptal(?=\\s+(?:oldu\\s+)?\\d{1,2}[.:]\\d{2})") { "${it.groupValues[1]} pardon" },
        // yazım
        rule("(?:d[eg]*il|deil|degl|dgil)$R") { "degil" }, rule("ceyrk$R|cyrek$R|ceyerk$R") { "ceyrek" }, rule("bit(?:nce|icne|ncee)$R") { "bitince" },
        rule("yatmad[ae]?n$R") { "yatmadan" }, rule("iti?b[a-z]{0,4}r[a-z]?n$R") { "itibaren" }, rule("yar[in]{0,2}ndan$R") { "yarindan" },
        // "alarm kur 6 ya"
        rule("((?:alarm|alrm|hatirlatici)\\s+kur)\\s+(\\d{1,2})(?:[.:](\\d{2}))?\\s?'?y?[ae]\\s*$") { m -> "saat ${m.groupValues[2]}${if (m.groupValues[3].isEmpty()) "" else "." + m.groupValues[3]}'de alarm kur" },
        // "çeyrek kala beşte": söylenişi ters
        rule("(?<![iuea]\\s)(ceyrek|\\d{1,2}|on|bes|yirmi)\\s+kala\\s+(?:saat\\s+)?($ONES|\\d{1,2})'?\\s?[dt][ae]$R") { m ->
            "${hour(m.groupValues[2])}'e ${m.groupValues[1]} kala"
        },
        rule("((?:sabah|aksam|gece|ogle|saat)\\s+\\d{1,2})\\s+ceyrek\\s+(?=(?:gece|kala)$R)") { "${it.groupValues[1]}'i ceyrek " },
        // "yarım saat öncesinde haber ver", "5 dk önceden dürt", "yarım saat erken çalsın", "toplantı 16.00da, hemen öncesinde"
        rule("(hemen)\\s+oncesinde$R") { "15 dakika once" },
        rule("($LONG)\\s+(?:oncesinden?|onceden|(?:erken(?:den)?|evvel(?:inden|den)?)(?=\\s+(?:\\S+\\s+)?$TELL))$R") { "${it.groupValues[1]} once" },
        rule("gece\\s+yarisindan\\s+sonra\\s+(?=(?:saat\\s+)?(?:\\d|bir|iki|uc|dort))") { "gece " },
        // günler
        rule("her\\s+(?:is|okul|calisma|mesai|ders)\\s+gunu(?:nde)?$R|(?:okul|calisma)\\s+gunleri(?:nde)?$R") { "hafta ici her gun" },
        rule("($DAYS)(?:lari|leri)(?=\\s+(?:haric|disinda)$R)") { it.groupValues[1] },
        rule("($DAYS(?:lari|leri)?)\\s+ve\\s+(?:ayrica|bir\\s+de)\\s+(?=$DAYS)") { "${it.groupValues[1]} ve " },
        rule("ayda\\s+bir\\s*,?\\s+(?=ayin\\s+\\d)") { "her " },
        rule("($MONTHS)\\s+(\\d{1,2})'?[dt][ae]\\s+(?=(?:.*\\s)?saat\\s)") { "${it.groupValues[2]} ${it.groupValues[1]} " },
        rule("yilbasi\\s+aksami$R") { "31 aralik aksam" },
        rule("(?:ogle\\s+paydosu(?:nda)?|ogle\\s+arasina\\s+(?:cikinca|cikarken|ciktigimda))$R") { "ogle arasinda" },
        rule("(?:mesai\\s+cikisinda|paydosta|paydos\\s+(?:saatinde|vakti))$R") { "is cikisinda" },
        // "akşam 8 gibi yarınki yazılıyı çoğalt", "yarınki sınav için akşam 9da": "yarınki" işin adıdır
        Regex("(?<=(?:gibi|civari|sularinda)\\s)yarinki$R") to { _ -> "######" },
        rule("yarinki(?=\\s+(?:\\S+\\s+){1,3}icin\\s+(?:bu\\s+)?(?:aksam|gece|ogle|oglen|ikindi|bugun)$R)") { "######" },
        // düzeltme: "5te, yok 6da", "3 saat sonra, ya da neyse 4 saat sonra", "saat başı değil 3 saatte bir"
        Regex("\\s*,\\s*(?=(?:yok|dur|hayir|pardon|yani|neyse|ya\\s+da\\s+neyse|degil)$R)") to { _ -> " " },
        rule("(?:ya\\s+da\\s+neyse|yok\\s+yok|hayir\\s+vazgectim|dur\\s+hayir)$R") { "pardon" },
        rule("saat\\s?basi\\s+(?:degil|yerine)\\s+(?=\\S+\\s+saatte)") { "" },
        rule("\\d{1,2}'?s?[iu]nd[ae]\\s+(?:degil|(?:diyordum|dedim|demistim|sandim)\\s+ama|pardon|yok)\\s+(?=\\d{1,2}'?s?[iu]nd[ae]$R)") { "" },
        // "bugün 1 de 3 te"
        rule("(\\d{1,2})\\s+([dt][ae])\\s+(\\d{1,2})\\s+([dt][ae])$R") { m -> "${m.groupValues[1]}'${m.groupValues[2]} ve ${m.groupValues[3]}'${m.groupValues[4]}" },
        // saat olmayan sayılar
        rule("\\d{1,2}[.:]\\d{1,2}(?=\\s+(?:bar|rekor[a-z]*|volt|amper|puanlik)$R)") { hide(it.value) },
        rule("\\d{1,2}[.:]\\d{2}'?y?[ae]\\s+\\d{1,2}[.:]\\d{2}(?=\\s+(?:hali|masa|perde|cam|tabela|afis|kilim|yatak|dolap|alan|ebat|olcu)[a-z]*)") { hide(it.value) },
        rule("(?:bir|iki|bes|on\\s+dokuz|1|2|5|19)\\s+bucukluk(?=\\s+(?!ders|film|seans|mac|otobus|vapur|servis|toplanti|ucak|tren)[a-z])") { hide(it.value) },
        // "her gün 6da kalktığını anlattığı videoyu 8de yolla": başkasının saati; ancak işin kendi saati de yazılmışsa
        rule("(?:her\\s+gun\\s+)?(?:saat\\s+)?\\d{1,2}(?:[.:]\\d{2})?'?[dt][ae](?=\\s+(?!\\S*(?:last|plast|cist)ig)[a-z]+(?:[aeiurlnmyv]d|[pctkfhs]t)[iu]g[iu](?:n[iu])?\\s.*\\d(?:[.:]\\d{2}|'?[dt][ae]$R))") { hide(it.value) },
        rule("(?:kina|gala|balo|mezuniyet|dogum)\\s+gecesi$R(?=\\s+icin)") { hide(it.value) },
    )
    private val ROUND_THE_CLOCK = Regex("7/24$R|${L}7\\s+24$R|${L}yedi\\s+yirmi\\s+dort$R")
    private val OFTEN = Regex("saatte|dakikada|dkda")
    private val EVERY_WEEK = Regex("$L(?:her\\s+hafta(?!\\s*(?:ici|sonu|$DAYS))|haftada\\s+bir(?=\\s*$))$R")
    private val DAY_LIST = Regex("$L(?<!her\\s)$DAYS(?=$R)")
    private val EVERY_MONTH = Regex("$L(?:her\\s+ay|ayda\\s+bir)$R(?!in)")
    private val OF_MONTH = Regex("$L(?<!her\\s)(?=ayin\\s+\\d)")
    /** "29unda saat 14te", "ayın 28inde ve 30unda": yanında saat varsa ayın günüdür. */
    private val NTH = Regex("(?<![a-z0-9.,:/'])(?<!saat\\s)(?<!sabah\\s)(?<!sabahin\\s)(?<!aksam\\s)(?<!aksamin\\s)(?<!gece\\s)(?<!gecenin\\s)(?<!ayin\\s)(?<!$MONTHS\\s)(?<!ocagin\\s)(?<!yasinin\\s)(\\d{1,2})'?\\s?(?:s?[iu]nd[ae])$R")
    /** "martın 3ünde", "ayda bir 15inde": hangi ay olduğu zaten belli. */
    private val OWN_MONTH = Regex("(?:$MONTHS|ocag|arali[gk]|ayda\\s+bir|aylik|ay|sabah|aksam|gece|ogle|her\\s+ay)(?:[iu]n|n[iu]n)?\\s*$")
    private val SOME_TIME = Regex("\\d{1,2}[.:]\\d{2}|\\d'?[dt][ae]$R|saat\\s+\\S|$L(?:sabah|oglen|ogle|ikindi|aksam|gece)$R|$L(?:ikide|ucte|dortte|beste|altida|yedide|sekizde|dokuzda)$R")

    private fun hour(s: String): Int = s.toIntOrNull() ?: (HOURS.indexOf(s.replace(Regex("\\s+"), " ")) + 1)
    private fun hide(s: String) = s.map { if (it == ' ') ' ' else '#' }.joinToString("")

    fun plain(m: Mapped): Mapped {
        var out = m
        for ((pattern, new) in RULES) out = out.replace(pattern, new)
        // "7/24 açık veterineri 12de ara": sık tekrar yoksa vakit değildir.
        if (!OFTEN.containsMatchIn(out.s)) out = out.replace(ROUND_THE_CLOCK) { hide(it.value) }
        // "salı perşembe 5te her hafta"
        if (EVERY_WEEK.containsMatchIn(out.s)) DAY_LIST.find(out.s)?.let { day ->
            out = out.replace(day.range, "her " + day.value).replace(EVERY_WEEK) { "" }
        }
        // "ayın 15inde fatura, her ay"
        if (EVERY_MONTH.containsMatchIn(out.s)) Regex("${L}ayin(?=\\s+\\d)").find(out.s)?.let { of ->
            if (!out.s.substring(0, of.range.first).endsWith("her ")) out = out.replace(of.range, "her ayin").replace(EVERY_MONTH) { "" }
        }
        if (NTH.findAll(out.s).any { SOME_TIME.containsMatchIn(out.s.removeRange(it.range)) }) out = out.replace(NTH) { x ->
            if (x.groupValues[1].toInt() in 1..31 && !OWN_MONTH.containsMatchIn(out.s.substring(0, x.range.first))) "ayin ${x.groupValues[1]}'i" else null
        }
        return out
    }

    // ---------------- Bir saate bağlı birden çok zaman ----------------

    private const val AMOUNT = "(\\d{1,3}|yarim|ceyrek|bir|iki|uc|dort|bes|on|on\\s+bes|yirmi|otuz|kirk\\s+bes)(\\s+bucuk)?\\s*(saat|sa|dakika|dakka|dk|dak|gun|hafta)"
    private val NUMBERS = mapOf("yarim" to 0.5, "ceyrek" to 0.25, "bir" to 1.0, "iki" to 2.0, "uc" to 3.0, "dort" to 4.0, "bes" to 5.0, "on" to 10.0, "on bes" to 15.0, "yirmi" to 20.0, "otuz" to 30.0, "kirk bes" to 45.0)
    private const val EARLY = "(?:once(?:sinde|den)?|erken(?:den)?)"
    private const val ON_TIME = "(?:bir\\s+de\\s+)?(?:tam\\s+)?(?:saatinde|vaktinde|zamaninda|saati\\s+gelince)"
    private val AHEAD = Regex("\\s*,?\\s*$L$AMOUNT\\s+$EARLY((?:\\s*(?:,|ve|bir\\s+de|hem\\s+de)\\s*(?:$AMOUNT\\s+$EARLY|$ON_TIME)$R)*)(?=\\s+(?:de\\s+|da\\s+)?(?:beni\\s+|bana\\s+)?$TELL|\\s*[.!]*$)")
    private val EACH = Regex("$AMOUNT\\s+$EARLY")
    private val ON = Regex(ON_TIME)
    private val REPEATS = Regex("$L(?:her|hafta\\s?ici|hafta\\s?sonlari|$DAYS(?:lari|leri)|(?:sabah|aksam|gece|ogle)(?:lari|leri))$R")
    private val CLOCK = Regex("\\d{1,2}[.:]\\d{2}|\\d'?\\s?[dt][ae]$R|saat\\s+\\S")
    private val AFTER_CLOCK = Regex("[dt][ae]n\\s*$")

    /** Asıl saatten ne kadar önce: dakika. [rest] süreler çıkarılmış cümledir. */
    class Ahead(val rest: String, val minutes: List<Long>)

    /** "uçağım pazar 14.20de, 1 gün önce ve 3 saat önce hatırlat", "her salı 15.10da etüt 10 dk önce haber ver" */
    fun ahead(text: String): Ahead? {
        val f = fold(text)
        val m = AHEAD.find(f) ?: return null
        val before = f.substring(0, m.range.first)
        if (!CLOCK.containsMatchIn(before) || AFTER_CLOCK.containsMatchIn(before)) return null
        val all = EACH.findAll(m.value).map { minutes(it.groupValues[1], it.groupValues[2], it.groupValues[3]) }.toMutableList()
        if (ON.containsMatchIn(m.groupValues[4])) all += 0
        // Tek ve kısa süreyi çözücü zaten biliyor; burada yalnızca gün, birden çok süre ya da tekrar varsa.
        if (all.size == 1 && all[0] < 1440 && !REPEATS.containsMatchIn(f)) return null
        return Ahead(text.removeRange(m.range).trim(), all.distinct())
    }

    fun minutes(n: String, half: String, unit: String): Long {
        val count = (n.toDoubleOrNull() ?: NUMBERS.getValue(n.replace(Regex("\\s+"), " "))) + if (half.isNotEmpty()) 0.5 else 0.0
        return Math.round(count * when (unit) { "saat", "sa" -> 60; "gun" -> 1440; "hafta" -> 7 * 1440; else -> 1 })
    }

    fun shift(e: Entry, minutes: Long, now: Long, zone: ZoneId): Entry? {
        if (minutes == 0L) return e
        val at = e.alarmAt - minutes * 60_000
        val repeat = e.repeat ?: return if (at > now) e.copy(alarmAt = at, hint = null) else null
        fun local(ms: Long) = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), zone)
        // Gün değişiyorsa tekrarın günleri de kayardı; o zaman hiç dokunulmaz.
        if (repeat.everyMin > 0 || repeat.sky != null || local(at).toLocalDate() != local(e.alarmAt).toLocalDate()) return null
        return e.copy(alarmAt = repeat.next(local(at), local(now)).atZone(zone).toInstant().toEpochMilli(), hint = null)
    }

    /** "akşam 7de fırını aç 20 dakika sonra börekleri at": ikinci süre ilk işin saatinden sayılır. */
    class Chain(val first: String, val minutes: Long, val second: String, val linked: Boolean)

    private val THEN by lazy { Regex("^(.+?$L(?:$TASK_VERBS|ac|kapat|baslat|koy|yak|cikar|cozdur|ek)$R)\\s*,?\\s*(?:ve\\s+)?(ondan\\s+|sonra\\s+)?$AMOUNT\\s+sonra(?:\\s+d[ae])?\\s+(.{3,})$") }

    fun chain(text: String): Chain? {
        val f = fold(text)
        val m = THEN.find(f) ?: return null
        val first = m.groups[1]!!.range
        if (Regex("$L(?:sonra|once|her|saatte|dakikada)$R").containsMatchIn(f.substring(first))) return null
        return Chain(text.substring(first), minutes(m.groupValues[3], m.groupValues[4], m.groupValues[5]), text.substring(m.groups[6]!!.range), m.groupValues[2].isNotEmpty())
    }

    /** Bir olaya bağlı süre: "duştan 10 dk sonra", "akşam yemeğinden 15 dakika sonra" şu andan sayılmaz. */
    val AFTER_EVENT = Regex(
        "$L((?:(?:sabah|ogle|aksam)\\s+)?(?:yeme(?:g|k)[a-z]*|kahvalti[a-z]*|dus|banyo|toplanti|ders|sinav|spor|antren?man|mac|film|sinema|uyku|misafir|randevu|ameliyat|kosu|yuruyus|vardiya|nobet|mesai|is|okul|kurs|" +
            "[a-z]{2,}(?:t[iu]k|d[iu]k))(?:n|s[iu]n)?[dt][ae]n)\\s+$AMOUNT\\s+sonra$R"
    )

    // ---------------- Cümlenin kenarları ----------------

    /** Kenardaki işaret ve nezaket sözleri anlamı değiştirmesin: "- 15.00te ara!", "su iç lütfen 😊" */
    class Edge(val core: String, val tail: String)

    private val SPACE = Regex("[\\s\\u00A0]+")
    private val LEADING = Regex("^(?:[-–•*]\\s+)+")
    private val POLITE = Regex("[\\s,]+(?:l[uü]tfen|olur\\s+mu|tamam\\s+m[iı]|m[uü]mk[uü]nse|zahmet\\s+olmazsa|rica\\s+etsem|te[sş]ekk[uü]rler|sa[gğ]\\s*ol)\\s*[?.!]*$", RegexOption.IGNORE_CASE)

    fun edge(raw: String): Edge {
        var s = raw.replace(SPACE, " ").trim()
        if (s.length > 2 && s.first() in "\"“”„" && s.last() in "\"“”") s = s.substring(1, s.length - 1).trim()
        s = s.replace(LEADING, "")
        val end = s.indexOfLast { it.isLetterOrDigit() || it in "?)'’%°₺\$€\"“”" } + 1
        if (end == 0) return Edge(raw.trim(), "")
        val tail = s.substring(end)
        val core = s.substring(0, end).replace(POLITE, "")
        return if (core.isBlank()) Edge(raw.trim(), "") else Edge(core, tail.trimEnd().replace(Regex("^[.…,;:\\- ]+$"), ""))
    }
}
