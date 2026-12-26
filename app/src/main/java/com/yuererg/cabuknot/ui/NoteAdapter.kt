package com.yuererg.cabuknot.ui

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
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
import com.yuererg.cabuknot.core.Chain
import com.yuererg.cabuknot.core.Kind
import com.yuererg.cabuknot.core.Note
import com.yuererg.cabuknot.core.Page
import com.yuererg.cabuknot.core.capitalizeTr
import com.yuererg.cabuknot.core.dayTitle
import com.yuererg.cabuknot.core.formatClock
import com.yuererg.cabuknot.core.formatDay
import com.yuererg.cabuknot.core.formatWhen
import com.yuererg.cabuknot.core.title

class NoteAdapter(
    private val skin: Skin,
    /** Baştaki yuvarlak: not biter, zincirde yalnızca sıradaki adım. */
    private val onMark: (Note) -> Unit,
    private val onToggle: (Note) -> Unit,
    private val onOpen: (Note) -> Unit,
) : BaseAdapter() {
    /** Satırlar: not ya da Arşiv'de gün başlığı. */
    private var rows: List<Any> = emptyList()
    private var archive = false
    /** Fikir sekmesinde kısa fikirler de kart olur. */
    private var wide = false
    /** Az önce biten adımlar; yayları dolarak çizilir. */
    private val fills = HashMap<Long, Long>()

    fun fill(id: Long) {
        fills[id] = SystemClock.uptimeMillis()
    }

    /** Bitirilen notun dairesi dolar. Satır listeden birazdan kalkacağı için yalnızca görünümü değişir. */
    fun fillMark(view: View, note: Note) {
        val mark = (view.tag as? Row)?.mark ?: return
        if (note.steps.isNotEmpty()) return mark.setImageDrawable(Ring(skin, note.steps.size, note.steps.size, SystemClock.uptimeMillis()))
        mark.setPadding(0, 0, 0, 0)
        mark.setImageResource(R.drawable.ic_done)
        mark.imageTintList = ColorStateList.valueOf(skin.onAccent)
        mark.background = skin.circle(skin.accent)
        mark.scaleX = 0.6f
        mark.scaleY = 0.6f
        mark.animate().scaleX(1f).scaleY(1f).setDuration(90).start()
    }

    /**
     * @param wide Bütün notlar kart olur.
     * @param archive Notlar gün gün kartlara ayrılır; işaret yerine türünün simgesi ve geri getirme düğmesi durur.
     */
    fun show(notes: List<Note>, archive: Boolean, wide: Boolean = false) {
        this.archive = archive
        this.wide = wide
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
    override fun getViewTypeCount() = 4
    override fun getItemViewType(position: Int): Int {
        val note = rows.getOrNull(position) as? Note ?: return DAY
        return if (archive) PAST else if (note.isPage || wide) PAGE else NOTE
    }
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
        view.animate().cancel()
        view.translationX = 0f
        view.translationY = 0f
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
        row.tile.imageTintList = ColorStateList.valueOf(ink)
        row.tile.background = skin.box(fill, 12)
        row.text.text = if (note.isPage) Page.heading(note) else if (note.steps.isEmpty()) note.text else stepsLine(note, whole = true)
        // Eski sürümde bitenlerin yalnızca eklendiği an bilinir.
        val what = if (note.doneAt <= 0) "Eklendi" else if (note.kind == Kind.IDEA) "Arşivlendi" else "Bitti"
        row.info.text = "$what, ${formatClock(note.archivedAt)}"
        row.back.contentDescription = "Listeye geri getir: ${note.title}"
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

    /**
     * "Çamaşırı at › as › topla": biten üstü çizili, sıradaki kalın. Uzun zincirde yalnızca bir önceki ve bir sonraki görünür.
     * @param whole Arşivde bütün adımlar düz yazılır.
     */
    private fun stepsLine(note: Note, whole: Boolean): CharSequence {
        val steps = note.steps
        if (whole) return steps.joinToString(" › ") { it.text }.capitalizeTr()
        val shown = if (steps.size <= 3) steps.indices else maxOf(0, note.step - 1)..minOf(steps.lastIndex, note.step + 1)
        val line = SpannableStringBuilder()
        for (k in shown) {
            val from = line.length
            line.append(if (k == shown.first) steps[k].text.capitalizeTr() else steps[k].text)
            if (k < note.step) line.setSpan(StrikethroughSpan(), from, line.length, 0)
            val to = line.length
            if (k < steps.lastIndex) line.append("  ›  ")
            val now = k == note.step
            line.setSpan(Weight(skin.font(if (now) 800 else 500)), from, line.length, 0)
            line.setSpan(ForegroundColorSpan(skin.muted), if (now) to else from, line.length, 0)
        }
        return line
    }

    private fun noteText() = skin.label(16, 700).apply {
        maxLines = 5
        ellipsize = TextUtils.TruncateAt.END
    }

    companion object {
        const val NOTE = 0
        const val DAY = 1
        const val PAST = 2
        const val PAGE = 3

        /** Arşiv kartının kenar boşluğu ve köşesi; kaydırınca altından çıkan renk de buna uyar. */
        const val CARD_MARGIN = 20
        const val CARD_RADIUS = 18
        const val CARD_GAP = 5
    }

    /** Uzun notun kartı: başlık, yazının başı ve altında maddeleri ya da türü. */
    class Card(val title: TextView, val text: TextView, val icon: ImageView, val info: TextView, val foot: View, val progress: Progress)

    private fun cardView(note: Note, convertView: View?, parent: ViewGroup): View {
        val view = convertView ?: createCard(parent)
        val card = view.tag as Card
        view.animate().cancel()
        view.translationX = 0f
        view.translationY = 0f
        view.alpha = 1f
        card.title.text = if (note.isPage) Page.heading(note) else note.text
        card.title.paintFlags = card.title.paintFlags.let { if (note.done) it or Paint.STRIKE_THRU_TEXT_FLAG else it and Paint.STRIKE_THRU_TEXT_FLAG.inv() }
        card.title.setTextColor(if (note.done) skin.muted else skin.text)
        card.text.text = if (note.isPage) Page.preview(note) else ""
        card.text.maxLines = if (wide) 5 else 3
        card.text.show(card.text.text.isNotEmpty())
        val steps = if (note.isPage) Page.progress(note.text) else null
        card.progress.show(steps)
        val (info, color) = if (note.done) "Arşivde, ${formatWhen(note.archivedAt)}" to skin.muted else describe(skin, note)
        val more = if (note.added.isEmpty()) "" else ", ${note.added.size} ekleme"
        val idea = note.kind == Kind.IDEA
        // Maddeli notta çubuk yeter; alarmı varsa yine de yazar.
        card.foot.show(steps == null || note.alarmAt > 0 || note.done)
        card.info.text = (if (note.alarmAt > 0 || note.done) info else formatDay(note.createdAt).capitalizeTr()) + more
        card.info.setTextColor(color)
        card.icon.setImageResource(if (note.waiting) R.drawable.ic_alarm else if (idea) R.drawable.ic_idea else R.drawable.ic_todo)
        card.icon.imageTintList = ColorStateList.valueOf(if (note.waiting) skin.link else if (idea) skin.amber else skin.muted)
        card.icon.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        card.icon.contentDescription = if (idea) "Fikir" else "Yapılacak"
        view.setOnClickListener { onOpen(note) }
        return view
    }

    private fun createCard(parent: ViewGroup): View {
        val title = skin.label(18, 800).apply { maxLines = 3; ellipsize = TextUtils.TruncateAt.END }
        val text = skin.label(15, 500).apply { setLineSpacing(0f, 1.15f); ellipsize = TextUtils.TruncateAt.END }
        val icon = skin.icon(0, skin.muted)
        val info = skin.label(13, 600, skin.muted)
        val foot = skin.row().apply {
            addView(icon, skin.size(18, 18, right = 8))
            addView(info, skin.size(0, WRAP, 1f))
        }
        val progress = Progress(parent.context, skin)
        return LinearLayout(parent.context).apply {
            orientation = LinearLayout.VERTICAL
            val side = skin.dp(CARD_MARGIN)
            val gap = skin.dp(CARD_GAP)
            background = skin.ripple(InsetDrawable(skin.box(skin.card, CARD_RADIUS, skin.outline), side, gap, side, gap))
            // Zemin kendi boşluğunu yazdığı için iç boşluk ondan sonra verilir.
            setPadding(side + skin.dp(16), gap + skin.dp(14), side + skin.dp(16), gap + skin.dp(14))
            addView(title, skin.size(MATCH, WRAP))
            addView(text, skin.size(MATCH, WRAP, top = 6))
            addView(progress, skin.size(MATCH, WRAP, top = 12))
            addView(foot, skin.size(MATCH, WRAP, top = 10))
            tag = Card(title, text, icon, info, foot, progress)
        }
    }

    private class Row(val mark: ImageView, val markArea: View, val text: TextView, val info: TextView, val more: View)

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val note = rows[position] as? Note ?: return dayView(convertView, rows[position] as Pair<*, *>)
        if (archive) return pastView(position, note, convertView, parent)
        if (note.isPage || wide) return cardView(note, convertView, parent)
        val view = convertView ?: create(parent)
        val row = view.tag as Row
        val faded = note.done // yalnızca Tümü'nde ararken çıkar
        // Kaydırılıp ya da biterek giden satırın görünümü yeniden kullanılıyor olabilir.
        view.animate().cancel()
        view.translationX = 0f
        view.translationY = 0f
        view.alpha = 1f

        val chain = note.steps.isNotEmpty() && !note.done
        row.text.text = if (note.steps.isEmpty()) note.text else stepsLine(note, whole = note.done)
        row.text.setTextColor(if (faded) skin.muted else skin.text)
        row.text.paintFlags = row.text.paintFlags.let {
            if (faded) it or Paint.STRIKE_THRU_TEXT_FLAG else it and Paint.STRIKE_THRU_TEXT_FLAG.inv()
        }
        val (info, color) = if (note.done) "Arşivde, ${formatWhen(note.archivedAt)}" to skin.muted else describe(skin, note)
        row.info.text = info
        row.info.setTextColor(color)

        val inside = skin.dp(if (note.kind == Kind.IDEA && !note.done) 5 else 0)
        row.mark.setPadding(inside, inside, inside, inside)
        row.mark.animate().cancel()
        row.mark.scaleX = 1f
        row.mark.scaleY = 1f
        val wide = skin.dp(if (chain) 30 else 26)
        if (row.mark.layoutParams.width != wide) row.mark.layoutParams = FrameLayout.LayoutParams(wide, wide, Gravity.CENTER)
        if (chain) {
            row.mark.imageTintList = null
            row.mark.background = null
            row.mark.setImageDrawable(Ring(skin, note.steps.size, note.step, fills[note.id] ?: 0))
            row.markArea.contentDescription = "Adım bitti: ${note.steps[note.step].text}"
            row.markArea.setOnClickListener { onMark(note) }
        } else if (note.kind == Kind.IDEA && !note.done) {
            // Fikir de işaretlenir; dairenin içindeki ampul "Tümü"nde ayırt edilsin diye durur.
            row.mark.setImageResource(R.drawable.ic_idea)
            row.mark.imageTintList = ColorStateList.valueOf(skin.amber)
            row.mark.background = skin.circle(Color.TRANSPARENT, skin.amber)
            row.markArea.contentDescription = "Fikir, arşivle"
            row.markArea.setOnClickListener { onMark(note) }
        } else if (note.repeat != null && !note.done) {
            // Tekrarlı not listede işaretlenmez: yanlış dokunuş bütün alarmları kapatmasın.
            row.mark.setImageResource(R.drawable.ic_repeat)
            row.mark.imageTintList = ColorStateList.valueOf(skin.link)
            row.mark.background = null
            row.markArea.contentDescription = "Tekrarlı alarm"
            row.markArea.setOnClickListener { onOpen(note) }
        } else {
            row.mark.setImageResource(if (note.done) R.drawable.ic_done else 0)
            row.mark.imageTintList = ColorStateList.valueOf(skin.onAccent)
            row.mark.background = if (note.done) skin.circle(skin.accent) else skin.circle(Color.TRANSPARENT, skin.rim)
            row.markArea.contentDescription = if (note.done) "Bitti, listeye geri getir" else "Bitti, arşivle"
            row.markArea.setOnClickListener { onMark(note) }
        }
        row.more.contentDescription = "Düzenle: ${note.text}"
        row.more.setOnClickListener { onOpen(note) }
        view.setOnClickListener { onOpen(note) }
        return view
    }

    private fun create(parent: ViewGroup): View {
        val mark = skin.icon(0, skin.onAccent)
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

/** "Adım 2/3, alarm bugün 15:12"; sıradaki adımın kendisi çalmayacaksa "sıradaki alarm". */
private fun describeChain(skin: Skin, note: Note, name: String): Pair<String, Int> {
    val step = "Adım ${minOf(note.step + 1, note.steps.size)}/${note.steps.size}"
    return when {
        note.waiting && note.snoozedTo > 0 -> "Adım ${Chain.due(note) + 1}/${note.steps.size} ertelendi, ${formatWhen(note.dueAt)}" to skin.link
        note.waiting && note.rung -> "$step ${if (note.silent) "hatırlatıldı" else "çaldı"}, sıradaki $name ${formatWhen(note.alarmAt)}" to skin.link
        note.waiting -> "$step, ${if (Chain.due(note) == note.step) "" else "sıradaki "}$name ${formatWhen(note.alarmAt)}" to skin.link
        note.alarm == AlarmState.MISSED -> "$step kaçırıldı, ${formatWhen(note.alarmAt)}" to skin.error
        note.alarm == AlarmState.RANG && note.rung -> "$step ${if (note.silent) "hatırlatıldı" else "çaldı"}, ${formatWhen(note.alarmAt)}" to skin.muted
        else -> step to skin.muted
    }
}

/** Notun alt satırı: alarmın durumu, alarm yoksa kayıt zamanı. */
fun describe(skin: Skin, note: Note): Pair<String, Int> {
    val name = if (note.silent) "Bildirim" else "Alarm"
    if (note.steps.isNotEmpty()) return describeChain(skin, note, name.lowercase())
    return when {
        note.waiting && note.snoozedTo > 0 -> "Ertelendi, ${formatWhen(note.dueAt)}" to skin.link
        note.waiting && note.repeat != null -> note.repeat.label.capitalizeTr() + (if (note.repeat.night) ", gece de" else "") +
            (if (note.silent) ", yalnızca bildirim" else "") + ", sıradaki ${formatWhen(note.alarmAt)}" to skin.link
        note.waiting -> "$name ${formatWhen(note.alarmAt)}" to skin.link
        note.alarm == AlarmState.MISSED -> "Kaçırıldı, ${formatWhen(note.alarmAt)}" to skin.error
        note.alarm == AlarmState.RANG -> (if (note.silent) "Hatırlatıldı" else "Çaldı") + ", ${formatWhen(note.alarmAt)}" to skin.muted
        note.alarmAt > 0 -> "$name kapalı, ${formatWhen(note.alarmAt)}" to skin.muted
        else -> formatWhen(note.createdAt) to skin.muted
    }
}
