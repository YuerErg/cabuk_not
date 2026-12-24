package com.yuererg.cabuknot.ui

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.text.InputType
import android.view.View
import android.widget.EditText
import com.yuererg.cabuknot.core.Kind
import com.yuererg.cabuknot.core.Note
import com.yuererg.cabuknot.core.formatWhen
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Notun yazısını ve alarmını değiştirir. Geçmiş bir saat ya da boş yazı kaydedilmez. */
fun editNote(activity: Activity, skin: Skin, note: Note, onSave: (text: String, alarmAt: Long) -> Unit): AlertDialog {
    val zone = ZoneId.systemDefault()
    var alarmAt = note.alarmAt

    val input = EditText(activity).apply {
        skin.style(this, 16, 500, skin.text)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        maxLines = 6
        background = skin.box(skin.background, 12)
        setPadding(skin.dp(14), skin.dp(12), skin.dp(14), skin.dp(12))
        setText(note.text)
        setSelection(note.text.length)
    }
    val problem = skin.label(13, 500, skin.error).apply { show(false) }
    val status = skin.label(16, 700)
    lateinit var remove: View

    fun refresh() {
        status.text = if (alarmAt > 0) "Alarm: ${formatWhen(alarmAt)}" else "Alarm yok"
        remove.show(alarmAt > 0)
        problem.show(false)
    }

    fun current() = if (alarmAt > 0) Instant.ofEpochMilli(alarmAt).atZone(zone).toLocalDateTime() else null

    fun set(date: LocalDate, time: LocalTime) {
        alarmAt = date.atTime(time).withSecond(0).withNano(0).atZone(zone).toInstant().toEpochMilli()
        refresh()
    }

    fun pickTime(date: LocalDate) {
        val start = current()?.toLocalTime() ?: LocalTime.now(zone).plusHours(1).withMinute(0)
        TimePickerDialog(activity, { _, h, m -> set(date, LocalTime.of(h, m)) }, start.hour, start.minute, true).show()
    }

    fun pickDate() {
        val start = maxOf(current()?.toLocalDate() ?: LocalDate.now(zone), LocalDate.now(zone))
        DatePickerDialog(
            activity,
            { _, y, m, d ->
                val date = LocalDate.of(y, m + 1, d)
                // Saat zaten seçiliyse yalnızca gün değişir; değilse saat de sorulur.
                current()?.let { set(date, it.toLocalTime()) } ?: pickTime(date)
            },
            start.year, start.monthValue - 1, start.dayOfMonth,
        ).show()
    }

    remove = skin.textButton("Kaldır", skin.error) { alarmAt = 0; refresh() }
    val content = skin.column().apply {
        setPadding(skin.dp(24), skin.dp(12), skin.dp(24), 0)
        addView(input, skin.size(MATCH, WRAP))
        if (note.kind != Kind.IDEA) {
            addView(status, skin.size(MATCH, WRAP, top = 16))
            addView(
                skin.row(
                    skin.textButton("Gün") { pickDate() },
                    skin.textButton("Saat") {
                        // Yalnızca saat seçilirse bugüne, o saat geçtiyse yarına kurulur.
                        val day = current()?.toLocalDate()?.takeIf { it >= LocalDate.now(zone) }
                        if (day != null) pickTime(day) else {
                            val start = LocalTime.now(zone).plusHours(1)
                            TimePickerDialog(activity, { _, h, m ->
                                val time = LocalTime.of(h, m)
                                val today = LocalDate.now(zone)
                                set(if (time > LocalTime.now(zone)) today else today.plusDays(1), time)
                            }, start.hour, 0, true).show()
                        }
                    },
                    remove,
                ),
                skin.size(MATCH, WRAP),
            )
        }
        addView(problem, skin.size(MATCH, WRAP, top = 8))
    }
    refresh()

    val dialog = AlertDialog.Builder(activity)
        .setTitle("Notu düzenle")
        .setView(content)
        .setPositiveButton("Kaydet", null)
        .setNegativeButton("Vazgeç", null)
        .create()
    dialog.show()
    // Düğme burada bağlanır; böylece hatalı girişte pencere kapanmaz.
    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
        val text = input.text.toString().trim()
        val error = when {
            text.isEmpty() -> "Not boş olamaz"
            alarmAt > 0 && alarmAt != note.alarmAt && alarmAt <= System.currentTimeMillis() -> "Bu saat geçti, ileri bir saat seç"
            else -> null
        }
        if (error != null) {
            problem.text = error
            problem.show(true)
        } else {
            dialog.dismiss()
            onSave(text, alarmAt)
        }
    }
    return dialog
}
