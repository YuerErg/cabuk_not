package com.yuererg.cabuknot.core

/** Saat yazılmamış bir vakit sözünün ([range]) ne anlama geldiği. */
internal sealed class Found(val range: IntRange) {
    class Clock(range: IntRange, val minute: Int, val name: String) : Found(range)
    class Sun(range: IntRange, val time: SkyTime, val shift: Int, val friday: Boolean) : Found(range)
    /** Hangi saat olduğu belli değil: [options] düğme olarak gösterilir. [shift] seçilen saatten çıkarılınca asıl vakit bulunur. */
    class Ask(range: IntRange, val options: List<Int>, val group: String, val shift: Int) : Found(range)
}

/** "uyanınca", "yemekten yarım saat sonra", "iftara 10 dk kala" gibi sözleri bulur. Metin [fold] ile sadeleştirilmiş olmalıdır. */
class Moments internal constructor(private val day: MyDay) {
    private class Meaning(val shift: Int, val group: String? = null, val sun: SkyTime? = null, val own: Moment? = null, val friday: Boolean = false)

    private val mine = HashMap<String, Meaning>()

    init {
        for (m in day.own) {
            val names = (listOf(m.name) + m.words).map { plain(it) }.filter { it.length >= 2 }
            for (n in names) {
                nominal(n) { key, shift -> mine.putIfAbsent(key, Meaning(shift, own = m)) }
                // Kendi yazdığı söz olduğu gibi de geçerlidir: "çayımı içerken"
                if (n.contains(' ') || n != plain(m.name)) mine.putIfAbsent(n, Meaning(0, own = m))
            }
        }
    }

    /** "iftar", "öğle ezanı" ya da Günüm'e eklenmiş bir ad mı? */
    internal fun knows(name: String) = "$name vakti".let { it in mine || it in BUILT_IN }

    internal fun find(f: String): Found? {
        val words = WORD.findAll(f).toList()
        // Süre sonda bittiği sözcüğe göre: "yarım saat" -> [ilk sözcük, dakika]
        val spans = HashMap<Int, Pair<Int, Int>>()
        for (d in DURATION.findAll(f)) {
            val from = words.indexOfFirst { it.range.first == d.range.first }
            val to = words.indexOfFirst { it.range.last == d.range.last }
            val minutes = minutes(d)
            if (from >= 0 && to >= 0 && minutes > 0) spans[to] = from to minutes
        }
        for (i in words.indices) for (j in minOf(words.lastIndex, i + 9) downTo i) {
            val last = words[j].value
            val span = if (last in RELATION) spans[j - 1]?.takeIf { it.first > i } else null
            val key = (if (span == null) words.subList(i, j + 1) else words.subList(i, span.first) + words[j]).joinToString(" ") { it.value }
            if (key.length > 60) continue
            val m = mine[key] ?: BUILT_IN[key] ?: continue
            val timed = last in TIMED
            if (timed && span == null) continue
            val shift = if (span == null) m.shift else if (last in BACK) -span.second else span.second
            val range = words[i].range.first..words[j].range.last
            return meaning(range, m, shift, key)
        }
        return null
    }

    private fun meaning(range: IntRange, m: Meaning, shift: Int, key: String): Found {
        m.own?.let { return Found.Clock(range, wrap(it.minute + shift), it.name) }
        m.sun?.let { return Found.Sun(range, it, shift, m.friday) }
        val group = m.group!!
        var fits = day.own.filter { groupOf(it.name) == group }
        // "uyanış" ile "kalkış" ayrı eklendiyse "kalkınca" kalkışa bakar.
        if (fits.size > 1) fits.filter { plain(it.name).take(4) == key.take(4) }.let { if (it.size == 1) fits = it }
        // Yalnızca "yemek": kahvaltı dışındaki öğünlerden biri.
        if (fits.isEmpty() && group == "YEMEK") {
            fits = day.own.filter { groupOf(it.name) == "AKSAM_YEMEGI" || (groupOf(it.name) == "OGLE_ARASI" && plain(it.name).contains("yeme")) }
        }
        if (fits.isEmpty() && (group == "AKSAM_YEMEGI")) fits = day.own.filter { groupOf(it.name) == "YEMEK" && it.minute >= 16 * 60 }
        if (fits.size == 1) return Found.Clock(range, wrap(fits[0].minute + shift), fits[0].name)
        if (fits.size > 1) return Found.Ask(range, fits.map { wrap(it.minute + shift) }.distinct().sorted(), "", shift)
        when (group) {
            "UYANMA" -> return Found.Clock(range, wrap(day.minute("sabah") + shift), "sabah")
            "OGLE_ARASI" -> return Found.Clock(range, wrap(day.minute("ogle") + shift), "öğle")
            "IS_CIKISI" -> return Found.Clock(range, wrap(day.minute("aksamustu") + shift), "iş çıkışı")
        }
        return Found.Ask(range, USUAL.getValue(group).map { wrap(it + shift) }, group, shift)
    }

    companion object {
        /** Tanınan sözlerden birkaçı; ayar ekranında gösterilir. */
        fun examples(m: Moment): List<String> = when (groupOf(m.name)) {
            "UYANMA" -> listOf("uyanınca", "kalkınca", "uyandıktan sonra")
            "KAHVALTI" -> listOf("kahvaltıda", "kahvaltıdan önce", "kahvaltıdan sonra")
            "ISE_GIDIS" -> listOf("işe giderken", "mesai başında", "işe gitmeden önce")
            "OGLE_ARASI" -> listOf("öğle arasında", "öğle yemeğinden önce", "öğle yemeğinden sonra")
            "IS_CIKISI" -> listOf("iş çıkışı", "işten sonra", "mesai bitince")
            "OKUL_CIKISI" -> listOf("okul çıkışı", "okuldan sonra", "ders bitince")
            "EVE_VARIS" -> listOf("eve gelince", "eve dönerken", "eve varınca")
            "AKSAM_YEMEGI" -> listOf("akşam yemeğinde", "akşam yemeğinden önce", "yemekten sonra")
            "YEMEK" -> listOf("yemekte", "yemekten önce", "yemekten sonra")
            "YATMA" -> listOf("yatarken", "yatmadan önce", "yatmadan 1 saat önce")
            else -> m.name.lowercase(java.util.Locale.forLanguageTag("tr-TR")).let { listOf("$it vakti", "$it öncesi", "$it sonrası") }
        }

        /** Bir gruba saat seçilince Günüm'e hangi adla ekleneceği. */
        val GROUP_NAMES = mapOf(
            "KAHVALTI" to "Kahvaltı", "ISE_GIDIS" to "İşe gidiş", "OKUL_CIKISI" to "Okul çıkışı", "EVE_VARIS" to "Eve varış",
            "AKSAM_YEMEGI" to "Akşam yemeği", "YATMA" to "Yatış", "YEMEK" to "Yemek",
        )
        private val USUAL = mapOf(
            "KAHVALTI" to listOf(480, 540, 600), "ISE_GIDIS" to listOf(480, 510, 540), "OKUL_CIKISI" to listOf(900, 960, 1020),
            "EVE_VARIS" to listOf(1080, 1140, 1200), "AKSAM_YEMEGI" to listOf(1110, 1170, 1230), "YATMA" to listOf(1320, 1380, 1410),
            "YEMEK" to listOf(540, 780, 1170),
        )

        private fun wrap(minute: Int) = minute.mod(1440)
        fun plain(s: String) = fold(s.trim()).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()

        /** Kullanıcının verdiği ad hangi bilinen vakte denk geliyor: "kalkış" ve "uyandığımda" uyanmadır. */
        fun groupOf(name: String): String? {
            val n = plain(name)
            fun has(vararg w: String) = w.any { Regex("(?<![a-z])$it").containsMatchIn(n) }
            return when {
                has("uyan", "kalkis", "kalkma", "kalkti", "kalkinca") -> "UYANMA"
                has("kahvalti") -> "KAHVALTI"
                has("ogle") && has("yeme", "aras", "mola", "tatil") -> "OGLE_ARASI"
                has("aksam yeme", "iftar yeme") -> "AKSAM_YEMEGI"
                has("ise gidis", "ise giris", "ise varis", "is basi", "isbasi", "mesai bas", "ise") -> "ISE_GIDIS"
                has("is cik", "isten", "is son", "is bit", "mesai", "paydos") -> "IS_CIKISI"
                has("okul", "ders ") && has("cik", "son", "bit") -> "OKUL_CIKISI"
                has("eve") -> "EVE_VARIS"
                has("yatis", "yatma", "yatinca", "uyku", "uyuma") -> "YATMA"
                n == "yemek" || has("yemek vakti", "yemek saati") -> "YEMEK"
                else -> null
            }
        }

        private val WORD = Regex("[a-z0-9']+")
        private val BEFORE = setOf("oncesi", "oncesinde", "oncesine", "onceye")
        private val AFTER = setOf("sonrasi", "sonrasinda", "sonrasina", "sonraya")
        private val BACK = setOf("once", "evvel", "kala", "var") + BEFORE
        /** Süreyle birlikte anlam kazananlar: "iftara 10 dk kala" */
        private val TIMED = setOf("kala", "var", "gece")
        private val RELATION = BACK + AFTER + setOf("sonra", "gece")
        private const val COUNT = "\\d{1,3}|yarim|ceyrek|on\\s+bes|yirmi\\s+bes|kirk\\s+bes|bir|iki|uc|dort|bes|on|yirmi|otuz|kirk|elli"
        private val DURATION = Regex(
            "(?<![a-z0-9.,:])(?:($COUNT)(\\s+bucuk)?\\s*(?:saat|sa)(?![a-z0-9]))?(?:(?:(?<=t)\\s+|(?<=a)\\s+)?($COUNT)\\s*(?:dakika|dakka|dk|dak)(?![a-z0-9]))?"
        )
        private val NUMBERS = mapOf(
            "yarim" to 0.5, "ceyrek" to 0.25, "bir" to 1.0, "iki" to 2.0, "uc" to 3.0, "dort" to 4.0, "bes" to 5.0, "on" to 10.0, "on bes" to 15.0,
            "yirmi" to 20.0, "yirmi bes" to 25.0, "otuz" to 30.0, "kirk" to 40.0, "kirk bes" to 45.0, "elli" to 50.0,
        )

        private fun number(s: String) = if (s.isEmpty()) 0.0 else NUMBERS[s.replace(Regex("\\s+"), " ")] ?: s.toDoubleOrNull() ?: 0.0
        private fun minutes(d: MatchResult): Int {
            val (hours, half, min) = d.destructured
            return Math.round((number(hours) + if (half.isEmpty()) 0.0 else 0.5) * 60 + number(min)).toInt()
        }

        /** Bir adın vakit anlatan bütün ekleri. Ünlü uyumu aranmaz; "ı" ile "i" zaten birdir. */
        private fun nominal(n: String, put: (String, Int) -> Unit) {
            for (s in listOf("da", "de", "ta", "te", "nda", "nde")) put(n + s, 0)
            for (s in listOf("vakti", "vaktinde", "saati", "saatinde", "zamani", "zamaninda", "bitince", "bitiminde", "cikisi", "cikisinda")) put("$n $s", 0)
            for (s in listOf("dan", "den", "tan", "ten", "ndan", "nden")) {
                put("$n$s once", -30); put("$n$s evvel", -30); put("$n$s sonra", 30)
            }
            for (s in BEFORE) put("$n $s", -30)
            for (s in AFTER) put("$n $s", 30)
            for (s in listOf("a", "e", "ya", "ye", "na", "ne")) { put("$n$s kala", 0); put("$n$s var", 0) }
            for (s in listOf("i", "u", "yi", "yu", "ni", "nu")) put("$n$s gece", 0)
        }

        private val BUILT_IN: Map<String, Meaning> by lazy {
            val map = HashMap<String, Meaning>()
            for (line in Phrases.LIST) {
                val (group, shift, phrases) = line.split(":")
                for (p in phrases.split(",")) map[p] = Meaning(shift.toInt(), group)
            }
            fun sun(time: SkyTime, friday: Boolean, vararg names: String) {
                for (n in names) nominal(n) { key, shift -> map[key] = Meaning(shift, sun = time, friday = friday) }
            }
            fun verbs(time: SkyTime, name: String, now: List<String>, before: List<String>, after: List<String>) {
                for (v in now) map["$name $v"] = Meaning(0, sun = time)
                for (v in before) for (e in listOf("", " once", " evvel")) map["$name $v$e"] = Meaning(-30, sun = time)
                for (v in after) map["$name $v sonra"] = Meaning(30, sun = time)
            }
            sun(SkyTime.SAHUR, false, "sahur")
            sun(SkyTime.IMSAK, false, "imsak", "sabah ezani", "sabah namazi", "sahurun bitisi")
            sun(SkyTime.GUNES, false, "gun dogumu")
            sun(SkyTime.OGLE, false, "ogle ezani", "ogle namazi")
            sun(SkyTime.OGLE, true, "cuma namazi")
            sun(SkyTime.IKINDI, false, "ikindi ezani", "ikindi namazi")
            sun(SkyTime.AKSAM, false, "iftar", "aksam ezani", "aksam namazi")
            sun(SkyTime.GUNBATIMI, false, "gun batimi")
            sun(SkyTime.YATSI, false, "yatsi", "yatsi ezani", "yatsi namazi", "teravih", "teravi", "teravih namazi")
            val called = listOf("okununca", "okunurken", "okundugunda", "girince")
            val notYet = listOf("okunmadan", "girmeden")
            for ((time, names) in mapOf(
                SkyTime.IMSAK to listOf("imsak", "imsak vakti", "sabah ezani"), SkyTime.OGLE to listOf("ogle ezani", "ogle vakti"),
                SkyTime.IKINDI to listOf("ikindi ezani", "ikindi vakti"), SkyTime.AKSAM to listOf("aksam ezani", "aksam vakti", "iftar vakti"),
                SkyTime.YATSI to listOf("yatsi", "yatsi ezani", "yatsi vakti"),
            )) for (n in names) verbs(time, n, called, notYet, listOf("okunduktan", "girdikten"))
            verbs(SkyTime.IMSAK, "sahur", emptyList(), listOf("cikmadan", "bitmeden"), emptyList())
            verbs(SkyTime.IMSAK, "sahur vakti", emptyList(), listOf("cikmadan", "bitmeden"), emptyList())
            verbs(SkyTime.SABAH_SONU, "sabah namazi", emptyList(), listOf("cikmadan"), emptyList())
            verbs(SkyTime.SABAH_SONU, "sabah namazi vakti", emptyList(), listOf("cikmadan"), emptyList())
            verbs(SkyTime.GUNES, "gunes", listOf("dogunca", "dogarken", "cikinca"), listOf("dogmadan", "cikmadan"), listOf("dogduktan", "ciktiktan"))
            verbs(SkyTime.GUNBATIMI, "gunes", listOf("batinca", "batarken"), listOf("batmadan"), listOf("battiktan"))
            map
        }
    }
}
