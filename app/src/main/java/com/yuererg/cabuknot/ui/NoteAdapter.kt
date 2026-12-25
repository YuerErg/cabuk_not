package com.yuererg.cabuknot.ui

import android.graphics.Color
import android.graphics.Paint
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import com.yuererg.cabuknot.R
import com.yuererg.cabuknot.core.AlarmState
import com.yuererg.cabuknot.core.Kind
import com.yuererg.cabuknot.core.Note
import com.yuererg.cabuknot.core.capitalizeTr
import com.yuererg.cabuknot.core.formatWhen

class NoteAdapter(
    private val skin: Skin,
    private val onToggle: (Note) -> Unit,
    private val onOpen: (Note) -> Unit,
) : BaseAdapter() {
    var notes: List<Note> = emptyList()
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    override fun getCount() = notes.size
    override fun getItem(position: Int) = notes[position]
    override fun getItemId(position: Int) = notes[position].id
    override fun hasStableIds() = true

    private class Row(val mark: ImageView, val markArea: View, val text: TextView, val info: TextView, val more: View)

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val view = convertView ?: create(parent)
        val row = view.tag as Row
        val note = notes[position]
        view.translationX = 0f // sola kaydırılıp silinen satırın görünümü yeniden kullanılıyor olabilir

        row.text.text = note.text
        row.text.setTextColor(if (note.done) skin.muted else skin.text)
        row.text.paintFlags = row.text.paintFlags.let {
            if (note.done) it or Paint.STRIKE_THRU_TEXT_FLAG else it and Paint.STRIKE_THRU_TEXT_FLAG.inv()
        }
        val (info, color) = describe(skin, note)
        row.info.text = info
        row.info.setTextColor(color)

        if (note.kind == Kind.IDEA) {
            row.mark.setImageResource(R.drawable.ic_idea)
            row.mark.imageTintList = android.content.res.ColorStateList.valueOf(skin.amber)
            row.mark.background = null
            row.markArea.contentDescription = "Fikir"
            row.markArea.setOnClickListener { onOpen(note) }
        } else if (note.repeat != null && !note.done) {
            // Tekrarlı not listede işaretlenmez: yanlış dokunuş bütün alarmları kapatmasın.
            row.mark.setImageResource(R.drawable.ic_repeat)
            row.mark.imageTintList = android.content.res.ColorStateList.valueOf(skin.primary)
            row.mark.background = null
            row.markArea.contentDescription = "Tekrarlı alarm"
            row.markArea.setOnClickListener { onOpen(note) }
        } else {
            row.mark.setImageResource(if (note.done) R.drawable.ic_done else 0)
            row.mark.imageTintList = android.content.res.ColorStateList.valueOf(skin.onPrimary)
            row.mark.background = if (note.done) skin.circle(skin.primary) else skin.circle(Color.TRANSPARENT, skin.outline)
            row.markArea.contentDescription = if (note.done) "Bitti, geri al" else "Bitti olarak işaretle"
            row.markArea.setOnClickListener { onToggle(note) }
        }
        row.more.contentDescription = "Düzenle: ${note.text}"
        row.more.setOnClickListener { onOpen(note) }
        view.setOnClickListener { onOpen(note) }
        return view
    }

    private fun create(parent: ViewGroup): View {
        val mark = skin.icon(0, skin.onPrimary)
        val area = FrameLayout(parent.context).apply {
            addView(mark, FrameLayout.LayoutParams(skin.dp(26), skin.dp(26), Gravity.CENTER))
            background = skin.ripple(null, 24)
        }
        area.asButton {}
        val text = skin.label(16, 700).apply {
            maxLines = 5
            ellipsize = TextUtils.TruncateAt.END
        }
        val info = skin.label(12, 500, skin.muted)
        val more = skin.iconButton(R.drawable.ic_more, "Düzenle", skin.muted) {}
        val view = skin.row().apply {
            setPadding(skin.dp(8), skin.dp(6), skin.dp(8), skin.dp(6))
            background = skin.ripple(null)
            addView(area, skin.size(48, 48))
            addView(skin.column(text, info), skin.size(0, WRAP, 1f, left = 6, right = 4))
            addView(more, skin.size(48, 48))
        }
        view.tag = Row(mark, area, text, info, more)
        return view
    }
}

/** Notun alt satırı: alarmın durumu, alarm yoksa kayıt zamanı. */
fun describe(skin: Skin, note: Note): Pair<String, Int> {
    val name = if (note.silent) "Bildirim" else "Alarm"
    return when {
        note.waiting && note.snoozedTo > 0 -> "Ertelendi, ${formatWhen(note.dueAt)}" to skin.primary
        note.waiting && note.repeat != null -> note.repeat.label.capitalizeTr() + (if (note.repeat.night) ", gece de" else "") +
            (if (note.silent) ", yalnızca bildirim" else "") + ", sıradaki ${formatWhen(note.alarmAt)}" to skin.primary
        note.waiting -> "$name ${formatWhen(note.alarmAt)}" to skin.primary
        note.alarm == AlarmState.MISSED -> "Kaçırıldı, ${formatWhen(note.alarmAt)}" to skin.error
        note.alarm == AlarmState.RANG -> (if (note.silent) "Hatırlatıldı" else "Çaldı") + ", ${formatWhen(note.alarmAt)}" to skin.muted
        note.alarmAt > 0 -> "$name kapalı, ${formatWhen(note.alarmAt)}" to skin.muted
        else -> formatWhen(note.createdAt) to skin.muted
    }
}
