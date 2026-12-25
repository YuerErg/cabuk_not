package com.yuererg.cabuknot.core

/**
 * Nasıl hatırlatılacağı: "bebek uyuyor çalma, ekrana düşsün yeter" tek bildirim, "bildirim yetmez alarm çalsın" alarm ister.
 *
 * Cümle, tanınan parçalara ayrılır; yan yana duran parçalar bir bütündür ve birlikte nottan çıkar. "Telefonu sessize al" gibi
 * işin kendisi olan sözler parça sayılmaz. İkisi birden geçiyorsa alarm kazanır: çalmayan alarm, fazladan çalandan kötüdür.
 */
internal object Manner {
    /** @param rest Sözün çıkarıldığı cümle. */
    class Asked(val silent: Boolean, val rest: String)

    private enum class Part { LOUD, QUIET, PLACE, WAY, TELL, FILL }
    private class Chunk(val part: Part, val range: IntRange)

    fun find(text: String): Asked? {
        val f = fold(text)
        if (!HINT.containsMatchIn(f)) return null
        val starts = WORD.findAll(f).map { it.range.first }.toList()
        val chunks = ArrayList<Chunk>()
        var from = 0
        for (at in starts) {
            if (at < from || (f.startsWith("bir ", at) && EACH.containsMatchIn(f.substring(0, at)))) continue
            // En uzun parça kazanır: "sessiz olmasın", "sessiz"den önce gelir.
            val best = PARTS.mapNotNull { (part, pattern) -> pattern.matchAt(f, at)?.let { Chunk(part, it.range) } }.maxByOrNull { it.range.last } ?: continue
            chunks += if (best.part == Part.QUIET && UNDONE.containsMatchIn(f.substring(best.range))) Chunk(Part.WAY, best.range)
                // "müşteriye bildirim gönder" iştir; "15.00te bildirim gönder" istektir.
                else if (best.part == Part.QUIET && WEAK.matches(f.substring(best.range)) && !free(f, at, chunks)) continue
                else best
            from = best.range.last + 1
        }
        val runs = ArrayList<MutableList<Chunk>>()
        for (c in chunks) {
            val last = runs.lastOrNull()
            if (last != null && f.substring(last.last().range.last + 1, c.range.first).all { it in " ,.;-" }) last += c else runs += mutableListOf(c)
        }
        val real = runs.filter { run ->
            val parts = run.map { it.part }
            Part.LOUD in parts || Part.QUIET in parts || run.any { it.part == Part.WAY && LATER.containsMatchIn(f.substring(it.range.last + 1)) && free(f, it.range.first, emptyList()) } || (Part.WAY in parts && Part.PLACE in parts) || (Part.WAY in parts && Part.TELL in parts)
        }
        if (real.isEmpty()) return ALONE.find(f)?.let { Asked(true, tidy(text.removeRange(it.range))) }
        val loud = real.any { run -> run.any { it.part == Part.LOUD } }
        val wakes = real.any { run -> run.any { WAKE.containsMatchIn(f.substring(it.range)) } }
        var rest = text
        for ((i, run) in real.withIndex().reversed()) {
            // Yerine yalnızca bir "hatırlat" kalır; "8'de" gibi saatler onunla tanınır, sonra nottan o da çıkar.
            rest = rest.replaceRange(run.first().range.first..run.last().range.last, if (i > 0) "" else if (wakes) "uyandır" else "hatırlat")
        }
        return Asked(!loud, tidy(rest))
    }

    /** Söz cümlenin başında, bir saatten ya da başka bir istekten hemen sonra mı geliyor? */
    private fun free(f: String, at: Int, chunks: List<Chunk>): Boolean {
        val before = f.substring(0, at).trimEnd(' ', ',')
        if (before.isEmpty() || (chunks.isNotEmpty() && chunks.last().range.last == before.length - 1)) return true
        val word = before.substringAfterLast(' ')
        return word.any { it.isDigit() } || word in TIMES || TIME_END.containsMatchIn(word)
    }

    /** "8de sessizce ilacımı hatırlat": söz saatin yanında, istek sonda. */
    private val LATER by lazy { Regex("\\s$TELLS(?:\\s+(?:beni|bana|lutfen))?\\s*[.!]*$|\\s(?:de|soyle)\\s*[.!]*$") }
    /** "saatte bir titreşim at": "bir" tekrarındır. */
    private val EACH = Regex("(?:saatte|dakikada|dkda|dk'?\\s?da|gunde|haftada|ayda|yilda)\\s+$")
    private val TIMES = "yarin bugun sabah aksam gece oglen ogle ikindi gunu gun ici sonu sonra once saatte dakikada bir kala gece gibi kadar itibaren her haftaya de da te ta".split(" ").toSet()
    private val TIME_END = Regex("(?:bir|iki|uc|dort|bes|alti|yedi|sekiz|dokuz|on|yirmi|otuz|kirk|elli|bucuk|ceyrek|kirk)'?(?:t?d?[ae])$|(?:sabahi|aksami|gecesi)$")
    /** Tek başına zayıf söz: önünde başka bir ad varsa o adın işidir. */
    private val WEAK by lazy { Regex("$NOTE\\s+(?:gonder|at|yolla|ver|birak|koy|cikar)|sessizden|(?:cal|ot|caldir|ottur)$NOT|(?:not|yazi|isaret|uyari|banner|mesaj)\\s+(?:dussun|gelsin|dus|birak|ver|cikar|at)") }
    /** "ses çıkarmadan kapıyı kapat": işin nasıl yapılacağı; "ses çıkarmadan hatırlat" ise istektir. */
    private val UNDONE = Regex("(?:mad[ae]n|med[ae]n)$")

    private fun tidy(s: String) = s.replace(Regex("\\s+"), " ").trim(' ', ',', ';', '-')

    private const val R = "(?![a-z0-9])"
    private val WORD = Regex("[a-z0-9']+")
    private const val QUIETLY = "(?:s+es+i?z)"
    private const val NOTE = "(?:bildi?ri?m)"
    private const val SCREEN = "(?:ekra?na|ekranda|ekrandan|yukarida|yukaridan|ustten|ustte)"
    private const val SMALL = "(?:sad[ea]?ce|sadc[ae]|yalniz(?:ca)?|sirf|tek|sade|kuru|ufak|kucuk|hafif|basit|kibar|minik|bir|tane|tek\\s+seferlik|$QUIETLY|zilsiz|gurultusuz|ust)"
    private const val SEND = "(?:gonder(?:sin)?|at(?:sin)?|yolla(?:sin)?|birak(?:sin)?|dus(?:sun|ur|ursun)?|gelsin|olsun|aksin|cik(?:sin|ar|arsin)?|ver(?:sin)?|koy(?:sun)?|kalsin|dursun|gorunsun|gozuksun|goster(?:sin)?|yansin|yeter(?:li)?)"
    /** Olumsuz emir: "çalma", "çalmasın", "çalmadan" */
    private const val NOT = "(?:(?:ma|me)(?:s[iu]?n|d[ae]n|y[ae]r[ae]k)?)"
    private const val TELLS = "(?:uyar(?:sin|iver)?|ikaz\\s+et|animsat|hati?rlat(?:ma|sin|iver|irsin)?|hatrlat|bildir(?:sin)?|haber\\s+(?:ver|et)(?:sin)?|bilgilendir|durt)"
    private const val LOUDER = "(?:cal(?:s[iu]n|ip)?|ots[iu]n|ot(?:t[iu]r)?|caldir|uyar|uyandir|hatirlat|cinlasin)"

    /** Saymaya değer bir söz yoksa cümle hiç bölünmez. */
    private val HINT = Regex(
        "s+es+i?z|bildi?ri?m|titre|titres|ekra?n|yeter|calma|otme|caldir|cals|\\scal$R|\\sotsun|ottur|sesli|sesle|sesini|sesi$R|\\sses\\s|\\szil\\s|zilsiz|melodi|muziksiz|gurultu|" +
            "durt|alarmsiz|yetin|notla|yalniz|mute|silent|yazi|fisil|bagir|vizil|goreyim|gorsem|usul|kibar|sinsi|gibi|gorunsun|ustte|yukari|kimse|caktir|gizli|gizlice|usulca|haber|duyma|duyul|inletme|kaldirmadan|dikkat\\s+cek|goze\\s+batma|ortami|\\s(?:cit|citini|tik|bip|dit)\\s|\\ssese\\s|uyandir|belli\\s+etme|goz\\s+kirp|isaret|banner|pop|uyari|alarm|bagir|cinlat|dit\\s+bile|\\sses(?:siz)?|^ses|^dit|^zil|inlet|zirildama|ciyakla|bangir|rahatsiz|gumbur"
    )
    private val WAKE = Regex("uyandir$R")

    private val LOUD = listOf(
        "$QUIETLY\\s+(?:olmas[iu]?n|olma|istemiyorum|istemem|yapma|birakma|kalma(?:sin)?|dusmesin|gecmesin|degil|uyarma)",
        "$QUIETLY\\s+(?:hatirlatma|uyari|bildirim)\\s+(?:degil|istemiyorum|istemem|olmasin)",
        "sessize\\s+(?:dusmesin|alma|cekme)", "$QUIETLY\\s+modda\\s+(?:birakma|kalma|olmasin)",
        "(?:$SMALL\\s+)*$NOTE(?:le|i|e)?\\s+(?:kesinlikle\\s+)?(?:yetmez|yetmiyor|yetersiz|kesmez|olmaz|olmuyor|degil|atma|gonderme|verme|yollama|olmasin|istemiyorum|istemem|gecistirme|gecme|ugrastirma|(?:atip|yollayip|gonderip)\\s+(?:birakma|gecme))",
        "(?:yuksek|son|tam|acik|guclu\\s+bir|guclu)\\s+ses(?:le)?\\s+(?:alarm\\s+)?$LOUDER", "(?:sesle|sesli(?:\\s+(?:olarak|bir))?|ses(?:i)?\\s+acik|melodisiyle)\\s+$LOUDER",
        "$QUIETLY\\s+(?:falan|filan)\\s+olmasin",
        "sesli(?:\\s+bir)?\\s+(?:alarm|uyari)(?:\\s+(?:kur|caldir|ver|cal|calsin|olsun))?",
        "(?:bagira\\s+bagira)\\s+uyar", "(?:bangir\\s+bangir|gumbur\\s+gumbur|ciyak\\s+ciyak|zir\\s+zir|bagira\\s+bagira|cinlata\\s+cinlata)\\s+(?:alarm\\s+)?(?:$LOUDER|kur)",
        "(?:(?:gercek|direkt|bildigin|normal|guclu\\s+bir|mutlaka)\\s+)*alarm(?:i|la)?\\s+(?:sesiyle\\s+)?(?:$LOUDER|olsun|haber\\s+ver)", "alarm\\s+sesiyle\\s+$LOUDER",
        "zil\\s+(?:cals[iu]n|caldir|cal)", "(?:guclu\\s+)?zil\\s+sesiyle\\s+$LOUDER", "telefonu?\\s+(?:ottur|caldir|bagirt)", "caldir\\s+telefonu",
        "(?:duyacagim\\s+sekilde|duyulacak\\s+kadar(?:\\s+yuksek)?|uyandiracak\\s+kadar(?:\\s+sesli)?|ortaligi\\s+inleterek)\\s+$LOUDER",
        "ses(?:i|ini)\\s+sonuna\\s+kadar\\s+ac(?:\\s+$LOUDER)?", "sonuna\\s+kadar\\s+ac\\s+sesi(?:\\s+$LOUDER)?", "kulaklari(?:mi)?\\s+cinlatsin",
        "calip\\s+dursun", "(?:mutlaka|kesin(?:likle)?)\\s+$LOUDER", "caldir", "cinlasin(?:\\s+telefon)?", "yuksek\\s+$LOUDER",
    )
    private val QUIET = listOf(
        "alarmsiz\\s+$TELLS", "cal(?:may|dirmay)an\\s+(?:bir\\s+)?(?:hatirlatma|hatirlatici|alarm)(?:\\s+kur)?", "(?:telefon(?:u|umu)?\\s+)(?:ottur|caldir|bagirt)meden", "(?:caldir|ottur)m[ae]d[ae]n\\s+soyle",
        "(?:$SMALL\\s+)*yazili\\s+(?:uyari|not|mesaj)(?:\\s+(?:$SEND|yolla|ver))?", "rahatsiz\\s+etmeyecek\\s+sekilde(?:\\s+$TELLS)?", "$NOTE(?:le)?\\s+yetin", "(?:not|yazi)(?:la|yla)\\s+(?:dursun|kalsin|yetin)", "(?:$SMALL\\s+)+${NOTE}le",
        "$QUIETLY(?=\\s+[a-z]+\\s+hatirlatmasi$R)", "$QUIETLY(?:ce)?\\s+(?:bi\\s+|bir\\s+)?(?:hatirlatici|hatirlatma|animsat)", "alarm(?:la)?\\s+degil\\s+(?:sadece\\s+)?(?:$NOTE|titresim|yazi)(?:\\s+(?:istiyorum|isterim|olsun|gelsin|gonder))?",
        "$NOTE\\s+(?:kafi|istiyorum|isterim|yeterli|kadar[iu]\\s+yeter)", "(?:mute|silent)\\s+(?:olsun|modda|$TELLS)", "sessizden(?:\\s+(?:olsun|$TELLS))?", "$QUIETLY(?:ce)?\\s+soyle(?=\\s)", "(?:sesli|alarmli)\\s+degil(?:\\s+(?:yazili|yaziyla|$NOTE(?:le)?))?(?:\\s+$TELLS)?", "yazi(?:yla|li)\\s+$TELLS",
        "(?:hoparlorden\\s+)?ses(?:ler)?\\s+(?:gelme(?:sin|den)|kapali(?:\\s+olsun)?)(?:\\s+(?:yine\\s+de|ama))*", "(?:alarm|zil|bildirim)\\s+sesi\\s+(?:olmadan|olmasin|istemiyorum|istemem)", "(?:hic\\s+)?ses\\s+etme(?:den|yerek)?", "(?:melodi|zil|ses|muzik)\\s+(?:falan\\s+|filan\\s+)?(?:istemem|istemiyorum)",
        "(?:bana\\s+)?fisilda(?:yiver)?", "(?:vizildama|bagirma|gurultu\\s+yapma)(?:dan)?", "durtmen\\s+yeter(?:li)?", "(?:ekranda\\s+)?gor(?:sem|eyim)\\s+yeter", "ekranda\\s+goreyim", "sunu\\s+goster",
        "(?:kimse|etraf|baskasi|kimseler)\\s+(?:duymasin|anlamasin|uyanmasin|fark\\s+etmesin)",
        "$QUIETLY(?:ce)?\\s+(?:bir\\s+)?(?:(?:modda|sekilde|olarak|sedasiz)\\s+)?(?:$TELLS|kal(?:ip)?|dussun|gelsin|olsun|not\\s+dus|mesaj\\s+gibi\\s+gelsin|alarm(?:\\s+(?:kur|olsun))?|uyari(?:\\s+$SEND)?)",
        "$QUIETLY\\s+(?:sedasiz|modda|ortamdayim)", "$QUIETLY\\s+hatirlatma(?:\\s+(?:kur|koy|ekle|ayarla|at|yap|olsun))?", "$TELLS\\s+$QUIETLY(?:ce|\\s+olsun)?",
        "$QUIETLY(?:ce)?(?=\\s+(?:bir\\s+)?(?:$SCREEN|$NOTE|not\\s+dus))", "telefon(?:u)?\\s+$QUIETLY(?:de)?\\s+kalsin",
        "(?:ses\\s+seda|ses|sesi|sesini|zil|zili|zil\\s+sesi|alarm|alarmi|alarma|telefon|telefonu|bip|cit|citini|tik|pit|dit|t[iu]k|gurultu|melodi)\\s+(?:bile\\s+)?(?:hic\\s+)?" +
            "(?:cikar$NOT|cik$NOT|cal$NOT|caldir$NOT|ol$NOT|yap$NOT|ac$NOT(?!\\s+(?:tus|kablo|dugme|ozelli|ayar))|ver$NOT|et$NOT|kur$NOT|ot$NOT|ottur$NOT|bagirt$NOT|duyur$NOT|de$NOT)(?:\\s+telefon)?",
        "ses\\s+(?:yok|kisik\\s+bile\\s+olmasin)", "(?:sese|alarma|zile)\\s+gerek\\s+yok",
        "sesi(?:ni)?\\s+(?:kes(?:ip)?|kis(?:in|ip)?|kapat(?:ip)?|kapali\\s+olsun)(?:\\s+ama)?(?=\\s+(?:$TELLS|ama|haber|ilac[iu]\\s+unutma))", "sesi\\s+kapali\\s+olsun", "sesini\\s+kes\\s+ama",
        "(?:sesli|sesle)\\s+(?:olmasin|uyarma|calma(?:sin)?|istemiyorum|alarm\\s+istemiyorum)",
        "(?:fisiltiyla\\s+(?:bile\\s+)?)?(?:zir\\s+zir\\s+)?(?:cal|ot|caldir|ottur|bagirt|zirilda|ciyakla|bangirda)$NOT(?!\\s+(?:liste|sira|saat|aleti|tarzi))(?:\\s+telefonu?(?=\\s+(?:$SCREEN|sadece|sessiz))|\\s+telefon$R)?",
        "calip\\s+durmasin", "kulak\\s+tirmalamasin", "ortaligi\\s+(?:inletme(?:den|sin)?|ayaga\\s+kaldirma(?:dan|sin)?)", "(?:uyuyanlari|kimseyi|bebegi|cocugu)\\s+(?:uyandirma(?:dan)?|rahatsiz\\s+etme(?:den)?)",
        "(?:alarmi?|telefonu)\\s+(?:caldirma|calistirma|otturme|bagirtma)",
        "(?:$SMALL\\s+)*$NOTE(?:le|i|e|den|\\s+olarak|\\s+ile|\\s+seklinde)?\\s+(?:(?:cubuguna|kutusuna|balonu(?:nu)?|baloncugu(?:nu)?|isigi|karti)\\s+)?(?:$SEND|$TELLS|durt|gecistir)(?:\\s+$SEND)?",
        "(?:$SMALL\\s+)+$NOTE(?:\\s+(?:le|olarak))?", "$NOTE(?:le|\\s+olarak|\\s+ile|\\s+seklinde)(?!\\s+ilgili)(?=\\s+(?:$SCREEN|ama)|\\s*$)", "(?:$SMALL\\s+)*$NOTE\\s+dustugunu\\s+goreyim", "(?:tepsiye|panele|cubuga)\\s+$NOTE\\s+$SEND",
        "ekran\\s+(?:uyansin|yansin|bildirimi)", "ekranda\\s+yakip\\s+sonsun",
        "(?:(?:sadece|yalnizca)\\s+)?(?:kilit\\s+)?$SCREEN\\s+(?:hafifce\\s+)?(?:(?:bir|ufak|tek|kucuk|kisa)\\s+)*(?:(?:yazi|yaziyla|not|satir|mesaj|$NOTE|bildir)\\s+)?(?:$SEND|bildir|belirsin|yaz(?:sin)?|haber\\s+ver|uyar)(?:\\s+(?:yeter(?:li)?|dussun))?",
        "ekrana\\s+dusen\\s+$NOTE\\s+olsun", "(?:sadece\\s+|yalnizca\\s+)(?:bildir(?:sin)?|bilgilendir|yazsin|uyari\\s+(?:ver|at)|haber\\s+(?:ucur|ver|et))",
        "(?:(?:sadece|hafif|hafifce|bir\\s+kere|cebimde|tek)\\s+)*(?:bir\\s+)?titre(?:sin|t|tsin|tip\\s+birak)",
        "(?:(?:sadece|hafif|bir|tek)\\s+)*titresi?m(?:le)?\\s+(?:at|ver|yeter|olsun|gelsin|$TELLS)", "vizlasin(?:\\s+yeter)?",
        "(?:mesaj|sms|whatsapp)(?:\\s+gelmis)?\\s+gibi\\s+(?:gelsin|dussun|uyar|dus|gorunsun)", "pop\\s?up\\s+(?:cikar|cik|ciksin|gelsin)", "(?:banner|not|uyari|yazi|isaret)\\s+(?:dussun|gelsin)(?:\\s+yeter)?",
        "(?:ufak\\s+bir\\s+|bir\\s+)?uyari(?:\\s+karti)?\\s+(?:cikar|birak|dussun|gelsin)", "goz\\s+kirp(?:\\s+yeter)?", "isaret\\s+ver(?:\\s+yeter)?", "(?:sadece\\s+)?haber\\s+ucur",
        "(?:hafifce|hafif|usulca|beni)\\s+(?:durt(?:me\\s+yap)?|titresin)(?:\\s+beni)?", "durt(?:\\s+beni)?\\s+yeter", "(?:zilsiz|melodisiz|muziksiz|gurultusuz|sessizce)\\s+(?:$TELLS|$NOTE(?:\\s+$SEND)?)",
        "belli\\s+etme", "caktirma", "(?:bir\\s+|ufak\\s+)*not\\s+(?:dus|birak)", "(?:pit|tek\\s+tik)(?:\\s+diye)?(?=\\s+(?:bir\\s+)?$NOTE)", "gostersin\\s+yeter", "belirsin\\s+yeter", "yazsin\\s+yeter",
    )
    /** Neden sessiz istendiği; ancak sessizlik istenmişse nottan çıkar. */
    private val PLACE = listOf(
        "toplanti\\s+odasindayim", "(?:toplanti|ders|sinif|kutuphane|sinema(?:\\s+salonu)?|sinema\\s+salonun|tiyatro|hastane|muayene|sunum|ofis|mesai|yemek|cenaze|cami|seminer)n?(?:da|de|ta|te)(?:yim|\\s+olacagim|\\s+olurum)(?:\\s+ama(?:\\s+yine\\s+de)?)?",
        "sinemadan\\s+cikmis\\s+olacagim\\s+ama\\s+yine\\s+de", "(?:toplanti|misafir|uyuyan|sinav|ders)\\s+var", "toplanti\\s+(?:sirasinda|bitene\\s+kadar)", "ders\\s+(?:baslamis\\s+olacak|basliyor\\s+olacak)",
        "(?:evde\\s+)?(?:bebek|cocuk|cocuklar|esim|kocam|karim|annem|oda\\s+arkadasim|herkes)\\s+(?:yeni\\s+)?(?:uyuyor|uyudu|uyuyacak)(?:\\s+olacak)?", "evde\\s+uyuyan\\s+var",
        "ofis(?:te)?\\s+(?:cok\\s+)?$QUIETLY(?:lik)?(?:\\s+olacak)?", "ofiste\\s+herkes\\s+calisiyor", "yan\\s+taraf\\s+kalabalik", "televizyon\\s+acik\\s+ama", "gece\\s+(?:sessizliginde|vakti)", "(?:patronun|mudurun|hocanin)\\s+yanindayim",
        "uyuyakalirim", "duymam\\s+lazim", "duymazsam\\s+olmaz", "sesini\\s+duyayim", "(?:gozden\\s+)?kacmasin", "(?:sakin\\s+)?(?:unutmayayim|kacirmayayim)(?=\\s)",
    )
    /** "usulca", "kimseye çaktırmadan": yanında "uyar", "hatırlat" yoksa işin nasıl yapılacağını anlatır. */
    private val WAYS = listOf(
        "usul\\s+usul", "usuldan", "sinsice", "kibarca(?:\\s+ve\\s+$QUIETLY(?:ce)?)?", "titresimsiz", "alttan\\s+alttan", "usulca", "gizlice", "gizli\\s+gizli", "gizliden", "caktirmadan", "hafifce", "$QUIETLY(?:ce)?", "zilsiz", "gurultusuz", "ses\\s+olmadan",
        "(?:hic\\s+)?(?:kimse|kimsenin|kimseye|kimseyi|baskasi|etraf|ortami)\\s+(?:duymadan|duymasin|anlamasin|uyanmasin|fark\\s+etmeden|rahatsiz\\s+etmeden|caktirmadan|bozmadan)", "rahatsiz\\s+etmeden", "ortami\\s+bozmadan", "goze\\s+batmadan", "dikkat\\s+cekmeden",
    )
    private val TELL = listOf(TELLS)
    private val FILL = listOf("sadece", "yalnizca", "sakin", "hic", "kesinlikle", "ama", "yeter(?:li)?", "tamamen", "mutlaka", "olsun", "yine\\s+de", "de(?=\\s*$)", "sadece\\s+yaz(?:sin)?", "tek", "beni", "asla", "dussun", "gelsin", "ekranda\\s+dursun", "birak")

    private val PARTS = listOf(Part.LOUD to LOUD, Part.QUIET to QUIET, Part.PLACE to PLACE, Part.WAY to WAYS, Part.TELL to TELL, Part.FILL to FILL)
        .flatMap { (part, all) -> all.map { part to Regex("(?:$it)$R") } }

    /** Tek başına "sessiz": yalnızca başta zamandan önce ya da en sonda. "telefon sessiz" ayrı bir iştir. */
    private val ALONE = Regex(
        "(?<=saatte\\sbir\\s)$QUIETLY(?:ce)?(?=\\s)|^$QUIETLY(?:ce)?(?=\\s+(?:\\d|saat\\s|yarin|bugun|her\\s|sabah|ogle|aksam|gece\\s))|" +
            "(?<!telefon)(?<!telefonu)(?<!telefonlar)(?<!ortam)(?<!cok)(?<!oda)(?<!mod)(?<!modu)[\\s,]+$QUIETLY(?:ce)?(?:\\s+(?:olsun|kalsin))?\\s*[.!]*$"
    )
}
