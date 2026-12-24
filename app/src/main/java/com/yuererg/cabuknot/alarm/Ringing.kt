package com.yuererg.cabuknot.alarm

import com.yuererg.cabuknot.core.Note
import com.yuererg.cabuknot.data.NoteStore
import java.util.concurrent.CopyOnWriteArraySet

/** Şu an çalan alarmlar. Aynı anda birden çok not olabilir; hepsi tek sesle çalar, birlikte susar. */
object Ringing {
    var ids: Set<Long> = emptySet()
        set(value) {
            if (field == value) return
            field = value
            listeners.forEach { it() }
        }

    val listeners = CopyOnWriteArraySet<() -> Unit>()

    val notes: List<Note> get() = NoteStore.notes.filter { it.id in ids }.sortedBy { it.dueAt }
}
