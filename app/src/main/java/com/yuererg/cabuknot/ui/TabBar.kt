package com.yuererg.cabuknot.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.InsetDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.yuererg.cabuknot.R
import com.yuererg.cabuknot.core.Tab

/** Tümü, alarm, yapılacak ve fikir tek çubukta. Seçilinin adı da yazar; Arşiv'de aynı çubuk arşivi süzer. */
@SuppressLint("ViewConstructor")
class TabBar(context: Context, private val skin: Skin, onPick: (Tab) -> Unit) : LinearLayout(context) {
    private class Part(val tab: Tab, val view: View, val icon: ImageView, val text: TextView)

    private val parts = Tab.entries.map { tab ->
        val icon = skin.icon(
            when (tab) {
                Tab.ALL -> 0
                Tab.ALARM -> R.drawable.ic_alarm
                Tab.TODO -> R.drawable.ic_todo
                Tab.IDEA -> R.drawable.ic_idea
            },
            skin.muted,
        ).apply { show(tab != Tab.ALL) }
        val text = skin.label(13, 700, skin.muted).apply {
            setSingleLine()
            ellipsize = TextUtils.TruncateAt.END
        }
        val view = skin.row().apply {
            gravity = Gravity.CENTER
            addView(icon, skin.size(18, 18))
            addView(text, skin.size(WRAP, WRAP, left = if (tab == Tab.ALL) 0 else 4))
            asButton { onPick(tab) }
        }
        Part(tab, view, icon, text)
    }

    init {
        background = skin.box(skin.raised, 16)
        setPadding(skin.dp(2), 0, skin.dp(2), 0)
        parts.forEach { addView(it.view) }
    }

    fun show(selected: Tab, all: String, count: (Tab) -> Int) {
        // Büyük yazıda ya da çok dar ekranda sayı yalnızca seçilende kalır.
        val roomy = resources.configuration.run { fontScale <= 1.15f && screenWidthDp >= 350 }
        for (part in parts) {
            val on = part.tab == selected
            val name = when (part.tab) {
                Tab.ALL -> all
                Tab.ALARM -> "Alarm"
                Tab.TODO -> "Yapılacak"
                Tab.IDEA -> "Fikir"
            }
            val number = count(part.tab)
            part.text.text = when {
                on -> "$name $number"
                part.tab == Tab.ALL -> name
                roomy -> number.toString()
                else -> ""
            }
            part.text.show(part.text.text.isNotEmpty())
            part.text.setTextColor(if (on) skin.text else skin.muted)
            part.icon.imageTintList = ColorStateList.valueOf(
                when {
                    !on -> skin.muted
                    part.tab == Tab.ALARM -> skin.primary
                    part.tab == Tab.IDEA -> skin.amber
                    else -> skin.text
                }
            )
            part.view.apply {
                isSelected = on
                contentDescription = "$name $number"
                // Dokunma alanı 52 dp, görünen parça 44 dp.
                background = skin.ripple(InsetDrawable(skin.box(if (on) skin.picked else Color.TRANSPARENT, 12), skin.dp(2), skin.dp(4), skin.dp(2), skin.dp(4)))
                val side = skin.dp(if (on) 10 else 0)
                setPadding(side, 0, side, 0)
                layoutParams = skin.size(if (on) WRAP else 0, 52, 1f)
            }
        }
    }
}
