package com.yuererg.cabuknot.core

/**
 * "düğün 7de başlıyor, 5te hazırlan": ilk yarı olayı anlatır, ikinci yarı yapılacak işi. Alarm işin saatine kurulur.
 * İki yarıda da iş varsa ("9.00da ekmek al, 14.00te aliyi ara") bu kural çalışmaz; onlar ayrı alarmlardır.
 */
internal object Clauses {
    /**
     * @param fact Olay: "düğün cumartesi 7de başlıyor"
     * @param task İş, zamanı kendi içinde. [before] doluysa zamanı olaydan bu kadar dakika öncedir.
     * @param ownDay İşin günü yazılmış; yoksa olayın günüdür.
     */
    class Two(val fact: String, val task: String, val before: Long, val ownDay: Boolean, val joint: String)

    private const val L = "(?<![a-z0-9.,:/'])"
    private const val R = "(?![a-z0-9])"
    private const val DAYS = "(?:pazartesi|cumartesi|carsamba|persembe|cuma|sali|pazar)"
    private const val MONTHS = "(?:ocak|subat|mart|nisan|mayis|haziran|temmuz|agustos|eylul|ekim|kasim|aralik)"
    private const val PARTS = "(?:sabah|ogleden\\s+sonra|oglen|ogle|ikindi|aksamustu|aksam|gece)"
    private const val WORDS = "(?:on\\s+birde|on\\s+ikide|birde|ikide|ucte|dortte|beste|altida|yedide|sekizde|dokuzda)"
    private const val CLOCK = "(?:\\d{1,2}[.:]\\d{2}|\\d{1,2}(?:\\s+bucuk|\\s+[0-5]\\d)?'?\\s?[dt][ae](?:ki)?$R|\\d{1,2}(?:\\s+bucuk)?\\s+(?:gibi|civari)|\\d{1,2}'?y?[aeiu]\\s+(?:\\d{1,2}|ceyrek)\\s+(?:gece|kala)|$WORDS$R|saat\\s+\\d|bucukta$R)"
    private val TIMED = Regex("$L$CLOCK")
    private val PARTED = Regex("$L$DAYS\\s+(?:$PARTS[iu]?|gecesi)$R")
    private val DAY = Regex("$L(?:$DAYS(?:lari|leri)?|yarin|bugun|bu\\s+$PARTS|obur\\s+gun|haftaya|her|hafta\\s?(?:ici|sonu)|\\d{1,2}\\s+$MONTHS(?:[dt][ae])?|\\d{1,2}'?s?[iu]nd[ae])$R")
    private val SAME_DAY = Regex("$L(?:o|ayni)\\s+gun(?:un)?$R\\s*")
    private val REPEAT = Regex("$L(?:her|hafta\\s?ici|saatte|dakikada|$DAYS(?:lari|leri))$R")
    /** Olayı anlatan bitiş: "başlıyor", "gelecekler", "açık", "var" */
    private const val TOLD = "(?:(?!(?:kalk|uyan)[ae]?[iu]?ca)[a-z]*(?:[iu]yo(?:r(?:lar|mus)?)?|[ae]ca[kg](?:lar|mis|larmis)?|[ae]ca[gk][iu]z|ece[gk][iu]z|[iu]yor[iu]z|ece[kg](?:ler|mis|lermis)?)|biter|baslar|kaldi|uyur|kalkar|kapanir|acilir|olur|var|acik|kapali)"
    private const val LINK = "(?:o\\s+yuzden|bu\\s+yuzden|onun\\s+icin|o\\s+nedenle|ama|fakat)"
    private val COMMA = Regex("\\s*,\\s*(?:$LINK\\s+)?|\\s+$LINK\\s+")
    private val TOLD_WORD = Regex("$L$TOLD$R\\s+(?!olmaz|degil|ol$R|birak|tut)")
    private val REASON = Regex("\\s+icin\\s+(?=.*\\S)")
    private val TOLD_LAST = Regex("$L$TOLD\\s*$")
    private val ACTS by lazy { Regex("$L(?:$TASK_VERBS|kur|uyar|durt|yetis|giyin|[a-z]+(?:[ae]ca[gk][iu]m|[ae]ce[gk][iu]m|y[ae]y[iu]m|[^aeiu][ae]y[iu]m|al[iu]m|el[iu]m|mal[iu]y[iu][mz])|[a-z]+m[ae]m\\s+(?:lazim|gerek))$R|$L[a-z]+m[ae]y[ae]\\s+basla|${L}(?:haber\\s+ver|hazir\\s+ol|kapida\\s+ol|orada\\s+ol|[a-z]+[dt][ae]\\s+ol)$R") }
    /** İlk yarının sonunda buyruk varsa o da bir iştir. */
    private val FIRST_ACTS by lazy { Regex("$L(?:$TASK_VERBS|kaldir|uyandir|[a-z]+(?:al[iu]m|el[iu]m))\\s*$") }
    /** "4te hatırlat": işin kendisi ilk yarıda. */
    val ONLY_TELL = Regex("\\s*(?:(?:beni|bana)\\s+)?(?:hatirlat|uyar|durt|haber\\s+ver|alarm\\s+kur|kur)\\s*[.!]*")
    private const val NUMBER = "(\\d{1,3}|yarim|ceyrek|bir|iki|uc|dort|bes|on|on\\s+bes|yirmi|otuz|kirk\\s+bes)(\\s+bucuk)?\\s*(saat|sa|dakika|dakka|dk|dak|gun|hafta)"
    /** "ondan 1 saat önce", "bitmeden 10 dk önce", "sunumdan yarım saat önce", "15 dakika kala" */
    private val AHEAD = Regex("^(?:(?:ben|sen|biz|beni)\\s+)?(?:(?:[a-z]+[dt][ae]n|on[dt]an|[a-z]+m[ae]d[ae]n)\\s+)?$NUMBER\\s+(?:once(?:sinden?|den)?|evvel(?:inden)?|kala)$R\\s*")

    fun split(text: String): Two? {
        val f = fold(text)
        if (Regex("$L(?:degil|pardon|hayir|yok|olsun|iptal|yerine)$R").containsMatchIn(f)) return null
        val cuts = COMMA.findAll(f).map { it.range.first to it.range.last + 1 }.toMutableList()
        for (m in TOLD_WORD.findAll(f)) cuts += m.value.trimEnd().length + m.range.first to m.range.last + 1
        // "cumartesi 11deki temizlikçi için cuma akşamı para çek"
        for (m in REASON.findAll(f)) if (TIMED.containsMatchIn(f.substring(0, m.range.first))) cuts += m.range.first + m.value.trimEnd().length to m.range.last + 1
        // En son ayrım denenir: "saat 1de yemek 2de sunum, sunumdan önce ..."
        for ((end, start) in cuts.distinct().sortedByDescending { it.first }) two(text, f, end, start)?.let { return it }
        return null
    }

    private fun two(text: String, f: String, end: Int, start: Int): Two? {
        if (end <= 0 || start >= f.length) return null
        val fact = f.substring(0, end)
        val joint = if (',' in f.substring(end, start)) ", " else text.substring(end, start)
        val task = f.substring(start)
        val linked = Regex("$L$LINK$R").containsMatchIn(f.substring(end, start))
        if (!ACTS.containsMatchIn(task) || (FIRST_ACTS.containsMatchIn(fact) && !linked && !TOLD_LAST.containsMatchIn(fact) && !ONLY_TELL.matches(TIMED.replace(task, "")))) return null
        val when1 = TIMED.containsMatchIn(fact)
        val ahead = AHEAD.find(task)
        val rest = if (ahead == null) task else task.substring(ahead.range.last + 1)
        if (ahead != null && !TIMED.containsMatchIn(rest)) {
            val relative = Regex("$L(?:saat|dakika|dk|sa)\\s+sonra$R|$L(?:saate|dakikaya|dkya)$R").containsMatchIn(fact)
            if (!(when1 || relative) || REPEAT.containsMatchIn(fact)) return null
            return Two(text.substring(0, end), text.substring(start + ahead.range.last + 1), Talk.minutes(ahead.groupValues[1], ahead.groupValues[2], ahead.groupValues[3]), false, joint)
        }
        if (ahead != null) return null
        val when2 = TIMED.containsMatchIn(task) || PARTED.containsMatchIn(task)
        if (!when2 || !(when1 || (DAY.containsMatchIn(fact) && DAY.containsMatchIn(task) && TOLD_LAST.containsMatchIn(fact)))) return null
        // İşin sözü saatten sonra gelir; "9da okul var ali yi 8de al" yine iştir.
        val same = SAME_DAY.find(task)
        val own = same == null && DAY.containsMatchIn(task)
        if (!own && REPEAT.containsMatchIn(fact)) return null
        val clean = if (same == null) text.substring(start) else text.substring(start).removeRange(same.range)
        return Two(text.substring(0, end), clean, 0, own, joint)
    }

    /** Olayda birden çok saat varsa süre sonuncusundan sayılır: "1de yemek 2de sunum, sunumdan önce" */
    fun lastEvent(fact: String): String = TIMED.findAll(fold(fact)).toList().let { if (it.size < 2) fact else fact.substring(it.last().range.first) }

    private val PART = Regex("$L$PARTS$R")
    /**
     * İşin saatinde gündüz mü gece mi belli değilse olaydan hemen önceki seçilir: "gece 12de indirim bitiyor, 11de onayla" 23.00'tür.
     * @return Söylenen saate eklenecek "sabah" ya da "akşam"; gerek yoksa boş.
     */
    fun side(task: String, event: Int, chosen: Int): String {
        val f = fold(task)
        if (PART.containsMatchIn(f) || chosen % 720 < 240) return ""
        fun gap(t: Int) = (event - t).mod(1440)
        val other = (chosen + 720) % 1440
        return if (gap(chosen) > 240 && gap(other) in 1..240) (if (other < 720) "sabah " else "akşam ") else ""
    }
    /** Olayın saati gündüz mü gece mi, belli mi? "7de" iki türlü okunur; "gece 12de", "7.10da", "20.00" okunmaz. */
    fun certain(fact: String) = fold(fact).let { PART.containsMatchIn(it) || Regex("\\d{1,2}[.:]\\d{2}|$L(?:1[3-9]|2[0-3])").containsMatchIn(it) }
    fun withSide(task: String, side: String): String = TIMED.find(fold(task))?.let { task.replaceRange(it.range.first, it.range.first, side) } ?: task

    /** Olayın gününü taşıyan söz: "cumartesi", "yarınki", "3 ocak" */
    val DAY_SAID = Regex("$L(?:$DAYS(?=$R)|yarin(?=(?:ki)?$R)|bugun(?=(?:ku)?$R)|obur\\s+gun|haftaya(?:\\s+$DAYS)?|\\d{1,2}\\s+$MONTHS|\\d{1,2}'?s?[iu]nd[ae](?=$R))")
}
