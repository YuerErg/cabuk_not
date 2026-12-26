package com.yuererg.cabuknot.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.app.DatePickerDialog
import android.app.Dialog
import android.app.TimePickerDialog
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.yuererg.cabuknot.alarm.Notifications
import com.yuererg.cabuknot.core.Chain
import com.yuererg.cabuknot.core.Kind
import com.yuererg.cabuknot.core.Note
import com.yuererg.cabuknot.core.Quiet
import com.yuererg.cabuknot.core.Repeat
import com.yuererg.cabuknot.core.Rules
import com.yuererg.cabuknot.core.capitalizeTr
import com.yuererg.cabuknot.core.formatClock
import com.yuererg.cabuknot.core.formatDay
import com.yuererg.cabuknot.data.NoteStore
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.abs

/**
 * Nota dokununca alttan açılan sekme. "Kaydet" yoktur: her değişiklik hemen uygulanır, kapanınca
 * [onClosed] ile ilk hali verilir ki geri alınabilsin. Geçmiş saat ve boş yazı uygulanmaz, nedeni yazar.
 */
@SuppressLint("ViewConstructor")
class NoteSheet(
    private val activity: Activity,
    private val skin: Skin,
    private val change: (id: Long, (Note) -> Note) -> Unit,
    private val onDelete: (Note) -> Unit,
    /** @param before Sekme açılırkenki not. Hiçbir şey değişmediyse null. */
    private val onClosed: (before: Note?) -> Unit,
) : FrameLayout(activity) {
    private val handler = Handler(Looper.getMainLooper())
    private val zone = ZoneId.systemDefault()
    private val slop = ViewConfiguration.get(activity).scaledTouchSlop

    private val shade = View(activity).apply {
        setBackgroundColor(0x80000000.toInt())
        contentDescription = "Kapat"
        setOnClickListener { close() }
    }
    private val panel = Panel()
    private val scroll = ScrollView(activity)

    private lateinit var input: EditText
    private lateinit var problem: TextView
    private lateinit var status: TextView
    private lateinit var alarmPart: View
    private lateinit var dayChip: TextView
    private lateinit var clockChip: TextView
    private lateinit var removeChip: View
    private lateinit var onceChip: TextView
    private lateinit var daysChip: TextView
    private lateinit var everyChip: TextView
    private lateinit var yearChip: TextView
    private lateinit var endRow: View
    private lateinit var endChip: TextView
    private lateinit var endlessChip: View
    private lateinit var silentRow: View
    private lateinit var silentSwitch: Switch
    private lateinit var dayRow: View
    private lateinit var dayChips: List<TextView>
    private lateinit var wheels: View
    private lateinit var hours: NumberPicker
    private lateinit var minutes: NumberPicker
    private lateinit var nightRow: View
    private lateinit var nightSwitch: Switch
    private lateinit var endRepeat: View
    private lateinit var moveButton: TextView
    private lateinit var steps: StepList
    private lateinit var stepsSilent: Switch
    private lateinit var stepsPart: View

    private var before: Note? = null
    private var touched = false
    /** Yazı kutusunda notun kendisi var; zincirde kutu gizlidir. */
    private var filled = true
    private var dialog: Dialog? = null
    /** Tekrarsız alarm aralıklıya çevrilince ilk çalma o alarmın saati olarak kalır. */
    private var firstRing = 0L

    var isOpen = false
        private set
    val openId get() = if (isOpen) before?.id else null

    // Handler.hasCallbacks Android 10'dan önce yoktur; bekleyen iş burada tutulur.
    private var textWaits = false
    private var wheelWaits = false
    private val saveText = Runnable { applyText() }
    private val saveEvery = Runnable { applyWheels() }

    init {
        addView(shade, LayoutParams(MATCH, MATCH))
        addView(panel, LayoutParams(MATCH, WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        build()
        show(false)
    }

    // ---------------- Kurulum ----------------

    private fun build() {
        val handle = FrameLayout(context).apply {
            addView(View(context).apply { background = skin.box(skin.outline, 2) }, LayoutParams(skin.dp(36), skin.dp(4), Gravity.CENTER))
        }
        input = EditText(context).apply {
            skin.style(this, 18, 600, skin.text)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            maxLines = 6
            background = skin.box(skin.background, 14)
            setPadding(skin.dp(14), skin.dp(12), skin.dp(14), skin.dp(12))
            contentDescription = "Notun yazısı"
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    handler.removeCallbacks(saveText)
                    textWaits = isOpen
                    if (isOpen) handler.postDelayed(saveText, 600)
                }
            })
        }
        problem = skin.label(14, 600, skin.error).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        alarmPart = buildAlarm()
        // Yalnızca kapatır: değişiklikler zaten uygulandı. Notu tamamlamak listedeki yuvarlaktadır.
        val okButton = skin.button("Tamam", skin.primary, skin.onPrimary) { close() }
        moveButton = skin.textButton("") { edit { Rules.moved(it) } }
        stepsPart = buildSteps()

        val body = skin.column().apply {
            setPadding(skin.dp(20), 0, skin.dp(20), skin.dp(4))
            addView(input, skin.size(MATCH, WRAP))
            addView(problem, skin.size(MATCH, WRAP, top = 8))
            addView(alarmPart, skin.size(MATCH, WRAP, top = 16))
            addView(moveButton, skin.size(WRAP, 48, top = 8))
            addView(stepsPart, skin.size(MATCH, WRAP))
        }
        scroll.addView(body)
        val buttons = skin.row().apply {
            setPadding(skin.dp(12), skin.dp(8), skin.dp(20), skin.dp(12))
            addView(skin.textButton("Sil", skin.error) { remove() }, skin.size(88, 56, right = 8))
            addView(okButton, skin.size(0, WRAP, 1f))
        }
        panel.addView(handle, skin.size(MATCH, 28))
        // Yer yetmezse yalnızca orta bölüm kayar, düğmeler hep görünür.
        panel.addView(scroll, skin.size(MATCH, 0, 1f))
        panel.addView(buttons, skin.size(MATCH, WRAP))
    }

    /** Zincir notta yazı kutusunun ve alarm bölümünün yerine adımlar durur. */
    private fun buildSteps(): View {
        steps = StepList(activity, skin, ::note, edit = ::edit, tell = ::tell, finished = ::close)
        val (row, toggle) = skin.switchRow(
            "Yalnızca bildirim", skin.label(13, 500, skin.muted, "Alarm çalmaz, her adımda bildirim gelir"),
        ) { on -> edit { it.copy(silent = on) } }
        stepsSilent = toggle
        val actions = skin.row(
            skin.textButton("Adım ekle") { steps.askNew() }.apply { setPadding(0, 0, skin.dp(20), 0) },
            skin.textButton("Tek nota çevir") {
                steps.flush()
                edit(Chain::joined)
            }.apply { setPadding(0, 0, skin.dp(12), 0) },
        )
        return skin.column(steps, actions, row)
    }

    private fun buildAlarm(): View {
        status = skin.label(16, 700)
        dayChip = skin.chip("Gün") { pickDay() }
        clockChip = skin.chip("Saat") { pickClock() }
        removeChip = skin.chip("Alarmı kaldır") { setAlarm(0, null) }.apply { setTextColor(skin.error) }
        onceChip = skin.chip("Tekrar yok") { note()?.let { setAlarm(it.alarmAt, null) } }
        daysChip = skin.chip("Günler") { chooseDays() }
        everyChip = skin.chip("Aralıkla") { chooseEvery() }
        yearChip = skin.chip("Her yıl") { chooseYear() }
        endChip = skin.chip("Bitiş günü seç") { pickEnd() }
        endlessChip = skin.chip("Bitişi kaldır") { edit { it.copy(repeat = it.repeat?.copy(until = 0, untilMin = 0)) } }
        endRow = sideways(endChip, endlessChip)
        val (silent, silentToggle) = skin.switchRow(
            "Yalnızca bildirim", skin.label(13, 500, skin.muted, "Alarm çalmaz, bir kez bildirim gelir"),
        ) { on -> edit { it.copy(silent = on) } }
        silentRow = silent
        silentSwitch = silentToggle
        dayChips = Repeat.DAY_NAMES.mapIndexed { i, name ->
            skin.chip(SHORT_DAYS[i]) { toggleDay(i) }.apply {
                setPadding(0, 0, 0, 0)
                contentDescription = name
            }
        }
        dayRow = skin.row().apply {
            dayChips.forEachIndexed { i, chip -> addView(chip, skin.size(0, 44, 1f, right = if (i < 6) 6 else 0)) }
        }
        hours = wheel(0, 23, "Saat")
        minutes = wheel(0, 11, "Dakika").apply { displayedValues = Array(12) { "%02d".format(it * STEP) } }
        wheels = skin.row().apply {
            gravity = Gravity.CENTER
            addView(hours, skin.size(72, 140))
            addView(skin.label(16, 700, value = "saat"), skin.size(WRAP, WRAP, left = 6, right = 20))
            addView(minutes, skin.size(72, 140))
            addView(skin.label(16, 700, value = "dakikada bir"), skin.size(WRAP, WRAP, left = 6))
        }
        val nightDetail = skin.label(13, 500, skin.muted)
        val (row, toggle) = skin.switchRow("Gece de çalsın", nightDetail) { on ->
            edit { Rules.nightChanged(it, on, System.currentTimeMillis()) }
        }
        nightRow = row.apply { tag = nightDetail }
        nightSwitch = toggle

        endRepeat = skin.textButton("Tekrarı bitir", skin.error) { finish() }

        return skin.column().apply {
            addView(status, skin.size(MATCH, WRAP, bottom = 10))
            addView(sideways(clockChip, dayChip, removeChip), skin.size(MATCH, WRAP))
            addView(silentRow, skin.size(MATCH, WRAP, top = 8))
            addView(skin.label(14, 700, skin.muted, "Tekrar"), skin.size(MATCH, WRAP, top = 18, bottom = 8))
            addView(sideways(onceChip, daysChip, everyChip, yearChip), skin.size(MATCH, WRAP))
            addView(dayRow, skin.size(MATCH, WRAP, top = 10))
            addView(wheels, skin.size(MATCH, WRAP, top = 4))
            addView(endRow, skin.size(MATCH, WRAP, top = 10))
            addView(nightRow, skin.size(MATCH, WRAP, top = 8))
            addView(endRepeat, skin.size(WRAP, 48, top = 6))
        }
    }

    private fun sideways(vararg chips: View) = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        addView(skin.row().apply { chips.forEach { addView(it, skin.size(WRAP, 44, right = 8)) } })
    }

    private fun wheel(min: Int, max: Int, name: String) = NumberPicker(context).apply {
        minValue = min
        maxValue = max
        contentDescription = name
        // Tekerleğe dokununca klavye açılmasın.
        descendantFocusability = FOCUS_BLOCK_DESCENDANTS
        setOnValueChangedListener { _, _, _ ->
            // En kısa aralık 5 dakikadır.
            if (hours.value == 0 && minutes.value == 0) minutes.value = 1
            wheelWaits = true
            handler.removeCallbacks(saveEvery)
            handler.postDelayed(saveEvery, 500)
        }
    }

    // ---------------- Açma ve kapama ----------------

    fun open(note: Note) {
        if (isOpen) return
        before = note
        touched = false
        textWaits = false
        wheelWaits = false
        firstRing = 0
        fill(note)
        tell(null)
        steps.reset()
        isOpen = true
        refresh()
        scroll.scrollTo(0, 0)
        show(true)
        shade.animate().cancel()
        panel.animate().cancel()
        shade.alpha = 0f
        shade.animate().alpha(1f).setDuration(180).start()
        panel.translationY = resources.displayMetrics.heightPixels.toFloat()
        panel.post {
            panel.translationY = panel.height.toFloat()
            panel.animate().translationY(0f).setDuration(220).setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        }
        requestApplyInsets()
    }

    private fun fill(note: Note) {
        input.setText(note.text)
        input.setSelection(note.text.length)
        handler.removeCallbacks(saveText)
        textWaits = false
        filled = note.steps.isEmpty()
    }

    fun close() {
        if (!isOpen) return
        if (filled && input.text.isBlank()) Toast.makeText(context, "Not boş olamaz, eski yazı duruyor", Toast.LENGTH_SHORT).show()
        flush()
        hide()
        onClosed(before.takeIf { touched })
    }

    private fun hide() {
        isOpen = false
        handler.removeCallbacksAndMessages(null)
        dialog?.dismiss()
        steps.release()
        input.clearFocus()
        steps.clearFocus()
        context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0)
        shade.animate().alpha(0f).setDuration(160).start()
        panel.animate().translationY(panel.height.toFloat()).setDuration(160).withEndAction { if (!isOpen) show(false) }.start()
        requestApplyInsets()
    }

    /** Bekleyen yazı ve tekerlek değişikliği hemen uygulanır; uygulamadan çıkarken de çağrılır. */
    fun flush() {
        if (!isOpen) return
        handler.removeCallbacks(saveText)
        handler.removeCallbacks(saveEvery)
        if (textWaits) applyText()
        if (wheelWaits) applyWheels()
        steps.flush()
    }

    fun release() {
        steps.release()
        handler.removeCallbacksAndMessages(null)
        dialog?.dismiss()
    }

    /** Klavye açılınca sekme onun üstüne çıkar. */
    fun fit(edges: Skin.Edges) {
        panel.setPadding(0, 0, 0, edges.bottom)
        (panel.layoutParams as LayoutParams).setMargins(edges.left, edges.top + skin.dp(24), edges.right, 0)
        panel.requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val limit = skin.dp(600)
        val width = if (MeasureSpec.getSize(widthMeasureSpec) > limit) limit else MATCH
        if (panel.layoutParams.width != width) panel.layoutParams.width = width
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    // ---------------- Görünüm ----------------

    private fun note() = before?.let { NoteStore.find(it.id) }

    /** Not dışarıdan da değişebilir (ör. sekme açıkken alarm çaldı); yazı kutusuna dokunulmaz. */
    fun refresh() {
        if (!isOpen) return
        val note = note() ?: return hide()
        val chain = note.steps.isNotEmpty()
        stepsPart.show(chain)
        input.show(!chain)
        moveButton.show(!chain)
        alarmPart.show(!chain && note.kind != Kind.IDEA)
        if (chain) {
            filled = false
            stepsSilent.isChecked = note.silent
            return steps.show(note)
        }
        if (!filled) fill(note) // zincir tek nota döndü
        moveButton.text = if (note.kind == Kind.IDEA) "Yapılacaklara taşı" else "Fikirlere taşı"
        val rule = note.repeat
        val has = note.alarmAt > 0
        if (has) describe(skin, note).let { (text, color) -> status.text = text; status.setTextColor(color) }
        else { status.text = "Alarm yok"; status.setTextColor(skin.muted) }
        clockChip.text = if (has) "Saat ${formatClock(note.alarmAt)}" else "Saat seç"
        dayChip.text = if (has) "Gün: ${formatDay(note.alarmAt)}" else "Gün seç"
        dayChip.show(rule == null || rule.yearDay > 0) // öteki tekrarlarda gün, tekrardan gelir
        silentRow.show(has)
        silentSwitch.isChecked = note.silent
        endRow.show(rule != null)
        endChip.text = when {
            rule != null && rule.until > 0 -> "Son gün ${rule.untilText}"
            rule != null && rule.everyMin > 0 && rule.untilMin > 0 -> "Bitiş ${rule.untilTimeText}"
            else -> "Bitiş günü seç"
        }
        endlessChip.show(rule != null && (rule.until > 0 || rule.everyMin > 0 && rule.untilMin > 0))
        removeChip.show(has)
        endRepeat.show(rule != null && !note.done)
        skin.paintChip(onceChip, rule == null)
        skin.paintChip(daysChip, rule != null && rule.everyMin == 0 && rule.yearDay == 0)
        skin.paintChip(yearChip, rule != null && rule.yearDay > 0)
        daysChip.text = if (rule != null && rule.monthDay > 0) rule.copy(until = 0, untilMin = 0).label.capitalizeTr() else "Günler"
        skin.paintChip(everyChip, rule != null && rule.everyMin > 0)
        dayRow.show(rule != null && rule.days > 0)
        dayChips.forEachIndexed { i, chip -> skin.paintChip(chip, rule != null && rule.days and (1 shl i) != 0) }
        // "2 günde bir" gibi uzun aralık tekerleğe sığmaz; üstteki satırda yazar.
        val turning = rule != null && rule.everyMin in 1 until 1440
        wheels.show(turning)
        if (turning && !wheelWaits) {
            hours.value = rule!!.everyMin / 60
            minutes.value = rule.everyMin % 60 / STEP
        }
        nightRow.show(rule != null && rule.frequent && Quiet.current.on)
        (nightRow.tag as TextView).text = "Kapalıyken ${Quiet.current.label} arası çalmaz"
        nightSwitch.isChecked = rule?.night == true
    }

    private fun tell(message: String?) {
        problem.text = message.orEmpty()
        problem.show(message != null)
    }

    // ---------------- Değişiklikler ----------------

    private fun edit(transform: (Note) -> Note) {
        val id = before?.id ?: return
        val old = NoteStore.find(id) ?: return
        val new = transform(old)
        tell(null)
        if (new == old) return refresh()
        touched = true
        // Bildirimdeki düğmeler, hatırlatılan adım değişince başka bir adımı bitirirdi.
        if (new.step != old.step || new.rung != old.rung || new.steps.size != old.steps.size) Notifications.dropReminder(context, id)
        change(id) { new }
    }

    private fun setAlarm(at: Long, repeat: Repeat?) {
        val now = System.currentTimeMillis()
        if (at > 0 && repeat != null && repeat.nextOrEnd(at, now) == null) {
            refresh()
            return tell("${if (repeat.until > 0) "Son gün ${repeat.untilText}" else "Bitiş ${repeat.untilTimeText}"}, ondan önce çalacağı zaman yok. Önce bitişi değiştir.")
        }
        edit { Rules.edited(it, it.text, at, repeat, now) }
    }

    /** Tekrarın türü değişince seçilmiş bitiş günü kaybolmaz. */
    private fun Repeat.withEnd() = note()?.repeat.let { copy(until = it?.until ?: 0, untilMin = it?.untilMin ?: 0) }

    private fun applyText() {
        textWaits = false
        if (!filled) return
        val text = input.text.toString().trim()
        if (text.isEmpty()) tell("Not boş olamaz, eski yazı duruyor") else edit { it.copy(text = text) }
    }

    private fun finish() {
        flush()
        edit { Rules.toggled(it, System.currentTimeMillis()) }
        close()
    }

    private fun remove() {
        val note = note()
        hide()
        note?.let(onDelete)
    }

    private fun time(note: Note?): LocalDateTime? =
        note?.alarmAt?.takeIf { it > 0 }?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDateTime() }

    private fun ms(at: LocalDateTime) = at.atZone(zone).toInstant().toEpochMilli()

    private fun askClock(onPick: (LocalTime) -> Unit) {
        val start = time(note())?.toLocalTime() ?: LocalTime.now(zone).plusHours(1).withMinute(0)
        dialog = TimePickerDialog(activity, { _, h, m -> onPick(LocalTime.of(h, m)) }, start.hour, start.minute, true).apply { show() }
    }

    /** O saat bugün geçtiyse yarın. */
    private fun coming(clock: LocalTime): LocalDateTime {
        val now = LocalDateTime.now(zone)
        return now.toLocalDate().atTime(clock).let { if (it > now) it else it.plusDays(1) }
    }

    private fun pickClock() = askClock { clock ->
        val note = note() ?: return@askClock
        val now = LocalDateTime.now(zone)
        if ((note.repeat?.everyMin ?: 0) > 0) {
            // Aralıklı tekrarda seçilen saat başlangıçtır; geçtiyse sırası ondan sayılır.
            val start = ms(now.toLocalDate().atTime(clock))
            firstRing = start
            return@askClock setAlarm(start, note.repeat)
        }
        val day = time(note)?.toLocalDate()?.takeIf { note.repeat == null && it >= now.toLocalDate() }
        val at = day?.atTime(clock) ?: coming(clock)
        if (at <= now) tell("Bugün ${formatClock(ms(at))} geçti. Önce günü değiştir.") else {
            // Ezana bağlı tekrara saat seçilirse artık o saatte çalar.
            setAlarm(ms(at), note.repeat?.copy(sky = null, shift = 0))
        }
    }

    private fun pickDay(yearly: Boolean = (note()?.repeat?.yearDay ?: 0) > 0) {
        val today = LocalDate.now(zone)
        val start = maxOf(time(note())?.toLocalDate() ?: today, today)
        dialog = DatePickerDialog(activity, { _, y, m, d ->
            val day = LocalDate.of(y, m + 1, d)
            fun set(clock: LocalTime) {
                val at = day.atTime(clock)
                if (at <= LocalDateTime.now(zone)) tell("Bugün ${formatClock(ms(at))} geçti. Önce saati değiştir.")
                else setAlarm(ms(at), if (yearly) Repeat(yearDay = Repeat.yearDay(day)).withEnd() else null)
            }
            // Saat zaten seçiliyse yalnızca gün değişir; değilse saat de sorulur.
            time(note())?.let { set(it.toLocalTime()) } ?: askClock(::set)
        }, start.year, start.monthValue - 1, start.dayOfMonth).apply {
            datePicker.minDate = ms(today.atStartOfDay())
            show()
        }
    }

    private fun chooseDays() {
        val note = note() ?: return
        if ((note.repeat?.days ?: 0) > 0 || (note.repeat?.monthDay ?: 0) > 0) return
        val rule = Repeat(days = Repeat.EVERY_DAY).withEnd()
        if (note.alarmAt > 0) setAlarm(note.alarmAt, rule) else askClock { setAlarm(ms(coming(it)), rule) }
    }

    private fun chooseYear() {
        val note = note() ?: return
        if ((note.repeat?.yearDay ?: 0) > 0) return
        val day = time(note)?.toLocalDate() ?: return pickDay(yearly = true)
        setAlarm(note.alarmAt, Repeat(yearDay = Repeat.yearDay(day)).withEnd())
    }

    private fun pickEnd() {
        val note = note() ?: return
        val rule = note.repeat ?: return
        // Sıradaki çalmadan önce biten tekrar olmaz.
        val first = maxOf(time(note)?.toLocalDate() ?: LocalDate.now(zone), LocalDate.now(zone))
        val start = if (rule.until > 0) maxOf(LocalDate.ofEpochDay(rule.until), first) else first
        dialog = DatePickerDialog(activity, { _, y, m, d ->
            edit { it.copy(repeat = it.repeat?.copy(until = LocalDate.of(y, m + 1, d).toEpochDay(), untilMin = 0)) }
        }, start.year, start.monthValue - 1, start.dayOfMonth).apply {
            datePicker.minDate = ms(first.atStartOfDay())
            show()
        }
    }

    private fun toggleDay(i: Int) {
        val note = note() ?: return
        val days = (note.repeat?.days ?: 0) xor (1 shl i)
        if (days == 0) tell("En az bir gün seçili kalmalı") else setAlarm(note.alarmAt, note.repeat!!.copy(days = days))
    }

    private fun chooseEvery() {
        val note = note() ?: return
        if ((note.repeat?.everyMin ?: 0) in 1 until 1440) return
        firstRing = if (note.waiting && note.repeat == null) note.alarmAt else 0
        setEvery(120)
    }

    private fun applyWheels() {
        wheelWaits = false
        if ((note()?.repeat?.everyMin ?: 0) > 0) setEvery(maxOf(STEP, hours.value * 60 + minutes.value * STEP))
    }

    private fun setEvery(every: Int) {
        val now = System.currentTimeMillis()
        val first = if (firstRing > now) firstRing else (now / 60_000 + every) * 60_000
        val night = note()?.repeat?.night == true
        setAlarm(first, Repeat(everyMin = every, night = night && every < 240).withEnd())
    }

    /** Aşağı çekilince kapanan kutu. */
    private inner class Panel : LinearLayout(activity) {
        private var downX = 0f
        private var downY = 0f
        private var dragging = false
        private var speed: VelocityTracker? = null

        init {
            orientation = VERTICAL
            val r = skin.dp(24).toFloat()
            background = GradientDrawable().apply {
                setColor(skin.card)
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
            elevation = skin.dp(8).toFloat()
            isClickable = true // boş yerine dokunmak sekmeyi kapatmasın
        }

        private fun starts(e: MotionEvent): Boolean {
            val dy = e.rawY - downY
            if (dragging || dy < slop || dy < abs(e.rawX - downX) * 1.5f || scroll.scrollY > 0) return dragging
            dragging = true
            downY = e.rawY
            speed = VelocityTracker.obtain()
            return true
        }

        override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                downX = e.rawX
                downY = e.rawY
                dragging = false
            }
            return e.actionMasked == MotionEvent.ACTION_MOVE && starts(e)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_MOVE -> if (starts(e)) {
                    translationY = maxOf(0f, e.rawY - downY)
                    // Kutu parmakla birlikte kaydığından hız ekran konumuyla ölçülür.
                    val screen = MotionEvent.obtain(e).apply { setLocation(e.rawX, e.rawY) }
                    speed?.addMovement(screen)
                    screen.recycle()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (dragging) {
                    dragging = false
                    val velocity = speed?.run { computeCurrentVelocity(1000); yVelocity } ?: 0f
                    speed?.recycle()
                    speed = null
                    if (e.actionMasked == MotionEvent.ACTION_UP && (translationY > height * 0.3f || velocity > skin.dp(900))) close()
                    else animate().translationY(0f).setDuration(160).start()
                }
            }
            return true
        }
    }

    private companion object {
        const val STEP = 5
        val SHORT_DAYS = listOf("Pt", "Sa", "Ça", "Pe", "Cu", "Ct", "Pz")
    }
}
