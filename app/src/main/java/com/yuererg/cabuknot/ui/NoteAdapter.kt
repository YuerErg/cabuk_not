package com.yuererg.cabuknot.ui

import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.yuererg.cabuknot.R
import com.yuererg.cabuknot.core.AlarmState
import com.yuererg.cabuknot.core.Kind
import com.yuererg.cabuknot.core.Note
import com.yuererg.cabuknot.core.capitalizeTr
import com.yuererg.cabuknot.core.dayTitle
import com.yuererg.cabuknot.core.formatClock
import com.yuererg.cabuknot.core.formatWhen

class NoteAdapter(
    private val skin: Skin,
    private val onToggle: (Note) -> Unit,
    private val onOpen: (Note) -> Unit,
) : BaseAdapter() {
    /** Satırlar: not ya da Arşiv'de gün başlığı. */
    private var rows: List<Any> = emptyList()
    private var archive = false

    /** @param archive Notlar gün gün kartlara ayrılır; işaret yerine türünün simgesi ve geri getirme düğmesi durur. */
    fun show(notes: List<Note>, archive: Boolean) {
        this.archive = archive
        rows = if (!archive) notes else buildList {
            var last: Any? = null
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
    /** ListView.setSelection, liste boşken de 0. satırın kimliğini sorar; olmayan satır çökertmemeli. */
    override fun getItemId(position: Int): Long = when (val row = rows.getOrNull(position)) {
        null -> AdapterView.INVALID_ROW_ID
        is Note -> row.id
        else -> -1L - (row.hashCode().toLong() and 0xFFFFFFFFL)
    }
    override fun hasStableIds() = true
    override fun getViewTypeCount() = 3
    override fun getItemViewType(position: Int) = if (rows.getOrNull(position) !is Note) DAY else if (archive) PAST else NOTE
    override fun areAllItemsEnabled() = false
    override fun isEnabled(position: Int) = rows.getOrNull(position) is Note

    private fun dayView(convertView: View?, title: Pair<*, *>): View {
        val view = convertView as? LinearLayout ?: skin.row(
            skin.label(16, 800).apply { if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true },
            skin.label(13, 500, skin.muted).apply { setPadding(skin.dp(8), 0, 0, 0) },
        ).apply {
            gravity = Gravity.TOP // iki yazı aynı satır çizgisinde dursun
            setPadding(skin.dp(24), skin.dp(16), skin.dp(20), skin.dp(8))
        }
        (view.getChildAt(0) as TextView).text = title.first as String
        (view.getChildAt(1) as TextView).text = title.second as String
        return view
    }

    private class Past(val tile: ImageView, val text: TextView, val info: TextView, val back: View)

    private fun pastView(position: Int, note: Note, convertView: View?, parent: ViewGroup): View {
        val view = convertView ?: createPast(parent)
        val row = view.tag as Past
        view.translationX = 0f
        val first = rows.getOrNull(position - 1) !is Note
        val last = rows.getOrNull(position + 1) !is Note
        val r = skin.dp(CARD_RADIUS).toFloat()
        val (top, bottom) = (if (first) r else 0f) to (if (last) r else 0f)
        val card = GradientDrawable().apply {
            setColor(skin.card)
            cornerRadii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)
        }
        val side = skin.dp(CARD_MARGIN)
        view.background = skin.ripple(InsetDrawable(card, side, 0, side, 0))
        // Zemin kendi boşluğunu yazdığı için iç boşluk ondan sonra verilir.
        view.setPadding(side + skin.dp(12), skin.dp(if (first) 12 else 8), side + skin.dp(4), skin.dp(if (last) 12 else 8))

        val (picture, fill, ink) = when (note.kind) {
            Kind.ALARM -> Triple(R.drawable.ic_alarm, skin.primaryContainer, skin.onPrimaryContainer)
            Kind.TODO -> Triple(R.drawable.ic_todo, skin.raised, skin.text)
            Kind.IDEA -> Triple(R.drawable.ic_idea, skin.amberContainer, skin.amber)
        }
        row.tile.setImageResource(picture)
        row.tile.imageTintList = android.content.res.ColorStateList.valueOf(ink)
        row.tile.background = skin.box(fill, 12)
        row.text.text = note.text
        // Eski sürümde bitenlerin yalnızca eklendiği an bilinir.
        val what = if (note.doneAt <= 0) "Eklendi" else if (note.kind == Kind.IDEA) "Arşivlendi" else "Bitti"
        row.info.text = "$what, ${formatClock(note.archivedAt)}"
        row.back.contentDescription = "Listeye geri getir: ${note.text}"
        row.back.setOnClickListener { onToggle(note) }
        view.setOnClickListener { onOpen(note) }
        return view
    }

    private fun createPast(parent: ViewGroup): View {
        val tile = skin.icon(0, skin.text).apply { setPadding(skin.dp(8), skin.dp(8), skin.dp(8), skin.dp(8)) }
        val text = noteText()
        val info = skin.label(12, 500, skin.muted)
        val back = skin.iconButton(R.drawable.ic_unarchive, "", skin.muted) {}
        return LinearLayout(parent.context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(tile, skin.size(36, 36))
            addView(skin.column(text, info), skin.size(0, WRAP, 1f, left = 12, right = 4))
            addView(back, skin.size(48, 48))
            tag = Past(tile, text, info, back)
        }
    }

    private fun noteText() = skin.label(16, 700).apply {
        maxLines = 5
        ellipsize = TextUtils.TruncateAt.END
    }

    companion object {
        const val NOTE = 0
        const val DAY = 1
        const val PAST = 2

        /** Arşiv kartının kenar boşluğu ve köşesi; kaydırınca altından çıkan renk de buna uyar. */
        const val CARD_MARGIN = 20
        const val CARD_RADIUS = 18
    }

    private class Row(val mark: ImageView, val markArea: View, val text: TextView, val info: TextView, val more: View)

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val note = rows[position] as? Note ?: return dayView(convertView, rows[position] as Pair<*, *>)
        if (archive) return pastView(position, note, convertView, parent)
        val view = convertView ?: create(parent)
        val row = view.tag as Row
        val faded = note.done // yalnızca Tümü'nde ararken çıkar
        view.translationX = 0f // kaydırılıp giden satırın görünümü yeniden kullanılıyor olabilir

        row.text.text = note.text
        row.text.setTextColor(if (faded) skin.muted else skin.text)
        row.text.paintFlags = row.text.paintFlags.let {
            if (faded) it or Paint.STRIKE_THRU_TEXT_FLAG else it and Paint.STRIKE_THRU_TEXT_FLAG.inv()
        }
        val (info, color) = if (note.done) "Arşivde, ${formatWhen(note.archivedAt)}" to skin.muted else describe(skin, note)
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
        val text = noteText()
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
