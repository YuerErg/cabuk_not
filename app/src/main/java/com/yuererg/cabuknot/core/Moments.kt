package com.yuererg.cabuknot.core

/** Saat yazılmamış bir vakit sözünün ([range]) ne anlama geldiği. */
internal sealed class Found(val range: IntRange) {
    /** @param friday "cuma namazı": söz günü de söyler. */
    class Clock(range: IntRange, val minute: Int, val name: String, val shift: Int, val friday: Boolean = false) : Found(range)
    /** Ezan, iftar, sahur, gün batımı: günden güne kayar, saati sorulur. */
    class Sun(range: IntRange, val time: SkyTime, val shift: Int, val friday: Boolean) : Found(range)
    /** Hangi saat olduğu belli değil: [options] düğme olarak gösterilir. [shift] seçilen saatten çıkarılınca asıl vakit bulunur. */
    class Ask(range: IntRange, val options: List<Int>, val group: String, val shift: Int) : Found(range)
}

/** "uyanınca", "yemekten yarım saat sonra", "iftara 10 dk kala" gibi sözleri bulur. Metin [fold] ile sadeleştirilmiş olmalıdır. */
class Moments internal constructor(private val day: MyDay) {
    private class Meaning(val shift: Int, val group: String? = null, val sun: SkyTime? = null, val own: Moment? = null, val friday: Boolean = false,
        /** Yalnızca süreyle anlamlı: "öğleden bir saat sonra"; "öğleden sonra" ise bir gün bölümüdür. */
        val timed: Boolean = false)

    private val mine = HashMap<String, Meaning>()

    init {
        for (m in day.own) {
            val names = (listOf(m.name) + m.words).map { plain(it) }.filter { it.length >= 2 }
            for (n in names) {
                nominal(n) { key, shift -> mine.putIfAbsent(key, Meaning(shift, own = m)) }
                // "uyanış" ve "kalkış" birlikte eklendiyse fiilin hangisi olduğuna [meaning] bakar.
                if (day.own.count { groupOf(it.name) == groupOf(m.name) } == 1) verbal(groupOf(n)) { key, shift -> mine.putIfAbsent(key, Meaning(shift, own = m)) }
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
            val timed = last in TIMED || m.timed
            if (timed && span == null) continue
            val shift = if (span == null) m.shift else if (last in BACK) -span.second else span.second
            val range = words[i].range.first..words[j].range.last
            return meaning(range, m, shift, key)
        }
        return null
    }

    private fun meaning(range: IntRange, m: Meaning, shift: Int, key: String): Found {
        m.own?.let { return Found.Clock(range, wrap(it.minute + shift), it.name, shift, sunOf(it.name)?.friday == true) }
        m.sun?.let { time ->
            // "İftar" eklenmişse "akşam ezanı okununca" da odur.
            val mine = day.own.singleOrNull { o -> sunOf(o.name)?.let { it.sun == time && it.friday == m.friday } == true }
            return if (mine == null) Found.Sun(range, time, shift, m.friday) else Found.Clock(range, wrap(mine.minute + shift), mine.name, shift, m.friday)
        }
        val group = m.group!!
        if (group.startsWith("BOLUM:")) group.substring(6).let { return Found.Clock(range, wrap(day.minute(it) + shift), it, shift) }
        var fits = day.own.filter { groupOf(it.name) == group }
        // "uyanış" ile "kalkış" ayrı eklendiyse "kalkınca" kalkışa bakar.
        if (fits.size > 1) fits.filter { plain(it.name).take(4) == key.take(4) }.let { if (it.size == 1) fits = it }
        // Yalnızca "yemek": kahvaltı dışındaki öğünlerden biri.
        if (fits.isEmpty() && group == "YEMEK") {
            fits = day.own.filter { groupOf(it.name) == "AKSAM_YEMEGI" || (groupOf(it.name) == "OGLE_ARASI" && plain(it.name).contains("yeme")) }
        }
        if (fits.isEmpty() && (group == "AKSAM_YEMEGI")) fits = day.own.filter { groupOf(it.name) == "YEMEK" && it.minute >= 16 * 60 }
        if (fits.size == 1) return Found.Clock(range, wrap(fits[0].minute + shift), fits[0].name, shift)
        if (fits.size > 1) return Found.Ask(range, fits.map { wrap(it.minute + shift) }.distinct().sorted(), "", shift)
        when (group) {
            "UYANMA" -> return Found.Clock(range, wrap(day.minute("sabah") + shift), "uyanış", shift)
            "OGLE_ARASI" -> return Found.Clock(range, wrap(day.minute("ogle") + shift), "öğle arası", shift)
            "IS_CIKISI" -> return Found.Clock(range, wrap(day.minute("aksamustu") + shift), "iş çıkışı", shift)
        }
        return Found.Ask(range, USUAL.getValue(group).map { wrap(it + shift) }, group, shift)
    }

    companion object {
        private fun sunOf(name: String) = BUILT_IN[plain(name) + " vakti"]?.takeIf { it.sun != null }

        /** Bu addaki vaktin saati günden güne kayar mı? */
        fun moves(name: String) = sunOf(name) != null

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
        private val BACK = setOf("once", "evvel", "kala", "var", "kalinca") + BEFORE
        /** Süreyle birlikte anlam kazananlar: "iftara 10 dk kala" */
        private val TIMED = setOf("kala", "var", "gece", "kalinca")
        private val RELATION = BACK + AFTER + setOf("sonra", "gece", "kalinca")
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

        /** "yemek" -> "yemeg", "yemek", "yemegim": ekten önce yumuşayan ve sahiplik alan gövdeler. */
        private fun stems(n: String): List<String> {
            val soft = if (n.endsWith("k")) n.dropLast(1) + "g" else n
            val mine = if (n.last() in "aeiu") listOf(n + "m") else listOf(soft + "im", soft + "um")
            // "pazar sporu", "cumartesi yemeği"
            val joined = if (n.last() in "aeiu") emptyList() else listOf(soft + "i", soft + "u")
            return (listOf(n, soft) + mine + joined).distinct()
        }

        /**
         * Bir adın vakit anlatan bütün söylenişleri. Ünlü uyumu aranmaz; "ı" ile "i" zaten birdir.
         * Sonuna gelenler: tam vaktinde 0, "biter bitmez" ve "ortasında" 15, "bitince" ve "sonra" 30 dakika.
         */
        private fun nominal(n: String, put: (String, Int) -> Unit) {
            val instant = groupOf(n) in INSTANT
            // İş çıkışı ve uyanış bir anda olur, "bitince" beklenecek bir şey değildir.
            val soon = if (instant) 0 else 15
            val later = if (instant) 0 else 30
            for (t in stems(n)) {
                for (s in listOf("da", "de", "ta", "te", "nda", "nde")) put(t + s, 0)
                for (s in AT) put("$t $s", 0)
                for (s in SOON) put("$t $s", soon)
                for (s in LATER) put("$t $s", later)
                for (s in listOf("akabinde", "ortasinda", "ortasi")) put("$t $s", 15)
                for (s in NOT_YET) { put("$t $s", -30); put("$t $s once", -30); put("$t $s evvel", -30) }
                for (s in BEFORE) put("$t $s", -30)
                for (s in AFTER) put("$t $s", 30)
                for (s in listOf("dan", "den", "tan", "ten", "ndan", "nden")) {
                    put("$t$s once", -30); put("$t$s evvel", -30); put("$t$s sonra", 30)
                }
                for (s in listOf("in", "un", "nin", "nun")) {
                    for (e in listOf("ardindan", "pesinden", "arkasindan", "sonunda", "sonlarina dogru", "bitiminde", "sonrasinda")) put("$t$s $e", 30)
                    for (e in listOf("ortasinda", "ortalarinda", "akabinde", "hemen ardindan", "hemen pesinden")) put("$t$s $e", 15)
                    for (e in listOf("basinda", "basinda iken", "baslangicinda")) put("$t$s $e", 0)
                    for (e in BEFORE) put("$t$s $e", -30)
                }
                for (s in listOf("a", "e", "ya", "ye", "na", "ne")) {
                    put("$t$s kala", 0); put("$t$s var", 0); put("$t$s kalinca", 0)
                    for (e in listOf("baslayinca", "baslarken", "basladigimda", "baslar baslamaz", "oturunca", "gecince")) put("$t$s $e", 0)
                    for (e in listOf("hazirlanirken", "baslamadan", "baslamadan once", "oturmadan", "oturmadan once", "gecmeden once")) put("$t$s $e", -30)
                }
                for (s in listOf("i", "u", "yi", "yu", "ni", "nu")) {
                    put("$t$s gece", 0)
                    put("$t$s muteakip", 30); put("$t$s muteakiben", 30)
                    for (e in listOf("bitirince", "bitirdikten sonra", "bitirdigimde")) put("$t$s $e", later)
                    put("$t$s bitirir bitirmez", soon)
                    put("$t$s bitirdikten hemen sonra", 15)
                }
            }
        }

        /** Yemek, uyku ve işin kendi fiilleri: "yemek yaparken", "yatmadan", "işten çıkınca". */
        private fun verbal(group: String?, put: (String, Int) -> Unit) {
            fun all(shift: Int, vararg keys: String) { for (k in keys) put(k, shift) }
            fun meal(name: String) {
                for (t in stems(name)) for (c in listOf("", "i", "yi", "ni")) {
                    all(0, "$t$c yerken", "$t$c yedigimde")
                    all(30, "$t$c yedikten sonra", "$t$c yiyince")
                    all(15, "$t$c yer yemez")
                    all(-30, "$t$c yemeden once", "$t$c yemeden", "$t$c hazirlarken", "$t$c hazirlamaya baslayinca", "$t$c pisirirken")
                }
            }
            when (group) {
                "YEMEK", "AKSAM_YEMEGI", "OGLE_ARASI" -> {
                    val name = mapOf("YEMEK" to "yemek", "AKSAM_YEMEGI" to "aksam yemegi", "OGLE_ARASI" to "ogle yemegi").getValue(group)
                    meal(name)
                    // "yemek yapmak" pişirmektir, "kahvaltı yapmak" yemek.
                    all(-30, "$name yaparken")
                    if (group != "OGLE_ARASI") {
                        all(-30, "sofrayi kurarken", "sofrayi hazirlarken")
                        all(30, "sofrayi toplarken", "sofrayi toplayinca", "sofradan kalkinca")
                    }
                }
                "KAHVALTI" -> {
                    meal("kahvalti")
                    for (t in listOf("kahvalti", "kahvaltiyi", "kahvaltimi")) {
                        all(0, "$t yaparken", "$t ederken")
                        all(30, "$t yapinca", "$t yaptiktan sonra", "$t edince")
                        all(-30, "$t yapmadan", "$t yapmadan once")
                    }
                }
                "UYANMA" -> for (v in listOf("uyan", "kalk")) {
                    val (now, done) = if (v == "uyan") "uyaninca" to "uyandi" else "kalkinca" to "kalkti"
                    all(0, now, "${done}gimda", "${done}gim gibi", "${done}gim an", "${done}gim zaman", "${v}ir ${v}maz", "$v${"ar"} ${v}maz", "${v}irken")
                    all(30, "${done}ktan sonra"); all(15, "${done}ktan hemen sonra")
                    all(-30, "${v}madan once", "${v}madan")
                    for (s in listOf("a", "ama", "aya")) for (e in listOf("kala", "kalinca", "var")) all(0, "${v}m$s $e", "${v}ma$s $e")
                }
                "YATMA" -> for (v in listOf("yat", "uyu")) {
                    all(0, "${v}arken", "${v}rken", if (v == "yat") "yatinca" else "uyuyunca", "${v}acagim zaman", "${v}acagimda")
                    all(-30, "${v}madan", "${v}madan once", "${v}madan evvel", "${v}mamdan once", "gece ${v}madan", "gece ${v}madan once")
                    all(-15, "${v}madan hemen once")
                    for (s in listOf("ya", "ma", "maya", "mama")) for (e in listOf("kala", "kalinca")) all(0, "$v$s $e")
                }
                "IS_CIKISI" -> {
                    all(0, "isten cikinca", "isten cikarken", "isten cikar cikmaz", "is bitince", "is biter bitmez", "isim bitince", "mesai bitince", "mesai biter bitmez", "mesaiden cikinca", "is cikisi", "is cikisinda", "is cikisim")
                    all(-30, "isten cikmadan", "isten cikmadan once", "is bitmeden", "is bitmeden once", "mesai bitmeden", "mesai bitmeden once")
                    all(30, "isten ciktiktan sonra", "is bittikten sonra", "mesai bittikten sonra")
                }
            }
        }

        private val INSTANT = setOf("UYANMA", "IS_CIKISI", "OKUL_CIKISI", "EVE_VARIS")
        private val AT = listOf(
            "vakti", "vaktinde", "saati", "saatinde", "zamani", "zamaninda", "vakti gelince", "saati gelince", "zamani gelince", "vakti geldiginde",
            "cikisi", "cikisinda", "sirasinda", "esnasinda", "aninda", "basinda", "baslangicinda", "civari", "civarinda",
            "baslayinca", "basladiginda", "baslarken", "baslar baslamaz",
        )
        private val SOON = listOf("biter bitmez", "sona erer ermez")
        private val LATER = listOf(
            "bitince", "bitiminde", "bittiginde", "bittikten sonra", "sonunda", "sonlarinda", "sonlarina dogru", "sona erince", "ardindan", "pesinden",
        )
        private val NOT_YET = listOf("baslamadan", "baslamasindan")

        private val BUILT_IN: Map<String, Meaning> by lazy {
            val map = HashMap<String, Meaning>()
            for (line in Phrases.LIST) {
                val (group, shift, phrases) = line.split(":")
                for (p in phrases.split(",")) map[p] = Meaning(shift.toInt(), group)
            }
            // Kendi vaktini eklememiş olana saat sorulur; yeni söylenişler eski listeyi tamamlar.
            for ((group, names) in mapOf(
                "KAHVALTI" to listOf("kahvalti", "sabah kahvaltisi"), "OGLE_ARASI" to listOf("ogle yemegi", "oglen yemegi", "ogle arasi"),
                "AKSAM_YEMEGI" to listOf("aksam yemegi"), "YEMEK" to listOf("yemek"), "IS_CIKISI" to listOf("is cikisi"), "UYANMA" to listOf("uyanis"), "YATMA" to listOf("yatis"),
            )) {
                for (n in names) nominal(n) { key, shift -> map[key] = Meaning(shift, group) }
                verbal(group) { key, shift -> map[key] = Meaning(shift, group) }
            }
            for ((part, names) in mapOf("ogle" to listOf("ogle", "oglen"), "ikindi" to listOf("ikindi"), "aksam" to listOf("aksam"), "gece" to listOf("gece"), "sabah" to listOf("sabah"))) for (n in names) {
                for (e in listOf("dan", "den")) {
                    map["$n$e once"] = Meaning(-30, "BOLUM:$part"); map["$n$e evvel"] = Meaning(-30, "BOLUM:$part")
                    map["$n$e sonra"] = Meaning(30, "BOLUM:$part", timed = true)
                }
                map["$n olmadan"] = Meaning(-30, "BOLUM:$part"); map["$n olmadan once"] = Meaning(-30, "BOLUM:$part")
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
            sun(SkyTime.IMSAK, false, "imsak", "sahurun bitisi")
            sun(SkyTime.SABAH, false, "sabah ezani", "sabah namazi")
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
                SkyTime.IMSAK to listOf("imsak", "imsak vakti"), SkyTime.SABAH to listOf("sabah ezani"), SkyTime.OGLE to listOf("ogle ezani", "ogle vakti"),
                SkyTime.IKINDI to listOf("ikindi ezani", "ikindi vakti"), SkyTime.AKSAM to listOf("aksam ezani", "aksam vakti", "iftar vakti"),
                SkyTime.YATSI to listOf("yatsi", "yatsi ezani", "yatsi vakti"),
            )) for (n in names) verbs(time, n, called, notYet, listOf("okunduktan", "girdikten"))
            for (k in listOf("sahur bitince", "sahur biter bitmez", "sahurun sonunda", "sahur sonunda")) map[k] = Meaning(0, sun = SkyTime.IMSAK)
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
