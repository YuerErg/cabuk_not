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
import com.yuererg.cabuknot.core.atClock
import com.yuererg.cabuknot.core.capitalizeTr
import com.yuererg.cabuknot.core.dayTitle
import com.yuererg.cabuknot.core.formatWhen

class NoteAdapter(
    private val skin: Skin,
    private val onToggle: (Note) -> Unit,
    private val onOpen: (Note) -> Unit,
) : BaseAdapter() {
    /** Satırlar: not ya da Arşiv'de gün başlığı. */
    private var rows: List<Any> = emptyList()
    private var archive = false

    /** @param archive Notlar gün başlıklarıyla ayrılır ve üstleri çizilmez. */
    fun show(notes: List<Note>, archive: Boolean) {
        this.archive = archive
        rows = if (!archive) notes else buildList {
            var last = ""
            for (note in notes) {
                val day = dayTitle(note.archivedAt)
                if (day != last) add(day)
                last = day
                add(note)
            }
        }
        notifyDataSetChanged()
    }

    override fun getCount() = rows.size
    override fun getItem(position: Int) = rows[position]
    override fun getItemId(position: Int) = (rows[position] as? Note)?.id ?: (-1L - (rows[position].hashCode().toLong() and 0xFFFFFFFFL))
    override fun hasStableIds() = true
    override fun getViewTypeCount() = 2
    override fun getItemViewType(position: Int) = if (rows[position] is Note) NOTE else DAY
    override fun areAllItemsEnabled() = false
    override fun isEnabled(position: Int) = rows[position] is Note

    private fun dayView(convertView: View?, title: String): View =
        (convertView as? TextView ?: skin.label(13, 700, skin.muted).apply {
            setPadding(skin.dp(20), skin.dp(16), skin.dp(20), skin.dp(4))
            if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
        }).apply { text = title }

    companion object {
        const val NOTE = 0
        const val DAY = 1
    }

    private class Row(val mark: ImageView, val markArea: View, val text: TextView, val info: TextView, val more: View)

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val note = rows[position] as? Note ?: return dayView(convertView, rows[position] as String)
        val view = convertView ?: create(parent)
        val row = view.tag as Row
        val faded = note.done && !archive
        view.translationX = 0f // kaydırılıp giden satırın görünümü yeniden kullanılıyor olabilir

        row.text.text = note.text
        row.text.setTextColor(if (faded) skin.muted else skin.text)
        row.text.paintFlags = row.text.paintFlags.let {
            if (faded) it or Paint.STRIKE_THRU_TEXT_FLAG else it and Paint.STRIKE_THRU_TEXT_FLAG.inv()
        }
        val (info, color) = if (note.done) archived(note) to skin.muted else describe(skin, note)
        row.info.text = info
        row.info.setTextColor(color)

        val inside = skin.dp(if (note.kind == Kind.IDEA && !note.done) 5 else 0)
        row.mark.setPadding(inside, inside, inside, inside)
        if (note.kind == Kind.IDEA && !note.done) {
            // Fikir de işaretlenir; dairenin içindeki ampul "Tümü"nde ayırt edilsin diye durur.
            row.mark.setImageResource(R.drawable.ic_idea)
            row.mark.imageTintList = android.content.res.ColorStateList.valueOf(skin.amber)
            row.mark.background = skin.circle(Color.TRANSPARENT, skin.amber)
            row.markArea.contentDescription = "Fikir, arşivle"
            row.markArea.setOnClickListener { onToggle(note) }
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
            row.markArea.contentDescription = if (note.done) "Bitti, listeye geri getir" else "Bitti, arşivle"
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

/** Arşivdeki notun alt satırı. Eski sürümde bitenlerin yalnızca eklendiği an bilinir. */
fun archived(note: Note): String {
    val name = when (note.kind) {
        Kind.ALARM -> if (note.silent) "Bildirim" else "Alarm"
        Kind.TODO -> "Yapılacak"
        Kind.IDEA -> "Fikir"
    }
    return "$name, ${atClock(note.archivedAt)} ${if (note.doneAt > 0) "bitti" else "eklendi"}"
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
