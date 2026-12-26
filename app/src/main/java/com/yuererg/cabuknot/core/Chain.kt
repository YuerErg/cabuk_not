package com.yuererg.cabuknot.core

/**
 * Zincir notun kuralları: "çamaşırı at, 1 saat sonra as, 2 saat sonra topla".
 *
 * Süreler cümle yazıldığı an işlemeye başlar, "Bitti" denince o andan yeniden sayılır. Hiç basılmasa da her adımın
 * saati bir öncekinin üstüne eklenir; unutulan bir dokunuş alarm kaçırtmaz.
 */
object Chain {
    /** Sıradaki adımdan başlayarak her adımın çalacağı an; biten, çalmış ve saatsiz adımlarda 0. */
    fun times(note: Note): List<Long> {
        var t = note.from
        return note.steps.mapIndexed { k, step ->
            if (k < note.step || k == note.step && note.rung) return@mapIndexed 0L
            if (step.at > 0) t = maxOf(step.at, t) else t += step.wait * 60_000
            if (step.at > 0 || step.wait > 0) t else 0L
        }
    }

    /** Kurulu ya da çalan alarmın adımı. */
    fun due(note: Note): Int = times(note).indexOf(note.alarmAt).takeIf { it >= 0 && note.alarmAt > 0 } ?: note.step.coerceAtMost(note.steps.lastIndex)

    /** Sıradaki alarmı kurar. Saati geçmiş adım çalmaz, yapılacak iş olarak durur. */
    private fun armed(note: Note, now: Long, over: AlarmState): Note {
        if (note.done) return note.copy(alarm = if (note.waiting) AlarmState.NONE else note.alarm, snoozedTo = 0) // arşivdeki zincir çalmaz
        val next = times(note).firstOrNull { it > now }
        return when {
            next != null -> note.copy(kind = Kind.ALARM, alarmAt = next, alarm = AlarmState.WAITING, snoozedTo = 0)
            over == AlarmState.NONE -> note.copy(alarmAt = 0, alarm = AlarmState.NONE, snoozedTo = 0)
            else -> note.copy(alarm = over, snoozedTo = 0)
        }
    }

    fun split(note: Note, steps: List<Step>, now: Long): Note =
        armed(note.copy(kind = Kind.TODO, repeat = null, steps = steps, step = 0, from = now, rung = false), now, AlarmState.NONE)

    /** Bölmekten vazgeçildi: cümle tek not olur, kurulu alarmı durur. */
    fun joined(note: Note): Note {
        val single = note.copy(steps = emptyList(), step = 0, from = 0, rung = false)
        return if (note.waiting) single else single.copy(kind = Kind.TODO, alarmAt = 0, alarm = AlarmState.NONE, snoozedTo = 0, silent = false)
    }

    /** Listedeki yuvarlak: yalnızca sıradaki adım biter, sonrakinin süresi şimdi başlar. */
    fun advanced(note: Note, now: Long, from: Int = note.step): Note {
        val next = from + 1
        return if (next >= note.steps.size) note.copy(step = note.steps.size, done = true, doneAt = now, alarm = if (note.waiting) AlarmState.NONE else note.alarm, snoozedTo = 0)
        else armed(note.copy(step = next, from = now, rung = false), now, AlarmState.NONE)
    }

    /** Alarm susturuldu ama "Bitti" denmedi: adım sırada kalır, sonrakilerin alarmı yine kurulur. */
    fun stopped(note: Note, now: Long, over: AlarmState = AlarmState.RANG): Note =
        overlapped(note, now)?.copy(step = due(note), rung = true) ?: armed(note.copy(step = due(note), from = now, rung = true), now, over)

    /** Bir adım çalarken belli saatli sonraki adımın saati geldiyse o da çalar: önceki geç susturulunca kaybolmaz. */
    private fun overlapped(note: Note, now: Long): Note? {
        val next = note.steps.drop(due(note) + 1).firstOrNull { it.wait > 0 || it.at > 0 } ?: return null
        if (!rings(note, now) || next.at <= note.dueAt || next.at > now || now - next.at > Rules.LATE_LIMIT_MS) return null
        return note.copy(from = note.dueAt, alarmAt = next.at, alarm = AlarmState.WAITING, snoozedTo = 0)
    }

    /** Alarm ekranında "Bitti": çalan adım ve öncekiler tamamdır. */
    fun finished(note: Note, now: Long): Note = (overlapped(note, now)?.copy(step = due(note) + 1, rung = false) ?: advanced(note, now, if (rings(note, now)) due(note) else note.step)).let { if (it.done) it.copy(alarm = AlarmState.RANG) else it }

    /** Alarm şu an çalıyor mu? Bildirimle hatırlatılan adımda sonrakinin alarmı çoktan kurulmuştur. */
    private fun rings(note: Note, now: Long) = note.waiting && note.dueAt <= now

    /** Ertelenen adımın saati kayar, sonrakiler onu izler. */
    fun snoozed(note: Note, until: Long, now: Long): Note {
        if (rings(note, now) || !note.rung) return note.copy(alarm = AlarmState.WAITING, snoozedTo = until)
        val step = note.steps[note.step]
        val moved = if (step.wait > 0) note.copy(from = until - step.wait * 60_000)
        else note.copy(steps = note.steps.mapIndexed { i, s -> if (i == note.step) s.copy(at = until) else s })
        return armed(moved.copy(rung = false), now, AlarmState.NONE)
    }

    /** Yanlışlıkla bitirilen adıma dönüş. */
    fun back(note: Note, k: Int, now: Long): Note = armed(note.copy(step = k, from = now, rung = false, done = false, doneAt = 0), now, AlarmState.NONE)

    /** Çalan adımdan önceki iş henüz bitti diye işaretlenmemiş ve süre ona bağlı. */
    fun late(note: Note): Boolean = note.steps.isNotEmpty() && due(note).let { it > note.step && note.steps[it].wait > 0 }

    /** "Şimdi bitirdim": çalan adımın süresi baştan başlar. */
    fun restarted(note: Note, now: Long): Note = armed(note.copy(step = due(note), from = now, rung = false), now, AlarmState.NONE)

    /** Arşivden geri gelen zincir kaldığı adımdan sürer; bütün adımları bittiyse sonuncusu açılır. */
    fun reopened(note: Note, now: Long): Note {
        val all = note.step >= note.steps.size
        val open = note.copy(done = false, doneAt = 0, step = if (all) note.steps.lastIndex else note.step, rung = all || note.rung)
        return armed(open, now, if (note.alarmAt > 0) AlarmState.RANG else AlarmState.NONE)
    }

    // ---------------- Notun sekmesindeki değişiklikler ----------------

    /** Düzenlenen zincir yeniden kurulur. Ertelenmiş adım [due] yerinde duruyorsa ertelemesi kaybolmaz. */
    private fun rearmed(old: Note, new: Note, due: Int, now: Long): Note {
        val at = times(new).getOrElse(due) { 0 }
        if (old.waiting && old.snoozedTo > now && at > 0) return new.copy(alarmAt = at)
        return armed(new, now, if (old.alarmAt > 0 && !old.waiting) old.alarm else AlarmState.NONE)
    }

    fun changed(note: Note, k: Int, step: Step, now: Long): Note {
        val steps = note.steps.toMutableList().also { it[k] = step }
        val timed = note.steps[k].run { wait != step.wait || at != step.at }
        val new = note.copy(steps = steps, text = if (note.steps[k].text == step.text) note.text else written(steps), rung = note.rung && !(timed && k == note.step))
        return if (!timed) new else if (k == due(note)) armed(new, now, AlarmState.NONE) else rearmed(note, new, due(note), now)
    }

    /** Tek adım kalınca not sıradan bir nota döner, yapılacak adım kalmazsa biter. */
    fun without(note: Note, k: Int, now: Long): Note {
        val steps = note.steps.filterIndexed { i, _ -> i != k }
        if (steps.isEmpty()) return note
        if (!note.done && note.step >= steps.size) { // kalan adımların hepsi zaten bitmişti
            val over = note.copy(steps = steps, text = written(steps), step = steps.size, done = true, doneAt = now, alarm = AlarmState.NONE, snoozedTo = 0, rung = false)
            return if (steps.size > 1) over else joined(over)
        }
        val due = due(note)
        val left = rearmed(
            note, note.copy(steps = steps, text = written(steps), step = (if (k < note.step) note.step - 1 else note.step).coerceAtMost(steps.lastIndex), rung = note.rung && k != note.step),
            if (k == due) -1 else if (k < due) due - 1 else due, now,
        )
        return if (steps.size > 1) left else joined(left)
    }

    fun with(note: Note, step: Step, now: Long): Note {
        val steps = note.steps + step
        return rearmed(note, note.copy(steps = steps, text = written(steps)), due(note), now)
    }

    private fun written(steps: List<Step>) = steps.joinToString(", ") { it.text }

    // ---------------- Yazılar ----------------

    /** "as" tek başına anlaşılmaz: "Çamaşırı at › as". */
    fun title(note: Note, k: Int = note.step.coerceAtMost(note.steps.lastIndex)): String {
        if (note.steps.isEmpty()) return note.text
        val text = note.steps[k].text
        return if (k > 0 && text.trim().none { it == ' ' }) "${note.steps[k - 1].text.capitalizeTr()} › $text" else text.capitalizeTr()
    }

    fun span(minutes: Long): String {
        val parts = listOf(minutes / 1440 to "gün", minutes % 1440 / 60 to "saat", minutes % 60 to "dk")
        return parts.filter { it.first > 0 }.joinToString(" ") { "${it.first} ${it.second}" }
    }

    /** Şu an yapılacak adım biterse sıradaki ve onun saati: "topla 17:12". Son adımda null. */
    fun after(note: Note, now: Long): String? {
        val next = note.steps.getOrNull(due(note) + 1) ?: return null
        val at = advanced(note, now, due(note)).let { if (it.waiting && due(it) == it.step) it.alarmAt else 0L }
        val name = if (next.text.length > 14) next.text.take(13).trimEnd() + "…" else next.text // saat düğmeye sığsın
        return if (at > 0) "$name ${formatClock(at)}" else name
    }

    /** Alarm ekranında ve bildirimde: "Sıradaki: topla, 2 saat sonra" */
    fun following(note: Note): String {
        val next = note.steps.getOrNull(due(note) + 1) ?: return "Son adım"
        return "Sıradaki: ${next.text}" + waitText(next).let { if (it.isEmpty()) "" else ", $it" }
    }

    /** "1 saat sonra", "yarın 09:00", süresi yoksa boş */
    fun waitText(step: Step): String = if (step.at > 0) formatWhen(step.at) else if (step.wait > 0) "${span(step.wait)} sonra" else ""
}

/** Bildirimde, widget'ta ve üstteki sıradaki alarmda görünen ad: zincirde çalacak adım. */
val Note.title: String get() = if (isPage) Page.heading(this) else if (steps.isEmpty()) text else Chain.title(this, if (waiting) Chain.due(this) else step.coerceAtMost(steps.lastIndex))
