package com.yuererg.cabuknot.ui

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

/** Renkler, yazı tipi ve ortak görünüm parçaları. Üç ana renk: kırık gri, koyu arduvaz, adaçayı. */
class Skin(private val context: Context) {
    private val dark =
        context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    private fun pick(light: Long, night: Long) = (if (dark) night else light).toInt()

    val background = pick(0xFFF4F6F4, 0xFF161E22)
    val card = pick(0xFFFFFFFF, 0xFF1F2A2F)
    val raised = pick(0xFFE3E9E5, 0xFF2F3E46)
    val text = pick(0xFF2F3E46, 0xFFF4F6F4)
    val muted = pick(0xFF5A6A72, 0xFFA3B1B6)
    val outline = pick(0xFFB4C0BB, 0xFF4E626B)
    /** Ana düğmelerin dolgusu. */
    val primary = pick(0xFF2F3E46, 0xFF6B9080)
    val onPrimary = pick(0xFFF4F6F4, 0xFF0F1719)
    /** Doluluk ve işaret: biten adım, açık anahtar, onay dairesi. Yazıda kullanılmaz, [link] daha okunaklıdır. */
    val accent = pick(0xFF6B9080, 0xFF6B9080)
    val onAccent = pick(0xFFFFFFFF, 0xFF0F1719)
    /** Yeşil yazı ve simge. */
    val link = pick(0xFF46695A, 0xFF9CC2B1)
    val primaryContainer = pick(0xFFD3E2DA, 0xFF35524A)
    val onPrimaryContainer = pick(0xFF2F3E46, 0xFFD3E7DD)
    val amber = pick(0xFF8A5A00, 0xFFF0B94A)
    val amberContainer = pick(0xFFF4E8CC, 0xFF43361D)
    val onAmber = pick(0xFF5A4210, 0xFFF6DDA8)
    val error = pick(0xFFA63A30, 0xFFFFB4AB)
    val onError = pick(0xFFFFFFFF, 0xFF5A0E09)
    /** Sekme çubuğunda seçili parça. */
    val picked = pick(0xFFFFFFFF, 0xFF4A5E67)

    fun dp(v: Number): Int = Math.round(v.toFloat() * context.resources.displayMetrics.density)

    fun font(weight: Int): Typeface = fonts.getOrPut(weight) {
        runCatching {
            Typeface.Builder(context.assets, "manrope.ttf").setFontVariationSettings("'wght' $weight").setWeight(weight).build()
        }.getOrNull() ?: if (weight >= 700) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    fun style(view: TextView, size: Int, weight: Int, color: Int) = view.apply {
        textSize = size.toFloat()
        typeface = font(weight)
        setTextColor(color)
    }

    fun label(size: Int, weight: Int = 500, color: Int = text, value: CharSequence = ""): TextView =
        style(TextView(context), size, weight, color).apply { this.text = value }

    fun box(fill: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
        if (stroke != null) setStroke(dp(1), stroke)
    }

    fun circle(fill: Int, stroke: Int? = null) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(fill)
        if (stroke != null) setStroke(dp(2), stroke)
    }

    /** Dokunma dalgası; [content] yoksa dalga kendi sınırı içinde kalır. */
    fun ripple(content: Drawable?, radius: Int = 0): Drawable {
        val wave = ColorStateList.valueOf(text and 0x00FFFFFF or 0x24000000)
        return RippleDrawable(wave, content, if (content == null) box(Color.WHITE, radius) else null)
    }

    fun button(value: String, fill: Int, ink: Int, onClick: () -> Unit): TextView = label(15, 700, ink, value).apply {
        gravity = Gravity.CENTER
        minHeight = dp(56)
        setPadding(dp(16), dp(10), dp(16), dp(10))
        background = ripple(box(fill, 16))
        asButton(onClick)
    }

    /** Yalnızca yazıdan oluşan düğme. */
    fun textButton(value: String, ink: Int = link, onClick: () -> Unit): TextView = label(14, 700, ink, value).apply {
        gravity = Gravity.CENTER
        minHeight = dp(48)
        setPadding(dp(12), 0, dp(12), 0)
        background = ripple(null, 12)
        asButton(onClick)
    }

    fun chip(value: String, onClick: () -> Unit): TextView = label(14, 700, text, value).apply {
        gravity = Gravity.CENTER
        minHeight = dp(40)
        setPadding(dp(14), 0, dp(14), 0)
        asButton(onClick)
        paintChip(this, false)
    }

    fun paintChip(chip: TextView, selected: Boolean) {
        chip.isSelected = selected
        chip.setTextColor(if (selected) onPrimaryContainer else muted)
        chip.background = ripple(if (selected) box(primaryContainer, 10) else box(Color.TRANSPARENT, 10, outline))
    }

    fun icon(res: Int, tint: Int): ImageView = ImageView(context).apply {
        setImageResource(res)
        imageTintList = ColorStateList.valueOf(tint)
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun iconButton(res: Int, description: String, tint: Int = text, onClick: () -> Unit): ImageView = icon(res, tint).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        contentDescription = description
        setPadding(dp(12), dp(12), dp(12), dp(12))
        background = ripple(null, 24)
        asButton(onClick)
    }

    /** Başlık, açıklama ve anahtar; satırın her yerine dokunulabilir. */
    fun switchRow(title: String, detail: TextView, onChange: (Boolean) -> Unit): Pair<LinearLayout, Switch> {
        val toggle = Switch(context).apply {
            thumbTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(accent, outline))
            trackTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(accent, muted))
            contentDescription = title
            // Yalnızca kullanıcının dokunuşu bildirilir; koddan değiştirmek bildirmez.
            setOnClickListener { onChange(isChecked) }
        }
        val row = row(column(label(16, 700, value = title), detail)).apply {
            getChildAt(0).layoutParams = size(0, WRAP, 1f, right = 12)
            minimumHeight = dp(56)
            addView(toggle, size(WRAP, 48))
            setOnClickListener { toggle.performClick() }
        }
        return row to toggle
    }

    fun row(vararg children: View): LinearLayout = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        children.forEach { addView(it) }
    }

    fun column(vararg children: View): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        children.forEach { addView(it) }
    }

    fun size(w: Int, h: Int, weight: Float = 0f, left: Int = 0, top: Int = 0, right: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(if (w > 0) dp(w) else w, if (h > 0) dp(h) else h, weight)
            .apply { setMargins(dp(left), dp(top), dp(right), dp(bottom)) }

    /** Sistem çubuklarının ve klavyenin kapladığı yer. */
    class Edges(val left: Int, val top: Int, val right: Int, val bars: Int, val keyboard: Int) {
        val bottom get() = maxOf(bars, keyboard)
    }

    /** İçerik durum çubuğunun arkasına uzanır; [root] ya da [onEdges]'i verenin görünümleri o kadar içeri çekilir. */
    fun edgeToEdge(activity: Activity, root: View, onEdges: (Edges) -> Unit = { root.setPadding(it.left, it.top, it.right, it.bottom) }) {
        val window = activity.window
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            val bars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (dark) 0 else bars, bars)
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                if (dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
        root.setOnApplyWindowInsetsListener { _, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                onEdges(Edges(bars.left, bars.top, bars.right, bars.bottom, insets.getInsets(WindowInsets.Type.ime()).bottom))
                WindowInsets.CONSUMED
            } else {
                @Suppress("DEPRECATION")
                val bottom = insets.systemWindowInsetBottom
                val typing = bottom > dp(120)
                @Suppress("DEPRECATION")
                onEdges(
                    Edges(
                        insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight,
                        if (typing) insets.stableInsetBottom else bottom, if (typing) bottom else 0,
                    )
                )
                @Suppress("DEPRECATION")
                insets.consumeSystemWindowInsets()
            }
        }
    }

    private companion object {
        val fonts = HashMap<Int, Typeface>()
    }
}

fun View.asButton(onClick: () -> Unit) {
    isClickable = true
    isFocusable = true
    setOnClickListener { onClick() }
    accessibilityDelegate = object : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.className = "android.widget.Button"
        }
    }
}

fun View.show(visible: Boolean) {
    visibility = if (visible) View.VISIBLE else View.GONE
}
