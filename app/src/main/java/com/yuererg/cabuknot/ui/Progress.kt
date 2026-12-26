package com.yuererg.cabuknot.ui

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

/** "3/8 bitti" ve çubuğu. Uzun notta ve listedeki kartında aynıdır. */
@SuppressLint("ViewConstructor")
class Progress(context: Context, private val skin: Skin) : LinearLayout(context) {
    private val full = View(context).apply { background = skin.box(skin.accent, 3) }
    private val empty = View(context)
    private val said = skin.label(13, 700, skin.muted)

    init {
        gravity = Gravity.CENTER_VERTICAL
        addView(LinearLayout(context).apply {
            background = skin.box(skin.raised, 3)
            addView(full, skin.size(0, 6, 0f))
            addView(empty, skin.size(0, 6, 1f))
        }, skin.size(0, 6, 1f, right = 12))
        addView(said, skin.size(WRAP, WRAP))
    }

    fun show(state: Pair<Int, Int>?) {
        show(state != null)
        val (done, all) = state ?: return
        full.layoutParams = skin.size(0, 6, done.toFloat())
        empty.layoutParams = skin.size(0, 6, (all - done).toFloat())
        said.text = "$done/$all bitti"
    }
}
