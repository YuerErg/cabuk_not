package com.yuererg.cabuknot.core

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Notlar ve alarmlar üzerindeki bütün kararlar. Android'e bağlı değildir, birim testleriyle denetlenir. */
object Rules {
    const val SNOOZE_MS = 5 * 60_000L
    /** Sessiz hatırlatmanın bildirimindeki erteleme. */
    const val REMIND_LATER_MS = 30 * 60_000L
    private const val EVENING = 20
    private const val MORNING = 9

    /** Bundan daha geç kalan alarm (ör. telefon kapalıydı) çalmaz, "kaçırıldı" diye bildirilir. */
    const val LATE_LIMIT_MS = 10 * 60_000L

    /** Susturulmayan alarm bu süre sonunda kendiliğinden susar. */
    const val RING_LIMIT_MS = 10 * 60_000L

    fun toRing(notes: List<Note>, now: Long): List<Note> =
        notes.filter { it.waiting && !it.silent && it.dueAt <= now && now - it.dueAt <= LATE_LIMIT_MS }

    /** Saati gelen sessiz hatırlatmalar. Bildirim geç de olsa işe yarar, bu yüzden kaçırılmış sayılmazlar. */
    fun toNotify(notes: List<Note>, now: Long): List<Note> = notes.filter { it.waiting && it.silent && it.dueAt <= now }

    /** @param ringing Şu an çalanlar; on dakikadan uzun çalsalar bile burada kaçırılmış sayılmazlar. */
    fun overdue(notes: List<Note>, now: Long, ringing: Set<Long>): List<Note> =
        notes.filter { it.waiting && !it.silent && it.id !in ringing && now - it.dueAt > LATE_LIMIT_MS }

    fun nextAlarm(notes: List<Note>, ringing: Set<Long>): Note? =
        notes.filter { it.waiting && it.id !in ringing }.minByOrNull { it.dueAt }

    /** Alarm susturuldu; not açık kalır. Tekrarlıysa sıradaki güne kurulur. */
    fun stopped(note: Note, now: Long) = if (note.steps.isNotEmpty()) Chain.stopped(note, now) else again(note, now) ?: ended(note).copy(alarm = AlarmState.RANG, snoozedTo = 0)

    /** Alarm ekranında "Bitti". Tekrarlı notta yalnızca bu seferi biter. */
    fun finished(note: Note, now: Long) = if (note.steps.isNotEmpty()) Chain.finished(note, now) else again(note, now) ?: stopped(note, now).copy(done = true, doneAt = now)

    fun missed(note: Note, now: Long) = if (note.steps.isNotEmpty()) Chain.stopped(note, now, AlarmState.MISSED) else again(note, now) ?: ended(note).copy(alarm = AlarmState.MISSED, snoozedTo = 0)

    private fun again(note: Note, now: Long): Note? = note.repeat?.nextOrEnd(note.alarmAt, now)?.let {
        note.copy(alarmAt = it, alarm = AlarmState.WAITING, snoozedTo = 0)
    }

    /** Son günü geçen tekrar sıradan bir nota döner; işaretlenip bitirilebilir. */
    private fun ended(note: Note) = if (note.repeat == null) note else note.copy(repeat = null)

    /** Uzun erteleme tekrarlı alarmın sıradaki gününü atlatmaz. */
    fun snoozed(note: Note, until: Long, now: Long): Note {
        if (note.steps.isNotEmpty()) return Chain.snoozed(note, until, now)
        val next = note.repeat?.nextOrEnd(note.alarmAt, now) ?: Long.MAX_VALUE
        return if (next <= until) stopped(note, now) else note.copy(alarm = AlarmState.WAITING, snoozedTo = until)
    }

    /** Alarm ekranındaki erteleme seçenekleri: yazı ve çalacağı an. */
    fun snoozeOptions(now: Long, zone: ZoneId = ZoneId.systemDefault()): List<Pair<String, Long>> {
        val local = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), zone)
        val later = if (local.hour < EVENING - 1) "Akşam $EVENING.00" to local.toLocalDate().atTime(EVENING, 0)
        else {
            // Gece yarısından sonra "yarın" değil, bu sabah kastedilir.
            val day = if (local.hour < MORNING - 1) local.toLocalDate() else local.toLocalDate().plusDays(1)
            "Yarın 0$MORNING.00" to day.atTime(MORNING, 0)
        }
        return listOf("5 dk" to now + SNOOZE_MS, "30 dk" to now + 30 * 60_000L, "1 saat" to now + 60 * 60_000L) +
            (later.first to later.second.atZone(zone).toInstant().toEpochMilli())
    }

    /** İşaretlenen notun alarmı (ertelenmişse o da) iptal olur; geri açılınca saati geçmediyse yeniden kurulur. */
    fun toggled(note: Note, now: Long): Note = when {
        !note.done -> note.copy(done = true, doneAt = now, alarm = if (note.waiting) AlarmState.NONE else note.alarm, snoozedTo = 0)
        note.steps.isNotEmpty() -> Chain.reopened(note, now)
        note.repeat != null -> stopped(note, now).copy(done = false, doneAt = 0)
        note.kind == Kind.ALARM && note.alarmAt > now -> note.copy(done = false, doneAt = 0, alarm = AlarmState.WAITING)
        else -> note.copy(done = false, doneAt = 0)
    }

    fun edited(note: Note, text: String, alarmAt: Long, repeat: Repeat?, now: Long): Note {
        if (note.steps.isNotEmpty()) return note // zincir kendi adımlarından değişir
        val changed = note.copy(text = text)
        return when {
            note.kind == Kind.IDEA -> changed
            alarmAt <= 0 -> changed.copy(kind = Kind.TODO, alarmAt = 0, snoozedTo = 0, alarm = AlarmState.NONE, repeat = null, silent = false)
            alarmAt == note.alarmAt && repeat == note.repeat -> changed
            repeat != null -> changed.copy(
                kind = Kind.ALARM, alarmAt = repeat.nextOrEnd(alarmAt, now) ?: return note, snoozedTo = 0, done = false, doneAt = 0,
                alarm = AlarmState.WAITING, repeat = repeat,
            )
            else -> changed.copy(
                kind = Kind.ALARM, alarmAt = alarmAt, snoozedTo = 0, done = false, doneAt = 0, repeat = null,
                alarm = if (alarmAt > now) AlarmState.WAITING else AlarmState.NONE,
            )
        }
    }

    /**
     * Gece ayarı ya da notun "Gece de çalsın"ı değişince sıradaki çalma yeniden hesaplanır.
     * Yalnızca [old] sessizliğinin atlattığı sıralar geri gelir; ileri bir güne kurulmuş başlangıç öne çekilmez.
     */
    fun requieted(note: Note, old: Quiet, now: Long, zone: ZoneId = ZoneId.systemDefault()): Note {
        val repeat = note.repeat ?: return note
        if (!repeat.frequent || !note.waiting) return note
        var at = LocalDateTime.ofInstant(Instant.ofEpochMilli(note.alarmAt), zone)
        val from = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), zone)
        if (at <= from) return note // ertelenmiş alarm: sırası çaldığında hesaplanır
        while (true) {
            val before = at.minusMinutes(repeat.everyMin.toLong())
            if (before <= from || !old.covers(before.toLocalTime())) break
            at = before
        }
        val next = repeat.afterQuiet(at)
        if (repeat.over(next, zone)) return ended(note).copy(alarm = AlarmState.RANG)
        return note.copy(alarmAt = next.atZone(zone).toInstant().toEpochMilli())
    }

    fun nightChanged(note: Note, night: Boolean, now: Long): Note {
        val repeat = note.repeat ?: return note
        return requieted(note.copy(repeat = repeat.copy(night = night)), repeat.quiet(), now)
    }

    /** Şehir ya da sahur süresi değişti: güneşe bağlı tekrarların sıradaki saati yeniden hesaplanır. */
    fun replaced(note: Note, now: Long): Note =
        if (note.repeat?.sky == null || !note.waiting || note.snoozedTo > 0) note else stopped(note, now)

    /** Fikir ile yapılacak arasında taşıma. Fikrin alarmı olmaz. */
    fun moved(note: Note): Note =
        if (note.kind == Kind.IDEA) note.copy(kind = Kind.TODO)
        else note.copy(kind = Kind.IDEA, alarmAt = 0, snoozedTo = 0, alarm = AlarmState.NONE, repeat = null, done = false, doneAt = 0, silent = false, steps = emptyList(), step = 0, from = 0, rung = false)

    /** "Geri al": eski haline dönen notun saati bu arada geçtiyse alarm yeniden çalmaz. */
    fun restored(old: Note, now: Long): Note = if (old.waiting && old.dueAt <= now) stopped(old, now) else old

    /**
     * Ekrandaki liste. Biten notlar Arşiv'dedir; "Tümü"nde arama yapılınca onlar da, en sonda çıkar.
     * Alarmlar sekmesinde sıradaki alarm, Arşiv'de son biten en üsttedir.
     */
    fun visible(notes: List<Note>, tab: Tab, query: String, archive: Boolean = false): List<Note> {
        val q = fold(query.trim())
        val shown = notes.filter {
            val here = (tab.kind == null || it.kind == tab.kind) && (it.done == archive || tab == Tab.ALL && q.isNotEmpty() && it.done)
            here && (q.isEmpty() || fold(it.text).contains(q))
        }
        val newestFirst = compareByDescending<Note> { it.createdAt }.thenByDescending { it.id }
        return shown.sortedWith(
            if (archive) compareByDescending<Note> { it.archivedAt }.then(newestFirst)
            else when (tab) {
                Tab.ALARM -> compareBy<Note> { !it.waiting }.thenBy { if (it.waiting) it.dueAt else -it.alarmAt }.then(newestFirst)
                else -> compareBy<Note> { it.done }.then(newestFirst)
            }
        )
    }

    /** Sekmedeki sayı. */
    fun count(notes: List<Note>, tab: Tab, archive: Boolean = false): Int =
        notes.count { it.done == archive && (tab.kind == null || it.kind == tab.kind) }

    /** Kurulu tekrar yanlış bir dokunuşla ya da kaydırmayla bitmesin; notun sekmesinden bitirilir. */
    fun archivable(note: Note): Boolean = note.done || note.repeat == null
}
