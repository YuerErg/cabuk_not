package com.yuererg.cabuknot

import com.yuererg.cabuknot.core.AlarmState
import com.yuererg.cabuknot.core.Chain
import com.yuererg.cabuknot.core.Chains
import com.yuererg.cabuknot.core.EntryParser
import com.yuererg.cabuknot.core.Kind
import com.yuererg.cabuknot.core.MyDay
import com.yuererg.cabuknot.core.Note
import com.yuererg.cabuknot.core.Quiet
import com.yuererg.cabuknot.core.Rules
import com.yuererg.cabuknot.core.Step
import com.yuererg.cabuknot.core.Talk
import com.yuererg.cabuknot.data.NoteJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ErrorCollector
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Birbirini bekleyen işler: "çamaşırı at 1 saat sonra as" */
class ChainsTest {
    private val zone = ZoneId.of("Europe/Istanbul")
    private val parser = EntryParser(zone)
    private val now = ms("2026-12-25T10:00")
    @get:Rule val errors = ErrorCollector()

    private fun ms(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()

    /** zincirler.txt: cümle|Z bölünür, O bölmek önerilir, B bölünmez|adım@bekleme. Bugün 25 Aralık 2026 cuma 10:00. */
    @Test fun `zincir listesi`() {
        val format = DateTimeFormatter.ofPattern("dd.MM HH.mm")
        val chains = Chains(zone) { s -> parser.parseAll(s, now).singleOrNull()?.takeIf { it.kind == Kind.ALARM } }
        val lines = javaClass.getResourceAsStream("/zincirler.txt")!!.bufferedReader().readLines().filter { it.isNotBlank() }
        assertTrue(lines.size > 150)
        for (line in lines) try {
            val (sentence, kind, steps) = line.split("|")
            val found = chains.find(Talk.edge(sentence).core, now)
            val actual = found?.steps?.joinToString(";") {
                it.text + "@" + if (it.at > 0) LocalDateTime.ofInstant(Instant.ofEpochMilli(it.at), zone).format(format) else if (it.wait > 0) "+${it.wait}" else "-"
            }
            assertEquals(sentence, listOf(kind, steps), listOf(if (found == null) "B" else if (found.sure) "Z" else "O", actual ?: "-"))
        } catch (e: AssertionError) { errors.addError(e) }
    }

    /** Uzun not yazıldığı gibi kalır; içindeki tarih yalnızca önerilir. */
    @Test fun `uzun not bozulmaz`() {
        val note = "Toplantı notları\nbütçe yüzde 10 azalacak\nali sunumu hazırlayacak\nsonraki toplantı 5 ocak 14.00\nbana düşen: raporu bitirmek"
        val e = parser.parseAll(note, now).single()
        assertEquals(listOf(Kind.TODO, note, 0L), listOf(e.kind, e.text, e.alarmAt))
        assertEquals(ms("2027-01-05T14:00"), e.later)
        assertEquals(Kind.ALARM, parser.parseAll("yarın 15.00te mehmeti ara\nkahve al", now).first().kind)
        val list = "Pazar temizliği\nmutfağı sil\nçamaşırları katla\nbalkonu yıka"
        assertEquals(listOf(list, 0L, 0), parser.parseAll(list, now).single().let { listOf(it.text, it.later, it.steps.size) })
    }

    @Test fun `bolmek istenmezse tek not`() {
        val s = "çamaşırı at 1 saat sonra as"
        val e = EntryParser(zone, chains = false).parseAll(s, now).first()
        assertEquals(0, e.steps.size)
        assertEquals(ms("2026-12-25T11:00"), e.alarmAt)
        assertEquals(2, parser.offer("perdeleri yıkayıp as", now)?.size)
        assertEquals(null, parser.offer(s, now))
        assertEquals(null, parser.offer("ekmek al süt al", now))
    }

    /** "Bitti"ye hiç basılmasa da süre cümlenin yazıldığı andan işler. */
    @Test fun `basilmazsa alarm kacmaz`() {
        val plan = Chains.plan(listOf(Step("çamaşırı at"), Step("as", 60), Step("katla", at = ms("2026-12-25T19:00"))), now)
        assertEquals(listOf(0L, ms("2026-12-25T11:00"), ms("2026-12-25T19:00")), plan)
        val e = parser.parseAll("çamaşırı at 1 saat sonra as 2 saat sonra topla", now).single()
        assertEquals(ms("2026-12-25T11:00"), e.alarmAt)
        assertEquals(3, e.steps.size)
    }

    // ---------------- Not olarak zincir ----------------

    private val min = 60_000L
    private fun laundry() = Chain.split(Note(1, Kind.TODO, "çamaşırı at 1 saat sonra as 2 saat sonra topla", now), listOf(Step("çamaşırı at"), Step("as", 60), Step("topla", 120)), now)

    @Test fun `hic basilmazsa butun alarmlar calar`() {
        var n = laundry()
        assertEquals(now + 60 * min, n.alarmAt)
        assertEquals(1, Chain.due(n))
        assertTrue(Chain.late(n))
        n = Rules.stopped(n, n.alarmAt)
        assertEquals(1, n.step)
        assertEquals(now + 180 * min, n.alarmAt)
        assertEquals("Çamaşırı at › as", Chain.title(n))
        n = Rules.stopped(n, n.alarmAt)
        assertEquals(AlarmState.RANG, n.alarm)
        assertEquals(false, n.done)
    }

    @Test fun `bitti sureyi yeniden baslatir`() {
        val at = now + 12 * min
        var n = Chain.advanced(laundry(), at)
        assertEquals(at + 60 * min, n.alarmAt)
        assertEquals(false, Chain.late(n))
        n = Rules.finished(n, n.alarmAt + min)
        assertEquals(2, n.step)
        assertEquals(at + 181 * min, n.alarmAt)
        n = Rules.finished(n, n.alarmAt)
        assertTrue(n.done)
        assertEquals(null, Rules.nextAlarm(listOf(n), emptySet()))
        val back = Rules.toggled(n, n.doneAt + min)
        assertEquals(listOf(false, 2), listOf(back.done, back.step))
        assertEquals(false, back.waiting)
    }

    @Test fun `onceki adim gec bittiyse sure yeniden`() {
        val n = laundry()
        val r = Chain.restarted(n, n.alarmAt + min)
        assertEquals(1, r.step)
        assertEquals(n.alarmAt + 61 * min, r.alarmAt)
    }

    @Test fun `ertelenen ve kacirilan adim zinciri koparmaz`() {
        val n = laundry()
        val s = Rules.snoozed(n, n.alarmAt + 30 * min, n.alarmAt)
        assertEquals(n.alarmAt + 30 * min, s.dueAt)
        assertEquals(n.alarmAt + 150 * min, Rules.stopped(s, s.dueAt).alarmAt)
        val m = Rules.missed(n, n.alarmAt + 300 * min)
        assertEquals(n.alarmAt + 420 * min, m.alarmAt)
        assertEquals(AlarmState.MISSED, Rules.missed(m, m.alarmAt + 20 * min).alarm)
    }

    @Test fun `butun zincir birden biter ve geri gelir`() {
        val n = Chain.advanced(laundry(), now)
        val done = Rules.toggled(n, now + min)
        assertTrue(done.done && !done.waiting)
        assertEquals(n.alarmAt, Rules.toggled(done, now + 2 * min).alarmAt)
        assertEquals(n, Rules.restored(n, now + min))
    }

    @Test fun `belli saatli adim gectiyse calmaz`() {
        val n = Chain.split(Note(1, Kind.TODO, "x", now), listOf(Step("eti çıkar"), Step("marine et", 120), Step("pişir", at = now + 180 * min)), now)
        val late = Chain.advanced(Chain.advanced(n, now + 200 * min), now + 210 * min)
        assertEquals(2, late.step)
        assertEquals(false, late.waiting)
        assertEquals(now + 180 * min, Rules.stopped(n, n.alarmAt).alarmAt)
    }

    @Test fun `sekmede adim degistirme`() {
        val n = laundry()
        assertEquals(now + 30 * min, Chain.changed(n, 1, Step("as", 30), now).alarmAt)
        assertEquals(n.text, Chain.changed(n, 1, Step("as", 30), now).text)
        assertEquals("çamaşırı at, ser, topla", Chain.changed(n, 1, Step("ser", 60), now).text)
        val two = Chain.without(n, 0, now)
        assertEquals(listOf("as", "topla"), two.steps.map { it.text })
        val one = Chain.without(two, 1, now)
        assertEquals(listOf(0, "as", now + 60 * min), listOf(one.steps.size, one.text, one.alarmAt))
        assertEquals(4, Chain.with(n, Step("ütüle"), now).steps.size)
        assertEquals(n.alarmAt, Chain.joined(n).alarmAt)
    }

    @Test fun `zincir kaydedilip okunur`() {
        val n = Rules.stopped(laundry(), now + 60 * min)
        assertEquals(listOf(n), NoteJson.read(NoteJson.write(listOf(n), Quiet(), MyDay())).notes)
        assertEquals("1 gün 2 saat 5 dk sonra", Chain.waitText(Step("x", 1565)))
    }
}
