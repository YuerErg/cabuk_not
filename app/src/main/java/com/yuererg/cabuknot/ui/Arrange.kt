package com.yuererg.cabuknot.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import com.yuererg.cabuknot.R
import com.yuererg.cabuknot.core.Topic
import com.yuererg.cabuknot.core.capitalizeTr

/** "Düzenle"nin önizlemesi: konular ve başlıkları. Kabul edilene kadar nota dokunmaz. */
@SuppressLint("ViewConstructor")
class Arrange(
    private val activity: Activity, private val skin: Skin,
    private val onAccept: (List<Topic>) -> Unit, private val onApart: (List<Topic>) -> Unit,
) : FrameLayout(activity) {
    private var topics: List<Topic> = emptyList()
    private val fields = ArrayList<EditText>()
    private val said = skin.label(14, 600, skin.muted)
    private val list = skin.column().apply {
        background = skin.box(skin.card, 18, skin.outline)
        setPadding(skin.dp(18), skin.dp(10), skin.dp(18), skin.dp(18))
    }
    private val apart = skin.button("Ayrı notlar yap", skin.raised, skin.text) { finish(onApart) }
    private val content = skin.column()

    val isOpen get() = visibility == View.VISIBLE

    init {
        setBackgroundColor(skin.background)
        isClickable = true
        content.addView(skin.row().apply {
            setPadding(skin.dp(8), 0, skin.dp(20), 0)
            addView(skin.iconButton(R.drawable.ic_back, "Vazgeç") { close() }, skin.size(48, 48))
            addView(skin.label(18, 800, value = "Düzenlenmiş hali"), skin.size(0, WRAP, 1f))
        }, skin.size(MATCH, WRAP))
        content.addView(said, skin.size(MATCH, WRAP, left = 24, top = 4, right = 24, bottom = 12))
        content.addView(ScrollView(activity).apply {
            isFocusableInTouchMode = true // açılınca ilk başlık klavyeyi açmasın
            addView(list, LayoutParams(MATCH, WRAP))
        }, skin.size(MATCH, 0, 1f, left = 16, right = 16))
        content.addView(skin.column().apply {
            setPadding(skin.dp(20), skin.dp(14), skin.dp(20), skin.dp(16))
            addView(skin.button("Kabul et", skin.primary, skin.onPrimary) { finish(onAccept) }, skin.size(MATCH, WRAP))
            addView(skin.row(
                apart.apply { layoutParams = skin.size(0, WRAP, 1f, right = 8) },
                skin.button("Vazgeç", skin.raised, skin.text) { close() }.apply { layoutParams = skin.size(0, WRAP, 1f) },
            ), skin.size(MATCH, WRAP, top = 8))
        }, skin.size(MATCH, WRAP))
        addView(content, LayoutParams(MATCH, MATCH))
        show(false)
    }

    fun fit(edges: Skin.Edges) = content.setPadding(edges.left, edges.top, edges.right, edges.bottom)

    fun open(topics: List<Topic>) {
        this.topics = topics
        fill()
        show(true)
    }

    fun close() {
        activity.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0)
        show(false)
    }

    private fun finish(then: (List<Topic>) -> Unit) {
        val last = edited()
        close()
        then(last)
    }

    /** Boş bırakılan başlık eski haline döner. */
    private fun edited() = topics.mapIndexed { i, t -> 
        val title = fields[i].text.toString().replace('\n', ' ').trim()
        if (title.isEmpty() || title == t.title.capitalizeTr()) t else t.copy(title = title, own = true)
    }

    private fun fill() {
        said.text = (if (topics.size > 1) "${topics.size} konu bulundu." else "Tek konu, ${topics.first().parts.size} madde.") + " Kabul edene kadar notun değişmez."
        apart.show(topics.size > 1)
        list.removeAllViews()
        fields.clear()
        topics.forEachIndexed { i, topic ->
            if (i > 0) list.addView(split(i), skin.size(MATCH, WRAP, top = 8))
            val title = EditText(activity).apply {
                skin.style(this, 20, 800, skin.text)
                background = null
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                setHorizontallyScrolling(false)
                maxLines = 4
                minHeight = skin.dp(48)
                setPadding(0, skin.dp(6), 0, skin.dp(6))
                contentDescription = "Başlık"
                setText(topic.title.capitalizeTr())
            }
            fields += title
            list.addView(title, skin.size(MATCH, WRAP))
            if (topic.lead.isNotEmpty()) list.addView(skin.label(16, 500, skin.muted, topic.lead).apply { setLineSpacing(0f, 1.15f) }, skin.size(MATCH, WRAP, bottom = 4))
            for (part in topic.parts) list.addView(LinearLayout(activity).apply {
                addView(View(activity).apply { background = skin.circle(skin.accent) }, skin.size(6, 6, top = 10, right = 12))
                addView(skin.label(16, 500, value = part.capitalizeTr()).apply { setLineSpacing(0f, 1.15f) }, skin.size(0, WRAP, 1f))
            }, skin.size(MATCH, WRAP, top = 4))
        }
    }

    /** İki konunun arasında: çizgi ve onları birleştiren düğme. */
    private fun split(i: Int): View = skin.row().apply {
        gravity = Gravity.CENTER_VERTICAL
        fun line() = View(activity).apply { setBackgroundColor(skin.outline) }
        addView(line(), skin.size(0, 1, 1f))
        addView(skin.chip("Buradan ayırma") {
            val now = edited()
            // Üstteki başlık kalır, alttaki bölüm maddeleriyle ona katılır.
            topics = now.take(i - 1) + now[i - 1].copy(parts = now[i - 1].parts + listOf(now[i].lead).filter { it.isNotEmpty() } + now[i].parts) + now.drop(i + 1)
            fill()
        }, skin.size(WRAP, 44, left = 10, right = 10))
        addView(line(), skin.size(0, 1, 1f))
    }
}
