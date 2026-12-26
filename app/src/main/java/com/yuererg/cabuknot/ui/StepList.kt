package com.yuererg.cabuknot.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.app.TimePickerDialog
import android.graphics.Color
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.TextView
import com.yuererg.cabuknot.R
import com.yuererg.cabuknot.core.Chain
import com.yuererg.cabuknot.core.Note
import com.yuererg.cabuknot.core.Step
import com.yuererg.cabuknot.core.capitalizeTr
import com.yuererg.cabuknot.core.formatWhen
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** Zincir notun sekmesindeki adımlar: işareti, yazısı, süresi ve çalacağı saat. */
@SuppressLint("ViewConstructor")
class StepList(
    private val activity: Activity, private val skin: Skin,
    private val note: () -> Note?, private val edit: ((Note) -> Note) -> Unit, private val tell: (String?) -> Unit,
    private val finished: () -> Unit,
) : LinearLayout(activity) {
    private class Row(
        val view: View, val mark: TextView, val area: View, val rail: View, val text: EditText,
        val timing: View, val wait: TextView, val clock: TextView, val remove: ImageView,
    )

    private val handler = Handler(Looper.getMainLooper())
    private val zone = ZoneId.systemDefault()
    private val progress = skin.label(14, 700, skin.link)
    private val box = skin.column()
    private var rows: List<Row> = emptyList()
    private var dialog: Dialog? = null
    private var filling = false
    private var waits = false
    private val save = Runnable { applyTexts() }

    init {
        orientation = VERTICAL
        addView(skin.row(skin.label(18, 800, value = "Adımlar").apply { layoutParams = skin.size(0, WRAP, 1f) }, progress), skin.size(MATCH, WRAP))
        addView(box, skin.size(MATCH, WRAP, top = 8))
    }

    /** Sekme başka bir notla açıldı. */
    fun reset() {
        box.removeAllViews()
        rows = emptyList()
        waits = false
        handler.removeCallbacks(save)
    }

    fun release() {
        handler.removeCallbacks(save)
        dialog?.dismiss()
    }

    /** Yazılmakta olan adım bekletilmeden kaydedilir. */
    fun flush() {
        handler.removeCallbacks(save)
        if (waits) applyTexts()
    }

    fun show(note: Note) {
        val steps = note.steps
        val now = System.currentTimeMillis()
        progress.text = if (note.done || note.step >= steps.size) "Bitti" else "${note.step + 1}. adımdasın"
        if (rows.size != steps.size) {
            box.removeAllViews()
            rows = steps.indices.map(::create)
            rows.forEach { box.addView(it.view, skin.size(MATCH, WRAP)) }
            waits = false
        }
        val times = Chain.times(note)
        rows.forEachIndexed { k, row ->
            val done = k < note.step
            val current = k == note.step
            filling = true
            if (!row.text.hasFocus() && row.text.text.toString() != steps[k].text) row.text.setText(steps[k].text)
            filling = false
            row.text.setTextColor(if (done) skin.muted else skin.text)
            row.text.paintFlags = row.text.paintFlags.let { if (done) it or Paint.STRIKE_THRU_TEXT_FLAG else it and Paint.STRIKE_THRU_TEXT_FLAG.inv() }
            row.mark.text = if (done) "" else "${k + 1}"
            row.mark.setTextColor(if (current) skin.link else skin.muted)
            row.mark.background = if (done) skin.circle(skin.accent) else skin.circle(Color.TRANSPARENT, if (current) skin.accent else skin.outline)
            row.mark.foreground = if (!done) null else activity.getDrawable(R.drawable.ic_done)!!.mutate().apply { setTint(skin.onAccent) }
            row.area.contentDescription = if (done) "${steps[k].text}: bitti, geri al" else "${steps[k].text}: bitti"
            row.rail.setBackgroundColor(if (k == steps.lastIndex) Color.TRANSPARENT else if (done) skin.accent else skin.outline)
            // İlk adım çoğunlukla hemen yapılır; süresi yoksa düğmesi yer kaplamaz.
            row.timing.show(!done && (k > 0 || steps[k].wait > 0 || steps[k].at > 0))
            row.wait.text = Chain.waitText(steps[k]).ifEmpty { "Hemen ardından" }.capitalizeTr()
            val at = if (note.snoozedTo > 0 && k == Chain.due(note)) note.dueAt else times[k]
            row.clock.text = when {
                current && note.rung -> if (note.silent) "Hatırlatıldı" else "Çaldı"
                at <= 0 || steps[k].at == at -> ""
                at <= now -> "${formatWhen(at)}, geçti"
                else -> formatWhen(at)
            }
            row.clock.setTextColor(if (at > now) skin.link else skin.muted)
            row.remove.contentDescription = "Adımı sil: ${steps[k].text}"
        }
    }

    private fun create(k: Int): Row {
        val mark = skin.label(13, 800).apply { gravity = Gravity.CENTER }
        val area = skin.column(mark.apply { layoutParams = skin.size(26, 26) }).apply {
            gravity = Gravity.CENTER
            background = skin.ripple(null, 24)
            asButton { press(k) }
        }
        val rail = View(activity)
        val text = EditText(activity).apply {
            skin.style(this, 17, 700, skin.text)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            maxLines = 4
            minHeight = skin.dp(48)
            gravity = Gravity.CENTER_VERTICAL
            background = null
            setPadding(0, 0, 0, 0)
            contentDescription = "${k + 1}. adım"
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    if (filling) return
                    waits = true
                    handler.removeCallbacks(save)
                    handler.postDelayed(save, 600)
                }
            })
        }
        val remove = skin.iconButton(R.drawable.ic_close, "", skin.muted) {
            flush()
            val open = note()?.done == false
            edit { Chain.without(it, k, System.currentTimeMillis()) }
            if (open && note()?.done == true) finished()
        }
        val wait = skin.chip("") { chooseWait(k) }.apply { setTextColor(skin.text) }
        val clock = skin.label(14, 700, skin.link)
        val timing = skin.row().apply {
            addView(wait, skin.size(WRAP, 44, right = 12))
            addView(clock, skin.size(0, WRAP, 1f))
        }
        val view = skin.row().apply {
            gravity = Gravity.TOP
            addView(skin.column().apply {
                addView(area, skin.size(48, 48))
                addView(rail, LayoutParams(skin.dp(2), 0, 1f).apply { gravity = Gravity.CENTER_HORIZONTAL })
            }, LayoutParams(skin.dp(48), ViewGroup.LayoutParams.MATCH_PARENT).apply { marginStart = -skin.dp(11) })
            addView(skin.column().apply {
                setPadding(0, 0, 0, skin.dp(12))
                addView(skin.row().apply {
                    addView(text, skin.size(0, WRAP, 1f))
                    addView(remove, skin.size(48, 48))
                }, skin.size(MATCH, WRAP))
                addView(timing, skin.size(MATCH, WRAP, top = 2))
            }, skin.size(0, WRAP, 1f, left = 6))
        }
        return Row(view, mark, area, rail, text, timing, wait, clock, remove)
    }

    private fun applyTexts() {
        waits = false
        val texts = rows.map { it.text.text.toString().trim() }
        val now = System.currentTimeMillis()
        edit { note ->
            if (note.steps.size != texts.size) note
            else texts.foldIndexed(note) { k, n, t -> if (t.isEmpty() || t == n.steps[k].text) n else Chain.changed(n, k, n.steps[k].copy(text = t), now) }
        }
        if (texts.any { it.isEmpty() }) tell("Boş adım kaydedilmez, eski yazısı duruyor. Silmek için yanındaki çarpıya bas.")
    }

    /** Sıradaki ya da sonraki adıma basınca oraya kadar biter; biten adıma basınca, zincir arşivdeyse hangisine basılırsa, ona dönülür. */
    private fun press(k: Int) {
        flush()
        val now = System.currentTimeMillis()
        edit { if (it.done || k < it.step) Chain.back(it, k, now) else Chain.advanced(it, now, k) }
        if (note()?.done == true) finished()
    }

    private fun setTiming(k: Int, wait: Long, at: Long) {
        flush()
        edit { n -> n.steps.getOrNull(k)?.let { Chain.changed(n, k, it.copy(wait = wait, at = at), System.currentTimeMillis()) } ?: n }
    }

    private fun chooseWait(k: Int) {
        val ready = listOf(0L, 15L, 30L, 60L, 120L)
        val names = ready.map { if (it == 0L) "Hemen ardından" else "${Chain.span(it)} sonra" } + listOf("Başka süre", "Belli bir saatte")
        dialog = AlertDialog.Builder(activity).setItems(names.toTypedArray()) { _, i ->
            when (i) {
                in ready.indices -> setTiming(k, ready[i], 0)
                ready.size -> askSpan(k)
                else -> askClock(k)
            }
        }.show()
    }

    private fun askSpan(k: Int) {
        val now = note()?.steps?.getOrNull(k)?.wait ?: 0
        fun wheel(max: Int, start: Int, name: String) = NumberPicker(activity).apply {
            minValue = 0
            maxValue = max
            value = start.coerceAtMost(max)
            contentDescription = name
            descendantFocusability = FOCUS_BLOCK_DESCENDANTS
        }
        val hours = wheel(72, (now / 60).toInt(), "Saat")
        val minutes = wheel(59, (now % 60).toInt(), "Dakika")
        val view = skin.row().apply {
            gravity = Gravity.CENTER
            setPadding(0, skin.dp(16), 0, 0)
            addView(hours, skin.size(72, 160))
            addView(skin.label(16, 700, value = "saat"), skin.size(WRAP, WRAP, left = 6, right = 20))
            addView(minutes, skin.size(72, 160))
            addView(skin.label(16, 700, value = "dakika"), skin.size(WRAP, WRAP, left = 6))
        }
        dialog = AlertDialog.Builder(activity).setTitle("Önceki adımdan ne kadar sonra?").setView(view)
            .setPositiveButton("Tamam") { _, _ -> setTiming(k, hours.value * 60L + minutes.value, 0) }.setNegativeButton("Vazgeç", null).show()
    }

    /** Seçilen saat, bir önceki adımdan sonraki ilk o saattir. */
    private fun askClock(k: Int) {
        val note = note() ?: return
        val times = Chain.times(note)
        val after = Instant.ofEpochMilli(maxOf(System.currentTimeMillis(), times.take(k).maxOrNull() ?: 0)).atZone(zone).toLocalDateTime()
        val start = if (times.getOrElse(k) { 0 } > 0) Instant.ofEpochMilli(times[k]).atZone(zone).toLocalTime() else after.toLocalTime().plusHours(1).withMinute(0)
        dialog = TimePickerDialog(activity, { _, h, m ->
            val at = after.toLocalDate().atTime(LocalTime.of(h, m)).let { if (it > after) it else it.plusDays(1) }
            setTiming(k, 0, at.atZone(zone).toInstant().toEpochMilli())
        }, start.hour, start.minute, true).apply { show() }
    }

    fun askNew() {
        flush()
        val field = EditText(activity).apply {
            skin.style(this, 17, 600, skin.text)
            hint = "Yeni adım"
            setHintTextColor(skin.muted)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            maxLines = 3
        }
        val view = skin.column().apply {
            setPadding(skin.dp(20), skin.dp(16), skin.dp(20), 0)
            addView(field, skin.size(MATCH, WRAP))
        }
        dialog = AlertDialog.Builder(activity).setView(view).setPositiveButton("Ekle") { _, _ ->
            val text = field.text.toString().trim()
            if (text.isNotEmpty()) edit { Chain.with(it, Step(text), System.currentTimeMillis()) }
        }.setNegativeButton("Vazgeç", null).create().apply {
            window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
            show()
        }
        field.requestFocus()
    }
}
