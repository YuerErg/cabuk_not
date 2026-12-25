package com.yuererg.cabuknot.core

/**
 * Zaman sözü gerçekten işin zamanını mı söylüyor, yoksa bir şeyin adı ya da özelliği mi?
 * "gece ışıkları kapat" alarmdır; "gece terliği al" ve "geceleri çalışan eczane bul" değildir.
 */
internal object Context {
    /** [range] sözünden sonra gelen ad onu sıfat yapıyor: "yemekte kullanılan baharatları al" */
    fun describes(f: String, part: IntRange): Boolean {
        val range = whole(f, part)
        val rest = WORD.findAll(f.substring(range.last + 1)).map { it.value }.toList()
        for (i in 0..minOf(4, rest.size - 2)) if (participle(rest[i])) return true
        // "öğle vakti açık kuaför var mı sor"
        return QUESTION_TASK.containsMatchIn(f.substring(range.last + 1))
    }

    /** "gece yarısı", "öğle arası": ikisi birlikte bir vakittir. */
    private fun whole(f: String, range: IntRange) = PART_MORE.matchAt(f, range.last + 1)?.let { range.first..it.range.last } ?: range

    private fun participle(w: String) = w !in NOT_PARTICIPLE &&
        (PARTICIPLE.matches(w) || OWN_PARTICIPLE.containsMatchIn(w) || (FUTURE.containsMatchIn(w) && w != "gelecek"))

    /** "gece terliği al", "akşam yemeği tarifi bak": bölüm, arkasındaki adın parçası. */
    fun names(f: String, part: IntRange): Boolean {
        val range = whole(f, part)
        val rest = WORD.findAll(f.substring(range.last + 1)).map { it.value }.toList()
        val w = rest.firstOrNull() ?: return false
        if (f.getOrNull(range.last + 1) != ' ' || f.getOrNull(range.last + 2) == '#' || rest.size < 2 || PERSON.matches(w) || w in PARTS) return false
        val acts = rest.drop(1).any { it in ACTS } || rest.last() in ACTS || CAUSES.matches(rest.last())
        val shops = rest.last() in SHOPS || rest.drop(1).any { it in SHOPS }
        // "vardiyası", "kahvesi": ünlüden sonra "-sı" hep sahipliktir; belirtme hali "-yı" olurdu.
        POSSESSIVE_VOWEL.matchEntire(w)?.let { m -> return !(m.groupValues[1] == "ni" || m.groupValues[1] == "nu") || !acts }
        // "trafiğine", "karanlığında"
        if (POSSESSIVE_CASE.matches(w)) return true
        if (!POSSESSIVE.matches(w) || OBJECT.containsMatchIn(w)) return false
        // "terliği al" ad, "kapıyı kilitle" iş: burada fiile bakılır.
        val next = rest[1]
        return (shops && !acts) || (rest.size > 2 && POSSESSIVE_ANY.containsMatchIn(next) && !acts)
    }

    /** Saati bilinmeyen bir an: "bulaşık yıkarken", "duştan sonra", "maç bitince". */
    fun event(f: String): IntRange? {
        for (m in EVENT.findAll(f)) {
            val verb = m.groups[2] ?: m.groups[3]!!
            if (m.groups[2] != null && verb.value.substringBefore(' ') in NOT_EVENT) continue
            if (describes(f, m.range) || UNSURE.containsMatchIn(verb.value)) return null
            // Söz, cümlenin başından ya da gün adından sonra başlar; uzunsa fiilden önceki iki sözcük yeter.
            var words = WORD.findAll(f.substring(0, m.range.last + 1)).toList()
            val lead = words.indexOfLast { it.value in LEAD }
            words = words.drop(lead + 1)
            val tail = WORD.findAll(verb.value).count()
            val keep = if (words.size - tail > 3) tail + 1 else words.size
            if (keep <= 0) return null
            val said = words[words.size - keep].range.first..m.range.last
            // "maaş yatınca bot al": ne zaman olacağını kullanıcı da bilmiyor.
            return if (Usual.outside(f.substring(said)) || Usual.outside(f.substring(0, m.range.last + 1))) null else said
        }
        return null
    }

    private val WORD = Regex("[a-z0-9']+")
    private const val L = "(?<![a-z0-9])"
    private const val R = "(?![a-z0-9])"
    private val PARTICIPLE = Regex("[a-z]{2,}(?:[aeiu]y|[bcfghjklnprsvyz])[ae]n|(?:gid|ed|tut|bit|yat|kat|sat|at|anlat|uzat|kapat|ogret|tuket|ilet|yonet|unut|isit|kurut|dagit)[ae]n")
    private val OWN_PARTICIPLE = Regex("^[a-z]{2,}[dt][iu]g[iu](?:m|n|miz|muz|niz|nuz|)$|^[a-z]{2,}[dt][iu]kl[ae]r[iu]$")
    private val FUTURE = Regex("^[a-z]{3,}(?:acak|ecek)$")
    /** "-an" ile bitse de sıfat-fiil olmayanlar. */
    private val NOT_PARTICIPLE = (
        "lastikleri plastikleri lastigi plastigi antibiyotikleri antibiyotigi duman zaman insan plan ekran divan roman orman liman meydan hemen neden keten beden desen saman sultan harman kaptan cuzdan yorgan sogan patlican " +
            "ayran tavan ilan kazan fidan organ vatan ceyran mercan aslan tavsan kaplan yilan ceylan hayran kurban ramazan turban sirkulan yeniden erkenden ordan burdan " +
            "sabahtan aksamdan evden isten okuldan sonradan aniden birden bazen lutfen aynen resmen tamamen gercekten maalesefen yaban zeytinyagindan fincan mihman dukkan " +
            "raptiyeden vitaminden bakimdan taraftan sirkeden kordan asman derman dolan kalan sivan ozan kaan hasan osman suleyman burhan orhan kenan sinan erkan " +
            "kahraman uzman eleman kapidan tarhan hanimeli seyhan ceyhan ermeni kalkan safran reyhan katran imren seren ceren sevgiden evren eren egemen ozden yildan gunden saten " +
            "dugmeden eldiven merdiven sirin gelin tren fren krem semen maden nuden lezzetten antrenman kalkmadan yatmadan masadan arabadan kutudan depodan kargodan bankadan postadan"
        ).split(" ").toSet()
    private val QUESTION_TASK = Regex("$L(?:m[iu]|nerede|nereden|nasil|ne\\s+kadar|kacta|kac)$R.*$L(?:sor|bak|ogren|arastir|kontrol\\s+et)$R")
    private val PART_MORE = Regex("\\s+(?:yarisi|arasi|molasi|tatili|vakti|saati)(?:n[a-z]+)?$R")
    private val PARTS = setOf("sabah", "oglen", "ogle", "ikindi", "aksam", "gece")
    private val PERSON = Regex("(?:donusu|cikisi|ustu|annesi|babasi|hepsi|kendisi|ikisi|birisi|digeri|kimisi|cogu|oteki|beriki|kendi)(?:n[a-z]*)?")
    private val POSSESSIVE_VOWEL = Regex("[a-z]{2,}[aeiu]s[iu](?:(n[a-z]+)|)")
    private val POSSESSIVE_CASE = Regex("[a-z]{3,}[^aeiu][iu]n(?:[ae]|d[ae](?:n|ki)?|[iu]n|l[ae])")
    private val POSSESSIVE = Regex("[a-z]{2,}[^aeiuy][iu]")
    private val POSSESSIVE_ANY = Regex("(?:[aeiu]s[iu]|[^aeiuy][iu])$")
    /** Akşam ya da sabah gerçekten alınan, atılan, içilen şeyler: "akşam ilacı al" */
    private val OBJECT = Regex("^(?:ilac|hap|ekmeg|cop|siparis|paket|sut|vitamin|surub|cocug|cocuklar|fatura|bebeg|kopeg|kediler|misafir|arabayi)[iu]?$|l[ae]r[iu]$")
    private val SHOPS = ("al bak bul sor ara arastir ogren sec indir incele listele karsilastir oku izle siparis yenile iste takvimi yaptir ogret kaydet bastir paylas kes " +
        "oluştur hesapla topla duzenle gez dene").split(" ").toSet()
    /** "değiştirt", "söktür": sözlükte olmayan ettirgen buyruklar */
    private val CAUSES = Regex("[a-z]{2,}(?:t[iu]rt|d[iu]rt|t[iu]r|d[iu]r|l[ae]t|l[ae]n|l[ae])")
    private val ACTS = ("ac kapat sondur yak ic cikar unutma doldur sula kilitle at birak ver hazirla yika temizle boşalt bosalt calistir demle kontrol sur as topla gonder ode git ugra " +
        "ara besle gezdir uyandir yatir").split(" ").toSet() - setOf("ara", "topla")
    private const val WHEN = "(?:rken|[iu]nc[ae]|[dt][iu]g[iu]nd[ae]|[dt][iu]g[iu]md[ae]|[dt][iu]g[iu]m(?=\\s+(?:gibi|an|zaman)$R)|(?:m[ae]d[ae]n)(?=\\s+(?:once|evvel)$R)|[dt][iu]kt[ae]n(?=\\s+(?:hemen\\s+)?sonra$R))"
    private val EVENT = Regex(
        "$L([a-z']+\\s+)?(?:([a-z]{2,}$WHEN(?:\\s+(?:hemen\\s+)?(?:once|evvel|sonra|gibi|an|zaman))?)$R|([a-z]{3,}[dt][ae]n\\s+(?:hemen\\s+)?(?:sonra|once)$R))"
    )
    private val NOT_EVENT = setOf(
        "erken", "derken", "varken", "yokken", "iken", "gerekirken", "olunca", "deyince", "gelince", "gorunce", "ondan", "bundan", "sundan", "birden", "yeterince", "boyunca", "olmadan", "durmadan",
        "bakinca", "dusununce", "gerekince", "bitmeden", "karinca", "ozunca", "olurken", "daginca", "salinca",
    ) - setOf("gelince", "bitmeden")
    /** "gelirse", "yağarsa": koşul, vakit değil. */
    private val UNSURE = Regex("^(?:ondan|bundan|sundan|oncekinden|digerinden)")
    private val LEAD = setOf("yarin", "bugun", "gunu", "pazartesi", "sali", "carsamba", "persembe", "cuma", "cumartesi", "pazar", "gun", "ici", "sonu", "haftaya", "sabah")
}
