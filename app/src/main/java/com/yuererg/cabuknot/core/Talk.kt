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
    private val OF_MONTHS = mapOf("ocak" to "ocagin", "subat" to "subatin", "mart" to "martin", "nisan" to "nisanin", "mayis" to "mayisin", "haziran" to "haziranin", "temmuz" to "temmuzun", "agustos" to "agustosun", "eylul" to "eylulun", "ekim" to "ekimin", "kasim" to "kasimin", "aralik" to "araligin")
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
        rule("($LONG)\\s+evvel$R") { "${it.groupValues[1]} once" },
        rule("yarindan\\s+(\\d{1,2}|bir|iki|uc|dort|bes|alti|yedi)\\s+gun\\s+sonra$R") { "${hour(it.groupValues[1]) + 1} gun sonra" },
        rule("(?<!yeni\\s)yilin\\s+ilk\\s+gunu(?:nde)?$R") { "1 ocak" }, rule("gun\\s+asiri\\s+degil\\s*,?\\s+") { "" },
        rule("($DAYS)\\s+((?:gelecek|onumuzdeki)\\s+hafta|haftaya)$R(?!\\s+$DAYS)") { "${it.groupValues[2]} ${it.groupValues[1]}" },
        // "salı gününün bir gün öncesinde", "çarşambadan bir önceki akşam"
        rule("($DAYS)(?:\\s+gun(?:unun|unden)|n?[dt][ae]n|n[iu]n)\\s+bir\\s+(?:gun\\s+once(?:si(?:nde)?)?|onceki(?:\\s+gun)?)$R") { m ->
            val week = listOf("pazartesi", "sali", "carsamba", "persembe", "cuma", "cumartesi", "pazar")
            week[(week.indexOf(m.groupValues[1]) + 6) % 7]
        },
        // "akşam 10 buçukta yarın için kıyafet hazırla"
        rule("yarin(?=\\s+icin$R)") { hide(it.value) }, rule("yilbasi\\s+gunu(?:nde)?$R") { "yilbasi" },
        rule("($MONTHS)\\s+ayinin$R") { OF_MONTHS.getValue(it.groupValues[1]) }, rule("yilin(?=\\s+ilk\\s+$DAYS)") { "ocagin" },
        rule("her\\s+saat\\s?basi\\s+degil\\s+(?:sadece\\s+)?") { "" },
        // "11de yat": gecedir
        Regex("(?<!sabah\\s)(?<!aksam\\s)(?<!gece\\s)(?<![a-z0-9.,:/'])(9|10|11|12)('?[dt][ae]\\s+(?:yat|uyu)$R)") to { m -> "gece ${m.groupValues[1]}${m.groupValues[2]}" },
        rule("(?:bu\\s+)?gece\\s+yarimda$R") { "00.30'da" },
        rule("bu\\s+($DAYS)\\s+(?:haric|disinda)\\s+her\\s+\\1$R") { "haftaya ${it.groupValues[1]}dan itibaren her ${it.groupValues[1]}" },
        rule("($DAYS)n?[dt][ae]n\\s+($DAYS)(?:y?[ae])\\s+kadar$R") { "${it.groupValues[1]}-${it.groupValues[2]}" },
        rule("hafta\\s?sonlari(?=\\s+(?:haric|disinda)$R)") { "hafta sonu" },
        // "on bir çeyrekte"
        rule("(?:saat\\s+)?(?<!uc\\s)($ONES|\\d{1,2})\\s+ceyrekte$R") { "${hour(it.groupValues[1])}.15'te" },
        // "28i ve 30u saat 17de"
        rule("(\\d{1,2})'?[iu]\\s+ve\\s+(\\d{1,2})'?[iu](?=\\s+(?:saat\\s+)?\\d)") { "ayin ${it.groupValues[1]}'i ve ayin ${it.groupValues[2]}'i" },
        // "düğün 9 ocakta, iki gün önce saat 6da"
        rule("(\\d{1,2}\\s+$MONTHS)(?:'?[dt][ae])?(?:\\s*,|\\s+[a-z]+(?:iyor|uyor|ecek|acak)|\\s+var)?\\s+((?:\\d{1,2}|bir|iki|uc)\\s+(?:gun|hafta)\\s+(?:once|evvel))$R") { "${it.groupValues[1]}'dan ${it.groupValues[2].replace("evvel", "once").replace("iki", "2").replace("uc", "3")}" },
        rule("(?:saat\\s+)?\\d{1,2}(?:[.:]\\d{2})?'?[dt][ae](?=\\s+(?:calan|aldigim)\\s)") { hide(it.value) },
        rule("(\\d{1,2}[.:]\\d{2})\\s+iptal(?=\\s+(?:oldu\\s+)?\\d{1,2}[.:]\\d{2})") { "${it.groupValues[1]} pardon" },
        // "saat 10 14 ve 18de": her sayı bir saattir
        rule("saat\\s+((?:\\d{1,2}[\\s,]+){1,4})(?:ve\\s+)?(\\d{1,2})'?\\s?([dt][ae])$R") { x ->
            val all = Regex("\\d+").findAll(x.groupValues[1]).map { it.value.toInt() }.toList() + x.groupValues[2].toInt()
            if (all.any { it !in 1..24 } || (all.size == 2 && !x.value.contains(" ve "))) null else all.joinToString(" ve ") { "saat $it'de" }
        },
        // "2 saat sonra hatırlat, yok yok 3 olsun", "5 dakika sonra ocağı kapat yok 10 dakika"
        rule("(\\d{1,3}|$ONES)\\s*(saat|dakika|dk)(\\s+sonra\\s(?:[^,]{0,40}?))[\\s,]+(?:(?:yok|hayir|pardon|dur|neyse)\\s+)+(\\d{1,3}|$ONES)(?:\\s*(saat|dakika|dk))?(?:\\s+(?:olsun|sonra))*$R") { x ->
            "${x.groupValues[4]} ${x.groupValues[5].ifEmpty { x.groupValues[2] }}${x.groupValues[3]}"
        },
        // yazım
        rule("(?:d[eg]*il|deil|degl|dgil)$R") { "degil" }, rule("ceyrk$R|cyrek$R|ceyerk$R") { "ceyrek" }, rule("bit(?:nce|icne|ncee)$R") { "bitince" },
        rule("yatmad[ae]?n$R") { "yatmadan" }, rule("iti?b[a-z]{0,4}r[a-z]?n$R") { "itibaren" }, rule("yar[in]{0,2}ndan$R") { "yarindan" },
        // "alarm kur 16.10 diş": döviz kuru değil
        rule("(alarm|alrm|hatirlatici)\\s+kur\\s+(?:saat\\s+)?(?=\\d{1,2}(?:[.:]\\d{2}|'?[dt][ae]$R))") { "${it.groupValues[1]} kur saat " },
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
    private val UNTIL_CLOCK = Regex("$L(?:(?:sabah|oglen|ogle|aksam|gece)\\s+)?\\d{1,2}(?:[.:]\\d{2})?'?y?[ae]\\s+kadar$R")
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

    private const val CLK = "(?:saat\\s+)?\\d{1,2}(?:[.:]\\d{2}|\\s+bucuk)?'?\\s?[dt][ae]$R"
    private val DAY_FIXED = Regex("$L(?:bu\\s+)?($DAYS|yarin|bugun)(?:y?[ae])?$R(.{0,60}?)$L(?:pardon|yok|hayir|dur|neyse)\\s+(?=(?:$DAYS|yarin|bugun)$R)")
    private val ONLY_TIME = Regex("$L(?:gunu|saat|bucuk|sabah|oglen|ogle|ikindi|aksam|gece|[dt][ae]|ay|yok)$R|\\d{1,2}(?:[.:]\\d{2})?'?(?:[dt][ae]$R)?|[^a-z0-9]")
    private val SAME_TIME = Regex("${L}ayni\\s+saat(?:te)?$R")
    /** "maç 20.00de maçtan sonra köpeği gezdir", "toplantı 11de biter bitmez" */
    private val BOUND = Regex("$L([a-z]{3,})\\s+((?:saat\\s+)?(\\d{1,2}(?:[.:]\\d{2})?)'?\\s?[dt][ae])\\s+(?:\\1[dt][ae]n\\s+((?:hemen|$LONG)\\s+)?(once|sonra)|(biter\\s+bitmez|bitince))$R")
    /** "14.30da sınav var kaldır beni 13.00te": kaldırılacak saat asıl olandır. */
    private val WAKE = Regex("$L(?:(?:kaldir|uyandir)\\s+(?:beni\\s+|bizi\\s+)?($CLK)|($CLK)\\s+(?:beni\\s+|bizi\\s+)?(?:kaldir|uyandir)$R)")
    private val ANY_CLK = Regex("$L$CLK|$L\\d{1,2}[.:]\\d{2}$R")
    /** "akşam 9da çantanı hazırla yarın sınav var": gün, hazırlığın nedenidir. */
    private val WHY by lazy { Regex("$CLK.*?$L(?:$TASK_VERBS)$R\\s*,?\\s*(yarin(?:ki)?)\\s+(?!(?:sabah|aksam|ogle|oglen|gece|saat|\\d))(?=(?:\\S+\\s+){0,4}\\S*(?:var|[ae]ca[gk][a-z]*|[ae]ce[gk][a-z]*|[iu]yor[a-z]*|lazim|sinavi|erken\\s+\\S+)\\s*[.!]*$)") }
    private val RANGE = Regex("$L(\\d{1,2}(?:[.:]\\d{2})?|dokuz|sekiz|yedi|on)'?[dt][ae]n\\s+((?:(?:sabah|oglen|ogle|aksam|gece)\\s+)?(?:\\d{1,2}(?:[.:]\\d{2})?|bes|alti|yedi|sekiz|on|iki|uc|dort)'?y?[ae]\\s+kadar)$R")
    private val DAYED = Regex("$L(?:her|hafta\\s?ici|$DAYS(?:lari|leri))$R|$L(?:dokuz|sekiz|yedi|on)[dt][ae]n$R")

    fun plain(m: Mapped): Mapped {
        var out = m
        // "salıya kur randevuyu pardon perşembe olacak", "pazartesi 8de, hayır salı aynı saatte": ilk gün geçersizdir.
        DAY_FIXED.find(out.s)?.let { x -> if (!Regex("${L}her$R").containsMatchIn(out.s.substring(0, x.range.first)) && (SAME_TIME.containsMatchIn(out.s) || ONLY_TIME.replace(x.groupValues[2], "").isNotBlank())) out = out.replace(x.groups[1]!!.range, hide(x.groupValues[1])) }
        SAME_TIME.find(out.s)?.let { x -> if (ANY_CLK.containsMatchIn(out.s.substring(0, x.range.first))) out = out.replace(SAME_TIME) { "" } }
        WHY.find(out.s)?.let { x -> out = out.replace(x.groups[1]!!.range, hide(x.groupValues[1])) }
        BOUND.find(out.s)?.let { x ->
            val amount = x.groupValues[4].trim()
            val way = x.groupValues[5].ifEmpty { "sonra" }
            val long = if (x.groupValues[6].startsWith("biter") || amount == "hemen") "15 dakika" else amount.ifEmpty { "30 dakika" }
            val tail = x.groups[2]!!.range.last + 1..x.range.last
            out = out.replace(tail, "").replace(x.groups[2]!!.range, "saat ${x.groupValues[3]}'ten $long $way")
        }
        WAKE.findAll(out.s).toList().singleOrNull()?.let { x ->
            val own = (x.groups[1] ?: x.groups[2])!!.range
            val others = ANY_CLK.findAll(out.s).filter { it.range.last < own.first || it.range.first > own.last }.toList()
            if (others.size == 1 && !Regex("$L(?:hem|degil|yok|dur|pardon|hayir|ve)$R").containsMatchIn(out.s) && !REPEATS.containsMatchIn(out.s)) out = out.replace(others[0].range, hide(others[0].value))
        }
        RANGE.find(out.s)?.let { x ->
            if (DAYED.containsMatchIn(out.s)) out = out.replace(x.groups[2]!!.range, hide(x.groupValues[2])).replace(x.groups[1]!!.range.first..x.groups[2]!!.range.first - 2, x.groupValues[1].let { h -> (h.takeIf { it[0].isDigit() } ?: hour(h).toString()) } + "'de")
        }
        // "her gün 9dan 5e kadar saatte bir": her gün yinelenen aralık tutulamaz (tek seferliği Bounds okur); bitiş başlangıç sayılmaz.
        if (OFTEN.containsMatchIn(out.s)) out = out.replace(UNTIL_CLOCK) { hide(it.value) }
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
    private val AHEAD = Regex("\\s*,?\\s*$L$AMOUNT\\s+$EARLY((?:\\s*(?:,|ve|bir\\s+de|hem\\s+de)\\s*(?:$AMOUNT\\s+$EARLY|$ON_TIME)$R)*)(?:\\s+ayni\\s+saatte)?(?=\\s+(?:de\\s+|da\\s+)?(?:beni\\s+|bana\\s+)?$TELL|\\s*[.!]*$)")
    private val REPEATED_EVENT = Regex("\\d'?[dt][ae]ki(\\s+[a-z]+[dt][ae]n\\s+$AMOUNT\\s+once)$R")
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
        // "her pazartesi 10daki toplantıdan 15 dakika önce kahve al"
        if (REPEATS.containsMatchIn(f)) REPEATED_EVENT.find(f)?.let { x ->
            return Ahead(text.removeRange(x.groups[1]!!.range).trim(), listOf(minutes(x.groupValues[2], x.groupValues[3], x.groupValues[4])))
        }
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
        val lead = Regex("^(?:once|ilk\\s+once)\\s+").find(f)?.value?.length ?: 0
        val first = m.groups[1]!!.range.let { it.first + lead..it.last }
        if (Regex("$L(?:sonra|once|her|saatte|dakikada)$R").containsMatchIn(f.substring(first))) return null
        return Chain(text.substring(first), minutes(m.groupValues[3], m.groupValues[4], m.groupValues[5]), text.substring(m.groups[6]!!.range), m.groupValues[2].isNotEmpty())
    }

    /** "toplantı 30 aralık 10.00da, bir gün önce akşam 8de notları hazırla": ikinci saat, ilk günün öncesinde. */
    class DayBefore(val first: String, val days: Long, val second: String, val alone: Boolean)

    private val DAY_BEFORE = Regex("^(.+?)\\s*,?\\s+(?:ve\\s+|[a-z]+m[ae]d[ae]n\\s+)?(?:(\\d{1,2}|bir|iki|uc|dort|bes)\\s+(gun|hafta)\\s+(?:once(?:sinden?|den)?|evvel)|onceki(?:\\s+gun)?(?=\\s+(?:sabah|ogle|oglen|ikindi|aksam|gece|saat|\\d)))\\s+(?:ayni\\s+saatte\\s+)?((?:(?:sabah|ogle|oglen|ikindi|aksam|gece)\\s+)?(?:$CLK|\\d{1,2}[.:]\\d{2}|(?:sabah|ogle|oglen|ikindi|aksam|gece)$R).*)$")

    fun dayBefore(text: String): DayBefore? {
        val f = fold(text)
        val m = DAY_BEFORE.find(f) ?: return null
        // "10 ocaktan üç gün önce" zaten tek bir tarihtir.
        if (Regex("$MONTHS[dt][ae]n$").containsMatchIn(m.groupValues[1])) return null
        val rest = m.groupValues[4].replace(Regex("$CLK|\\d{1,2}[.:]\\d{2}|$L(?:sabah|ogle|oglen|ikindi|aksam|gece|de|da|beni|bana)$R|[^a-z0-9 ]"), " ").trim()
        return DayBefore(text.substring(m.groups[1]!!.range), (if (m.groupValues[2].isEmpty()) 1 else minutes(m.groupValues[2], "", m.groupValues[3]) / 1440), text.substring(m.groups[4]!!.range), Regex("(?:haber\\s+(?:ver|et)|uyar|hatirlat|durt|cal|calsin|alarm(?:\\s+kur)?)?").matches(rest))
    }

    /** "hafta içi 7de hafta sonu 9da uyandır", "yarın öğlen köfteyi çözdür akşam 7de pişir": iki ayrı cümle. */
    fun pair(text: String): Pair<String, String>? {
        val f = fold(text)
        WEEK_PAIR.find(f)?.let { m ->
            fun part(i: Int) = text.substring(m.groups[i]!!.range)
            return part(1) + "hafta içi " + part(2) + part(4) to part(1) + "hafta sonları " + part(3) + part(4)
        }
        HEM_PAIR.find(f)?.let { m ->
            fun part(i: Int) = text.substring(m.groups[i]!!.range)
            return part(1) + part(2) + " " + part(4) to part(1) + part(3) + " " + part(4)
        }
        PART_PAIR.find(f)?.let { m ->
            fun part(i: Int) = m.groups[i]?.let { text.substring(it.range) }.orEmpty()
            return part(1) + part(2) to part(1) + part(3)
        }
        return null
    }
    private val HEM_PAIR = Regex("^(.*?)(?:hem\\s+(?=.*\\shem\\s)|(?=(?:yarin|bugun)\\s+ve\\s))((?:$DAYS|yarin|bugun))\\s+(?:hem(?:\\s+de)?|ve)\\s+((?:$DAYS|yarin|bugun))\\s+(.+)$")
    private const val DAY_PART = "(?:sabah|ogleden\\s+sonra|oglen|ogle|ikindi|aksamustu|aksam|gece)"
    private val WEEK_PAIR = Regex("^(.*?)hafta\\s?ici\\s+((?:$DAY_PART\\s+)?(?:$CLK|\\d{1,2}[.:]\\d{2}))\\s*,?\\s*(?:ve\\s+|ise\\s+)?hafta\\s?sonu\\s+((?:$DAY_PART\\s+)?(?:$CLK|\\d{1,2}[.:]\\d{2}))(.*)$")
    private val PART_PAIR by lazy { Regex("^((?:(?:$DAYS|yarin|bugun|obur\\s+gun)\\s+)?)($DAY_PART\\s+(?!\\d|saat)(?:[a-z']+\\s+){1,5}?(?:$TASK_VERBS))\\s*,?\\s+(?:ve\\s+)?($DAY_PART\\s+(?:\\S+\\s+){0,5}(?:$TASK_VERBS))\\s*$") }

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
