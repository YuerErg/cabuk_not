package com.yuererg.cabuknot.core

/**
 * Zaman sözlerindeki yazım hatalarını düzeltir: "cumratesi", "haftya", "sonr", "15 :30".
 * Yanlış düzeltilen bir kelime alarmı yanlış güne kurardı; bu yüzden kısa sözler ancak yanında saat ya da
 * gün sayısı varsa düzeltilir, [REAL] listesindeki gerçek kelimelere hiç dokunulmaz.
 */
internal object Typo {
    fun fix(m: Mapped): Mapped {
        var out = m
        for ((pattern, new) in SHAPES) out = out.replace(pattern) { m -> new(m)?.takeIf { it != m.value } }
        return words(out)
    }

    private class Token(val s: String, val range: IntRange)

    private fun words(m: Mapped): Mapped {
        val s = m.s
        val tokens = WORD.findAll(s).map { Token(it.value, it.range) }.toList()
        var out = m
        val fixed = HashMap<Int, String>()
        for (i in tokens.indices) word(s, tokens, i, fixed)?.let { if (it != tokens[i].s) fixed[i] = it }
        for (i in tokens.indices.reversed()) fixed[i]?.let { out = out.replace(tokens[i].range, it) }
        return out
    }

    private fun word(s: String, tokens: List<Token>, i: Int, fixed: Map<Int, String>): String? {
        var t = tokens[i].s
        if (t.length < 2 || known(t) || t.startsWith("bucug")) return null
        // "akşamm", "yairnn": sondaki çift harf çoğu zaman parmak kazasıdır.
        if (t.length > 4 && t !in REAL && t[t.length - 1] == t[t.length - 2]) t = t.dropLast(1)
        if (t in ALL_SET) return t
        val before = s.substring(0, tokens[i].range.first)
        val after = s.substring(tokens[i].range.last + 1)
        val previous = if (i > 0) fixed[i - 1] ?: tokens[i - 1].s else ""
        val next = tokens.getOrNull(i + 1)?.s.orEmpty()

        // Süre: "15 daika sonra", "2 sat snra", "yarim satt once"
        val counted = COUNT_BEFORE.containsMatchIn(before) || previous in COUNTS
        if (counted) {
            val leads = nearAfter(next) || next == "sonra" || nearOnce(next) || next in ONES || AFTER_UNIT.containsMatchIn(after)
            if (leads && t !in NOT_UNIT) {
                if (next in ONES && t.length >= 5 && t[0] == 'd' && near(t, "dakikada", 2)) return "dakikada"
                if (t in MINUTES || (t.length >= 4 && near(t, "dakika", 2) && t[0] in "da")) return "dakika"
                if (t in setOf("dakkada", "dkda") || (t.length >= 6 && near(t, "dakikada", 2))) return "dakikada"
                if (t.length >= 3 && next in ONES && near(t, "saatte", 1)) return "saatte"
                if (t.length >= 3 && t[0] == 's' && near(t, "saat", 1) && !near(t, "sonra", 1)) return "saat"
            }
            if (t[0] == 'b' && t.length >= 5 && t !in REAL) for (v in listOf("bucukta", "bucuk")) if (near(t, v, if (v.length > 5) 2 else 1)) return v
        }
        if (previous in UNITS || counted) {
            if (nearAfter(t)) return "sonra"
            if (nearOnce(t)) return "once"
        }
        if (ABLATIVE.containsMatchIn(before) && t !in REAL) {
            if (nearOnce(t)) return "once"
            if (t.length >= 4 && near(t, "sonra", 1)) return "sonra"
        }
        if (previous in UNITS_EVERY && t in setOf("br", "biir", "bri", "bır")) return "bir"
        if (KALA_BEFORE.containsMatchIn(before)) {
            if (t.length in 3..6 && t[0] == 'k' && near(t, "kala", 2)) return "kala"
            if (t.length in 3..6 && t[0] == 'g' && near(t, "gece", 2)) return "gece"
        }
        if (t in REAL || t.length < 3) return null

        // Yalnızca uzun ve başka kelimeye benzemeyen sözler her yerde düzeltilir.
        LONG.filter {
            // Çoğul söz tekrar kurar; "sabahlama" ondan sayılmasın diye orada tek harf yeter.
            val plural = it.endsWith("ri")
            near(t, it, if (!plural && t.length >= 7 && it.length >= 8 && t[0] == it[0]) 2 else 1) && (!plural || 'r' in t.drop(4))
        }.let { found ->
            (found.singleOrNull() ?: found.filter { near(t, it, 1) }.singleOrNull())?.let { return it }
        }
        if (HALF_NEXT.containsMatchIn(next) || near(next, "saat", 1)) for (v in listOf("yarim", "ceyrek")) if (near(t, v, 1)) return v
        if (AFTER_TO.containsMatchIn(before) && near(t, "ceyrek", 1)) return "ceyrek"
        val clock = CLOCK_NEXT.containsMatchIn(after)
        val dayNumber = DAY_NUMBER.containsMatchIn(before)
        if (dayNumber) MONTHS.filter { near(t, it, 1) }.singleOrNull()?.let { return it }
        val opens = before.isBlank() || DAY_LEAD.containsMatchIn(before) || previous in OPENERS
        if (clock || (opens && t.length >= 4)) {
            val pool = if (clock) DAYS + PARTS else PARTS
            pool.filter { near(t, it, 1) && (clock || t.length >= it.length - 1) }.singleOrNull()?.let { return it }
        }
        return null
    }

    private fun nearAfter(t: String) = t.length in 3..6 && t[0] == 's' && t !in SONRA_NOT &&
        (near(t, "sonra", 1) && t !in REAL || t.all { it in "sonra" } && near(t, "sonra", 2))

    private fun nearOnce(t: String) = t.length in 3..5 && t !in REAL && (near(t, "once", 1) || t == "onve")

    /** Bilinen bir zaman sözü ya da onun ekli hali. */
    private fun known(t: String) = ALL.any { v ->
        t.startsWith(v) && (t.length == v.length || (if (v.last() in "aeiu") VOWEL_ENDING else CONSONANT_ENDING).matches(t.substring(v.length)))
    }

    /** En çok [max] harf hatası: eksik, fazla, değişmiş ya da yer değiştirmiş harf. */
    fun near(a: String, b: String, max: Int): Boolean {
        if (a.length < 2 || kotlin.math.abs(a.length - b.length) > max) return false
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) for (j in 0..b.length) d[i][j] = when {
            i == 0 -> j
            j == 0 -> i
            else -> {
                var x = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) x = minOf(x, d[i - 2][j - 2] + 1)
                x
            }
        }
        return d[a.length][b.length] <= max
    }

    private val WORD = Regex("[a-z]+")
    private const val L = "(?<![a-z0-9])"
    private const val R = "(?![a-z0-9])"
    private const val NUM = "\\d{1,3}|bir|iki|uc|dort|bes|alti|yedi|sekiz|dokuz|on|on\\s?bes|yirmi|otuz|kirk|elli"
    private val DAYS = listOf("pazartesi", "sali", "carsamba", "persembe", "cuma", "cumartesi", "pazar", "yarin", "bugun")
    private val MONTHS = listOf("ocak", "subat", "mart", "nisan", "mayis", "haziran", "temmuz", "agustos", "eylul", "ekim", "kasim", "aralik")
    private val PARTS = listOf("sabah", "oglen", "ogle", "ikindi", "aksam", "gece")
    private val LONG = listOf(
        "pazartesi", "carsamba", "persembe", "cumartesi", "haftaya", "birazdan", "pazartesileri", "carsambalari", "persembeleri", "cumartesileri",
        "sabahlari", "aksamlari", "geceleri", "ikindi", "aksamustu", "ogleden",
    )
    private val ALL = DAYS + MONTHS + PARTS + LONG + listOf("dakika", "dakka", "saat", "saatte", "dakikada", "sonra", "once", "yarim", "ceyrek", "bucuk", "bucukta", "hafta", "gun", "her", "bir", "kala")
    private val ALL_SET = ALL.toSet()
    private val COUNTS = setOf("yarim", "ceyrek", "bucuk", "bir", "iki", "uc", "dort", "bes", "alti", "yedi", "sekiz", "dokuz", "on", "onbes", "yirmi", "otuz", "kirk", "elli")
    private val COUNT_BEFORE = Regex("\\d\\s*$")
    private val ONES = setOf("bir", "bi", "br", "biir")
    private val UNITS = setOf("dakika", "dakka", "dk", "dak", "saat", "saniye", "gun", "hafta")
    private val UNITS_EVERY = setOf("saatte", "dakikada", "dkda", "dakkada")
    private val MINUTES = setOf("dkk", "dka", "dkika", "kd", "dks", "dakk", "dkkaa", "dakkaa", "dkka", "dakikka", "daikka", "dakiak", "dkia", "dakıka", "dakia", "daika")
    private val NOT_UNIT = setOf("daire", "dakik", "dana", "salata", "saksi", "sayfa", "santim", "sanat", "satir", "satis", "adet", "sise", "sayi")
    private val SONRA_NOT = setOf("soru", "sorun", "sonuc", "son", "sari", "soda", "sofra", "sonda", "sosa", "soyle", "sopa", "sonu", "sona", "sorar", "saat", "sar", "soran", "sorana", "sonar", "soner", "son", "sana", "sara")
    private val AFTER_UNIT = Regex("^\\s*(?:sonra|once)")
    private val ABLATIVE = Regex("[a-z0-9.]'?[dt][ae]n\\s+$")
    private val KALA_BEFORE = Regex("\\d'?\\s?(?:y?[iuae])\\s+(?:ceyrek|ceyrk|$NUM)\\s+$")
    private val AFTER_TO = Regex("\\d'?\\s?(?:y?[iuae])\\s+$")
    private val HALF_NEXT = Regex("^saat")
    /** Ardından saat ya da gün bölümü geliyor. */
    private val CLOCK_NEXT = Regex("^\\s*(?:gun[uan]*\\s+)?(?:saat\\s*)?(?:\\d|(?:sabah|oglen?|ikindi|aksam|gece|ogleden|on|dokuz|sekiz|yedi)$R)|^\\s+(?:gunu|gunleri)$R")
    private val DAY_NUMBER = Regex("(?:^|\\s)(?:[12]?\\d|3[01])\\s+$")
    private val DAY_LEAD = Regex("(?:pazartesi|sali|carsamba|persembe|cuma|cumartesi|pazar|yarin|bugun|her|haftaya|bu)\\s+$")
    private val OPENERS = setOf("her", "yarin", "bugun")
    private val VOWEL_ENDING = Regex("y[aeiu]|n[iu]n|[dt][ae](?:n|ki)?|ki|n[dt][ae]n?|l[ae]r[a-z]*|l[iu]k?|s[iu][a-z]*|m[a-z]{0,3}|s[iu]z|leyin|ustu|c[iu]")
    private val CONSONANT_ENDING = Regex("[aeiu]|[iu]n[a-z]{0,3}|[dt][ae](?:n|ki)?|ki|l[ae]r[a-z]*|l[iu][a-z]*|[iu]m[a-z]{0,3}|leyin|ustu|uzeri|c[iu]|s[iu]z|tan|ten")

    private const val EVERY = "(?:her+|hr|hre|he|hr)"
    /** Harf değil biçim hataları: "her gn", "hfta ici", "15 :30", "saat15.30", "1530da". */
    private val SHAPES: List<Pair<Regex, (MatchResult) -> String?>> = listOf(
        Regex("$L(?:$EVERY\\s?(?:gun+|gn|rgun|gunn)|he\\s+rgun|her\\s+gu)(?=\\d|$R)") to { "her gun" },
        Regex("$L$EVERY\\s?(ay(?:in+|n)?)(?=$R)") to { "her " + if (it.groupValues[1] == "ay") "ay" else "ayin" },
        Regex("$L$EVERY\\s?yi+l$R") to { "her yil" },
        Regex("$L(?:haf+ta+|hfta|hatfa|hafat|hafa|haft)\\s?(?:ic+i+|iic|iici|ic|içi)$R") to { "hafta ici" },
        Regex("$L(?:haf+ta+|hfta|hatfa|hafat|haft)\\s?(?:sonu+|snu|son|sonlri)$R") to { "hafta sonu" },
        Regex("$L(?:ob+u?r)\\s?(?:gun+|gn)$R") to { "obur gun" },
        Regex("$L(yarim+|ceyrek)\\s?saat\\s?(?=sonra|once)") to { it.groupValues[1].replace(Regex("m+$"), "m") + " saat " },
        Regex("$L(yarim|ceyrek)(?=saat)") to { it.value + " " },
        Regex("(\\d)\\s?(saat|dk|dakika)(?=(?:sonra|snra|once)$R)") to { "${it.groupValues[1]} ${it.groupValues[2]} " },
        Regex("(l[ae]r)i{2,}$R") to { it.groupValues[1] + "i" },
        Regex("(?:(?<=^)|(?<=\\d\\s))saate(?=\\s+bir$R)") to { "saatte" },
        Regex("(saatte|dakikada)(?=bir$R)") to { it.value + " " },
        Regex("$L(\\d{1,2})\\s+[.:]\\s*([0-5]\\d)(?!\\d)|$L(\\d{1,2})[.:]\\s+([0-5]\\d)(?!\\d)(?!\\s*(?:tl|lira|kat|no|nolu)$R)") to { m ->
            val (h, min) = m.groupValues.drop(1).filter { it.isNotEmpty() }
            if (h.toInt() > 23) null else "$h.$min"
        },
        Regex("$L([01]?\\d|2[0-3])[,;*]([0-5]\\d)(?![\\d.,])(?=(?:'?[dt][ae])?$R)(?!\\s*(?:tl|lira|kg|kilo|metre|cm|mm|m|litre|lt|gr|gram|puan|dolar|euro|derece|ortalama|yuzde|milyon|bin|inc)$R)") to {
            "${it.groupValues[1]}.${it.groupValues[2]}"
        },
        Regex("$L([01]\\d|2[0-3])([0-5][05])(?=\\s?'?[dt][ae]$R)") to { "${it.groupValues[1]}.${it.groupValues[2]}" },
        Regex("^([01]?\\d|2[0-3])[-/]([0-5][05])(?=\\s+[a-z]{3,})(?!\\s+(?:taksit|model|aras|yas|kisi|adet|sayfa|tarih|dakika|dk|saat|gun))") to { "${it.groupValues[1]}.${it.groupValues[2]}" },
        Regex("$L(?:sa+t|satt)(?=\\s?\\d{1,2}[.:]\\d{2})") to { "saat " },
        Regex("(?<=[a-z]{3})(?<!saat)(?=(?:[01]\\d|2[0-3])[.:][0-5]\\d(?!\\d))") to { null },
        Regex("([01]\\d|2[0-3])([.:])([0-5]\\d)(?!(?:d|t)[ae]ki)(?=[a-z]{4})") to { it.value + " " },
    )

    /** Zaman sözlerine bir harf uzaktaki gerçek kelimeler; sözlükten çıkarıldı (MIT, Harun Reşit Zafer). */
    private val REAL: Set<String> = (
            "pazaryeri pazarcisi pazarlama cumartesiler hazirlan hazirlik aksamki aksamci sabahci sabahlik gecikme " +
            "abalik abralik acalik adalik afralik afta agalik agralik akalik akcam akcamlari akika akim aksa aksaa aksai aksaim aksak " +
            "aksaklari aksal aksalari aksallari aksan aksanlari aksat aksatlari aksau aksaum aksim aksimlari aksum akvam akvamlari alalik " +
            "ali amalik analik apalik aracik araclik aradik araflik araklik aralim aralin arallik araluk aramlik aranlik araplik aratlik " +
            "arazlik arcalik ardalik arilik arin arkalik arklik arlik armalik arpalik arplik arsalik arslik art artlik aryalik arzlik " +
            "asali asalik asim asli asralik atalik ayalik ayarim ayarin ayis ayrim azalik azar azralik bagun bali baralik barim barin " +
            "basim bayis bcgun bekim biradan birakdan birazda biraztan bocuk bocukta bogun bonce bucak bucakta bucur bucurta budun bugu " +
            "bugur buguz bukuk bukukta bukun bulcuk bulcukta buluk bulukta bulun bungun buruk burukta burun butun buyuk buyukta buyun " +
            "buzcuk buzcukta buzuk buzukta buzun cak cali cama carim carin cart cayis cece ceceleri cekim cima coma cucuk cucukta cuda " +
            "cuha cuka cula cumba cumra cupa cura cusa cuval cuza dakik dakikda dakike dakiki dakikta dakiku dakikya dakita dali daralik " +
            "darim darin dart dekim donra dugun duma dunleri ece eceleri edim egece egeceleri egim egle egleden eglen ekeim ekgim ekil " +
            "ekip ekis ekoim elim elkim ence erim erkim esali esim fali farim farin fasim fekim fonce fugun gafta gali garim garin gebe " +
            "gebeleri gec gecce gecceleri gecde gecelik gecem gecen gecene geci gecleri gecme gecmeleri gecne gecte gecu gecye gede gele " +
            "gelecek gelen geme gence genceleri gene genleri gere geze goce goceleri gole goleden gonce gonleri guce guceleri gucleri " +
            "gucuk gucukta guleri gulleri guma gumleri gunberi guneleri gunlari gunlei gunleli gunleni gunler gunleru gunleyi gunuleri " +
            "gurleri gutleri guzleri habta hacta hadta hafda hafita hafna hafte hafya hahta hakta hali halta hamta hanta hapta haralik " +
            "harfta harim harin hart harta hartaya hasim hasta hastaya hata hataya hatta havta hayta haytaya hazar hazira hazirdan hazirin " +
            "hazirlan hazirtan hazirun hazta hece heceleri hekim hugun hunleri ibrazdan ikinci ikinda ikinde ikini ikinli ikinni ikinti " +
            "ikinyi ince insan iralik isali jonce kabim kacim kadim kahim kaim kakim kali kalim kamim kanim kapim karalik kargo karim " +
            "karin karsim kart kasaim kaseim kasem kasi kasif kasik kasil kasimpasa kasin kasip kasir kasis kasit kaskim kastim kasum " +
            "katim kavim kayim kayis kaysim kazim kece keceleri kekim kesim kim kirazdan kisan kisim klasim kmsim kocak konce kosim kubat " +
            "kucuk kucukta kuma kusim lafta lali lece leceleri lisan mafis mali malt mar mara mare mari marim marin marj mark marn mars " +
            "marti martin maru masim mat mavis mayin mece mert mucuk mucukta muma murt mutfak naat nafta naftaya nali naralik narim narin " +
            "nasim nazar nihan nisa nisaa nisai nisain nisap nisau nisaun nisdan nisin nistan nisun nisyan oca ocal occe oce odak oge " +
            "ogeden ogee ogele ogeleden ogla ogladen oglan oglena oglu ogluden oglun ogren ogule ogunleri okce olce ole oleden olen onca " +
            "onceki oncu onle onleden onlen onse orak oralik osali oyak oyle oyleden ozak ozce ozle ozleden ozlen pafta paftaya pali " +
            "paralik pasim pece peceleri pekim pisan puma rafta rakika rece receleri ruma runleri saad saat saatci saba sabaa sabahat " +
            "sabai sabalari saban sabanlari sabi sabih sabihlari sabuh sabuhlari saci sacli sadi sadli safi safli saft safta sagi sagli " +
            "sahi sahli sakat saki sakli sal sala salah salahlari salai salat salci sale salei salep salgi salli salni salsi salt salti " +
            "salu salyi sami samli sanat sani sanli sapi sapli saralik sarat sari sarim sarin sarli sart sasi sasim sasli sat sata sati " +
            "satli savat savi savli sayi sayis sayli sazi sazli sebat sece sekim seli seyrek siali sili sirazdan sofra sokak sokra soli " +
            "sona sonaa sonar sonara sonca sonda sonea sonera sonla sonna sonraki sonta sonya sora stat suali subay subut sucuk sucukta " +
            "sulat suma sunleri surat susat suvat taat tafta taftaya tali taralik tarim tarin tart tasim tekim tugun tuma tunleri ucak " +
            "ucma ucuk ucukta ucuma ugun ugunleri uma unce usali uyarim uyarin vaat vali varim varin yadim yadin yafta yaftaya yagim yagin " +
            "yagrin yakim yakin yali yalim yalin yanim yanin yapim yapin yaraim yaralik yaran yarar yardim yaren yari yarik yaril yarip " +
            "yaris yarkin yarni yarum yasim yasin yatim yatin yayim yayin yayis yazar yazim yazin yekim yerim yerin yirim yirin yonce " +
            "yorim yorin yuma yunleri zaralik zarim zarin zeyrek zisan zuma"
        ).split(" ").filter { it.isNotEmpty() }.toSet()
}
