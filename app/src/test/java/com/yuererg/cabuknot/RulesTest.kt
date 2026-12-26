package com.yuererg.cabuknot

import com.yuererg.cabuknot.core.AlarmState
import com.yuererg.cabuknot.core.Kind
import com.yuererg.cabuknot.core.Moment
import com.yuererg.cabuknot.core.MyDay
import com.yuererg.cabuknot.core.Note
import com.yuererg.cabuknot.core.Quiet
import com.yuererg.cabuknot.core.Repeat
import com.yuererg.cabuknot.core.Rules
import com.yuererg.cabuknot.core.Tab
import com.yuererg.cabuknot.core.dayTitle
import com.yuererg.cabuknot.core.formatWhen
import com.yuererg.cabuknot.data.NoteJson
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesTest {
    private val min = 60_000L
    private val now = 1_800_000_000_000L
    private fun alarm(id: Long, at: Long, state: AlarmState = AlarmState.WAITING) =
        Note(id, Kind.ALARM, "alarm $id", createdAt = id, alarmAt = at, alarm = state)

    @Test fun `ayni anda gelen alarmlar birlikte calar ve birlikte susar`() {
        val notes = listOf(alarm(1, now), alarm(2, now - min), alarm(3, now + min))
        val ringing = Rules.toRing(notes, now).map { it.id }.toSet()
        assertEquals(setOf(1L, 2L), ringing)
        assertEquals(3L, Rules.nextAlarm(notes, ringing)?.id)
        val after = notes.map { if (it.id in ringing) Rules.stopped(it, now) else it }
        assertTrue(Rules.toRing(after, now).isEmpty())
        assertEquals(3L, Rules.nextAlarm(after, emptySet())?.id)
    }

    @Test fun `ertelenen alarm not bitince ya da silinince calmaz`() {
        val snoozed = Rules.snoozed(alarm(1, now), now + 5 * min, now)
        assertEquals(now + 5 * min, Rules.nextAlarm(listOf(snoozed), emptySet())?.dueAt)
        assertNull(Rules.nextAlarm(listOf(Rules.toggled(snoozed, now)), emptySet()))
        assertNull(Rules.nextAlarm(emptyList(), emptySet()))
        val again = Rules.snoozed(snoozed, now + 10 * min, now + 5 * min)
        assertEquals(now + 10 * min, again.dueAt)
        assertEquals(now, again.alarmAt)
        assertEquals(0L, Rules.stopped(again, now).snoozedTo)
    }

    @Test fun `gec kalan alarm kacirildi sayilir`() {
        val late = alarm(1, now - 11 * min)
        assertTrue(Rules.toRing(listOf(late), now).isEmpty())
        assertEquals(1, Rules.overdue(listOf(late), now, emptySet()).size)
        assertTrue(Rules.overdue(listOf(late), now, setOf(1L)).isEmpty())
        // Her bekleyen alarm ya ileride, ya çalacak ya da kaçırılmış olmalı; arada kaybolan olmamalı.
        for (d in -20..20) {
            val n = listOf(alarm(1, now + d * min))
            val groups = listOf(Rules.toRing(n, now).size, Rules.overdue(n, now, emptySet()).size, n.count { it.dueAt > now })
            assertEquals("$d dk", 1, groups.sum())
        }
    }

    @Test fun `isaretleme ve geri acma`() {
        val done = Rules.toggled(alarm(1, now + min), now)
        assertTrue(done.done && !done.waiting)
        assertTrue(Rules.toggled(done, now).waiting)
        assertTrue(!Rules.toggled(done, now + 2 * min).waiting)
        assertEquals(AlarmState.RANG, Rules.toggled(alarm(1, now, AlarmState.RANG), now).alarm)
    }

    @Test fun `duzenleme`() {
        val todo = Note(1, Kind.TODO, "a", now)
        val withAlarm = Rules.edited(todo, "b", now + min, null, now)
        assertTrue(withAlarm.kind == Kind.ALARM && withAlarm.waiting && withAlarm.text == "b")
        val removed = Rules.edited(withAlarm, "b", 0, null, now)
        assertTrue(removed.kind == Kind.TODO && !removed.waiting && removed.alarmAt == 0L)
        val rang = alarm(1, now - min, AlarmState.RANG)
        assertEquals(rang.copy(text = "yeni"), Rules.edited(rang, "yeni", rang.alarmAt, null, now))
        val snoozed = Rules.snoozed(rang, now + 5 * min, now)
        assertEquals(snoozed.dueAt, Rules.edited(snoozed, "yeni", snoozed.alarmAt, null, now).dueAt)
    }

    @Test fun `arama ve siralama`() {
        val notes = listOf(
            Note(1, Kind.TODO, "İstanbul bileti", 1), Note(2, Kind.IDEA, "IŞIK projesi", 2),
            Note(3, Kind.TODO, "ekmek", 3, done = true), alarm(4, now + 9), alarm(5, now + 5),
            alarm(6, now - 5, AlarmState.RANG),
        )
        fun ids(tab: Tab, q: String, archive: Boolean = false) = Rules.visible(notes, tab, q, archive).map { it.id }
        assertEquals(listOf(1L), ids(Tab.ALL, "istanbul"))
        assertEquals(listOf(2L), ids(Tab.ALL, "ışık"))
        assertEquals(listOf(2L), ids(Tab.ALL, " isik "))
        // Biten not yalnızca Arşiv'de; Tümü'nde arayınca o da çıkar.
        assertEquals(listOf(6L, 5L, 4L, 2L, 1L), ids(Tab.ALL, ""))
        assertEquals(listOf(3L), ids(Tab.ALL, "ekmek"))
        assertEquals(listOf(5L, 4L, 6L), ids(Tab.ALARM, ""))
        assertEquals(listOf(1L), ids(Tab.TODO, ""))
        assertEquals(emptyList<Long>(), ids(Tab.TODO, "ekmek"))
        assertEquals(listOf(3L), ids(Tab.ALL, "", archive = true))
        assertEquals(listOf(5, 3, 1, 1), Tab.entries.map { Rules.count(notes, it) })
        assertEquals(listOf(1, 0, 1, 0), Tab.entries.map { Rules.count(notes, it, archive = true) })
    }

    @Test fun `arsiv bitirilen ana gore siralanir`() {
        val todo = Note(1, Kind.TODO, "a", now - 90 * min)
        val idea = Note(2, Kind.IDEA, "b", now - 80 * min)
        val old = Note(3, Kind.TODO, "eski sürümde bitmiş", now - 100 * min, done = true)
        val notes = listOf(Rules.toggled(todo, now), Rules.toggled(idea, now - min), old, Rules.finished(alarm(4, now - 5 * min), now - 2 * min))
        assertEquals(listOf(1L, 2L, 4L, 3L), Rules.visible(notes, Tab.ALL, "", archive = true).map { it.id })
        // Arşiv türe göre süzülür, aramada açık notlar karışmaz.
        val open = Note(9, Kind.IDEA, "b açık", now)
        fun past(tab: Tab, q: String = "") = Rules.visible(notes + open, tab, q, archive = true).map { it.id }
        assertEquals(listOf(listOf(1L, 2L, 4L, 3L), listOf(4L), listOf(1L, 3L), listOf(2L)), Tab.entries.map { past(it) })
        assertEquals(listOf(2L), past(Tab.IDEA, "b"))
        assertEquals(old.createdAt, old.archivedAt)
        // Geri gelen not arşiv zamanını taşımaz.
        assertEquals(todo, Rules.toggled(notes[0], now))
        assertEquals(0L, Rules.edited(notes[3], "x", now + min, null, now).doneAt)
        // Kurulu tekrar kaydırmayla bitmez.
        assertTrue(Rules.archivable(todo) && Rules.archivable(old))
        assertTrue(!Rules.archivable(alarm(5, now + min).copy(repeat = Repeat(days = Repeat.EVERY_DAY))))
        assertEquals(notes, NoteJson.read(NoteJson.write(notes)).notes)
    }

    @Test fun `arsiv yazilari`() {
        val zone = ZoneId.systemDefault()
        fun title(day: String) = dayTitle(ms(day), ms("2026-12-25T10:00"), zone)
        assertEquals(
            listOf("Bugün" to "25 Aralık Cuma", "Dün" to "24 Aralık Perşembe", "Çarşamba" to "23 Aralık", "Salı" to "30 Aralık 2025"),
            listOf("2026-12-25T00:01", "2026-12-24T23:59", "2026-12-23T12:00", "2025-12-30T09:00").map(::title),
        )
    }

    @Test fun `kayit yazilip aynen okunur`() {
        val notes = listOf(
            Rules.snoozed(alarm(1, now), now + 5 * min, now), Note(2, Kind.IDEA, "\"tırnak\" \\ \n 😀 ğüşiöç", now, done = true),
        )
        assertEquals(notes, NoteJson.read(NoteJson.write(notes)).notes)
        val broken = NoteJson.write(notes).replaceFirst("ALARM", "YOK")
        val result = NoteJson.read(broken)
        assertEquals(1, result.broken)
        assertEquals(listOf(2L), result.notes.map { it.id })
        val whole = NoteJson.write(notes)
        for (cut in listOf(0, 1, whole.length / 2, whole.length - 1)) {
            assertThrows(org.json.JSONException::class.java) { NoteJson.read(whole.substring(0, cut)) }
        }
    }

    @Test fun `tarih yazimi`() {
        val zone = ZoneId.of("Europe/Istanbul")
        fun ms(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()
        val n = ms("2026-12-25T10:00")
        fun at(s: String) = formatWhen(ms(s), n, zone)
        assertEquals("bugün 15:00", at("2026-12-25T15:00"))
        assertEquals("yarın 00:05", at("2026-12-26T00:05"))
        assertEquals("dün 23:59", at("2026-12-24T23:59"))
        assertEquals("salı 09:30", at("2026-12-29T09:30"))
        assertEquals("1 Ocak 2027 09:30", at("2027-01-01T09:30"))
        assertEquals("5 Mayıs 09:30", at("2026-05-05T09:30"))
    }

    @Test fun `tekrarli alarm susunca siradaki gune kurulur`() {
        val zone = ZoneId.systemDefault()
        fun ms(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()
        val daily = alarm(1, ms("2026-12-25T09:00")).copy(repeat = Repeat(days = 127))
        val t = ms("2026-12-25T09:01")
        for (f in listOf(Rules.stopped(daily, t), Rules.finished(daily, t), Rules.missed(daily, t))) {
            assertEquals(ms("2026-12-26T09:00"), f.dueAt)
            assertTrue(f.waiting && !f.done)
        }
        // Telefon üç gün kapalı kaldıysa geçen günler tek tek çalmaz.
        assertEquals(ms("2026-12-29T09:00"), Rules.missed(daily, ms("2026-12-28T12:00")).dueAt)
        assertEquals(ms("2026-12-25T09:31"), Rules.snoozed(daily, t + 30 * min, t).dueAt)
        // Yarın sabaha erteleme, yarınki asıl alarmı geçemez.
        assertEquals(ms("2026-12-26T09:00"), Rules.snoozed(daily, ms("2026-12-26T09:00"), t).dueAt)
        assertTrue(Rules.finished(alarm(2, now), now).done)
        val done = Rules.toggled(daily, t)
        assertTrue(done.done && !done.waiting)
        assertEquals(ms("2026-12-26T09:00"), Rules.toggled(done, t).dueAt)
        val weekly = Rules.edited(daily, "a", daily.alarmAt, Repeat(days = 1), t)
        assertEquals(ms("2026-12-28T09:00"), weekly.dueAt)
        assertEquals(listOf(weekly), NoteJson.read(NoteJson.write(listOf(weekly))).notes)
    }

    @Test fun `tekrar hesabi`() {
        fun next(r: Repeat, anchor: String, after: String) =
            r.next(LocalDateTime.parse(anchor), LocalDateTime.parse(after)).toString()
        assertEquals("2027-02-28T10:00", next(Repeat(monthDay = 31), "2027-01-31T10:00", "2027-01-31T10:00"))
        assertEquals("2026-12-31T10:00", next(Repeat(monthDay = 31), "2026-12-31T10:00", "2026-12-25T10:00"))
        assertEquals("2026-12-25T22:00", next(Repeat(everyMin = 360), "2026-12-25T10:00", "2026-12-25T16:00"))
        assertEquals("2026-12-26T09:00", next(Repeat(everyMin = 120), "2026-12-25T21:00", "2026-12-25T21:00"))
        assertEquals("2027-01-01T09:00", next(Repeat(days = 16), "2026-12-25T09:00", "2026-12-25T09:00"))
        assertEquals(listOf("her gün", "hafta içi", "her salı, perşembe", "6 saatte bir", "2 günde bir"),
            listOf(Repeat(127), Repeat(31), Repeat(10), Repeat(everyMin = 360), Repeat(everyMin = 2880)).map { it.label })
    }

    @Test fun `erteleme secenekleri ileridedir`() {
        val zone = ZoneId.of("Europe/Istanbul")
        for (h in 0..23) for (m in listOf(0, 30, 59)) {
            val t = LocalDateTime.of(2026, 12, 25, h, m).atZone(zone).toInstant().toEpochMilli()
            val o = Rules.snoozeOptions(t, zone)
            assertEquals(4, o.size)
            assertEquals("$h", o.map { it.second }.sorted(), o.map { it.second })
        }
    }

    private fun ms(s: String) = LocalDateTime.parse(s).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun quietly(quiet: Quiet, test: () -> Unit) {
        val old = Quiet.current
        Quiet.current = quiet
        try { test() } finally { Quiet.current = old }
    }

    @Test fun `gece sessizligi secilen saatlere uyar`() {
        fun next(r: Repeat, after: String) = r.next(LocalDateTime.parse(after), LocalDateTime.parse(after)).toString()
        val often = Repeat(everyMin = 120)
        quietly(Quiet(from = 22 * 60, to = 6 * 60 + 30)) {
            assertEquals("2026-12-26T07:00", next(often, "2026-12-25T21:00"))
            assertEquals("2026-12-25T23:00", next(often.copy(night = true), "2026-12-25T21:00"))
            assertEquals("2026-12-26T01:00", next(Repeat(everyMin = 240), "2026-12-25T21:00"))
        }
        quietly(Quiet(on = false)) { assertEquals("2026-12-25T23:00", next(often, "2026-12-25T21:00")) }
        quietly(Quiet(from = 13 * 60, to = 15 * 60)) { assertEquals("2026-12-25T16:00", next(often, "2026-12-25T12:00")) }
        // Aralık açık kalan beş dakikaya hiç denk gelmiyor: sessizliğin bittiği an çalar, sonsuza kadar aramaz.
        quietly(Quiet(from = 485, to = 480)) { assertEquals("2026-12-26T08:00", next(Repeat(everyMin = 60), "2026-12-25T10:30")) }
    }

    @Test fun `gece ayari degisince kurulu alarm hemen uyar`() {
        val now = ms("2026-12-25T21:30")
        val water = alarm(1, ms("2026-12-26T09:00")).copy(repeat = Repeat(everyMin = 120))
        val day = Quiet()
        quietly(Quiet(on = false)) { assertEquals(ms("2026-12-25T23:00"), Rules.requieted(water, day, now).alarmAt) }
        quietly(Quiet(from = 1410)) { assertEquals(ms("2026-12-25T23:00"), Rules.requieted(water, day, now).alarmAt) }
        quietly(Quiet(to = 10 * 60)) { assertEquals(ms("2026-12-26T11:00"), Rules.requieted(water, day, now).alarmAt) }
        val always = Rules.nightChanged(water, true, now)
        assertEquals(ms("2026-12-25T23:00"), always.alarmAt)
        assertEquals(water, Rules.nightChanged(always, false, now))
        // Yarın öğlene kurulan başlangıç ve elle yazılan gece saati yerinde kalır.
        val later = water.copy(alarmAt = ms("2026-12-26T12:00"))
        val daily = alarm(2, ms("2026-12-25T23:30")).copy(repeat = Repeat(days = 127))
        quietly(Quiet(on = false)) { assertEquals(later, Rules.requieted(later, day, now)) }
        assertEquals(daily, Rules.requieted(daily, Quiet.OFF, now))
    }

    @Test fun `gece ayari kaydedilir ve eski dosya okunur`() {
        val note = alarm(1, 5).copy(repeat = Repeat(everyMin = 90, night = true))
        val quiet = Quiet(false, 1300, 400)
        val result = NoteJson.read(NoteJson.write(listOf(note), quiet))
        assertEquals(listOf(note), result.notes)
        assertEquals(quiet, result.quiet)
        assertEquals(Quiet(), NoteJson.read("""{"surum":1,"notlar":[]}""").quiet)
        assertEquals(Quiet(), NoteJson.read("""{"gece":{"bas":9999},"notlar":[]}""").quiet)
    }

    @Test fun `geri alinan notun gecmis alarmi yeniden calmaz`() {
        val old = alarm(1, 1000)
        assertEquals(AlarmState.RANG, Rules.restored(old, 2000).alarm)
        assertEquals(old, Rules.restored(old, 500))
    }

    @Test fun `gunum kaydedilir`() {
        val note = alarm(1, 5).copy(repeat = Repeat(days = 127))
        val day = MyDay(mapOf("aksam" to 1200), listOf(Moment("Uyanış", 510, listOf("alarm çalınca"))))
        val result = NoteJson.read(NoteJson.write(listOf(note), Quiet(), day))
        assertEquals(listOf(note), result.notes)
        assertEquals(day, result.day)
        assertEquals(MyDay(), NoteJson.read("""{"surum":1,"notlar":[]}""").day)
        // 1.8'in şehirli kaydı: şehir atılır, ezana bağlı tekrar son saatinde sabit kalır.
        val old = NoteJson.write(listOf(note), Quiet(), day).replace("\"tekrarGunler\"", "\"gok\":\"AKSAM\",\"kayma\":-10,\"tekrarGunler\"").replace("\"bolumler\"", "\"il\":\"Konya\",\"ilce\":\"\",\"sahur\":60,\"bolumler\"")
        assertTrue("gok" in old && "Konya" in old)
        assertEquals(listOf(note) to day, NoteJson.read(old).let { it.notes to it.day })
    }

    @Test fun `fikirlere tasinan notun alarmi kalmaz`() {
        val idea = Rules.moved(alarm(1, 1000).copy(repeat = Repeat(days = 127)))
        assertEquals(Kind.IDEA, idea.kind)
        assertEquals(null, Rules.nextAlarm(listOf(idea), emptySet()))
        assertEquals(Kind.TODO, Rules.moved(idea).kind)
    }

    @Test fun `bitisi olan tekrar son gunden sonra biter`() {
        val zone = ZoneId.systemDefault()
        fun at(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()
        val rule = Repeat(days = Repeat.EVERY_DAY, until = java.time.LocalDate.parse("2027-01-03").toEpochDay())
        val note = Note(1, Kind.ALARM, "ilaç", 0, at("2027-01-02T09:00"), alarm = AlarmState.WAITING, repeat = rule)
        val last = Rules.stopped(note, at("2027-01-02T09:01"))
        assertEquals(at("2027-01-03T09:00"), last.alarmAt)
        assertEquals(rule, last.repeat)
        // Son çalma uzun ertelenebilir, sonra not sıradan bir nota döner.
        assertEquals(at("2027-01-04T09:00"), Rules.snoozed(last, at("2027-01-04T09:00"), at("2027-01-03T09:01")).dueAt)
        for (ended in listOf(Rules.stopped(last, at("2027-01-03T09:01")), Rules.finished(last, at("2027-01-03T09:01")), Rules.missed(last, at("2027-01-05T09:00")))) {
            assertNull(ended.repeat)
            assertTrue(!ended.waiting)
        }
        assertEquals(listOf(note), NoteJson.read(NoteJson.write(listOf(note))).notes)
        // Bitişi geçmiş bir kural uygulanmaz.
        assertEquals(note, Rules.edited(note, note.text, note.alarmAt, rule, at("2027-01-09T09:00")).copy(repeat = note.repeat))
    }

    @Test fun `yillik tekrar`() {
        val rule = Repeat(yearDay = 229)
        val anchor = LocalDateTime.parse("2028-02-29T10:00")
        assertEquals(LocalDateTime.parse("2029-02-28T10:00"), rule.next(anchor, anchor))
        assertEquals(LocalDateTime.parse("2032-02-29T10:00"), rule.next(anchor, LocalDateTime.parse("2031-03-01T00:00")))
        val note = Note(1, Kind.ALARM, "doğum günü", 0, now + min, alarm = AlarmState.WAITING, repeat = Repeat(yearDay = 314), silent = true)
        assertEquals(listOf(note), NoteJson.read(NoteJson.write(listOf(note))).notes)
    }

    @Test fun `sessiz hatirlatma alarm gibi calmaz`() {
        val silent = alarm(1, now - min).copy(silent = true)
        assertTrue(Rules.toRing(listOf(silent), now).isEmpty())
        assertEquals(1, Rules.toNotify(listOf(silent), now).size)
        // Telefon kapalıyken geçen sessiz hatırlatma kaybolmaz, açılınca gösterilir.
        val late = silent.copy(alarmAt = now - 100 * min)
        assertTrue(Rules.overdue(listOf(late), now, emptySet()).isEmpty())
        assertEquals(1, Rules.toNotify(listOf(late), now).size)
        assertTrue(Rules.toNotify(listOf(Rules.stopped(silent, now)), now).isEmpty())
    }
}
