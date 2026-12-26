package com.yuererg.cabuknot.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.Editable
import android.text.InputType
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.text.style.LeadingMarginSpan
import android.text.style.RelativeSizeSpan
import android.text.style.ReplacementSpan
import android.text.style.StrikethroughSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.EditText
import com.yuererg.cabuknot.R
import com.yuererg.cabuknot.core.Page
import kotlin.math.abs

/** Uzun notun yazısı. Satır başındaki işaretler kutu, nokta ya da ara başlık olarak çizilir; kutuya dokununca madde biter. */
@SuppressLint("ViewConstructor", "AppCompatCustomView")
class PageBody(context: Context, private val skin: Skin, private val onEdit: () -> Unit) : EditText(context) {
    private val gap = skin.dp(36)
    private val tick = context.getDrawable(R.drawable.ic_done)!!.mutate().apply { setTint(skin.onAccent) }
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var ready = false
    private var fixing = false
    private var touched = -1
    private var last = 0
    private var downX = 0f
    private var downY = 0f

    init {
        skin.style(this, 17, 500, skin.text)
        setHintTextColor(skin.muted)
        background = null
        gravity = Gravity.TOP or Gravity.START
        setLineSpacing(0f, 1.25f)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        addTextChangedListener(object : TextWatcher {
            private var start = 0
            private var gone = 0
            private var came = 0
            private var erased = ' '
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
                erased = if (count == 1 && s != null) s[start] else ' '
            }
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                this.start = start
                gone = before
                came = count
            }

            override fun afterTextChanged(s: Editable) {
                if (fixing) return
                val at = start
                val end = start + came
                val entered = came - gone == 1 && end > 0 && s[end - 1] == '\n'
                val fix = if (entered) Page.entered(s, end - 1) else if (gone == 1 && came == 0) Page.erased(s, at, erased) else null
                fix?.let { put(it) }
                paint(at, minOf(s.length, end + (fix?.text?.length ?: 0)))
                onEdit()
            }
        })
        ready = true
    }

    /** Yazıyı baştan koyar; kullanıcı yazmış sayılmaz. */
    fun show(value: String) {
        fixing = true
        setText(value)
        fixing = false
        paint(0, value.length)
    }

    /** Düğmeden gelen değişiklik. */
    fun apply(fix: Page.Fix) {
        put(fix)
        paint(fix.from, minOf(text.length, fix.from + fix.text.length))
        onEdit()
    }

    private fun put(fix: Page.Fix) {
        fixing = true
        text.replace(fix.from, fix.to, fix.text)
        fixing = false
    }

    private fun paint(from: Int, to: Int) {
        val all = text
        val a = Page.lineStart(all, from)
        val b = Page.lineEnd(all, to)
        all.getSpans(a, b, Mine::class.java).forEach(all::removeSpan)
        var start = a
        while (start <= b) {
            val end = Page.lineEnd(all, start)
            fun put(span: Any, x: Int, y: Int) { if (y > x) all.setSpan(span, x, y, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
            when (val row = Page.row(all.subSequence(start, minOf(end, start + 2)))) {
                Page.Row.TEXT -> Unit
                Page.Row.HEAD -> {
                    put(Sign(row, 0), start, start + 2)
                    put(Big(), start + 2, end)
                    put(Heavy(skin.font(800)), start + 2, end)
                }
                else -> {
                    put(Sign(row, gap), start, start + 2)
                    put(Indent(gap), start, end)
                    if (row == Page.Row.DONE) {
                        put(Struck(), start + 2, end)
                        put(Pale(skin.muted), start + 2, end)
                    }
                }
            }
            start = end + 1
        }
    }

    /** İmleç işaretin soluna girmez, sola giderken üst satıra atlar; yoksa yazılan işaretin önüne düşerdi. */
    override fun onSelectionChanged(from: Int, to: Int) {
        super.onSelectionChanged(from, to)
        if (!ready || fixing || from != to) return
        val before = last
        last = from
        val all = text ?: return
        val start = Page.lineStart(all, from)
        if (from >= start + 2 || start + 2 > all.length) return
        if (Page.row(all.subSequence(start, start + 2)) != Page.Row.TEXT) setSelection(if (before == start + 2 && start > 0) start - 1 else start + 2)
    }

    /** Başka yerden kopyalanan yazının rengi ve boyutu gelmez. */
    override fun onTextContextMenuItem(id: Int): Boolean =
        super.onTextContextMenuItem(if (id == android.R.id.paste) android.R.id.pasteAsPlainText else id)

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touched = boxAt(e.x, e.y)
                downX = e.x
                downY = e.y
                if (touched >= 0) return true
            }
            MotionEvent.ACTION_UP -> if (touched >= 0) {
                val at = touched
                touched = -1
                if (abs(e.x - downX) < slop && abs(e.y - downY) < slop && at <= text.length) Page.ticked(text, at)?.let(::apply)
                return true
            }
            MotionEvent.ACTION_CANCEL -> if (touched >= 0) { touched = -1; return true }
            else -> if (touched >= 0) return true
        }
        return super.onTouchEvent(e)
    }

    private fun boxAt(x: Float, y: Float): Int {
        val l = layout ?: return -1
        if (x > totalPaddingLeft + gap) return -1
        val inside = y.toInt() - totalPaddingTop + scrollY
        if (inside < 0 || inside > l.height) return -1
        val start = l.getLineStart(l.getLineForVertical(inside))
        return if (start == Page.lineStart(text, start) && Page.ticked(text, start) != null) start else -1
    }

    private interface Mine
    private class Big : RelativeSizeSpan(1.18f), Mine
    private class Heavy(font: android.graphics.Typeface) : Weight(font), Mine
    private class Indent(rest: Int) : LeadingMarginSpan.Standard(0, rest), Mine
    private class Struck : StrikethroughSpan(), Mine
    private class Pale(color: Int) : ForegroundColorSpan(color), Mine

    private inner class Sign(private val row: Page.Row, private val wide: Int) : ReplacementSpan(), Mine {
        override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
            fm?.let(paint::getFontMetricsInt)
            return wide
        }

        override fun draw(canvas: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
            if (wide == 0) return
            val brush = Paint(Paint.ANTI_ALIAS_FLAG)
            val middle = y + (paint.ascent() + paint.descent()) / 2
            if (row == Page.Row.DOT) {
                brush.color = skin.accent
                canvas.drawCircle(x + skin.dp(9), middle, skin.dp(3).toFloat(), brush)
                return
            }
            val half = skin.dp(11).toFloat()
            val line = skin.dp(2).toFloat()
            val r = skin.dp(7).toFloat()
            if (row == Page.Row.DONE) {
                brush.color = skin.accent
                canvas.drawRoundRect(RectF(x, middle - half, x + half * 2, middle + half), r, r, brush)
                val edge = skin.dp(3)
                tick.setBounds(x.toInt() + edge, (middle - half).toInt() + edge, (x + half * 2).toInt() - edge, (middle + half).toInt() - edge)
                tick.draw(canvas)
            } else {
                brush.color = skin.rim
                brush.style = Paint.Style.STROKE
                brush.strokeWidth = line
                canvas.drawRoundRect(RectF(x + line / 2, middle - half + line / 2, x + half * 2 - line / 2, middle + half - line / 2), r, r, brush)
            }
        }
    }
}
