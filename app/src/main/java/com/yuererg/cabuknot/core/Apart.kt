package com.yuererg.cabuknot.core

/**
 * Sayıdan ayrı yazılan saat eki: "5 de toplantı", "17 den sonra ara", "17.00 ye kadar öde".
 *
 * "da/de" ayrı yazılınca "dahi" anlamına da gelir: "2 ekmek 1 de süt al", "kat 5 de asansör bozuk". Bu yüzden ek
 * yalnızca sayı saat gibi duruyorsa birleştirilir. Yalnızca [fold] edilmiş metinle çalışır; not yazıldığı gibi kalır.
 */
object Apart {
    private const val L = "(?<![\\p{L}\\p{N}.,:/'])"
    private const val R = "(?![\\p{L}\\p{N}])"
    private const val WORDS = "on\\s+bir|on\\s+iki|iki|uc|dort|bes|yedi|sekiz|dokuz"

    /** Sayının önünde bunlar varsa saat beklenir. */
    private val LEAD = Regex(
        "(?:^|[,;.!?]|$L(?:saat|gun|gunu|gunleri|yarin|bugun|haftaya|sabah|sabahi|sabahlari|oglen|ogle|ogleyin|sonra|ikindi|aksam|aksami|aksamlari|gece|gecesi|ici|sonu|sonlari|" +
            "pazartesi|sali|carsamba|persembe|cuma|cumartesi|pazar|beni|bizi|bana|bize))\\s*$"
    )
    private val DAY_LEAD = Regex("(?:^|$L(?:saat|yarin|bugun|haftaya|sabah|oglen|aksam|gece|pazartesi|sali|carsamba|persembe|cuma|cumartesi|pazar))\\s*$")
    /** "kat 5 de", "sınıf 10 da": yer ya da sıra numarası */
    private val NUMBERED = Regex(
        "$L(?:kat|sinif|sayfa|madde|oda|daire|no|numara|kapi|kapi\\s+no|kanal|bolum|unite|soru|peron|blok|salon|masa|sira|gise|etap|hat|koltuk|raf|kutu|dolap|seviye|level|versiyon|surum|" +
            "sezon|ders|konu|grup|takim|tur|adim|asama|paragraf|satir|sutun|cilt|sokak|cadde|mahalle|parsel|ada|depo|makine|cihaz|port)(?:si|i|u)?\\s*:?\\s*$"
    )
    /** "3 domates 2 de biber": cümlede başka bir adet daha var. */
    private val COUNTED = Regex("(?<![\\p{L}\\p{N}.,:/'])\\d+\\s+(?!(?:de|da|te|ta|den|dan|ten|tan|e|a|ye|ya|dk|dakika|saat|gun|hafta|ay|ocak|subat|mart|nisan|mayis|haziran|temmuz|agustos|eylul|ekim|kasim|aralik)$R)\\p{L}")
    private val AT = Regex("$L(\\d{1,2})\\s+([dt][ae])$R(?!\\s+(?:\\d|bir$R|degil$R|yok$R|$WORDS))")
    private val WORD_AT = Regex("$L($WORDS)\\s+([dt][ae])$R(?!\\s+(?:\\d|bir$R|degil$R|yok$R|$WORDS))")
    private val WITH_MINUTES = Regex("$L(\\d{1,2}[.:]\\d{2})\\s+(?:([dt][ae]n)|(y?[ae])(?=\\s+kadar$R))$R")
    private val AFTER = Regex("$L(\\d{1,2})(?:\\s+|\\s?'\\s?)?([dt][ae]n)(?=\\s+sonra$R)")
    /** Sayıdan önceki söz işin kendisi: "mehmeti 5 de ara", "bankaya 5 de git" */
    private val OBJECT = Regex("[aeiu]\\s+$")
    /** Cümlede başka bir saat varsa asıl saat odur: "akşam 7den sonra açık kalmaz 18.15te uğra" */
    private val OTHER_CLOCK = Regex("\\d{1,2}[.:]\\d{2}|\\d{1,2}\\s?'?[dt][ae]$R|bucuk")
    private val LAST_WORD = Regex("^\\s+\\p{L}+\\s*[.!]*\\s*$")

    fun join(m: Mapped): Mapped {
        var out = m.replace(WITH_MINUTES) { it.groupValues[1] + "'" + it.groupValues[2] + it.groupValues[3] }
        // "matematik 2den sonra fizik": saat değil; gün ya da cümle başı gerekir.
        val told = out.s
        out = out.replace(AFTER) { x -> if (hour(x) && DAY_LEAD.containsMatchIn(told.substring(0, x.range.first)) && !OTHER_CLOCK.containsMatchIn(told)) x.groupValues[1] + ".00'" + x.groupValues[2] else null }
        val s = out.s
        out = out.replace(AT) { x -> if (hour(x) && clock(s, x)) x.groupValues[1] + "'" + x.groupValues[2] else null }
        val w = out.s
        return out.replace(WORD_AT) { x -> if (LEAD.containsMatchIn(w.substring(0, x.range.first))) x.groupValues[1] + x.groupValues[2] else null }
    }

    private fun hour(m: MatchResult) = m.groupValues[1].toInt() in 0..24

    private fun clock(s: String, m: MatchResult): Boolean {
        val before = s.substring(0, m.range.first)
        val after = s.substring(m.range.last + 1)
        // Birden çok saatli cümleyi öteki kurallar okur: "8 de 8 30 da 9 da alarm"
        if (OTHER_CLOCK.containsMatchIn(before) || OTHER_CLOCK.containsMatchIn(after)) return false
        if (LEAD.containsMatchIn(before)) return true
        if (NUMBERED.containsMatchIn(before) || COUNTED.containsMatchIn(before) || COUNTED.containsMatchIn(after)) return false
        return after.isBlank() || OBJECT.containsMatchIn(before) || LAST_WORD.matches(after) && !after.trim(' ', '.', '!').endsWith("yor")
    }
}