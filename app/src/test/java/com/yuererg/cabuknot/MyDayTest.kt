package com.yuererg.cabuknot

import com.yuererg.cabuknot.core.Entry
import com.yuererg.cabuknot.core.EntryParser
import com.yuererg.cabuknot.core.Kind
import com.yuererg.cabuknot.core.Moment
import com.yuererg.cabuknot.core.Moments
import com.yuererg.cabuknot.core.MyDay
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

    @After fun reset() {
        MyDay.current = MyDay()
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
        own("Yemek" to 1140, "Spor" to 1080, "İftar" to 1065, "Sahur" to 330, "Öğle ezanı" to 775, "Sabah ezanı" to 430)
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
        // Düğmeden seçilen saat kesindir, "yarım saat sonra" şu andan sayılmaz.
        assertEquals("2026-12-25T19:20", at("yemekten yarım saat sonra ilaç 19:20"))
        assertEquals("2026-12-25T21:00", at("duştan yarım saat sonra krem sür 21:00"))
        assertEquals("ilaç" to "her gün", read("her gün yemekten yarım saat sonra ilaç 19:20").let { it.text to it.repeat?.label })
    }

    @Test fun `gun bolumu saatleri degisir`() {
        assertEquals("2026-12-25T19:00", at("akşam süt al"))
        MyDay.current = MyDay(parts = mapOf("aksam" to 20 * 60 + 15))
        assertEquals("2026-12-25T20:15", at("akşam süt al"))
        assertEquals("-", at("akşam yemeği için et al"))
        assertEquals("-", at("gece lambası al"))
        assertEquals("2026-12-25T20:15", at("akşam lambayı kapat"))
    }

    /** Diyanet'in yayımladığı vakitler: imsak, sabahın sonu, öğle, ikindi, akşam, yatsı. */
    @Test fun `vakitler diyanetle uyusur`() {
        val konya = 37.87 to 32.48
        val van = 38.49 to 43.38
        val edirne = 41.68 to 26.56
        val beysehir = 37.68 to 31.72
        for ((place, day, times) in listOf(
            Triple(konya, "2026-12-01", "06:13 07:39 12:44 15:17 17:38 18:59"), Triple(konya, "2026-12-31", "06:31 07:58 12:58 15:26 17:47 19:09"),
            Triple(konya, "2026-07-01", "03:37 05:24 12:59 16:52 20:23 22:03"), Triple(konya, "2026-07-31", "04:08 05:45 13:01 16:51 20:08 21:38"),
            Triple(konya, "2026-09-17", "05:05 06:26 12:50 16:19 19:03 20:20"), Triple(van, "2026-12-01", "05:31 06:58 12:00 14:31 16:53 18:15"),
            Triple(van, "2026-12-31", "05:49 07:17 12:14 14:41 17:02 18:25"), Triple(edirne, "2026-12-01", "06:42 08:14 13:08 15:29 17:50 19:17"),
            Triple(beysehir, "2026-08-18", "04:35 06:04 13:02 16:47 19:50 21:13"), Triple(beysehir, "2026-07-10", "03:48 05:33 13:03 16:55 20:24 22:01"),
        )) times.split(" ").forEachIndexed { i, time ->
            val kind = listOf(SkyTime.IMSAK, SkyTime.SABAH_SONU, SkyTime.OGLE, SkyTime.IKINDI, SkyTime.AKSAM, SkyTime.YATSI)[i]
            val real = LocalTime.parse(time).toSecondOfDay() / 60.0
            val ours = Sky.minute(kind, LocalDate.parse(day), place.first, place.second)
            assertTrue("$place $day $kind $real $ours", Math.abs(real - ours) <= 2)
        }
    }

    /** Şehir seçilmez: söz anlaşılır, saat sorulur. Önerilen saatler yazılan günün mevsimine uyar. */
    @Test fun `ezan iftar ve sahur saat sorar`() {
        for (s in listOf("iftarda ara", "iftardan sonra ara", "iftara 10 dk kala pide al", "sahurda ilaç iç", "akşam ezanı okununca perdeyi çek", "öğle ezanından önce ara",
            "her gün iftardan 10 dk önce pide al", "güneş batınca çiçekleri sula", "teravihten sonra çöpü at", "cuma namazından sonra eczaneye uğra")) {
            val e = read(s)
            assertEquals(s, listOf(Kind.TODO, s, 0L), listOf(e.kind, e.text, e.alarmAt))
            assertTrue("$s ${e.hint}", e.hint!!.endsWith("saat kaçta? Seç ya da yaz"))
            assertTrue("$s ${e.options}", e.options.size in 2..3)
            // Düğmeye basınca saat cümlenin sonuna yazılır.
            val minute = e.options[1]
            val picked = read(s + " %02d:%02d".format(minute / 60, minute % 60))
            assertEquals(s, Kind.ALARM, picked.kind)
            assertEquals(s, minute, LocalDateTime.ofInstant(Instant.ofEpochMilli(picked.alarmAt), zone).toLocalTime().toSecondOfDay() / 60)
        }
        assertEquals("“iftarda” saat kaçta? Seç ya da yaz", read("iftarda ara").hint)
        assertEquals("İftar" to 30, read("iftardan sonra ara").let { it.momentName to it.shift })
        assertEquals("her gün", read("her gün iftardan 10 dk önce pide al 17:30").repeat!!.label)
        val winter = read("iftarda ara").options
        val summer = read("20 haziranda iftarda ara").options
        assertTrue("$winter $summer", winter.all { it in 960..1090 } && summer.all { it in 1170..1260 })
        assertEquals("2026-12-25T18:00", at("iftara 18.00de git"))
        for (s in listOf("iftarlık malzeme al", "iftar vakti trafik kilitleniyor")) assertEquals(s, listOf<Any?>(Kind.TODO, null, 0), read(s).let { listOf(it.kind, it.hint, it.options.size) })
    }

    @Test fun `eklenen iftar bir daha sorulmaz`() {
        own("İftar" to 1125, "Cuma namazı" to 790)
        assertEquals("2026-12-25T18:45", at("iftarda ara"))
        assertEquals("2026-12-25T19:15", at("iftardan sonra ara"))
        // Aynı vaktin öteki adı.
        assertEquals("2026-12-25T18:45", at("akşam ezanı okununca perdeyi çek"))
        assertEquals("2026-12-25T13:40", at("cuma namazından sonra eczaneye uğra"))
        assertTrue(read("öğle ezanında ara").options.isNotEmpty())
        val monday = LocalDateTime.parse("2026-12-28T10:00").atZone(zone).toInstant().toEpochMilli()
        assertEquals("2027-01-01T13:40", LocalDateTime.ofInstant(Instant.ofEpochMilli(EntryParser(zone).parse("cuma namazından sonra eczaneye uğra", monday).alarmAt), zone).toString())
        assertTrue(Moments.moves("İftar") && Moments.moves("Cuma namazı") && !Moments.moves("Yemek") && !Moments.moves("Spor"))
    }

    @Test fun `sabah ezani gun dogmadan once`() {
        for (day in 1..365L) LocalDate.parse("2026-12-31").plusDays(day).let {
            assertTrue("$it", Sky.minute(SkyTime.SABAH, it, 41.0, 29.0) < Sky.minute(SkyTime.SABAH_SONU, it, 41.0, 29.0))
        }
    }

    @Test fun `yalnizca vakit yazilinca not onun adini alir`() {
        own("Yemek" to 1140, "Sahur" to 330, "İftar" to 1065, "Cuma namazı" to 790, "Öğle ezanı" to 775)
        for ((s, name) in listOf(
            "sahurda" to "Sahur", "iftarda" to "İftar", "iftara alarm kur" to "İftar", "her gün iftarda" to "İftar", "yemekte" to "Yemek",
            "cuma namazında" to "Cuma namazı", "öğle ezanından 15 dakika öncesine alarm kur" to "Öğle ezanı, 15 dk önce",
            "yemekten sonra" to "Yemek, 30 dk sonra", "sahurda su iç" to "su iç",
        )) assertEquals(s, name, read(s).text)
    }
}
