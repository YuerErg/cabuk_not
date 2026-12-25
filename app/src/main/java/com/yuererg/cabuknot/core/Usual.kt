package com.yuererg.cabuknot.core

/** Saati kişiye göre değişen anlar için en olağan üç saat; düğme olarak önerilir. */
internal object Usual {
    /** @param said Sadeleştirilmiş söz: "bulasik yikarken" @return Günün dakikaları; bilinmeyen anda null. */
    fun times(said: String): List<Int>? = TABLE.firstOrNull { it.first.containsMatchIn(said) }?.second

    /** "maaş yatınca", "yağmur durunca", "stok gelince": ne zaman olacağı belli değil, saat sormak anlamsız. */
    fun outside(said: String): Boolean = owned(said) || (OUTSIDE.containsMatchIn(said) && TABLE.none { it.first.containsMatchIn(said) })

    /** Olan şeyin sahibi kullanıcı değil: "maaş yatınca", "kahve bitince", "karpuz seçerken" */
    fun owned(said: String): Boolean = OWNED.containsMatchIn(said)

    private const val L = "(?<![a-z0-9])"

    private fun row(pattern: String, vararg clocks: Double) =
        Regex("$L(?:$pattern)") to clocks.map { c -> c.toInt() * 60 + Math.round((c - c.toInt()) * 100).toInt() }

    // Sıra önemlidir: önce daha belirli olan.
    private val TABLE = listOf(
        row("(?:cocuk|cocug|cocuklar)[a-z]*\\s+(?:okula|krese|servise)|okula\\s+birak", 8.00, 8.30, 9.00),
        row("(?:cocug|cocuk|kiz|oglan)[a-z]*\\s+(?:okuldan|kresten)|(?:kresten|okuldan)\\s+(?:al|don|gel|cik)", 15.30, 16.00, 16.30),
        row("(?:cocuk|cocuklar|cocug|bebek|bebeg)[a-z]*\\s+(?:uyu|yat)", 20.30, 21.00, 21.30),
        row("bebe[kg]", 9.00, 15.00, 20.00),
        row("ogle\\s+uyku|ogleden\\s+sonra\\s+uyku", 14.30, 15.00, 15.30),
        row("ofisten|isten\\s+(?:cik|don|ayril)|mesai(?:den)?\\s+(?:bit|cik)|bilgisayari\\s+kapat|evde\\s+calismayi\\s+bitir", 17.30, 18.00, 18.30),
        row("ofise|ise\\s+(?:basla|otur|var|git|gir)|mesaiye|bilgisayari\\s+ac|evde\\s+calismaya", 8.30, 9.00, 9.30),
        row("(?:ders|derse|dersten|sinava?|kutuphaneye)\\s+(?:gir|basla|once)", 9.00, 10.00, 13.30),
        row("dersten|okul|sinavdan|kutuphaneden|ders\\s+bit", 15.00, 16.00, 17.00),
        row("ders\\s+calis", 17.00, 19.00, 20.00),
        row("kurs|antren?man|antreman|spora?|spordan|salon|pilates|yoga|fitness|mac(?:a|tan)?\\s", 18.00, 19.00, 20.00),
        row("kos(?:u|ar)|yuru(?:y|rken)", 7.30, 18.30, 19.30),
        row("(?:cumartesi|pazar|tatil)\\s+(?:sabahi\\s+)?(?:uyan|kalk)", 9.00, 9.30, 10.00),
        row("giyin|makyaj|tiras|ayakkab|palto|mont|evden\\s+(?:cik|ayril)|evi\\s+terk", 7.30, 8.00, 8.30),
        row("yatak(?:lari|i)\\s+topla", 8.30, 9.00, 9.30),
        row("metro|otobus|servise|marmaray|tramvay|vapur|tren|minibus|dolmus|arabaya|taksi|bisiklet|motora", 8.00, 8.30, 18.00),
        row("cilt\\s+bakim|dis(?:ler)?ini\\s+fircala|dis\\s+fircala|yataga|kitap\\s+oku|sac(?:ini|imi)\\s+kurut", 21.30, 22.00, 22.30),
        row("(?:misafir|konuk)[a-z]*\\s+(?:gid|ayril|kalk)|konser|tiyatro(?:dan)|sinemadan", 22.00, 22.30, 23.00),
        row("(?:misafir|konuk)[a-z]*\\s+(?:gelme|gelir)", 18.30, 19.00, 19.30),
        row("sinema|tiyatro", 18.30, 19.30, 20.30),
        row("dizi|film|televizyon|tv\\s|mac\\s", 20.00, 21.00, 22.00),
        row("cay\\s|cayi|aksam\\s+otur", 16.30, 20.30, 21.00),
        row("kahve", 9.00, 10.30, 15.00),
        row("sofra(?:yi)?\\s+kur|yeme(?:k|gi)\\s+(?:hazirla|yap|pisir|ocaga|koy)|salata", 18.00, 18.30, 19.00),
        row("bulasik|mutfa(?:k|gi)|sofra|yemekten\\s+kalk|copu?", 19.30, 20.30, 21.30),
        row("dus(?:a|tan|u)?(?![a-z])|banyoya|banyodan|sac(?:ini|imi)\\s+yika", 8.00, 21.00, 22.00),
        row("utu", 19.00, 20.00, 21.00),
        row("camasir", 10.00, 19.00, 20.00),
        row("temizli|supur|sil(?:erken|ince)|cam(?:lari)?\\s|balkon|toz\\s+al|banyoyu", 10.30, 11.30, 14.00),
        row("kope(?:k|gi)|kedi", 8.00, 18.30, 19.30),
        row("cicek", 9.00, 18.00, 19.00),
        row("market|alisveris|manav|firin|kasap|bakkal|benzin|otopark", 17.30, 18.00, 18.30),
        row("eczane|banka|posta|noter|doktor|disci|hastane|muayene|kuafor|berber|belediye|pazara|pazardan|tapu", 10.00, 13.30, 15.00),
        row("toplanti|sunum", 10.00, 14.00, 15.00),
        row("mola", 11.00, 15.00, 16.00),
        row("dukkan[a-z]*\\s+(?:ac|gir)", 8.30, 9.00, 9.30), row("dukkan[a-z]*\\s+(?:kapat|cik)", 19.00, 20.00, 21.00),
        row("vardiya|nobet", 8.00, 16.00, 20.00),
        row("hava\\s+karar|gunes\\s+bat", 17.00, 17.30, 18.00),
        row("sahil|deniz|havuz|plaj", 10.30, 11.30, 15.00), row("mangal|piknik|kamp", 14.00, 16.00, 18.00),
        row("yola\\s+cik|yolculu|valiz|bavul|otelden", 8.00, 9.00, 11.00),
        row("kafe|restoran|lokanta", 12.30, 16.00, 20.00),
    )

    private const val SELF = "(?:gelince|alinca|dogunca|geldiginde|gelirse|bitince|bittiginde|dolunca|dusunce|yatinca|cikinca|ciktiginda|acilinca|baslayinca|durunca|yaginca|gecince|olunca|oldugunda|birikince|isininca|soguyunca|" +
        "duzelince|bulunca|bozulunca|kesilince|yayinlaninca|bayatlayinca|kuruyunca|kabarinca|kaynayinca|sararinca|verince|kirilinca|eskiyince|artinca|azalinca|bitmeden|bitmeden\\s+once|dolmadan)"
    private const val OWNER = "(?:maas|kira|stok|stoklar|kargo|paket|siparis|indirim|kampanya|sezon|bilet(?:ler)?|satisa|dolar|euro|altin|borsa|fiyat(?:lar)?|para|pil|sarj|deterjan|sampuan|sabun|kahve|cay|sut|ekmek|defter|kalem|" +
        "telefon|bilgisayar|kombi|internet|elektrik|elektrikler|su|sular|gaz|hava|havalar|yagmur|kar|ruzgar|firtina|yaz|kis|bahar|sonbahar|ilkbahar|firsat|vakit|zaman|vaktim|zamanim|musait|usta|tamirci|misafir|" +
        "hastalik|agri|izin|vize|pasaport|ehliyet|diploma|bebek|kredi|cevap|onay|mail|maili|mesaj|rapor|belge|tasarim|odeme|guncelleme|kitap|bolum|albüm|boya|hamur|sonuc(?:lar|lari)?|hazir|rahat|hata|sira|yapraklari)"
    private val OWNED by lazy {
        Regex("$L$OWNER\\s+(?:\\S+\\s+)?$SELF$|(?:tren|otobus|ucak|vapur|feribot|servis|gemi|metro)\\s+(?:kalk|in)[a-z]+(?:\\s+once)?$|(?:secerken|degistirince|sahiplenince|yemeyince|vermeyince|calismayinca|gelmeyince)$")
    }
    private val OUTSIDE by lazy {
        Regex(
            "$L(?:[a-z]+(?:[iu]l|laninc|aninc|[iu]ninc|en)[a-z]*\\s+)?[a-z]+(?:nan|lan|tan|san|[iu]l|[iu]n)[iu]nc[ae]$|" + // açıklanınca, onaylanınca, kabul edilince
                "$L(?:evlenince|tasininca|bosaninca|sahiplenince|dogunca|buyuyunce|emekli\\s+olunca|mezun\\s+olunca|zengin\\s+olunca|iyilesince|ucuzlayinca|canim\\s+[a-z]+nca|canin\\s+[a-z]+nca|akl[a-z]+\\s+gelince)|" +
                "$L(?:merkeze|sehir\\s+disina|yurt\\s+disina|koye|sehre|istanbula|ankaraya|izmire)\\s+[a-z]+|" +
                "(?:alirken|ararken|bakarken|toplarken|kiralarken)$|^calisirken$"
        )
    }
}
