package com.yuererg.cabuknot.core

/** Emin olunmayan yerde kutunun altında çıkan tek dokunuşluk öneri. Dokunulmazsa hiçbir şey değişmez. */
enum class Suggestion { SILENT, IDEA, TODO, /** Uzun nottaki saate alarm. */ ALARM, /** Emin olunmayan zincir. */ SPLIT }

object Suggest {
    /** @return Bu cümle için gösterilecek öneri; çoğu cümlede yoktur, çünkü yersiz öneri bıktırır. */
    fun of(text: String, entry: Entry): Suggestion? {
        if (entry.later > 0) return Suggestion.ALARM
        if (entry.steps.isNotEmpty()) return null
        val f = fold(text.trim())
        return when (entry.kind) {
            Kind.ALARM -> Suggestion.SILENT.takeIf { !entry.silent && !entry.wantsAlarm && entry.repeat?.until.let { it == null || it == 0L } && light(f, entry) }
            Kind.TODO -> Suggestion.IDEA.takeIf { entry.options.isEmpty() && !entry.needsPlace && entry.hint == null && perhapsIdea(f) }
            Kind.IDEA -> Suggestion.TODO.takeIf { !FIKIR.containsMatchIn(f) && Ideas.unsure(f) }
        }
    }

    /** Kaçırılsa zararı olmayan küçük iş mi? İlaç, ocak, randevu gibi bir söz geçiyorsa asla. */
    private fun light(f: String, entry: Entry): Boolean {
        if (SERIOUS.containsMatchIn(f)) return false
        return LIGHT.containsMatchIn(f) || (entry.repeat?.everyMin ?: 0) in 1..100
    }

    /** "balkona salıncak", "kahve köşesi yapmak": eylemi yok, ne alışveriş ne bilgi. */
    private fun perhapsIdea(f: String): Boolean {
        val words = WORD.findAll(f).map { it.value }.toList()
        if (words.size !in 2..12 || f.any { it.isDigit() } || PLAIN.containsMatchIn(f) || BIDDING.containsMatchIn(f) || GROCERY.containsMatchIn(f) || WHEN.containsMatchIn(f) || Ideas.task(f)) return false
        val last = words.last()
        if (INFINITIVE.matches(last)) return true
        val before = words.dropLast(1)
        if (words.size >= 4 && before.any { MAKES.matches(it) }) return true
        return before.any { it == "icin" || it == "yerine" || it == "olarak" || (WHERE.containsMatchIn(it) && it !in NOT_WHERE) || (words.size > 3 && OF.matches(it)) || (words.size > 2 && MADE_BY.matches(it) && it !in NOT_WHERE) }
    }

    private const val L = "(?<![a-z0-9])"
    private const val R = "(?![a-z0-9])"
    private val WORD = Regex("[a-z0-9']+")
    private val FIKIR = Regex("^fikir$R")

    private val LIGHT = Regex(
        "$L(?:su\\s+(?:ic|al|icmeyi|doldur)|suyu\\s+(?:tazele|ic)|suyunu\\s+ic|bardak|yudum|esne|esnet|gerin|dik\\s+(?:otur|dur|tut)|kambur|durus|otur(?:us|ma)|yaslan?|goz(?:ler|un|lerini)|uzaga|nefes|omuz|omzu|boyn|bel(?:ini)?$R|sirt|bilek|parmak|" +
            "cene|kas(?:lar|ini)|mola|dinlen|dinlendir|rahatla|gevse|gulumse|krem|nemlendir|yuru|adim|merdiven|squat|sinav\\s+cek|egzersiz|havalandir|temiz\\s+hava|hava\\s+al|balkon|pencere|gunes|gokyuzu|meditasyon|sukur|gunluk|niyet|" +
            "meyve|elma|muz|mandalina|badem|ceviz|findik|kaju|yogurt|ayran|kefir|salata|cay|kahve|ihlamur|limon|maden\\s+suyu|atistir|kitap|sayfa|oku|podcast|belgesel|muzik|sarki|dans|bulmaca|kelime|yabanci\\s+dil|ingilizce|pratik|" +
            "cicek|bitki|saksi|duzenle|topla|temizle|sil$R|ayikla|bosalt|toz|masa|cekmece|dolap|galeri|fotograf|sekme|eposta|telefonu\\s+(?:elinden|birak)|ekran|mavi\\s+isik|gece\\s+isigi|hal\\s+hatir|kiyafet|ayaga|ayaklar|ayak|bacak|diz|" +
            "ekmek\\s+kirinti|dus(?:un)|goz\\s+(?:at|gezdir)|yatag|gitar|resim|ciz|kresel|yikan?|el\\s+yika|dis\\s+ipi|gozluk|keyif|kestir|tercih|dolas|gez|tarif|makale|siir|kompres|masaj|kavanoz|album|dudak|gun\\s+bati|onceli|yaz$R|yemek\\s+ye$R|not\\s+defter)"
    )
    /** Kaçırılırsa zararı olan işler. */
    private val SERIOUS = Regex(
        "$L(?:buhar|nefes\\s+acici|ilac|ilag|hap[iı]?$R|hapi|surup|surub|damla|igne|insulin|antibiyotik|antibiyotig|vitamin|merhem|sprey|tansiyon|seker\\s+(?:olc|hap)|kan$R|ates|olc|pansuman|dikis|ameliyat|hasta|doktor|disci|randevu|muayene|tahlil|kontrolu|kontrolune|asi$R|asisi|" +
            "emzir|bebe[kg]|mama|bez(?:ini)?$R|sut\\s+sag|ocak|ocag|ocakta|firin|firinda|tencere|duduklu|tava|corba|makarna|pilav|yemegin?\\s+alti|altini\\s+(?:kis|kapat|sondur)|kaynat|hasla|pisir|kek|borek|su(?:yu)?\\s+kapat|dogalgaz|gaz[iı]$R|kombi|" +
            "uyan|kalk$R|kaldir$R|ucak|ucag|ucus|tren|otobus|feribot|vapur|servis|havaliman|havaalan|otogar|gar(?:da)?$R|bilet|pasaport|vize|sinav(?!\\s+cek)|ders(?!\\s+coz)|okul|kres|etut|kurs|mezun|tez$R|toplanti|gorusme|mulakat|mahkeme|durusma|avukat|noter|" +
            "(?<!hava )(?<!nefes )(?<!su )(?<!mola )al$|kadar$R|en\\s+gec|iade|siparis|boyasi|kulubu|genisli|alci|buz\\s+(?:koy|tut|uygula)|yara$R|banka|fatura|kira|vergi|kredi|aidat|taksit|odeme|ode$R|yatir$R|havale|teslim|imza|basvuru|son\\s+gun|kargo|kurye|usta|musteri|sunum|rapor|is\\s+gorusme|nobet|vardiya|mesai|ise\\s+(?:git|gec)|karsila|cocug|cocuk|oglan|kiz(?:i|imi)$R|" +
            "al(?:mayi)?\\s+unutma|ara$R|kilitle|alarm|kopeg|kopek|kedi|veteriner|araba|arac|sigorta|muayenesi|lastik|dugun|nikah|cenaze|tedavi|fizik|kapanmadan|kacirma|yetis|gec\\s+kalma|hastane|eczane|recete|depo|seker|fide|sera|buzag|numune|makine(?:yi)?\\s+kapat)"
    )

    /** Alışveriş, bilgi, yer, numara: eylemi olmasa da ne olduğu belli. */
    private val PLAIN = Regex(
        "$L(?:kilo|kg|litre|metre|paket|sise|kutu\\s+sut|adet|tane|numara|numarasi|no$R|sifre|sifresi|kodu?$R|iban|adres|adresi|telefon\\s+no|randevu|randevusu|fatura|faturasi|faturalari|dekont|makbuz|ekstre|taksit|aidat|kimlik|belge|ornegi|" +
            "alinacak|verilecek|gonderilecek|sorulacak|edilecek|yapilacak|odenecek|lazim|gerek|gerekiyor|bitmis|bitti|var$R|yok$R|usta|usta(?:si|nin)?$R|bey$R|hanim$R|dr$R|hekimi|listesi|kontrolu?$R|yukleme|siparisi|toplantisi|sinavi|odevi|" +
            "film|dizi|kitabi|sarkisi|tarifi|kremi|maskesi|makyaj)" + "|[a-z]{3,}(?:[cç]iden|[cç]idan|cudan|cuden|dan|den|tan|ten)$R(?!\\s+(?:canta|yapilma|sehpa|abajur|masa|yapmak|kesilmis))"
    )
    private val INFINITIVE = Regex("[a-z]{2,}(?:mak|mek)(?<!ekmek)(?<!yemek)(?<!kaymak)(?<!parmak)(?<!cakmak)(?<!irmak)(?<!tokmak)(?<!basamak)")
    /** Yönelme ya da bulunma: "balkona", "yatak odasına", "duvarda" */
    private val WHERE = Regex("(?:[a-z]{2,}(?:[^aeiu][ae]|y[ae]|n[ae]|[aeiu]ya|[aeiu]ye)|[a-z]{3,}(?:d[ae]|t[ae]))$")
    /** "ısıtmalı", "kaymayan", "özel", "gömülü": bir ürünü niteleyen söz */
    private val OF = Regex("[a-z]{3,}(?:l[iu]|may[ae]n|mey[ae]n|[iu]l[ae]n)|ozel|entegre|hem|gibi|kadar|sekilli|seklinde|biciminde|boyutunda")
    /** "taslağı avukata okut", "vidayı optikçide sıktır": sözlükte olmayan bir buyrukla biten cümle */
    private val BIDDING = Regex("$L[a-z]{3,}[iu]\\s+(?:\\S+\\s+)*[a-z]{2,}(?:l[ae]|t[iu]r|d[iu]r|[aeiu]t|l[ae]t|t[iu]rt|sun|cek|koy|sur|gider|or)$|$L(?:krem|merhem|sal|atki|kazak)\\s+(?:sur|or)$|$L[a-z]+(?:sam|sem|sak|sek)\\s+iyi\\s+olur$")
    /** "tamir öğrettiği kurs", "bilmece soran arkadaş": bir şeyi niteleyen eylem */
    private val MAKES = Regex("[a-z]{3,}(?:y[ae]n|[lrtdkpsz][ae]n|[dt][iu]g[iu])(?<!insan)(?<!zaman)(?<!neden)(?<!hemen)(?<!roman)(?<!kazan)(?<!bazen)(?<!sultan)(?<!birden)")
    private val WHEN = Regex("$L[a-z]+(?:[iu]nc[ae]|rken|rs[ae]|d[iu]g[iu]nd[ae])$R|$L(?:dun|gecen)$R")
    private val GROCERY = Regex(
        "$L(?:sut|yumurta|havuc|brokoli|ispanak|marul|salatalik|peynir|kasar|ekmek|un$R|seker|tuz$R|pirinc|bulgur|mercimek|nohut|makarna|domates|biber|sogan|patates|sarimsak|limon|maydanoz|elma|muz|portakal|zeytin$R|tereyagi|bal$R|cay$R|deterjan|sampuan|sabun|kagit\\s+havlu|tuvalet\\s+kagidi|" +
            "pecete|sunger|pil$R|ampul|kiyma|tavuk|balik|et$R|salca|yag$R|ayran|soda|ilac|ag+ri|bant|bandi|bez$R|mendil|macunu|poset|folyo|terzi|eczane|kasap|manav|market|kuru\\s+temizleme|kargo|pantolon|ceket|bot(?:lar)?$R)"
    )
    private val MADE_BY = Regex("[a-z]{4,}(?:dan|den|tan|ten)")
    private val NOT_WHERE = setOf(
        "elma", "sade", "taze", "ince", "salca", "makarna", "kaca", "orta", "kofte", "biberde", "corba", "pasta", "limonata", "lahana", "salata", "cikolata", "kahvalti", "sinema", "drama", "marka", "sira", "kisa", "bana", "sana", "ona", "daha",
        "sonra", "once", "bile", "gore", "diye", "yine", "hala", "kadife", "seramige", "resme", "kola", "soda", "torba", "canta", "masa", "oda", "kapi", "sise", "kase", "mavna", "kira", "para", "dolma", "kiyma", "sarma", "domate", "ayva", "armuta",
        "hurma", "nane", "zeytine", "pide", "cige", "lira", "lamba", "tava", "hava", "yaka", "arada", "sirke", "deste", "pergole",
    )
}
