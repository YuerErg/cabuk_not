package com.yuererg.cabuknot.core

/**
 * Başında "fikir" yazmayan önerileri tanır. Bir işin yanlışlıkla Fikirler'e gitmesi gözden kaçar,
 * bir fikrin Yapılacaklar'da durması kaçmaz; bu yüzden emin olunmayan her cümle iş sayılır.
 */
internal object Ideas {
    fun like(f: String): Boolean {
        if (NEVER.containsMatchIn(f)) return false
        if (SURE.any { it.containsMatchIn(f) }) return true
        return !task(f) && (LIKELY.any { it.containsMatchIn(f) } || MARKED.any { it.containsMatchIn(f) } || TOLD.any { it.containsMatchIn(f) } || thing(f))
    }

    /** Kuruluşu fikre benziyor ama kesin değil; "Yapılacak yap" önerilir. */
    fun unsure(f: String) = SURE.none { it.containsMatchIn(f) } && MARKED.none { it.containsMatchIn(f) } && TOLD.none { it.containsMatchIn(f) } && !thing(f)

    /** Sonunda buyruk, söz verme ya da eksik bildirme var: yapılacak bir iş. */
    fun task(f: String) = TASK_END.containsMatchIn(f) || PROMISE.containsMatchIn(f) || ORDER.containsMatchIn(f)

    /**
     * İçinde saat geçse de bir ürünü anlatan söz: "her akşam 20.00de ekranı siyah beyaza çeviren uyku eklentisi".
     * Belli bir güne yazılmış ise ("yarın", "cuma 15.00") plan sayılır.
     */
    fun invention(f: String): Boolean {
        if (ONE_DAY.containsMatchIn(f) || task(f) || PLANS.containsMatchIn(f)) return false
        val does = DOES.findAll(f).lastOrNull()
        // Ürünü niteleyen söz sona yakın olur; "yemekten sonra verelim 28 tabletlik kutu" bir ürün anlatmaz.
        return (does != null && WORDS.findAll(f.substring(does.range.last + 1)).count() <= 6 && PRODUCT.containsMatchIn(f)) || NAMED.containsMatchIn(f)
    }

    /** "kısa film: ...", "bir saksı düşün ...", "karakterimiz ...": içinde saat geçse de anlatılan bir fikirdir. */
    fun story(f: String): Boolean = STORY.any { it.containsMatchIn(f) } && !TASK_END.containsMatchIn(f) && !PAST.containsMatchIn(f)
    private val PAST = Regex("(?:[dt][iu]|m[iu]s|var)(?<!komedi)$END")

    private fun thing(f: String) = WORDS.findAll(f).count() >= 4 && DOES.containsMatchIn(f) && (PRODUCT.containsMatchIn(f) || (',' in f && PRODUCT.containsMatchIn(f.substringBefore(','))))

    private const val L = "(?<![a-z0-9])"
    private const val R = "(?![a-z0-9])"
    private const val END = "(?:\\s+artik)?\\s*[.!?]*$"

    private const val WORK = "(?:uygulama|kisa\\s+film|film|cizgi\\s+film|animasyon|oyun|sergi|podcast|roman|hikaye|oyku|dizi|site|kafe|girisim|kitap|video|senaryo|yarisma|etkinlik|urun|robot|eklenti|dergi|kanal)"
    private val STORY = listOf(
        Regex("^(?:bi\\s+|bir\\s+|kisa\\s+)?$WORK(?:\\s+olsun)?\\s*:\\s*(?:\\S+\\s+){4,}\\S+"),
        Regex("^(?:hikaye(?:de|nin)|romanda|oyunda|filmde|romanin\\s+kahramani|filmin\\s+kahramani|karakterimiz|bas\\s+karakter)$R(?:.*[iu]yor|(?:\\s+\\S+){5,})"),
        Regex("$L(?:guzel|iyi|harika)\\s+(?:urun|proje|film|oyun)\\s+olur$END|$L[a-z]+[iu]labilir\\s+aslinda$R"),
        Regex("$L(?:boyle\\s+bir|[a-z]+[ae]n\\s+(?:bir|bi))\\s+(?:uygulama|sey|site|alet|sistem|cihaz)\\s+(?:lazim|olsa|olmali|yapilsa)"),
        Regex("$L(?!\\S*[aeiu]rs[ae]$R)[a-z]{3,}s[ae]\\s+(?:cok\\s+)?(?:fena\\s+olmazdi|ne\\s+guzel\\s+olur(?:du)?)$END"), Regex("^bir\\s+$WORK\\s*,\\s*(?:\\S+\\s+){4,}"),
        Regex("^bir\\s+(?:\\S+\\s+){1,2}dusun(?:un)?\\s*,"),
        Regex("${L}diye\\s+bir\\s+(?:$WORK|marka|dukkan|kulup)$R"),
        Regex(",\\s*ad[iu]\\s+(?:da\\s+)?(?:\\S+\\s+){1,4}olsun$END"),
        Regex("^(?:her\\s+(?:gece|aksam|sabah|gun)\\s+)?(?:saat\\s+)?(?:\\S+\\s+){1,8}bir\\s+(?:kafe|otel|kutuphane|sinema|restoran|lokanta|kitapci|muze|park|tiyatro|dukkan)(?:\\s+kati)?(?:\\s*,.*)?$END"),
    )

    /** Cümlenin kuruluşu tek başına yeter. */
    private val SURE = listOf(
        // "uygulama fikri: ...", "video konusu: ...", "hayalim: ...", "icat: ..."
        Regex("^(?:[a-z]+\\s+){0,2}(?:fikri|fikir|konusu|konsepti|sozu|yazisi)\\s*:"),
        Regex("^(?:icat|bulus|hayalim|hayal|oneri|proje|senaryo|aklima\\s+geldi|aklimda|soyle\\s+bir\\s+sey(?:\\s+dusundum)?)\\s*:"),
        Regex("$L(?:iyi|guzel|fena|harika|super|mantikli|dahiyane|muhtesem|hos|parlak)\\s+(?:bir\\s+)?fikir(?:\\s+(?:degil|olur|olabilir|bence|aslinda|gibi|sanki))*$END"),
        Regex("$L(?:fikri|tasarimi|projesi)\\s+(?:cok\\s+)?(?:guzel|iyi|harika|mantikli|hos|super)(?:\\s+(?:aslinda|bence|olur))*$END"),
        Regex("$L(?:soyle\\s+)?bir\\s+(?:fikrim\\s+var|fikir\\s+geldi)$R|^(?:guzel\\s+|iyi\\s+)?fikrim\\s+var$R|aklima\\s+(?:soyle\\s+)?(?:bir\\s+)?(?:fikir|sey)\\s+geldi$R"),
        // "neden kimse ... yapmıyor", "niye hala ... yok"
        Regex("^(?:neden|niye|nicin)\\s+(?:hala\\s+|hic\\s+)?kimse$R.*m[iu]yor(?:\\s+(?:ki|anlamiyorum|acaba))*$END"),
        Regex("^(?:neden|niye|nicin)\\s+(?:hala|hic)\\s+.*$L(?:yok|yapilmiyor|yapilmamis)(?:\\s+(?:ki|acaba))*$END"),
        // "kediler konuşsaydı", "ya ... dönseydi"
        Regex("^ya\\s+(?:\\S+\\s+){2,}\\S+s[ae]yd[iu]$END"),
        Regex("$L[a-z]+(?:ss|s)[ae]yd[iu]\\s+(?:\\S+\\s+)*?(?:hangi|ilk|en\\s+cok|ne|nasil|acaba|kim)$R"),
        Regex("^dusunsene$R"),
        Regex("^acaba\\s+.*$L(?:mumkun|olur|tutar|yapilir|ise\\s+yarar)\\s+m[iu]$R"),
        Regex("$L(?:kucuk|yeni|bir)\\s.*$L[a-z]+s[ae]k\\s+(?:tutar|olur|is\\s+yapar)\\s+m[iu]$END"),
        Regex("$L(?:tutar|is\\s+yapar|cok\\s+satar)\\s+(?:bence|aslinda|galiba)$END"),
        Regex("^keske\\s+.*(?:ls[ae](?:ler|lar|)|ilse|ulsa|olsa(?:lar)?)$END"),
        Regex("$L[a-z]+(?:ls[ae]|olsa|kurulsa|acilsa)\\s+(?:cok\\s+)?(?:nasil\\s+olur(?:du)?|super\\s+olur|harika\\s+olur|mukemmel\\s+olur|guzel\\s+olur|hayat\\s+kurtarir)$R"),
        Regex("^belki\\s+(?:\\S+\\s+){2,}[a-z]+(?:ar[iu]z|er[iu]z|abiliriz|ebiliriz|ir[iu]z|ur[iu]z)$END"),
        Regex("^bir\\s+ara\\s+.*(?:abiliriz|ebiliriz)$END"),
        Regex("^[a-z]+\\s+gibi\\s+ama$R"),
        Regex("$L(?:cok\\s+)?mantikli\\s+aslinda$END"),
        Regex("$L[a-z]+(?:sak|sek)\\s+(?:satar|tutar|is\\s+yapar)\\s+m[iu]$END"), Regex("^(?:\\S+\\s+){3,}(?:yapilabilir|kurulabilir)\\s+m[iu]$END"),
        Regex("$L(?:tasarla|icat\\s+ede|uretelim|gelistire)y?(?:alim|elim|lim)$END"), Regex("$L$WORK\\s+(?:kuralim|acalim|cekelim|yazalim|yapalim)$END"), Regex("^(?:bi\\s+|bir\\s+)$WORK\\s+ols[ae]$R"),
        Regex("$L(?:guzel|iyi|harika)\\s+(?:urun|is|proje|film|oyun)\\s+olur$END"),
    )

    /** Sonunda ya da başında iş buyruğu yoksa fikir sayılanlar. */
    private val LIKELY = listOf(
        // "yapılabilir", "kurulabilir", "eklenebilir"
        Regex("^(?:\\S+\\s+){2,}[a-z]+(?:[iu]l|[iu]n|[ae]n)[ae]bilir(?:\\s+(?:bence|aslinda|belki))?$END"),
        Regex("^(?:\\S+\\s+){3,}(?:yapip|satip|cizip|dikip)\\s+satilabilir$END"),
        // "... olmalı": başkası için dilek
        Regex("^(?:[^\\s0-9#]+\\s+){3,}olmali$END"),
        // "... kurulsa", "... birleştirilse"
        Regex("^(?:\\S+\\s+){3,}[a-z]{2,}(?:[iu]ls[ae]|[iu]ns[ae]|olsa|acilsa)$END"),
        // "... projesi", "... kutu oyunu", "... abonelik modeli": eylemsiz, uzun bir ad
        Regex("^(?:\\S+\\s+){3,}(?:projesi|platformu|servisi|modeli|agi|sistemi|serisi|oyunu|baskisi|odasi|takvimi|denemesi|maratonu|senligi|rehberi|uygulamasi|eklentisi|kulubu|atolyesi|muzesi|belgeseli|haritasi)$END"),
        Regex("^(?:hayalim|hayalimiz)$R"),
        // "mutfağa baharat rafı fikri"
        Regex("^(?:\\S+\\s+){2,}fikri$END"),
    )

    private const val PRAISE = "(?:iyi|guzel|fena|harika|super|mantikli|dahiyane|muhtesem|hos|parlak|sahane|muthis|ilginc|cilgin|garip|akillica|akilli|orijinal|orjinal|yaratici|pratik|tatli|acayip|efsane|degisik|yepyeni|yeni|basit|kafa\\s+acici|enteresan)"
    /** Söylenen şeyin fikir olduğunu anlatan söz: başta ya da sonda, eksiz. */
    private val MARKED = listOf(
        // "masal anlatan bir set", "... çerçevesi gibi bir şey", "bir pano yapmalı"
        Regex("^(?:\\S+\\s+){3,}[a-z]{3,}[^t\\W][ae]n\\s+(?:bir|bi)\\s+[a-z]{3,}$END"), Regex("^(?:\\S+\\s+){4,}gibi\\s+(?:bir|bi)\\s+sey$END"), Regex("^(?:\\S+\\s+){4,}(?:bir|bi)\\s+\\S+\\s+(?:yap|yaptir|kur|koy|ac)mal[iu]$END"),
        // "dolabı koyulsa kurye beklemez"
        Regex("$L(?!\\S*(?:[aeiu]rs[ae]|yorsa|yoksa|varsa|mazsa|mezse|[dt][iu]yse)$R)[a-z]{3,}(?:ls[ae]|rs[ae]|ds[ae]|ts[ae]|ns[ae])\\s+(?:\\S+\\s+){0,3}(?:biter|beklemez|kalmaz|olmazdi|azalir|kolaylasir|rahatlar|oder|kurtulur)$END"),
        Regex("$L$PRAISE\\s+(?:bir\\s+|bi\\s+)?(?:fikir|flkir|icat|bulus|konsept|oneri|proje|tasarim|plan)(?:\\s+(?:geldi|cikti|bence|aslinda|degil|olabilir|olurdu))*(?:$END|\\s+(?!\\S*(?:d[iu]g[iu][nm]|en|an)$R)(?!(?:al|bul|ver|sor|iste|sun)[a-z]*$R)\\S+\\s+\\S+)"),
        Regex("^(?:\\S+\\s+){0,3}(?:fikri|fikrim|flkir|fikir)(?:\\s+var)?\\s+(?!(?:al|bul|ver|sor|iste|sun|dusun)[a-z]*$R)(?:\\S+\\s+)+\\S+"), Regex("$L(?:bir|bi|deli\\s+bir)\\s+fikrim\\s+var$END|$L(?:fikri|hayali|icadi|bulusu|taslagi|konsepti|girisimi?|modeli|projesi|tasarimi)$END"),
        Regex("$L(?:aklima|kafama)\\s+(?:gel(?:di|id)|dustu|takildi|takilan|esti|yatti)$R|$L(?:aklimda|kafamda)\\s+(?:\\S+\\s+){0,4}var$R|^(?:\\S+\\s+){1,3}var\\s+(?:aklimda|kafamda)$R"),
        Regex("^(?:\\S+\\s+){0,2}(?:dusundum\\s+(?:de|tasindim)|kafa\\s+yor(?:dum|unca)|ilham(?:\\s+perisi)?\\s+geldi|simsek\\s+cakti|beyin\\s+firtinasi)$R|^kafamda\\s+simsek"),
        Regex("$L(?:kulaga\\s+(?:cok\\s+)?hos\\s+geliyor|hayal\\s+kuruyorum)$R"),
        // "proje olarak ...", "yeni konsept ...", "hayalim var ..."; "proje toplantısı" bir addır
        Regex("^(?:\\S+\\s+){0,3}(?:oneri(?:si|m)?|bulus|icat|konsept(?:i)?|tasari|tasarim(?:i)?|girisim(?:i)?|startup|prototip|senaryo(?:su)?|taslak|taslagi|hayal(?:im|i)?|proje(?:si|m)?|plan(?:i|im)?|vizyon|tema(?:si)?|modeli?)" +
            "(?:\\s+(?:olarak|gibi|soyle|var|halinde|sayilir|yapsak|fikri|denemesi))?\\s+(?!\\S*[a-z](?:s[iu]|[^aeiu][iu]|[iu]n[iu]?|l[ae]r[iu]?)$R)\\S+(?:\\s+\\S+)+"),
    )
    /** Fikrin kendisini değil, uyandırdığı duyguyu ya da benzediği şeyi söyleyen kuruluşlar. */
    private val TOLD = listOf(
        Regex("^(?:dusunsene|farz\\s+et|varsayalim|diyelim\\s+ki|hayal\\s+et|soyle\\s+bir\\s+dunya|bi(?:r)?\\s+de\\s+su\\s+var|insan\\s+istiyor|kafaya\\s+bak|bak\\s+soyle|ya\\s+butun|yok\\s+mu\\s+soyle|neden\\s+olmasin|niye\\s+hala|denemeye\\s+deger|fena\\s+gitmez|is\\s+gorur|tutar\\s+bu|uyumlu\\s+gider|super\\s+uyar|mesela|yakisir\\s+aslinda)$R(?:\\s+\\S+){2,}"),
        Regex("^(?:\\S+\\s+){0,4}(?:olurdu|dururdu|giderdi|kapisir|bayilir|delirecek|rahatlatir|kurtarir|durur|nimet)\\s+(?:\\S+\\s+)+\\S+"),
        Regex("^(?:tutar|satar|denenebilir|mumkun|ise\\s+yarar|olur)\\s+m[iu](?:\\s+(?:acaba|dersin))?\\s+(?:\\S+\\s+)+\\S+"),
        Regex("$L(?:gibi\\s+(?:ama|calisan|katlanan|takilan)|tarzi|benzeri|misali|usulu|mantiginda)\\s+(?:\\S+\\s+)*\\S+|${L}karisimi\\s+[a-z]+$END"),
        Regex("^(?:iki\\s+is\\s+bir\\s+arada\\s+|bi\\s+tasla\\s+iki\\s+kus\\s+)?hem\\s+(?:\\S+\\s+)+hem\\s+(?:\\S+\\s+)*\\S+$"),
        Regex("^bir\\s+(?:video|fotograf|radyo|sergi|cocuk\\s+kitabi|cizgi|tiyatro|belgesel|youtube|bulten|harita|sozluk|kutu\\s+oyunu|mobil|kart\\s+oyunu|bulmaca|yarisma|kulup|dernek|festival|pazaryeri|kafe|lokanta|otel|kutuphane|okul\\s+bahcesi|durak|park|sinema|muze|uygulama|oyun|site|dukkan|film|dizi|podcast|cihaz|robot|restoran)(?:\\s+\\S+){3,}"),
        Regex("^(?:\\S+\\s+){3,}(?!(?:[a-z]*(?:iksa|uksa|yorsa|irsa|arsa|ersa|ursa|irse|erse|urse|yorse|mazsa|mezse|disa|dise|tise|duysa|acaksa|ecekse)|masa|kasa|kilise|hisse|kese|borsa|elbise|lise|pense|kose|arsa|poligonsa|fise|bahse|kursa|derse|nese|adrese|okursa|olursa|varsa|yoksa|lazimsa)$R)[a-z]{2,}(?:[aeiu]?[^aeiu]|[iu]l)s[ae]$END"), Regex("^(?:\\S+\\s+){4,}(?:ode|soyle|dinle|goster|bekle|izle|oyna|basla|et|verebil|gorebil)s[ae]$END"),
        Regex("^(?:\\S+\\s+){4,}olabilir$END"), Regex("^ya\\s+(?:\\S+\\s+){3,}\\S+s[ae]$END"),
    )
    private val PLANS = Regex("$L[a-z]+(?:alim|elim)$R|$L(?:ilac|hap|tablet|surup|randevu|toplanti)")
    private val WORDS = Regex("[a-z0-9']+")
    private val DOES = Regex("$L(?!(?:insan|zaman|plan|ekran|divan|roman|liman|duman|cuzdan|patlican|sogan|ayran|fincan|merdiven|desen|neden|hemen|eldiven|tavan|ilan|kazan|yorgan|dukkan|sultan|kaptan|lutfen|aynen|bazen|aniden|birden)$R)(?:[a-z]{2,}(?:[aeiu]y|[bcfghjklnprsvyz])[ae]n|(?:ac|as|ic|cal|gid|ed|tut|bit|yat|kat|sat|at|anlat|uzat|kapat|ogret|tuket|ilet|yonet|unut|isit|kurut|dagit|titret|sogut|uret|parlat|temizlet|hatirlat|azalt|yansit|kisalt)[ae]n)$R")
    /** Tasarlanabilecek şeyler; çarşıdan alınan ya da gidilen yer değil. */
    private val PRODUCT = Regex(
        "(?:uygulama|site|eklenti|ekran|sensor|robot|cihaz|otomat|platform|bot|arac|aparat|sistem|servis|abonelik|atolye|topluluk|kulup|dernek|girisim|sosyal\\s+ag|oyun|kart|takvim|harita|saat|calar\\s+saat|cerceve|defter|bardak|minder|minderi|ayna|lamba|perde|semsiye|" +
            "sapka|bileklik|kilif|kapak|kapag|kutu|raf|dolap|masa|koltuk|sandalye|kasik|bicak|termos|suzgec|saksi|canta|cuzdan|ayakkabi|klavye|kulaklik|fare|modem|yastik|yorgan|paspas|kapi|zil|gozluk|kamera|priz|sarj\\s+aleti|matara|askilik|aski|kumanda|supurge|ocak|firin|" +
            "makine|motor|panel|pano|tabela|tahta|kalem|cetvel|anahtarlik|kumbara|difuzor|sahne|kabin|minibus|kamyon|otobus|vagon|kiyafet|yelek|eldiven|havlu|terlik|mod|dukkan|lokanta|firma|mekan|kafe|kitapci|belgesel|film|animasyon|podcast|roman|gosterge|halka|cubug|ayrac|toka|" +
            "oyuncak|mum|seans|marka|hizmet|etiket|program|kese|ortu|arkadas|tezgah|bilmece|panosu|takip\\s+cihazi|kopru|kaldirim|durak|bank|park|bahce|siper|gomlek|aski|kose|tarti|pusula|alarm)(?:[iu]|s[iu]|l[ae]r[iu]?|[iu]m)?(?:\\s+(?:yapsak|yapilabilir|olabilir|olsa|yapsam|tasarlasak))?$END"
    )
    private val NAMED = Regex("$L(?:fikri|projesi|konsepti|icadi|bulusu|tasarimi|taslagi|hayali|modeli)$END")
    private val ONE_DAY = Regex("$L(?:yarin|bugun|haftaya|obur\\s+gun|(?<!her\\s)(?:pazartesi|sali|carsamba|persembe|cuma|cumartesi|pazar)(?!\\s+(?:sabahlari|aksamlari|geceleri))|bu\\s+(?:sabah|aksam|gece|hafta)|\\d+\\s*(?:dk|dakika|saat)\\s+sonra(?!\\s+[a-z]+(?:yan|yen|an|en))|\\d{1,2}\\s+(?:ocak|subat|mart|nisan|mayis|haziran|temmuz|agustos|eylul|ekim|kasim|aralik))$R")
    /** "kaynakları doğrula", "antifriz eklet": sözlükte olmayan buyruklar */
    private val ORDER = Regex("$L[a-z]{2,}(?:[iu]|l[ae]r[iu])\\s+(?!(?:halka|kase|sise|kumbara|lale|kale|valf)$R)[a-z]{3,}(?:la|le|lat|let|tir|dir|tur|dur|ttir)$END|$L(?:eklet|dogrula|baktir|yaptir|diktir|kontrol\\s+et)$END")
    /** Günü belli: öneri gibi söylense de plandır. */
    fun planned(f: String) = ONE_DAY.containsMatchIn(f)
    private val PROMISE = Regex("$L[a-z]+(?:[ae]ca[gk][iu][mz]|[ae]ce[gk][iu][mz]|m[ae]d[iu]m|m[iu]s[iu]m|mus[u]m|y[ae]y[iu]m|[^aeiu][ae]y[iu]m|m[iu]y[iu]m)$END|$L(?:lazim|gerek|gerekiyor|unutma(?:yalim)?|sart)$R")

    /** Alışveriş, koşul, kendine verilen iş, belli bir gün. */
    private val NEVER = Regex(
        "$L(?:lazim|gerekiyor|gerek|unutma|unutmayalim|sart)$R|\\d[.:]\\d{2}|$L(?:fikrini|fikrine|fikir\\s+(?:al|sor|danis|ayrilig|ayrilik)[a-z]*)|" +
            "$L[a-z]+(?:sam|sem|sak|sek)\\s+(?:cok\\s+)?(?:iyi|fena)\\s+(?:olur|olacak|olmaz|olmazdi)$R"
    )
    private val TASK_END by lazy { Regex("$L(?:$TASK_VERBS)$END|^(?:$TASK_VERBS)$R") }
}
