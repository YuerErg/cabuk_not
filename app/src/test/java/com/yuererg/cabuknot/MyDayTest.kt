package com.yuererg.cabuknot

import com.yuererg.cabuknot.core.Entry
import com.yuererg.cabuknot.core.EntryParser
import com.yuererg.cabuknot.core.Kind
import com.yuererg.cabuknot.core.Moment
import com.yuererg.cabuknot.core.MyDay
import com.yuererg.cabuknot.core.Place
import com.yuererg.cabuknot.core.Repeat
import com.yuererg.cabuknot.core.Sky
import com.yuererg.cabuknot.core.SkyTime
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Günüm, ezan ve iftar. "Şimdi" 25 Aralık 2026 cuma 10.00'dır. */
class MyDayTest {
    private val zone = ZoneId.of("Europe/Istanbul")
    private val now = LocalDateTime.parse("2026-12-25T10:00").atZone(zone).toInstant().toEpochMilli()
    private val konya = Place("Konya", "Selçuklu", listOf(37.87 to 32.48))

    @After fun reset() {
        MyDay.current = MyDay()
        MyDay.place = null
    }

    private fun read(s: String): Entry = EntryParser(zone).parse(s, now)
    private fun at(s: String) = read(s).let { if (it.kind != Kind.ALARM) "-" else LocalDateTime.ofInstant(Instant.ofEpochMilli(it.alarmAt), zone).toString() }
    private fun own(vararg m: Pair<String, Int>) { MyDay.current = MyDay(own = m.map { Moment(it.first, it.second) }) }

    @Test fun `eklenen vakit baska sozlerle de taninir`() {
        own("Uyanış" to 510, "Yemek" to 1140, "Spor" to 1080)
        assertEquals("2026-12-26T08:30", at("uyanınca su iç"))
        assertEquals("su iç", read("kalkar kalkmaz su iç").text)
        assertEquals("2026-12-26T09:00", at("uyandıktan sonra ilaç"))
        assertEquals("2026-12-26T08:45", at("kalktıktan 15 dk sonra ilaç"))
        assertEquals("2026-12-26T08:00", at("uyanmadan önce kombiyi aç"))
        assertEquals("2026-12-25T19:30", at("yemekten sonra ilaç"))
        assertEquals("2026-12-25T18:20", at("spordan 20 dk sonra duş"))
        assertEquals("her gün", read("her gün uyanınca su iç").repeat!!.label)
    }

    @Test fun `ayni anlamda iki vakit`() {
        own("uyanış" to 510, "kalkış" to 540)
        assertEquals("2026-12-26T08:30", at("uyanınca su iç"))
        assertEquals("2026-12-26T09:00", at("kalkınca su iç"))
        assertEquals(listOf(510, 540), read("gözümü açınca su iç").options)
        own("öğle yemeği" to 750, "akşam yemeği" to 1140)
        assertEquals(listOf(780, 1170), read("yemekten sonra ilaç").options)
        assertEquals("2026-12-25T13:00", at("öğle yemeğinden sonra ilaç"))
        own("akşam yemeği" to 1140)
        assertEquals("2026-12-25T19:30", at("yemekten sonra ilaç"))
    }

    /** Konuşurken: "iftardan 15 dk öncesine alarm kur", "3'ten sonrasına hatırlatıcı koy" */
    @Test fun `konusma ekleri`() {
        own("Yemek" to 1140, "Spor" to 1080)
        MyDay.place = konya
        val from = mapOf(
            "iftardan" to at("iftarda alarm kur"), "sahurdan" to at("sahurda alarm kur"), "öğle ezanından" to at("öğle ezanında alarm kur"),
            "sabah ezanından" to at("sabah ezanında alarm kur"), "yemekten" to "2026-12-25T19:00", "spordan" to "2026-12-25T18:00",
            "3ten" to "2026-12-25T15:00", "3den" to "2026-12-25T15:00", "3'ten" to "2026-12-25T15:00", "15.00ten" to "2026-12-25T15:00",
        ).mapValues { LocalDateTime.parse(it.value) }
        val ways = listOf("önce", "öncesi", "öncesine", "öncesinde", "öncesi için", "önceye").map { it to -1L } +
            listOf("sonra", "sonrası", "sonrasına", "sonrasında", "sonrası için", "sonraya").map { it to 1L }
        for ((word, base) in from) for ((amount, minutes) in listOf("" to 30L, "15 dk " to 15L, "15 dakika " to 15L, "yarım saat " to 30L, "hemen " to 15L))
            for ((way, sign) in ways) for (command in listOf("alarm kur", "hatırlatıcı koy", "bi alarm kursana", "alarm kurar mısın")) {
                val s = "$word $amount$way $command"
                assertEquals(s, base.plusMinutes(sign * minutes).toString(), at(s))
                val note = read(s).text
                assertTrue("$s: $note", if (word[0].isDigit()) note == "Hatırlatma" else note.endsWith(", $minutes dk " + if (sign < 0) "önce" else "sonra"))
            }
        for (s in listOf("yemeğe", "yemek için", "yemek saatine", "yemek vakti için")) assertEquals(s, "2026-12-25T19:00", at("$s alarm kur"))
        assertEquals(at("iftarda alarm kur"), at("iftara alarm kur"))
        assertEquals("2026-12-25T15:00", at("3e alarm kur"))
        assertEquals("2026-12-25T10:15", at("15 dk sonrasına alarm kur"))
        assertEquals("ilaç", read("yemekten 15 dk sonrasında ilaç").text)
        for (s in listOf("yemeğe git", "kapıya alarm kur", "arabaya alarm ekle", "30 yaşından sonrası zor")) assertEquals(s, "-", at(s))
    }

    @Test fun `belli degilse saat sorar`() {
        val e = read("yemekten sonra ilaç")
        assertEquals(listOf(570, 810, 1200), e.options)
        assertEquals("Yemek", e.momentName)
        assertEquals("2026-12-25T13:30", at("yemekten sonra ilaç 13.30"))
        assertEquals("yemekten sonra ilaç", read("yemekten sonra ilaç 13.30").text)
        assertEquals("2026-12-25T18:00", at("8 saatte bir tok karnına ilaç"))
        assertTrue(read("geç saatte ara").hint != null)
    }

    @Test fun `gun bolumu saatleri degisir`() {
        assertEquals("2026-12-25T19:00", at("akşam süt al"))
        MyDay.current = MyDay(parts = mapOf("aksam" to 20 * 60 + 15))
        assertEquals("2026-12-25T20:15", at("akşam süt al"))
        assertEquals("-", at("akşam yemeği için et al"))
        assertEquals("-", at("gece lambası al"))
        assertEquals("2026-12-25T20:15", at("akşam lambayı kapat"))
    }

    /** Diyanet'in yayımladığı vakitler: imsak, güneş, öğle, ikindi, akşam, yatsı. Hesaptaki 3 dakikalık pay çıkarılır. */
    @Test fun `vakitler diyanetle uyusur`() {
        val van = Place("Van", "İpekyolu", listOf(38.49 to 43.38))
        val edirne = Place("Edirne", "Merkez", listOf(41.68 to 26.56))
        val beysehir = Place("Konya", "Beyşehir", listOf(37.68 to 31.72))
        for ((place, day, times) in listOf(
            Triple(konya, "2026-12-01", "06:13 07:39 12:44 15:17 17:38 18:59"), Triple(konya, "2026-12-31", "06:31 07:58 12:58 15:26 17:47 19:09"),
            Triple(konya, "2026-07-01", "03:37 05:24 12:59 16:52 20:23 22:03"), Triple(konya, "2026-07-31", "04:08 05:45 13:01 16:51 20:08 21:38"),
            Triple(konya, "2026-09-17", "05:05 06:26 12:50 16:19 19:03 20:20"), Triple(van, "2026-12-01", "05:31 06:58 12:00 14:31 16:53 18:15"),
            Triple(van, "2026-12-31", "05:49 07:17 12:14 14:41 17:02 18:25"), Triple(edirne, "2026-12-01", "06:42 08:14 13:08 15:29 17:50 19:17"),
            Triple(beysehir, "2026-08-18", "04:35 06:04 13:02 16:47 19:50 21:13"), Triple(beysehir, "2026-07-10", "03:48 05:33 13:03 16:55 20:24 22:01"),
        )) times.split(" ").forEachIndexed { i, time ->
            val kind = listOf(SkyTime.IMSAK, SkyTime.SABAH_SONU, SkyTime.OGLE, SkyTime.IKINDI, SkyTime.AKSAM, SkyTime.YATSI)[i]
            val real = LocalDate.parse(day).atTime(LocalTime.parse(time))
            val ours = Sky.at(kind, LocalDate.parse(day), place).plusMinutes(if (i < 2) 3 else -3)
            assertTrue("${place.label} $day $kind $real $ours", Math.abs(ChronoUnit.MINUTES.between(real, ours)) <= 2)
        }
    }

    @Test fun `sabah ezani imsaktan kirk dakika sonra`() {
        MyDay.place = konya
        val azan = Sky.at(SkyTime.IMSAK, LocalDate.parse("2026-12-26"), konya).plusMinutes(43) // imsakta 3 dakikalık pay var
        for (s in listOf("sabah ezanında kalk", "sabah namazında kalk", "sabah namazına kaldır", "yarın sabah namazına uyandır")) {
            assertTrue(s, Math.abs(ChronoUnit.MINUTES.between(azan, LocalDateTime.parse(at(s)))) <= 1)
        }
        assertEquals(at("sabah ezanında kalk"), LocalDateTime.parse(at("sabah ezanından önce kalk")).plusMinutes(30).toString())
        assertEquals(Sky.at(SkyTime.IMSAK, LocalDate.parse("2026-12-26"), konya).toString(), at("imsakta su iç"))
        // Yazın da güneş doğmadan önce kalır.
        for (day in 1..365L) LocalDate.parse("2026-12-31").plusDays(day).let {
            assertTrue("$it", Sky.at(SkyTime.SABAH, it, konya) < Sky.at(SkyTime.SABAH_SONU, it, konya))
        }
    }

    @Test fun `yalnizca vakit yazilinca not onun adini alir`() {
        own("Yemek" to 1140)
        MyDay.place = konya
        for ((s, name) in listOf(
            "sahurda" to "Sahur", "iftarda" to "İftar", "iftara alarm kur" to "İftar", "her gün iftarda" to "İftar", "yemekte" to "Yemek",
            "cuma namazında" to "Cuma namazı", "akşam ezanında" to "Akşam ezanı", "öğle ezanından 15 dakika öncesine alarm kur" to "Öğle ezanı, 15 dk önce",
            "yemekten sonra" to "Yemek, 30 dk sonra", "sahurda su iç" to "su iç",
        )) assertEquals(s, name, read(s).text)
    }

    @Test fun `ezan ve iftar`() {
        assertTrue(read("iftarda ara").needsPlace)
        MyDay.place = konya
        MyDay.current = MyDay(province = "Konya", district = "Selçuklu")
        val iftar = Sky.at(SkyTime.AKSAM, LocalDate.parse("2026-12-25"), konya)
        assertEquals(iftar.toString(), at("iftarda ara"))
        assertEquals(iftar.minusMinutes(10).toString(), at("iftara 10 dk kala pide al"))
        assertEquals("2026-12-25T18:00", at("iftara 18.00de git"))
        assertEquals("-", at("iftarlık malzeme al"))
        val daily = read("her gün iftardan 10 dk önce pide al").repeat!!
        assertEquals(SkyTime.AKSAM to -10, daily.sky to daily.shift)
        // Yarının saati yarının güneşine göredir.
        val summer = LocalDateTime.parse("2026-06-01T23:00")
        assertEquals(Sky.at(SkyTime.AKSAM, LocalDate.parse("2026-06-02"), konya).minusMinutes(10), daily.next(summer, summer))
        assertEquals("2027-01-05", Repeat(monthDay = 5, sky = SkyTime.OGLE).next(iftar, iftar).toLocalDate().toString())
    }

    /** Yer dosyası: 81 il, 973 ilçe; hepsinin noktaları Türkiye'nin içinde. */
    @Test fun `yer dosyasi`() {
        val file = listOf("src/main/assets", "app/src/main/assets", "/home/claude/cabuk_not/app/src/main/assets").map { File(it, "yerler.txt") }.first { it.exists() }
        val lines = file.readLines().filter { it.isNotBlank() }
        assertEquals(81, lines.count { it.startsWith("*") })
        assertEquals(973, lines.count { !it.startsWith("*") })
        for (line in lines) for (p in line.substringAfter('|').split(' ')) {
            val (lat, lon) = p.split('.').map { it.toInt(16) }
            assertTrue(line, lat in 70..720 && lon in 60..2000)
        }
    }
}
