package com.yuererg.cabuknot

import com.yuererg.cabuknot.core.EntryParser
import com.yuererg.cabuknot.core.Kind
import com.yuererg.cabuknot.core.Suggest
import com.yuererg.cabuknot.core.Suggestion
import com.yuererg.cabuknot.core.fold
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ErrorCollector

class EntryParserTest {
    private val zone = ZoneId.of("Europe/Istanbul")
    private val parser = EntryParser(zone)
    private val format = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    /** 25 Aralık 2026 cuma, 10:00 */
    private fun parse(s: String, now: String = "2026-12-25T10:00") =
        parser.parse(s, LocalDateTime.parse(now).atZone(zone).toInstant().toEpochMilli())

    /** İlk yanlışta durmaz; bir testteki bütün yanlış cümleler birlikte görünür. */
    @get:Rule val errors = ErrorCollector()
    private fun check(block: () -> Unit) = try { block() } catch (e: AssertionError) { errors.addError(e) }

    private fun alarm(s: String, at: String, text: String, now: String = "2026-12-25T10:00") = check {
        val e = parse(s, now)
        assertEquals(s, Kind.ALARM, e.kind)
        val actual = LocalDateTime.ofInstant(Instant.ofEpochMilli(e.alarmAt), zone).format(format)
        assertEquals(s, if (at.length == 16) "$at:00" else at, actual)
        assertEquals(s, text, e.text)
    }

    private fun todo(vararg all: String) = all.forEach { s -> check {
        val e = parse(s)
        assertEquals(s, Kind.TODO, e.kind)
        assertEquals(s, 0L, e.alarmAt)
        assertEquals(s, s, e.text)
    } }

    @Test fun `saat`() {
        alarm("mehmeti ara 15.00", "2026-12-25 15:00", "mehmeti ara")
        alarm("15:45 toplantı", "2026-12-25 15:45", "toplantı")
        alarm("ilaç 09.30", "2026-12-26 09:30", "ilaç")
        alarm("saat 15.00 ara", "2026-12-25 15:00", "ara")
        alarm("15.00'te ara", "2026-12-25 15:00", "ara")
        alarm("15.00’te ara", "2026-12-25 15:00", "ara")
        alarm("15.00te ara", "2026-12-25 15:00", "ara")
        alarm("15.00 te ara", "2026-12-25 15:00", "ara")
        alarm("15.00 gibi ara", "2026-12-25 15:00", "ara")
        alarm("00.30 maç", "2026-12-26 00:30", "maç")
        alarm("24.00 kutlama", "2026-12-26 00:00", "kutlama")
        alarm("15.00", "2026-12-25 15:00", "Hatırlatma")
    }

    @Test fun `konusma dili`() {
        alarm("saat 15 te ara", "2026-12-25 15:00", "ara")
        alarm("saat 8'de ara", "2026-12-25 20:00", "ara")
        alarm("saat 8'de ara", "2026-12-26 08:00", "ara", now = "2026-12-25T21:00")
        alarm("akşam 8 de ara", "2026-12-25 20:00", "ara")
        alarm("Akşam 8'de Mehmet'i ara", "2026-12-25 20:00", "Mehmet'i ara")
        alarm("bu akşam 8 buçukta maç", "2026-12-25 20:30", "maç")
        alarm("AKŞAM 8 ARA", "2026-12-25 20:00", "ARA")
        alarm("sabah 9 ekmek al", "2026-12-26 09:00", "ekmek al")
        alarm("öğlen 1'de yemek", "2026-12-25 13:00", "yemek")
        alarm("öğleden sonra 3'te doktor", "2026-12-25 15:00", "doktor")
        alarm("gece 11 ilaç", "2026-12-25 23:00", "ilaç")
        alarm("gece 12'de ara", "2026-12-26 00:00", "ara")
        alarm("3'te ara", "2026-12-25 15:00", "ara")
        alarm("3.30 toplantı", "2026-12-25 15:30", "toplantı")
        alarm("03.30 tren", "2026-12-26 03:30", "tren")
        alarm("5 buçukta çay", "2026-12-25 17:30", "çay")
        alarm("saat yedide ara", "2026-12-25 19:00", "ara")
        alarm("saat on bir buçukta ara", "2026-12-25 11:30", "ara")
        alarm("akşam mehmeti ara 8.30", "2026-12-25 20:30", "akşam mehmeti ara")
    }

    @Test fun `sure`() {
        alarm("10 dk sonra çay", "2026-12-25 10:10", "çay")
        alarm("10dk sonra çay", "2026-12-25 10:10", "çay")
        alarm("çay 5 saniye sonra", "2026-12-25 10:00:05", "çay")
        alarm("1 saat 30 dk sonra fırın", "2026-12-25 11:30", "fırın")
        alarm("1.5 saat sonra ara", "2026-12-25 11:30", "ara")
        alarm("1,5 saat sonra ara", "2026-12-25 11:30", "ara")
        alarm("yarım saat sonra ara", "2026-12-25 10:30", "ara")
        alarm("bir buçuk saat sonra ara", "2026-12-25 11:30", "ara")
        alarm("on beş dakika sonra ara", "2026-12-25 10:15", "ara")
        alarm("İKİ SAAT SONRA ARA", "2026-12-25 12:00", "ARA")
        alarm("3 gün sonra ara", "2026-12-28 10:00", "ara")
        alarm("3 gün sonra 15.00 ara", "2026-12-28 15:00", "ara")
        alarm("2 hafta sonra ara", "2027-01-08 10:00", "ara")
        alarm("1 gün 2 saat sonra ara", "2026-12-26 12:00", "ara")
        alarm("10 dk sonra", "2026-12-25 10:10", "Hatırlatma")
    }

    @Test fun `tarih`() {
        alarm("yarın 9.30 toplantı", "2026-12-26 09:30", "toplantı")
        alarm("YARIN 9.30 toplantı", "2026-12-26 09:30", "toplantı")
        alarm("yarin aksam 8 ara", "2026-12-26 20:00", "ara")
        alarm("yarın saat 3'te ara", "2026-12-26 15:00", "ara")
        alarm("yarın gece 2'de maç", "2026-12-27 02:00", "maç")
        alarm("bugün 15.00 ara", "2026-12-25 15:00", "ara")
        alarm("öbür gün 14.00 ara", "2026-12-27 14:00", "ara")
        alarm("12.05.2027 14.00 sınav", "2027-05-12 14:00", "sınav")
        alarm("12 mayıs 14.00 sınav", "2027-05-12 14:00", "sınav")
        alarm("31 Aralık 23.59 kutla", "2026-12-31 23:59", "kutla")
        alarm("29 şubat 10.00 doğum günü", "2028-02-29 10:00", "doğum günü")
        alarm("salı 14.00 ders", "2026-12-29 14:00", "ders")
        alarm("cuma 9.00 ders", "2027-01-01 09:00", "ders")
        alarm("cuma 15.00 ders", "2026-12-25 15:00", "ders")
        alarm("haftaya cuma 15.00 ders", "2027-01-01 15:00", "ders")
        alarm("cumartesi günü 11.00 maç", "2026-12-26 11:00", "maç")
        alarm("haftaya 11.00 maç", "2027-01-01 11:00", "maç")
    }

    @Test fun `saat olmayan sayilar alarm kurmaz`() {
        todo(
            "ekmek al", "ekmek 12.50 tl", "süt ₺12.50", "12.50₺ borç", "2.50 kg elma", "sürüm 1.20.3", "v1.20",
            "ara 0532.12.34", "2 saat 15 dk sürer", "akşam 2 yumurta al", "sabah 2 ekmek al", "3'te 1 oranında",
            "99.99 indirim", "12.75 not", "yemekten sonra ara", "sonra", "", "pazardan elma al",
            "99999999999 dk sonra", "0 dk sonra",
        )
    }

    @Test fun `eksik ya da gecmis zaman aciklanir`() {
        for (s in listOf("yarın sınav var", "bugün 9.00 ara", "31.02.2027 10.00 ara", "12.05.2027 sınav")) {
            val e = parse(s)
            assertEquals(s, Kind.TODO, e.kind)
            assertEquals(s, s, e.text)
            assertNotNull(s, e.hint)
        }
        assertNull(parse("pazar alışverişi").hint)
        assertNotNull(parse("her gün ilaç").hint)
        assertNotNull(parse("her yıl 10.00 kombi bakımı").hint)
    }

    @Test fun `anlami saate bagli cumle bozulmaz`() {
        alarm("15.00'e kadar bitir", "2026-12-25 14:30", "15.00'e kadar bitir")
        alarm("15.00'ten sonra ara", "2026-12-25 15:00", "15.00'ten sonra ara")
        alarm("ders 14.30-15.30", "2026-12-25 14:30", "ders 14.30-15.30")
    }

    @Test fun `fikir`() {
        for (s in listOf("fikir yeni proje 15.00", "Fikir: yeni proje 15.00", "FİKİR yeni proje 15.00", "FIKIR - yeni proje 15.00")) {
            val e = parse(s)
            assertEquals(s, Kind.IDEA, e.kind)
            assertEquals(s, "yeni proje 15.00", e.text)
        }
        assertEquals(Kind.TODO, parse("fikirleri topla").kind)
        assertEquals("fikir", parse("fikir").text)
    }

    @Test fun `her saatte gelecekteki bir an bulunur`() {
        val samples = listOf("saat 8'de x", "3'te x", "9.30 x", "00.00 x", "gece 12 x", "gece 3 x", "akşam 7 x", "öğlen 12 x", "cuma 9.00 x")
        for (h in 0..23) for (m in listOf(0, 29, 30, 59)) for (s in samples) {
            val now = LocalDateTime.of(2026, 12, 25, h, m).atZone(zone).toInstant().toEpochMilli()
            val e = parser.parse(s, now)
            assertEquals("$s $h:$m", Kind.ALARM, e.kind)
            assertTrue("$s $h:$m", e.alarmAt > now)
            assertEquals("x", e.text)
        }
    }

    @Test fun `rastgele metin cokmez`() {
        val parts = listOf(
            "saat", "15", "15.00", "yarım", "buçuk", "sonra", "dk", "gün", "haftaya", "'te", "99.99", ".", ":", "'", "akşam", "gece",
            "9.00 ve 21.00", "ve", ",", "her", "salı", "günleri", "saatte bir", "ayın", "geçe", "kala", "8'i", "sabaha", "12.05", "hatırlat", "31", "şubat", "2027", "on", "bir", "İ", "😀", "\n", "cuma", "0", "fikir", "31.12.0000", "9999", "-", "|", "$",
        )
        val random = java.util.Random(7)
        repeat(60_000) {
            val s = (0..random.nextInt(7)).joinToString(if (random.nextBoolean()) " " else "") { parts[random.nextInt(parts.size)] }
            parser.parseAll(s)
            val e = parse(s)
            if (s.isNotBlank()) assertTrue("[$s]", e.text.isNotBlank())
            assertEquals(s.length, fold(s).length)
        }
    }

    @Test fun `hazir sure dugmesi ustuste eklemez`() {
        assertEquals("çay 10 dk sonra", EntryParser.withDelay("çay ", "10 dk sonra"))
        assertEquals("çay 30 dk sonra", EntryParser.withDelay("çay 10 dk sonra", "30 dk sonra"))
        assertEquals("1 saat sonra", EntryParser.withDelay("", "1 saat sonra"))
    }

    private fun repeat(s: String, label: String, at: String, text: String) {
        alarm(s, at, text)
        check { assertEquals(s, label, parse(s).repeat?.label) }
    }

    @Test fun `tekrar`() {
        repeat("her gün 9.00 ilaç", "her gün", "2026-12-26 09:00", "ilaç")
        repeat("hergün saat 21.30 ilaç", "her gün", "2026-12-25 21:30", "ilaç")
        repeat("HER GÜN 9.00 İLAÇ", "her gün", "2026-12-26 09:00", "İLAÇ")
        repeat("her sabah 7'de kalk", "her gün", "2026-12-26 07:00", "kalk")
        repeat("akşamları 8'de yürüyüş", "her gün", "2026-12-25 20:00", "yürüyüş")
        repeat("her akşam ilaç", "her gün", "2026-12-25 19:00", "ilaç")
        repeat("hafta içi 7.30 kalk", "hafta içi", "2026-12-28 07:30", "kalk")
        repeat("hafta içi her gün 7.30 kalk", "hafta içi", "2026-12-28 07:30", "kalk")
        repeat("hafta sonları 11.00 spor", "hafta sonları", "2026-12-26 11:00", "spor")
        repeat("her salı 14.00 ders", "her salı", "2026-12-29 14:00", "ders")
        repeat("her hafta salı 14.00 ders", "her salı", "2026-12-29 14:00", "ders")
        repeat("salı ve perşembe günleri 14.00 ders", "her salı, perşembe", "2026-12-29 14:00", "ders")
        repeat("pazartesi, çarşamba, cuma 18.00 spor", "her pazartesi, çarşamba, cuma", "2026-12-25 18:00", "spor")
        repeat("cumaları 13.00 toplantı", "her cuma", "2026-12-25 13:00", "toplantı")
        repeat("her cuma gece 1'de maç", "her cumartesi", "2026-12-26 01:00", "maç")
        repeat("her ayın 15'i 10.00 kira", "her ayın 15. günü", "2027-01-15 10:00", "kira")
        repeat("her ayın 1'inde saat 10'da kira", "her ayın 1. günü", "2027-01-01 10:00", "kira")
        repeat("6 saatte bir ilaç", "6 saatte bir", "2026-12-25 16:00", "ilaç")
        repeat("her 8 saatte bir 7.00 ilaç", "8 saatte bir", "2026-12-25 15:00", "ilaç")
        repeat("2 saatte bir su iç", "2 saatte bir", "2026-12-25 12:00", "su iç")
        repeat("3 günde bir 10.30 çiçek sula", "3 günde bir", "2026-12-25 10:30", "çiçek sula")
        repeat("gün aşırı 20.00 ilaç", "2 günde bir", "2026-12-25 20:00", "ilaç")
    }

    @Test fun `soylenen dakikalar`() {
        alarm("8'i 10 geçe ara", "2026-12-25 20:10", "ara")
        alarm("akşam 8'e 10 kala ara", "2026-12-25 19:50", "ara")
        alarm("sekize çeyrek kala ara", "2026-12-25 19:45", "ara")
        alarm("yediyi yirmi geçe ara", "2026-12-25 19:20", "ara")
        alarm("saat 1530 toplantı", "2026-12-25 15:30", "toplantı")
        alarm("saat 15 30 toplantı", "2026-12-25 15:30", "toplantı")
        alarm("yedide ara", "2026-12-25 19:00", "ara")
        alarm("beşte ara", "2026-12-25 17:00", "ara")
        alarm("8 gibi ara", "2026-12-25 20:00", "ara")
    }

    @Test fun `gun bolumunden saat secilir`() {
        alarm("yarın sabah ara", "2026-12-26 09:00", "ara")
        alarm("bu akşam ekmek al", "2026-12-25 19:00", "ekmek al")
        alarm("akşama ekmek al", "2026-12-25 19:00", "ekmek al")
        alarm("salı öğleden sonra doktor", "2026-12-29 15:00", "doktor")
        alarm("birazdan ara", "2026-12-25 10:15", "ara")
        assertNotNull(parse("yarın sabah ara").hint)
    }

    @Test fun `daha cok tarih ve sure`() {
        alarm("yarım saate çık", "2026-12-25 10:30", "çık")
        alarm("10 dakikaya ara", "2026-12-25 10:10", "ara")
        alarm("1 saat 15 dakikaya ara", "2026-12-25 11:15", "ara")
        alarm("2 ay sonra 9.00 muayene", "2027-02-25 09:00", "muayene")
        alarm("12.05 14.00 sınav", "2027-05-12 14:00", "sınav")
        alarm("12/05 14.00 sınav", "2027-05-12 14:00", "sınav")
        alarm("12 mayıs çarşamba 14.00 sınav", "2027-05-12 14:00", "sınav")
        alarm("ayın 28'inde 10.00 fatura", "2026-12-28 10:00", "fatura")
        alarm("gelecek hafta salı 14.00 ders", "2026-12-29 14:00", "ders")
        alarm("haftaya bugün 14.00 ders", "2027-01-01 14:00", "ders")
        alarm("hafta sonu 11.00 maç", "2026-12-26 11:00", "maç")
        alarm("cumaya kadar bitir 15.00", "2026-12-25 15:00", "cumaya kadar bitir")
        alarm("cuma namazı 13.00", "2026-12-25 13:00", "cuma namazı")
        alarm("12.05 ilaç", "2026-12-25 12:05", "ilaç")
    }

    @Test fun `komut sozleri nottan cikar`() {
        alarm("bana yarın 9.00'da ilacı hatırlat", "2026-12-26 09:00", "ilacı")
        alarm("7.30'a alarm kur", "2026-12-26 07:30", "Hatırlatma")
        alarm("yarın 7.30 için alarm kur", "2026-12-26 07:30", "Hatırlatma")
        alarm("Yarın 3'te buluşalım mı?", "2026-12-26 15:00", "buluşalım mı?")
    }

    /** Sayıdan ayrı yazılan ek saat eki de olabilir, "dahi" de. */
    @Test fun `ayri yazilan saat eki`() {
        val zone = ZoneId.of("Europe/Istanbul")
        val now = java.time.LocalDateTime.parse("2026-12-25T10:00").atZone(zone).toInstant().toEpochMilli()
        fun at(s: String) = EntryParser(zone).parse(s, now).let { if (it.kind == Kind.ALARM) java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(it.alarmAt), zone).toString() else "-" }
        for ((s, due) in listOf(
            "5 de toplantı" to "2026-12-25T17:00", "toplantı 15 de" to "2026-12-25T15:00", "mehmeti 5 de ara" to "2026-12-25T17:00",
            "beni 6 da kaldır" to "2026-12-26T06:00", "her gün 9 da ilaç" to "2026-12-26T09:00", "09.00 da ilaç al" to "2026-12-26T09:00",
            "17 den sonra ali yi ara" to "2026-12-25T17:00", "yarın 5 den sonra annemi ara" to "2026-12-26T17:00", "17 den önce bankaya git" to "2026-12-25T16:30",
            "17.00 ye kadar faturayı öde" to "2026-12-25T16:30", "beş de toplantı" to "2026-12-25T17:00",
            "kat 5 de asansör bozuk" to "-", "sınıf 10 da ders notu" to "-", "2 ekmek 1 de süt al" to "-", "ekmek 2 de süt al" to "-",
            "10 da 9 u bozuk" to "-", "otobüs 5 de kalkıyor" to "-", "matematik 2 den sonra fizik çalış" to "-",
        )) assertEquals(s, due, at(s))
        assertEquals("17 den sonra ali yi ara", EntryParser(zone).parse("17 den sonra ali yi ara", now).text)
    }

    @Test fun `yaniltici cumleler alarm kurmaz`() {
        todo(
            "Beste'yi ara", "beste yap", "üçte biri bitti", "ikide bir arıyor", "akşam yemeği yap", "gece lambası al", "ona 10 var",
            "sürüm 1.20", "sayfa 12.15", "fiyat 12.50", "12.50 liraya al", "bir de süt al", "onda kaldı", "her şeyi topla",
            "haftada bir", "yarın akşam yemeği yap", "akşama kadar bitir", "2.30 saat sürer", "1/2 ekmek",
        )
        assertEquals("15.00 olan", parse("not: 15.00 olan").text)
        assertEquals(Kind.TODO, parse("not: 15.00 olan").kind)
    }

    @Test fun `birden cok saat`() {
        fun all(s: String, vararg at: String, text: String) = check {
            val e = parser.parseAll(s, LocalDateTime.parse("2026-12-25T10:00").atZone(zone).toInstant().toEpochMilli())
            assertEquals(s, at.toList(), e.map { LocalDateTime.ofInstant(Instant.ofEpochMilli(it.alarmAt), zone).toString() })
            assertTrue(s, e.all { it.text == text })
        }
        all("9.00 ve 21.00 ilaç", "2026-12-25T21:00", "2026-12-26T09:00", text = "ilaç")
        all("her gün saat 8'de ve 20'de ilaç", "2026-12-25T20:00", "2026-12-26T08:00", text = "ilaç")
        all("ilaç 8.00, 14.00, 20.00", "2026-12-25T14:00", "2026-12-25T20:00", "2026-12-26T08:00", text = "ilaç")
        all("yarın 3 ve 5'te ara", "2026-12-26T15:00", "2026-12-26T17:00", text = "ara")
        all("mehmeti ara 15.00", "2026-12-25T15:00", text = "mehmeti ara")
        check { assertEquals(1, parser.parseAll("2 ve 3 numara").size) }
        // Ayrı işler ayrı alarmdır.
        check { assertEquals(listOf("fizik", "devre"), parser.parseAll("Salı 9:00 fizik, 11:00 devre").map { it.text }) }
        check { assertNull(parse("yarın 13.00-15.00 arası kargo").hint) }
    }

    @Test fun `gunluk cumleler`() {
        alarm("cumartesi akşamı 7'de yemek", "2026-12-26 19:00", "yemek")
        alarm("beni 7'de uyandır", "2026-12-26 07:00", "beni uyandır")
        alarm("yarın 6'da kalk", "2026-12-26 06:00", "kalk")
        alarm("ikindi 4'te ara", "2026-12-25 16:00", "ara")
        alarm("Yarın saat 3 gibi Ahmet'le buluşma", "2026-12-26 15:00", "Ahmet'le buluşma")
        alarm("31 aralık gece 12 kutlama", "2027-01-01 00:00", "kutlama")
        repeat("hafta içi her sabah 7'de kalk", "hafta içi", "2026-12-28 07:00", "kalk")
        repeat("her hafta 9.00 temizlik", "haftada bir", "2026-12-26 09:00", "temizlik")
        todo("TL 15.00 kahve", "yarım saat ders çalış", "0555 123 45 67 ara", "saat kaçta geleceğini sor")
    }

    /** cumleler.txt: cümle|tür|zaman|tekrar|not|güven. Zamanlar 25 Aralık 2026 cuma 10:00'a göredir. */
    @Test fun `cumle listesi`() {
        val now = LocalDateTime.parse("2026-12-25T10:00").atZone(zone).toInstant().toEpochMilli()
        val minute = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        val lines = javaClass.getResourceAsStream("/cumleler.txt")!!.bufferedReader().readLines().filter { it.isNotBlank() }
        assertTrue(lines.size > 700)
        for (line in lines) check {
            val (sentence, kind, times, repeat, note) = line.split("|")
            val entries = parser.parseAll(sentence, now)
            val e = entries.first()
            val actual = listOf(
                when (e.kind) { Kind.ALARM -> "ALARM"; Kind.TODO -> "YAPILACAK"; Kind.IDEA -> "FIKIR" },
                if (e.kind != Kind.ALARM) "-" else entries.joinToString(";") {
                    LocalDateTime.ofInstant(Instant.ofEpochMilli(it.alarmAt), zone).format(minute)
                },
                e.repeat?.run {
                    if (everyMin > 0) "DK:$everyMin" else if (monthDay > 0) "AY:$monthDay" else if (yearDay > 0) "YIL:$yearDay"
                    else "GUN:" + (0..6).filter { days and (1 shl it) != 0 }.joinToString(",") { "${it + 1}" }
                }?.plus(if (e.repeat!!.until > 0) ">" + LocalDate.ofEpochDay(e.repeat!!.until) else "") ?: "-",
                fold(e.text),
            )
            assertEquals(sentence, listOf(kind, times, repeat, fold(note)), actual)
        }
    }

    /** Yazım biçimi anlamı değiştirmez: boşluk, noktalama, simge, büyük harf, nezaket. */
    @Test fun `kenar isaretleri sonucu degistirmez`() {
        val forms = listOf<(String) -> String>({ "$it." }, { "$it!" }, { "$it 😊" }, { "- $it" }, { "\"$it\"" }, { "$it lütfen" }, { it.replace(" ", "  ") }, { it.replaceFirst(" ", "\n") })
        for (s in listOf("yarın 15.00te mehmeti ara", "her gün 9.00 ilaç", "2 saatte bir su iç", "balkona küçük bir masa koysak güzel olur", "ekmek al", "sabahları kahve içmeden uyanamıyorum")) {
            val want = parser.parseAll(s).map { listOf(it.kind, it.repeat, it.silent) }
            for (f in forms) check { assertEquals(f(s), want, parser.parseAll(f(s)).map { listOf(it.kind, it.repeat, it.silent) }) }
        }
        check { assertEquals("su iç 😊", parse("su iç 15.00 😊").text) }
        check { assertEquals("süt al\nekmek al", parse("süt al\nekmek al").text) }
    }

    /** Alt ajanların çekirdeği görmeden yazdığı cümlelerden doğru çıkanlar. */
    @Test fun `duştan sonraki sure su andan sayilmaz`() {
        check { assertEquals(Kind.TODO, parse("duştan 10 dk sonra krem sür").kind) }
        check { assertEquals(Kind.ALARM, parse("fırından 20 dakika sonra ekmeği al").kind) }
    }

    /** cümle|tür|zaman|tekrar|S ya da -|not|öneri */
    @Test fun `sessiz istekler ve oneriler`() {
        val now = LocalDateTime.parse("2026-12-25T10:00").atZone(zone).toInstant().toEpochMilli()
        val minute = DateTimeFormatter.ofPattern("dd.MM HH.mm")
        val lines = javaClass.getResourceAsStream("/oneriler.txt")!!.bufferedReader().readLines().filter { it.isNotBlank() }
        assertTrue(lines.size > 2000)
        for (line in lines) check {
            val want = line.split("|")
            val entries = parser.parseAll(want[0], now)
            val e = entries.first()
            val repeat = e.repeat?.run {
                val days = (0..6).filter { days and (1 shl it) != 0 }.joinToString("") { "${it + 1}" }
                val name = if (everyMin > 0) "D$everyMin" else if (monthDay > 0) "M$monthDay" else if (yearDay > 0) "YIL" else "H$days"
                name + if (until > 0) ">" + LocalDate.ofEpochDay(until).format(DateTimeFormatter.ofPattern("dd.MM")) else ""
            }
            val actual = listOf(
                when (e.kind) { Kind.ALARM -> "A"; Kind.TODO -> "Y"; Kind.IDEA -> "F" },
                if (e.kind != Kind.ALARM) "-" else entries.joinToString(";") { LocalDateTime.ofInstant(Instant.ofEpochMilli(it.alarmAt), zone).format(minute) },
                repeat ?: "-", if (e.silent) "S" else "-", e.text,
                when (Suggest.of(want[0], e)) { Suggestion.SILENT -> "SESSIZ"; Suggestion.IDEA -> "FIKIR"; Suggestion.TODO -> "YAPILACAK"; Suggestion.ALARM -> "ALARM"; Suggestion.SPLIT -> "BOL"; null -> "-" },
            )
            assertEquals(want[0], want.drop(1), actual)
        }
    }

    @Test fun `listeden sonra bulunanlar`() {
        alarm("3 çeyrek saate ara", "2026-12-25 10:45", "ara")
        alarm("yarın 10 da toplantım var", "2026-12-26 10:00", "toplantım var")
        alarm("toplantı 15.00 10 dk önce haber ver", "2026-12-25 14:50", "toplantı 15.00")
        alarm("15 dk içinde ara", "2026-12-25 10:15", "15 dk içinde ara")
        alarm("15 dakika ya ara", "2026-12-25 10:15", "ara")
        repeat("her ayın son günü 17.00 rapor", "her ayın son günü", "2026-12-31 17:00", "rapor")
        repeat("günde bir kez 21.00 ilaç", "her gün", "2026-12-25 21:00", "ilaç")
        // Sonu geçmiş zaman eki gibi biten adlar alarmı engellemesin.
        for (word in listOf("denetim", "eğitim", "kedi", "fındık", "lastik", "satış", "oruç", "yemiş", "yardım", "iş", "Bitlis", "pratik")) {
            alarm("yarın 10.00 $word", "2026-12-26 10:00", word)
        }
        todo("annem 5'te geldi", "dün gece 3'te uyudum", "ali 10 dakika önce çıktı", "her ayın ilk pazartesisi 10.00 toplantı")
    }

    @Test fun `bucuklu ve dakikali araliklar`() {
        for (every in listOf("2.30 saatte bir", "2:30 saatte bir", "2.5 saatte bir", "2 saat 30 dakikada bir", "2 saat 30 dk'da bir", "2.30 saat arayla")) {
            repeat("$every ilaç", "2 saat 30 dakikada bir", "2026-12-25 12:30", "ilaç")
        }
        repeat("2.75 saatte bir ilaç", "2 saat 45 dakikada bir", "2026-12-25 12:45", "ilaç")
        repeat("1 saat 15 dakikada bir su iç", "1 saat 15 dakikada bir", "2026-12-25 11:15", "su iç")
        alarm("2.30 saat sonra ara", "2026-12-25 12:30", "ara")
        alarm("2.30da ilaç", "2026-12-25 14:30", "ilaç")
    }

    @Test fun `son saatten once calar`() {
        alarm("17.00ye kadar faturayı öde", "2026-12-25 16:30", "17.00ye kadar faturayı öde")
        alarm("en geç 17.00de faturayı öde", "2026-12-25 16:30", "en geç 17.00de faturayı öde")
        alarm("en geç yarın 17.00de faturayı öde", "2026-12-26 16:30", "en geç 17.00de faturayı öde")
        alarm("gece 00.15e kadar ödevi yükle", "2026-12-25 23:45", "gece 00.15e kadar ödevi yükle")
        // Yarım saat kalmadıysa on dakika önce, o da geçtiyse tam saatinde.
        alarm("10.20ye kadar ara", "2026-12-25 10:10", "10.20ye kadar ara")
        alarm("10.05e kadar ara", "2026-12-25 10:05", "10.05e kadar ara")
        // Süren iş o saatte biter, aralığın sonu son saat değildir.
        alarm("17.00ye kadar çalış", "2026-12-25 17:00", "17.00ye kadar çalış")
        alarm("halı saha 21.00den 22.00ye kadar", "2026-12-25 21:00", "halı saha 21.00den kadar")
        repeat("her hafta içi 18.00e kadar rapor ver", "hafta içi", "2026-12-25 17:30", "18.00e kadar rapor ver")
    }

    @Test fun `yillik ve bitisi belli tekrar`() {
        repeat("her yıl 14 mart 10.00 doğum günü", "her yıl 14 Mart", "2027-03-14 10:00", "doğum günü")
        repeat("her 14 martta 10.00 doğum günü", "her yıl 14 Mart", "2027-03-14 10:00", "doğum günü")
        repeat("yılda bir 5 ocak 9.00 sigorta", "her yıl 5 Ocak", "2027-01-05 09:00", "sigorta")
        repeat("her yıl 25 aralık 9.00 kutlama", "her yıl 25 Aralık", "2027-12-25 09:00", "kutlama")
        fun last(s: String) = parse(s).repeat?.until?.let { LocalDate.ofEpochDay(it).toString() }
        for ((s, day) in listOf(
            "10 gün boyunca 9.00 antibiyotik" to "2027-01-04", "1 hafta her gün 9.00 antibiyotik" to "2027-01-01",
            "5 ocağa kadar her gün 9.00 ilaç" to "2027-01-05", "2 ay boyunca her pazartesi 10.00 toplantı" to "2027-02-27",
            "on beş gün boyunca 9.00 ilaç" to "2027-01-09", "yarından itibaren 3 gün boyunca 9.00 ilaç" to "2026-12-28",
            "mart sonuna kadar her cuma 17.00 rapor" to "2027-03-31", "3 gün boyunca 8 saatte bir ilaç" to "2026-12-27",
        )) check { assertEquals(s, day, last(s)) }
        check { assertNull(parse("5 ocağa kadar 9.00 ilaç iç").repeat) }
        check { assertNull(parse("10 gün sonra 9.00 dişçi").repeat) }
        check { assertEquals(0L, parse("her 10 günde bir 9.00 filtre").repeat!!.until) }
        todo("3 gün boyunca kamp yap")
    }

    @Test fun `sessiz hatirlatma`() {
        for (s in listOf(
            "15.00te ilaç iç sessiz hatırlat", "sessiz hatırlatma 15.00 ilaç iç", "15.00te ilaç iç bildirimle hatırlat", "Sessiz 15.00 ilaç iç",
            "bildirimle hatırlatma 15.00 ilaç iç", "15.00te sessizce hatırlat ilaç iç", "15.00te sadece bildirim gönder ilaç iç",
            "15.00te ilaç iç bildirim olarak hatırlat", "15.00 ilaç iç sessiz", "15.00te ilaç iç alarm çalmasın", "15.00te ilaç iç bildirim gelsin",
        )) {
            alarm(s, "2026-12-25 15:00", "ilaç iç")
            check { assertTrue(s, parse(s).silent) }
        }
        for (s in listOf("15.00 telefonu sessize al", "15.00 telefon sessiz", "15.00te sessiz oda ayırt", "bildirimle ilgili toplantı 15.00",
            "15.00 müşteriye bildirim gönder", "23.00te ses çıkarmadan kapıyı kapat")) check { assertTrue(s, parse(s).kind == Kind.ALARM && !parse(s).silent) }
        check { assertTrue(parse("her gün 9.00 vitamin iç sessiz").run { silent && repeat != null }) }
        check { assertTrue(parse("süt al sessiz hatırlat").run { kind == Kind.TODO && hint != null && !silent }) }
    }

    /** Vazgeçme süzgeci gerçek işleri engellemesin. */
    @Test fun `olumsuz gecse de is olanlar`() {
        alarm("telefon çekmiyor 18.00de servisi ara", "2026-12-25 18:00", "telefon çekmiyor servisi ara")
        alarm("yarın 9da toplantıda olmayacağım, notları iste", "2026-12-26 09:00", "toplantıda olmayacağım, notları iste")
        alarm("arabayı servise bıraktım 17.00de al", "2026-12-25 17:00", "arabayı servise bıraktım al")
        alarm("yarın 10.30 dişçi, gecikme olmaz", "2026-12-26 10:30", "dişçi, gecikme olmaz")
        alarm("daire 12.30 emlakçı", "2026-12-25 12:30", "daire emlakçı")
        alarm("20 tl 14.00te ver", "2026-12-25 14:00", "20 tl ver")
        alarm("yarın kapalı çarşı 14.00", "2026-12-26 14:00", "kapalı çarşı")
        alarm("üçte uçak kalkıyor", "2026-12-25 15:00", "uçak kalkıyor")
        alarm("ilacı 9.00da içtim 15.00te tekrar iç", "2026-12-25 15:00", "ilacı 9.00da içtim tekrar iç")
        todo("18.00deki servisi kullanmayacağım", "15 dakikaya yetiştiremem bu işi")
    }

    @Test fun `gece de`() {
        for (s in listOf("3 saatte bir bebeği besle gece de", "gece dahil 3 saatte bir bebeği besle", "3 saatte bir gece gündüz bebeği besle")) {
            repeat(s, "3 saatte bir", "2026-12-25 13:00", "bebeği besle")
            check { assertTrue(s, parser.parse(s, LocalDateTime.parse("2026-12-25T10:00").atZone(zone).toInstant().toEpochMilli()).repeat!!.night) }
        }
        repeat("3 saatte bir gece kremini kontrol et", "3 saatte bir", "2026-12-25 13:00", "gece kremini kontrol et")
        repeat("6 saatte bir ilaç gece de", "6 saatte bir", "2026-12-25 16:00", "ilaç")
        alarm("gece de kapıyı kilitle 23.30", "2026-12-25 23:30", "gece de kapıyı kilitle")
    }

    @Test fun `basinda fikir yazmayan fikirler`() {
        for (s in listOf("iyi fikir balkona masa koymak", "güzel fikir mutfağa raf", "çok güzel fikir arabaya raf", "fikrim var uygulamaya takvim")) check { assertEquals(s, Kind.IDEA, parser.parse(s).kind) }
        todo("iyi fikir ver ahmete", "güzel fikirler kitabını al")
        for (s in listOf("balkona küçük bir masa koysak güzel olur", "uygulamaya karanlık mod eklesek", "salona büyük bir ayna assak nasıl olur",
            "keşke uygulamada takvim görünümü olsa", "bisiklet alsam işe daha hızlı giderim")) check { assertEquals(s, Kind.IDEA, parser.parse(s).kind) }
        todo("doktora gitsem iyi olur", "annemi arasak iyi olur", "indirim olursa kulaklık al", "sarımsak soyulur", "masa lambası al", "kısa bir mesaj yaz")
        alarm("yarın 14.00te sinemaya gitsek güzel olur", "2026-12-26 14:00", "sinemaya gitsek güzel olur")
    }
}
