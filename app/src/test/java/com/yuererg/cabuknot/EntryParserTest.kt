package com.yuererg.cabuknot

import com.yuererg.cabuknot.core.EntryParser
import com.yuererg.cabuknot.core.Kind
import com.yuererg.cabuknot.core.fold
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EntryParserTest {
    private val zone = ZoneId.of("Europe/Istanbul")
    private val parser = EntryParser(zone)
    private val format = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    /** 25 Aralık 2026 cuma, 10:00 */
    private fun parse(s: String, now: String = "2026-12-25T10:00") =
        parser.parse(s, LocalDateTime.parse(now).atZone(zone).toInstant().toEpochMilli())

    private fun alarm(s: String, at: String, text: String, now: String = "2026-12-25T10:00") {
        val e = parse(s, now)
        assertEquals(s, Kind.ALARM, e.kind)
        val actual = LocalDateTime.ofInstant(Instant.ofEpochMilli(e.alarmAt), zone).format(format)
        assertEquals(s, if (at.length == 16) "$at:00" else at, actual)
        assertEquals(s, text, e.text)
    }

    private fun todo(vararg all: String) = all.forEach { s ->
        val e = parse(s)
        assertEquals(s, Kind.TODO, e.kind)
        assertEquals(s, 0L, e.alarmAt)
        assertEquals(s, s, e.text)
    }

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
            "99.99 indirim", "12.75 not", "yemekten sonra ara", "akşam ara", "sonra", "", "pazardan elma al",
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
        assertNotNull(parse("her gün 11.00 ilaç").hint)
    }

    @Test fun `anlami saate bagli cumle bozulmaz`() {
        alarm("15.00'e kadar bitir", "2026-12-25 15:00", "15.00'e kadar bitir")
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
            "31", "şubat", "2027", "on", "bir", "İ", "😀", "\n", "cuma", "0", "fikir", "31.12.0000", "9999", "-", "|", "$",
        )
        val random = java.util.Random(7)
        repeat(60_000) {
            val s = (0..random.nextInt(7)).joinToString(if (random.nextBoolean()) " " else "") { parts[random.nextInt(parts.size)] }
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
}
