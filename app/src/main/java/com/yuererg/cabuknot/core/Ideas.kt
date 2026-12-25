package com.yuererg.cabuknot.core

/**
 * Başında "fikir" yazmayan önerileri tanır. Bir işin yanlışlıkla Fikirler'e gitmesi gözden kaçar,
 * bir fikrin Yapılacaklar'da durması kaçmaz; bu yüzden emin olunmayan her cümle iş sayılır.
 */
internal object Ideas {
    fun like(f: String): Boolean {
        if (NEVER.containsMatchIn(f)) return false
        if (SURE.any { it.containsMatchIn(f) }) return true
        return !TASK_END.containsMatchIn(f) && LIKELY.any { it.containsMatchIn(f) }
    }

    private const val L = "(?<![a-z0-9])"
    private const val R = "(?![a-z0-9])"
    private const val END = "\\s*[.!?]*$"

    /** Cümlenin kuruluşu tek başına yeter. */
    private val SURE = listOf(
        // "uygulama fikri: ...", "video konusu: ...", "hayalim: ...", "icat: ..."
        Regex("^(?:[a-z]+\\s+){0,2}(?:fikri|fikir|konusu|konsepti|sozu|yazisi)\\s*:"),
        Regex("^(?:icat|bulus|hayalim|hayal|oneri|proje|senaryo|aklima\\s+geldi|aklimda|soyle\\s+bir\\s+sey(?:\\s+dusundum)?)\\s*:"),
        Regex("$L(?:iyi|guzel|fena|harika|super|mantikli|dahiyane|muhtesem|hos|parlak)\\s+(?:bir\\s+)?fikir(?:\\s+(?:degil|olur|olabilir|bence|aslinda|gibi|sanki))*$END"),
        // "iyi fikir balkona masa koymak"
        Regex("^(?:cok\\s+)?(?:iyi|guzel|fena|harika|super|mantikli|dahiyane|muhtesem|hos|parlak)\\s+(?:bir\\s+)?fikir(?!\\s+(?:al|bul|ver|sor|iste|sun)[a-z]*$R)[\\s,:-]+\\S+"),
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
    )

    /** Sonunda ya da başında iş buyruğu yoksa fikir sayılanlar. */
    private val LIKELY = listOf(
        // "yapılabilir", "kurulabilir", "eklenebilir"
        Regex("^(?:\\S+\\s+){2,}[a-z]+(?:[iu]l|[iu]n|[ae]n)[ae]bilir(?:\\s+(?:bence|aslinda|belki))?$END"),
        Regex("^(?:\\S+\\s+){3,}(?:yapip|satip|cizip|dikip)\\s+satilabilir$END"),
        // "... olmalı": başkası için dilek
        Regex("^(?:\\S+\\s+){3,}olmali$END"),
        // "... kurulsa", "... birleştirilse"
        Regex("^(?:\\S+\\s+){3,}[a-z]{2,}(?:[iu]ls[ae]|[iu]ns[ae]|olsa|acilsa)$END"),
        // "... projesi", "... kutu oyunu", "... abonelik modeli": eylemsiz, uzun bir ad
        Regex("^(?:\\S+\\s+){3,}(?:projesi|platformu|servisi|modeli|agi|sistemi|serisi|oyunu|baskisi|odasi|takvimi|denemesi|maratonu|senligi|rehberi|uygulamasi|eklentisi|kulubu|atolyesi|muzesi|belgeseli|haritasi)$END"),
        Regex("^(?:hayalim|hayalimiz)$R"),
        // "mutfağa baharat rafı fikri"
        Regex("^(?:\\S+\\s+){2,}fikri$END"),
    )

    /** Alışveriş, koşul, kendine verilen iş, belli bir gün. */
    private val NEVER = Regex(
        "$L(?:lazim|gerekiyor|gerek|unutma|unutmayalim|sart)$R|\\d[.:]\\d{2}|$L(?:fikrini|fikrine|fikir\\s+(?:al|sor|danis|ayrilig|ayrilik)[a-z]*)|" +
            "$L[a-z]+(?:sam|sem|sak|sek)\\s+(?:cok\\s+)?(?:iyi|fena)\\s+(?:olur|olacak|olmaz|olmazdi)$R"
    )
    private val TASK_END by lazy { Regex("$L(?:$TASK_VERBS)$END|^(?:$TASK_VERBS)$R") }
}
