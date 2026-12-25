package com.yuererg.cabuknot.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout

/** Alttan açılan soru: başlık, açıklama, "Vazgeç" ve kırmızı onay düğmesi. */
@SuppressLint("ViewConstructor")
class AskSheet(context: Context, private val skin: Skin) : FrameLayout(context) {
    private val shade = View(context).apply {
        setBackgroundColor(0x80000000.toInt())
        contentDescription = "Vazgeç"
        setOnClickListener { close() }
    }
    private val title = skin.label(22, 800)
    private val detail = skin.label(15, 500, skin.muted)
    private val confirm = skin.button("", skin.error, skin.onError) {
        if (isOpen) {
            close()
            action()
        }
    }
    private val panel = skin.column(title, detail).apply {
        background = GradientDrawable().apply {
            setColor(skin.card)
            val r = skin.dp(28).toFloat()
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        }
        isClickable = true
        detail.layoutParams = skin.size(MATCH, WRAP, top = 8, bottom = 24)
        addView(skin.row(
            skin.button("Vazgeç", skin.raised, skin.text) { close() }.apply { layoutParams = skin.size(0, WRAP, 1f, right = 12) },
            confirm.apply { layoutParams = skin.size(0, WRAP, 1f) },
        ), skin.size(MATCH, WRAP))
    }
    private var action: () -> Unit = {}

    var isOpen = false
        private set

    init {
        addView(shade, LayoutParams(MATCH, MATCH))
        addView(panel, LayoutParams(MATCH, WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        show(false)
    }

    fun fit(edges: Skin.Edges) {
        panel.setPadding(skin.dp(20) + edges.left, skin.dp(28), skin.dp(20) + edges.right, skin.dp(24) + edges.bars)
    }

    fun ask(question: String, more: String, button: String, action: () -> Unit) {
        if (isOpen) return
        isOpen = true
        title.text = question
        detail.text = more
        confirm.text = button
        this.action = action
        show(true)
        shade.animate().cancel()
        panel.animate().cancel()
        shade.alpha = 0f
        shade.animate().alpha(1f).setDuration(180).start()
        panel.translationY = resources.displayMetrics.heightPixels.toFloat()
        panel.post {
            panel.translationY = panel.height.toFloat()
            panel.animate().translationY(0f).setDuration(220).setInterpolator(DecelerateInterpolator()).start()
        }
        requestApplyInsets()
    }

    fun close() {
        if (!isOpen) return
        isOpen = false
        shade.animate().alpha(0f).setDuration(160).start()
        panel.animate().translationY(panel.height.toFloat()).setDuration(160).withEndAction { if (!isOpen) show(false) }.start()
        requestApplyInsets()
    }
}
