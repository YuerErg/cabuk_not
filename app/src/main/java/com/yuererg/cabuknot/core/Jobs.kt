package com.yuererg.cabuknot.core

/**
 * Bir cümlede birden çok saat: ayrı işler mi, düzeltme mi, başlangıç ile bitiş mi, bilgi ile iş mi?
 * Saatler [Rewriter]'dan geçmiş metinde aranır; sonuç, cümlenin hangi parçalarının birlikte okunacağıdır.
 */
internal object Jobs {
    /** Metnin birlikte okunacak parçaları; [day] sonraki işe de geçerli olan gündür. */
    class Part(val keep: List<IntRange>)

    fun split(s: String): List<Part>? {
        if (REPEATS.containsMatchIn(s)) return null
        val clocks = CLOCK.findAll(s).toList()
        if (clocks.size < 2 || clocks.size > 4) return null
        val whole = s.indices
        val first = clocks[0]
        val second = clocks[1]
        val between = s.substring(first.range.last + 1, second.range.first)
        val after = s.substring(clocks.last().range.last + 1)

        if (clocks.size == 2) {
            // "pazar 13.00 bina toplantısı için sandalye indir 12de", "salı 9daki ameliyat için pazartesi akşam 11de yemeyi kes"
            if (REASON.containsMatchIn(between) && (does(after) || does(between.substringAfter("icin")))) {
                val day = DAY.find(s.substring(0, first.range.first))?.takeIf { DAY.containsMatchIn(between) }
                return listOf(without(s, (day?.range?.first ?: first.range.first)..first.range.last))
            }
            // "yarın 5te dur 6da berber", "14.00te pardon 15.00te": son söylenen geçerlidir.
            if (OOPS.matches(between)) return listOf(without(s, first.range.first..second.range.first - 1))
            // "film 20.00de başlıyor 22.30da bitiyor", "10.00dan 12.00ye kadar": başlangıç.
            if (ENDS.containsMatchIn(after) && (STARTS.containsMatchIn(between) || between.isBlank())) return listOf(without(s, second.range))
            if (FROM.containsMatchIn(first.value) && UP_TO.containsMatchIn(second.value + after)) return listOf(without(s, second.range))
            // "banka 17.00de kapanıyor 16.00da git": işin saati geçerlidir.
            if ((FACT.containsMatchIn(LEAD.replace(between, "").trim()) || NEWS.containsMatchIn(between)) && does(after)) return listOf(without(s, first.range))
        }
        // "9.00da ekmek al 14.00te aliyi ara": her saatin ardında kendi işi var.
        val ends = clocks.mapIndexed { i, c -> i to (clocks.getOrNull(i + 1)?.let { before(s, it.range.first) } ?: s.length) }
        val bodies = ends.map { (i, end) -> s.substring(clocks[i].range.last + 1, end).trim(' ', ',').replace(TOO, "") }
        val lead = s.substring(0, first.range.first)
        val day = DAY.find(lead)
        val opens = day?.let { lead.removeRange(it.range).isBlank() } ?: lead.replace(FILL, "").isBlank()
        if (opens && bodies.dropLast(1).all { does(it) || (noun(it) && !does(it)) } && bodies.last().isNotBlank() && !(FACT.containsMatchIn(bodies.last().trim()) && !noun(bodies.last()) && !does(bodies.last())) && !JOINED.matches(between)) {
            return clocks.indices.map { i ->
                val own = before(s, clocks[i].range.first)..ends[i].second - 1
                Part(if (i > 0 && day != null && !DAY.containsMatchIn(s.substring(own))) listOf(day.range, own) else if (i == 0) listOf(0..own.last) else listOf(own))
            }
        }
        // "dişçi 10.00 toplantı 15.00"
        if (clocks.size == 2 && after.isBlank() && day == null && noun(lead) && noun(between)) {
            return listOf(Part(listOf(0..first.range.last)), Part(listOf(first.range.last + 1..whole.last)))
        }
        return null
    }

    private fun without(s: String, cut: IntRange) = Part(listOfNotNull((0 until cut.first).takeIf { !it.isEmpty() }, (cut.last + 1..s.length - 1).takeIf { !it.isEmpty() }))

    /** Saatin önündeki gün ve gün bölümü de o işindir. */
    private fun before(s: String, at: Int): Int = LEAD.find(s.substring(0, at))?.range?.first ?: at

    private fun does(s: String) = DOES.containsMatchIn(s)
    /** "dişçi", "müşteri sunumu": eylemsiz kısa iş adı. */
    private fun noun(s: String) = NOUN.matches(s) && !FACT.containsMatchIn(s.trim()) && !GLUE.containsMatchIn(s)

    private const val L = "(?<![a-z0-9])"
    private const val R = "(?![a-z0-9])"
    private const val DAYS = "(?:pazartesi|sali|carsamba|persembe|cuma|cumartesi|pazar|yarin|bugun|obur\\s+gun)(?:\\s+gunu)?"
    private const val PARTS = "(?:sabah|oglen|ogleden\\s+sonra|ogle|ikindi|aksam|gece)"
    private val CLOCK = Regex("$L(?:saat\\s+)?(?:[01]?\\d|2[0-3])(?:[.:][0-5]\\d(?:\\s?'?(?:[dt][ae]n?|y?[ae]))?|\\s+bucuk'?\\s?t[ae]|\\s?'?[dt][ae](?:n|ki)?)$R")
    private val DAY = Regex("$L$DAYS$R")
    private val LEAD = Regex("(?:$L(?:ve|sonra|bir\\s+de)\\s+)?(?:$L$DAYS\\s+)?(?:$L$PARTS\\s+)?$")
    private val FILL = Regex("$L(?:$PARTS|saat|lutfen|bana)$R")
    private val REPEATS = Regex("$L(?:her|saatte|dakikada|gunde|haftada|gunset\\d+|hafta\\s+ici|gunleri)$R|\\d\\s*[-–]\\s*\\d")
    private val JOINED = Regex("\\s*(?:,|ve|ile|bir\\s+de|hem|veya|ya\\s+da)?\\s*")
    private val OOPS = Regex(
        "[\\s,]*(?:(?:ay|yok|ya|dur|hayir|pardon|yani|aman|degil(?:mis)?|olmadi|vazgectim|yanlis(?:\\s+(?:oldu|soyledim))?|daha\\s+dogrusu|dogrusu|yanlis\\s+oldu|" +
            "(?:baslar|olur|var)\\s+dedim\\s+ama|dedim\\s+ama|soyledim|sasirdim|sey)\\s*)+(?:$PARTS\\s+)?"
    )
    private val STARTS = Regex("(?:basl[a-z]+|acil[a-z]+)\\s*$")
    private val ENDS = Regex("^\\s*(?:bit[a-z]+|sona\\s+er[a-z]+|kapan[a-z]+)")
    private val FROM = Regex("[dt][ae]n$")
    private val UP_TO = Regex("(?:y?[ae])\\s*kadar$R|(?:y?[ae])\\s+kadar$R")
    private val FACT = Regex("(?:[iu]yor|acak|ecek|[iu]yormus|verdi|var|acagim)$")
    private val TOO = Regex("^(?:de|da)\\s+")
    private val REASON = Regex("^(?:ki)?\\s*(?:[a-z]+\\s+){1,3}icin$R")
    /** "18.40ta inecek halama ...", "23te kapanıyor": saat bir bilgidir. */
    private val NEWS = Regex("^\\s*(?:in|kalk|kapan|bit|basla|acil|gel|var|don)[a-z]*(?:[iu]yor|[ae]ca[kg]|ece[kg])$R")
    private val DOES by lazy { Regex("$L(?:$TASK_VERBS|kapat|soyle|hallet|baslat|ettir|yakala|yazdir|topla|cagir|getir|ciksin|gelsin|hareket\\s+et)$R|$L[a-z]+(?:acagim|ecegim|alim|elim|m[ae]m\\s+(?:lazim|gerek[a-z]*))$R") }
    private val NOUN = Regex("\\s*[a-z]{3,}(?:\\s+[a-z]{3,}){0,2}(?:\\s+var)?\\s*")
    private val GLUE = Regex("$L(?:ile|icin|gibi|kadar|sonra|once|degil|yerine|ve|veya|arasi|arasinda|beri|itibaren|baslayarak|haric|surer|suruyor)$R|[dt][iu][mk]?\\s*$|m[iu]s\\s*$")
}
