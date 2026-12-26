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
import com.yuererg.cabuknot.core.Say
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
        assertEquals(Kind.TODO, parser.parseAll(" \n".repeat(200), now).first().kind)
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

    /** Yalnızca bildirimde sonraki adımın alarmı, düğmeye basılmadan önce kurulmuştur. */
    @Test fun `bildirimdeki dugmeler hatirlatilan adima uyar`() {
        val at = now + 60 * min
        val told = Rules.stopped(laundry().copy(silent = true), at)
        val done = Rules.finished(told, at + 5 * min)
        assertEquals(2, done.step)
        assertEquals(at + 125 * min, done.alarmAt)
        val later = Rules.snoozed(told, at + 30 * min, at)
        assertEquals(1, later.step)
        assertEquals(at + 30 * min, later.dueAt)
        assertEquals(at + 150 * min, Rules.stopped(later, later.dueAt).alarmAt)
        assertEquals(0, Chain.back(done, 0, at).step)
    }

    @Test fun `kisa turkce sozler`() {
        assertEquals(listOf("attım", "yıkadım", "koydum", "pişirdim", "ettim", "açtım", null), listOf("çamaşırı at", "yıka", "fırına koy", "pişir", "servis et", "kapağı aç", "fırın").map(Say::did))
        assertEquals(listOf("16:12'de", "17:40'ta", "16:00'da", "20:00'de", "09:05'te", "00:00'da"), listOf("16:12", "17:40", "16:00", "20:00", "09:05", "00:00").map(Say::at))
    }

    @Test fun `butun zincir birden biter ve geri gelir`() {
        val n = Chain.advanced(laundry(), now)
        val done = Rules.toggled(n, now + min)
        assertTrue(done.done && !done.waiting)
        assertEquals(n.alarmAt, Rules.toggled(done, now + 2 * min).alarmAt)
        assertEquals(n, Rules.restored(n, now + min))
        assertEquals(false, Chain.changed(done, 2, Step("topla", 30), now).waiting)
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
        assertEquals(listOf(true, 2), Chain.without(n.copy(step = 2), 2, now).let { listOf(it.done, it.steps.size) })
        assertEquals(4, Chain.with(n, Step("ütüle"), now).steps.size)
        assertEquals(n.alarmAt, Chain.joined(n).alarmAt)
    }

    @Test fun `calarken saati gelen sonraki adim da calar`() {
        val a = now + 60 * min
        val n = Chain.split(Note(1, Kind.TODO, "x", now), listOf(Step("ocağı aç", at = a), Step("tuz at"), Step("eti koy", at = a + 5 * min)), now)
        for (r in listOf(Rules.stopped(n, a + 7 * min), Rules.finished(n, a + 7 * min))) {
            assertEquals(a + 5 * min, r.dueAt)
            assertEquals(2, Chain.due(r))
            assertEquals(1, Rules.toRing(listOf(r), a + 7 * min).size)
            assertEquals(false, Rules.stopped(r, a + 8 * min).waiting)
        }
        assertEquals(a + 5 * min, Rules.stopped(n, a + min).dueAt)
    }

    @Test fun `duzenlenen zincir ertelemeyi unutmaz`() {
        val n = laundry()
        val until = n.alarmAt + 60 * min
        val s = Rules.snoozed(n, until, n.alarmAt)
        val at = n.alarmAt + 5 * min
        for (e in listOf(Chain.with(s, Step("ütüle"), at), Chain.changed(s, 2, Step("topla", 30), at), Chain.without(s, 0, at), Chain.without(s, 2, at), Chain.without(Chain.without(s, 2, at), 0, at)))
            assertEquals(until, e.dueAt)
        assertEquals(at + 25 * min, Chain.changed(s, 1, Step("as", 90), at).dueAt)
    }

    @Test fun `zincir kaydedilip okunur`() {
        val n = Rules.stopped(laundry(), now + 60 * min)
        assertEquals(listOf(n), NoteJson.read(NoteJson.write(listOf(n), Quiet(), MyDay())).notes)
        assertEquals("1 gün 2 saat 5 dk sonra", Chain.waitText(Step("x", 1565)))
    }
}
