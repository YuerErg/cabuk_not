package com.yuererg.cabuknot.core

/** Notlar ve alarmlar üzerindeki bütün kararlar. Android'e bağlı değildir, birim testleriyle denetlenir. */
object Rules {
    const val SNOOZE_MS = 5 * 60_000L

    /** Bundan daha geç kalan alarm (ör. telefon kapalıydı) çalmaz, "kaçırıldı" diye bildirilir. */
    const val LATE_LIMIT_MS = 10 * 60_000L

    /** Susturulmayan alarm bu süre sonunda kendiliğinden susar. */
    const val RING_LIMIT_MS = 10 * 60_000L

    fun toRing(notes: List<Note>, now: Long): List<Note> =
        notes.filter { it.waiting && it.dueAt <= now && now - it.dueAt <= LATE_LIMIT_MS }

    /** @param ringing Şu an çalanlar; on dakikadan uzun çalsalar bile burada kaçırılmış sayılmazlar. */
    fun overdue(notes: List<Note>, now: Long, ringing: Set<Long>): List<Note> =
        notes.filter { it.waiting && it.id !in ringing && now - it.dueAt > LATE_LIMIT_MS }

    fun nextAlarm(notes: List<Note>, ringing: Set<Long>): Note? =
        notes.filter { it.waiting && it.id !in ringing }.minByOrNull { it.dueAt }

    fun stopped(note: Note) = note.copy(alarm = AlarmState.RANG, snoozedTo = 0)

    fun snoozed(note: Note, now: Long) = note.copy(alarm = AlarmState.WAITING, snoozedTo = now + SNOOZE_MS)

    fun missed(note: Note) = note.copy(alarm = AlarmState.MISSED, snoozedTo = 0)

    /** İşaretlenen notun alarmı (ertelenmişse o da) iptal olur; geri açılınca saati geçmediyse yeniden kurulur. */
    fun toggled(note: Note, now: Long): Note = when {
        !note.done -> note.copy(done = true, alarm = if (note.waiting) AlarmState.NONE else note.alarm, snoozedTo = 0)
        note.kind == Kind.ALARM && note.alarmAt > now -> note.copy(done = false, alarm = AlarmState.WAITING)
        else -> note.copy(done = false)
    }

    fun edited(note: Note, text: String, alarmAt: Long, now: Long): Note {
        val changed = note.copy(text = text)
        return when {
            note.kind == Kind.IDEA -> changed
            alarmAt <= 0 -> changed.copy(kind = Kind.TODO, alarmAt = 0, snoozedTo = 0, alarm = AlarmState.NONE)
            alarmAt == note.alarmAt -> changed
            else -> changed.copy(
                kind = Kind.ALARM, alarmAt = alarmAt, snoozedTo = 0, done = false,
                alarm = if (alarmAt > now) AlarmState.WAITING else AlarmState.NONE,
            )
        }
    }

    /** Ekrandaki liste: bitenler sona iner; Alarmlar sekmesinde sıradaki alarm en üsttedir. */
    fun visible(notes: List<Note>, kind: Kind?, query: String): List<Note> {
        val q = fold(query.trim())
        val shown = notes.filter { (kind == null || it.kind == kind) && (q.isEmpty() || fold(it.text).contains(q)) }
        val newestFirst = compareByDescending<Note> { it.createdAt }.thenByDescending { it.id }
        return shown.sortedWith(
            if (kind == Kind.ALARM) {
                compareBy<Note> { it.done }.thenBy { !it.waiting }
                    .thenBy { if (it.waiting) it.dueAt else -it.alarmAt }.then(newestFirst)
            } else compareBy<Note> { it.done }.then(newestFirst)
        )
    }
}
