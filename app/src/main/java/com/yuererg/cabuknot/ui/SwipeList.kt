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

/**
 * Satırları kaydırılabilen liste: sola [onLeft] (sil), sağa [onRight] (arşivle ya da geri getir).
 * Yarım kaydırılan satır yerine döner. [mayRight] olmayan satır sağa az esner, bırakılınca [onRefused] çağrılır.
 */
@SuppressLint("ViewConstructor")
class SwipeList(
    context: Context, private val skin: Skin,
    private val onLeft: (id: Long) -> Unit, private val onRight: (id: Long) -> Unit,
    private val mayRight: (id: Long) -> Boolean, private val archived: (id: Long) -> Boolean, private val onRefused: () -> Unit,
) : ListView(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val fast = skin.dp(600)
    private val red = Paint().apply { color = skin.error }
    private val green = Paint().apply { color = skin.primary }
    private val bin = context.getDrawable(R.drawable.ic_delete)!!.mutate().apply { setTint(skin.background) }
    private val box = context.getDrawable(R.drawable.ic_archive)!!.mutate().apply { setTint(skin.onPrimary) }
    private val unbox = context.getDrawable(R.drawable.ic_unarchive)!!.mutate().apply { setTint(skin.onPrimary) }

    private var downX = 0f
    private var downY = 0f
    private var row: View? = null
    private var id = 0L
    private var speed: VelocityTracker? = null
    private var free = true
    /** Biten not sağa kaydırılınca geri gelir; altından çıkan simge de öyledir. */
    private var restoring = false
    /** Arşiv'de satırlar karttır; altından çıkan renk kartın yerini tutar, ekranın kenarına kadar uzanmaz. */
    var cards = false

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
        if (abs(dx) < slop || abs(dx) < abs(e.y - downY) * 1.5f) return false
        val position = pointToPosition(downX.toInt(), downY.toInt())
        if (position == AdapterView.INVALID_POSITION || adapter.getItemViewType(position) == NoteAdapter.DAY) return false
        val child = getChildAt(position - firstVisiblePosition) ?: return false
        if (child.translationX != 0f) return false
        row = child
        id = getItemIdAtPosition(position)
        free = mayRight(id)
        restoring = archived(id)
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
                val dx = e.x - downX
                child.translationX = if (dx <= 0 || free) dx else minOf(dx * 0.25f, skin.dp(48).toFloat())
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val velocity = speed?.run { computeCurrentVelocity(1000); xVelocity } ?: 0f
                speed?.recycle()
                speed = null
                row = null
                val right = child.translationX > 0
                val moved = abs(child.translationX)
                // Hız kaydırılan yöne doğru artıdır; geri çekerken bırakılan satır yerine döner.
                val push = if (right) velocity else -velocity
                val up = e.actionMasked == MotionEvent.ACTION_UP
                val gone = up && !(right && !free) && push > -fast && (moved > width * 0.4f || (push > fast && moved > skin.dp(40)))
                val refused = up && right && !free && moved >= skin.dp(24)
                val swiped = id
                child.animate().translationX(if (!gone) 0f else if (right) width.toFloat() else -width.toFloat()).setDuration(160)
                    .setUpdateListener { invalidate() }
                    .withEndAction {
                        if (gone) (if (right) onRight else onLeft)(swiped)
                        if (refused) onRefused()
                        child.translationX = 0f
                        invalidate()
                    }.start()
            }
        }
        return true
    }

    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        val move = child.translationX
        if (move != 0f) {
            val side = if (cards) skin.dp(NoteAdapter.CARD_MARGIN) else 0
            val round = if (cards) skin.dp(NoteAdapter.CARD_RADIUS).toFloat() else 0f
            val top = child.top.toFloat()
            val bottom = child.bottom.toFloat()
            val right = (width - side).toFloat()
            canvas.save()
            if (move < 0f) canvas.clipRect(right + move, top, right, bottom) else canvas.clipRect(side.toFloat(), top, side + move, bottom)
            canvas.drawRoundRect(side.toFloat(), top, right, bottom, round, round, if (move < 0f) red else green)
            val size = skin.dp(24)
            val x = if (move < 0f) width - side - skin.dp(24) - size else side + skin.dp(24)
            val y = (child.top + child.bottom - size) / 2
            val picture = if (move < 0f) bin else if (restoring) unbox else box
            picture.setBounds(x, y, x + size, y + size)
            if (move < 0f || free) picture.draw(canvas)
            canvas.restore()
        }
        return super.drawChild(canvas, child, drawingTime)
    }
}
