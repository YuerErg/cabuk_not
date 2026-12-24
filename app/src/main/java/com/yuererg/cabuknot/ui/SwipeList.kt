package com.yuererg.cabuknot.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.AdapterView
import android.widget.ListView
import com.yuererg.cabuknot.R
import kotlin.math.abs

/** Satır sola kaydırılınca [onSwipe] çağrılan liste. Yarım kaydırılan satır yerine döner. */
@SuppressLint("ViewConstructor")
class SwipeList(context: Context, private val skin: Skin, private val onSwipe: (id: Long) -> Unit) : ListView(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val fast = skin.dp(600)
    private val red = Paint().apply { color = skin.error }
    private val bin = context.getDrawable(R.drawable.ic_delete)!!.mutate().apply { setTint(skin.background) }

    private var downX = 0f
    private var downY = 0f
    private var row: View? = null
    private var id = 0L
    private var speed: VelocityTracker? = null

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                row = null
            }
            MotionEvent.ACTION_MOVE -> if (starts(e)) return true
        }
        return super.onInterceptTouchEvent(e)
    }

    private fun starts(e: MotionEvent): Boolean {
        val dx = e.x - downX
        if (dx > -slop || abs(dx) < abs(e.y - downY) * 1.5f) return false
        val position = pointToPosition(downX.toInt(), downY.toInt())
        if (position == AdapterView.INVALID_POSITION || adapter.getItemViewType(position) < 0) return false // alttaki düğme
        val child = getChildAt(position - firstVisiblePosition) ?: return false
        if (child.translationX != 0f) return false
        row = child
        id = getItemIdAtPosition(position)
        downX = e.x
        speed = VelocityTracker.obtain()
        // Liste kendi kaydırmasına başlamış olmasın.
        val cancel = MotionEvent.obtain(e).apply { action = MotionEvent.ACTION_CANCEL }
        super.onTouchEvent(cancel)
        cancel.recycle()
        return true
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val child = row ?: return super.onTouchEvent(e)
        speed?.addMovement(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                child.translationX = minOf(0f, e.x - downX)
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val velocity = speed?.run { computeCurrentVelocity(1000); xVelocity } ?: 0f
                speed?.recycle()
                speed = null
                row = null
                val moved = -child.translationX
                val gone = e.actionMasked == MotionEvent.ACTION_UP && velocity < fast &&
                    (moved > width * 0.4f || (velocity < -fast && moved > skin.dp(40)))
                val swiped = id
                child.animate().translationX(if (gone) -width.toFloat() else 0f).setDuration(160)
                    .setUpdateListener { invalidate() }
                    .withEndAction {
                        if (gone) onSwipe(swiped)
                        child.translationX = 0f
                        invalidate()
                    }.start()
            }
        }
        return true
    }

    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        val open = -child.translationX
        if (open > 0f) {
            canvas.save()
            canvas.clipRect(width - open, child.top.toFloat(), width.toFloat(), child.bottom.toFloat())
            canvas.drawRect(0f, child.top.toFloat(), width.toFloat(), child.bottom.toFloat(), red)
            val size = skin.dp(24)
            val left = width - skin.dp(24) - size
            val top = (child.top + child.bottom - size) / 2
            bin.setBounds(left, top, left + size, top + size)
            bin.draw(canvas)
            canvas.restore()
        }
        return super.drawChild(canvas, child, drawingTime)
    }
}
