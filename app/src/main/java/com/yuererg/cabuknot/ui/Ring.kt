package com.yuererg.cabuknot.ui

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.text.TextPaint
import android.text.style.MetricAffectingSpan

/**
 * Zincir notun dairesi: her adım bir yay, bitenler dolu.
 * @param since Son yayın dolmaya başladığı an (SystemClock.uptimeMillis); geçmişte kaldıysa hareket olmaz.
 */
class Ring(private val skin: Skin, private val count: Int, private val done: Int, private val since: Long) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    override fun draw(canvas: Canvas) {
        val thick = skin.dp(3.5f).toFloat()
        val r = bounds.width() / 2f - thick / 2 - skin.dp(1)
        val (x, y) = bounds.exactCenterX() to bounds.exactCenterY()
        val part = 360f / count
        // Uçlar yuvarlak olduğu için boşluk, çizginin kalınlığı kadar daha geniş tutulur.
        val gap = minOf(Math.toDegrees((thick * 1.9 / r)).toFloat(), part * 0.6f)
        val grown = ((SystemClock.uptimeMillis() - since) / FILL_MS).coerceIn(0f, 1f)
        fun arc(k: Int, share: Float, color: Int, width: Float) {
            paint.color = color
            paint.strokeWidth = width
            canvas.drawArc(x - r, y - r, x + r, y + r, -90 + k * part + gap / 2, (part - gap) * share, false, paint)
        }
        for (k in 0 until count) {
            val filled = if (k < done - 1) 1f else if (k == done - 1) grown else 0f
            if (filled < 1f) arc(k, 1f, skin.rim, skin.dp(2.5f).toFloat())
            if (filled > 0f) arc(k, filled, skin.accent, thick)
        }
        if (done > 0 && grown < 1f) invalidateSelf()
    }

    override fun getIntrinsicWidth() = skin.dp(30)
    override fun getIntrinsicHeight() = skin.dp(30)
    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit
    @Deprecated("Çizimde kullanılmıyor") override fun getOpacity() = PixelFormat.TRANSLUCENT

    private companion object {
        const val FILL_MS = 180f
    }
}

/** Yazının bir bölümünü başka kalınlıkta gösterir. */
open class Weight(private val font: Typeface) : MetricAffectingSpan() {
    override fun updateDrawState(p: TextPaint) { p.typeface = font }
    override fun updateMeasureState(p: TextPaint) { p.typeface = font }
}
