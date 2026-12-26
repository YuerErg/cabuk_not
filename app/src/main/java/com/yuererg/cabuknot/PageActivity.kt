package com.yuererg.cabuknot

import android.app.Activity
import android.app.DatePickerDialog
import android.app.Dialog
import android.app.TimePickerDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.drawable.InsetDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.yuererg.cabuknot.alarm.Alarms
import com.yuererg.cabuknot.core.Added
import com.yuererg.cabuknot.core.AlarmState
import com.yuererg.cabuknot.core.Kind
import com.yuererg.cabuknot.core.Note
import com.yuererg.cabuknot.core.Page
import com.yuererg.cabuknot.core.Rules
import com.yuererg.cabuknot.core.Topic
import com.yuererg.cabuknot.core.capitalizeTr
import com.yuererg.cabuknot.core.formatClock
import com.yuererg.cabuknot.core.formatDay
import com.yuererg.cabuknot.core.formatWhen
import com.yuererg.cabuknot.data.NoteStore
import com.yuererg.cabuknot.mind.Mind
import com.yuererg.cabuknot.ui.Arrange
import com.yuererg.cabuknot.ui.Look
import com.yuererg.cabuknot.ui.MATCH
import com.yuererg.cabuknot.ui.PageBody
import com.yuererg.cabuknot.ui.Progress
import com.yuererg.cabuknot.ui.Skin
import com.yuererg.cabuknot.ui.WRAP
import com.yuererg.cabuknot.ui.asButton
import com.yuererg.cabuknot.ui.show
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Uzun not: tam ekran sayfa. Yazdıkça kaydedilir; içindeki tarih ve saatlerden kendiliğinden alarm kurulmaz.
 * Başlığı ve türü, kullanıcı elle seçmediyse, yazmaya ara verilince model önerir.
 */
class PageActivity : Activity() {
    private lateinit var skin: Skin
    private lateinit var content: View
    private lateinit var title: EditText
    private lateinit var body: PageBody
    private lateinit var scroll: ScrollView
    private lateinit var sheet: LinearLayout
    private lateinit var progress: Progress
    private lateinit var alarmChip: TextView
    private lateinit var extras: LinearLayout
    private lateinit var tools: View
    private lateinit var saidSaved: View
    private lateinit var more: EditText
    private lateinit var moreBox: View
    private lateinit var moreButton: ImageView
    private lateinit var arrange: Arrange
    private val kinds = HashMap<Kind, TextView>()

    private val handler = Handler(Looper.getMainLooper())
    private val zone = ZoneId.systemDefault()
    private var dialog: Dialog? = null
    private var id = 0L
    /** Bu sayfada açılan yeni not; boş kalırsa silinir. */
    private var fresh = false
    private var kind = Kind.IDEA
    private var auto = true
    private var keyboard = false
    private var filling = false
    private var dirty = false
    private var working = false
    private var canSpeak = false
    /** Modelin en son okuduğu yazı. */
    private var readFor = ""
    /** Başlık yerinde duran tahmin; kullanıcı değiştirmediyse onun başlığı sayılmaz. */
    private var shown = ""

    private val saveSoon = Runnable { save() }
    private val onStore: () -> Unit = { if (id != 0L) NoteStore.find(id)?.let(::paintState) }

    override fun onCreate(state: Bundle?) {
        setTheme(Look.current(this).style)
        super.onCreate(state)
        skin = Skin(this)
        canSpeak = MainActivity.canSpeak(this)
        id = state?.getLong(ID) ?: intent.getLongExtra(ID, 0)
        fresh = state?.getBoolean(FRESH) ?: (id == 0L)
        build()
        val note = NoteStore.find(id)
        if (id != 0L && note == null) return finish()
        if (note != null) fill(note) else {
            if (intent.hasExtra(KIND)) {
                kind = Kind.valueOf(intent.getStringExtra(KIND)!!)
                auto = false
            }
            val text = intent.getStringExtra(TEXT).orEmpty()
            body.show(text)
            paintKind()
            if (text.isNotEmpty()) {
                changed()
                think()
            } else type(body)
        }
        state?.getString(MORE_TEXT)?.let(more::setText)
        paintParts()
        NoteStore.listeners += onStore
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putLong(ID, id)
        out.putBoolean(FRESH, fresh)
        out.putString(MORE_TEXT, more.text.toString())
    }

    override fun onResume() {
        super.onResume()
        if (skin.look != Look.current(this)) recreate()
    }

    override fun onPause() {
        save()
        // Kutuda yazılıp artıya basılmadan çıkılan da kaybolmaz.
        if (isFinishing && id != 0L) addMore(more.text.toString())
        if (isFinishing && fresh && blank() && id != 0L) {
            store(NoteStore.save(NoteStore.notes.filter { it.id != id }))
            id = 0
        } else think()
        super.onPause()
    }

    override fun onDestroy() {
        NoteStore.listeners -= onStore
        handler.removeCallbacksAndMessages(null)
        dialog?.dismiss()
        super.onDestroy()
    }

    @Deprecated("Android 13 öncesi için de çalışan tek geri yöntemi")
    override fun onBackPressed() {
        @Suppress("DEPRECATION")
        if (arrange.isOpen) arrange.close() else super.onBackPressed()
    }

    // ---------------- Ekranın kurulması ----------------

    private fun build() {
        title = EditText(this).apply {
            skin.style(this, 26, 800, skin.text)
            setHintTextColor(skin.muted)
            hint = "Başlık"
            background = null
            // Uzun başlık alt satıra iner ama klavyedeki tuş yazıya geçirir.
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_NEXT
            setHorizontallyScrolling(false)
            maxLines = 5
            setPadding(skin.dp(24), skin.dp(10), skin.dp(24), skin.dp(4))
            addTextChangedListener(onChange { if (!filling) changed() })
            setOnEditorActionListener { _, _, _ -> type(body); true }
            setOnFocusChangeListener { _, _ -> paintParts() }
        }
        body = PageBody(this, skin) { if (!filling) changed() }.apply {
            hint = "Aklındakini yaz"
            setPadding(skin.dp(24), skin.dp(8), skin.dp(24), skin.dp(16))
            setOnFocusChangeListener { _, _ -> paintParts() }
        }
        progress = Progress(this, skin)
        alarmChip = skin.chip("") { alarmMenu() }
        extras = skin.column()
        sheet = skin.column().apply {
            addView(title, skin.size(MATCH, WRAP))
            addView(alarmChip, skin.size(WRAP, 44, left = 24, top = 4, bottom = 4))
            addView(progress, skin.size(MATCH, WRAP, left = 24, top = 6, right = 24, bottom = 6))
            addView(body, skin.size(MATCH, WRAP, 1f))
            addView(extras, skin.size(MATCH, WRAP, left = 24, right = 24, bottom = 16))
        }
        scroll = ScrollView(this).apply {
            isFillViewport = true
            isFocusableInTouchMode = true // var olan not açılınca klavye kendiliğinden çıkmasın
            addView(sheet, FrameLayout.LayoutParams(MATCH, WRAP))
        }
        saidSaved = skin.label(13, 600, skin.muted, "Yazdıkça kaydedilir").apply { setPadding(skin.dp(24), 0, skin.dp(24), skin.dp(2)) }
        tools = buildTools()
        moreBox = buildMore()
        content = skin.column().apply {
            addView(buildBar(), skin.size(MATCH, WRAP, top = 4))
            addView(scroll, skin.size(MATCH, 0, 1f))
            addView(saidSaved, skin.size(MATCH, WRAP))
            addView(tools, skin.size(MATCH, WRAP))
            addView(moreBox, skin.size(MATCH, WRAP, left = 20, top = 8, right = 20, bottom = 12))
        }
        arrange = Arrange(this, skin, ::accept, ::apart)
        val root = FrameLayout(this).apply {
            setBackgroundColor(skin.background)
            addView(content, FrameLayout.LayoutParams(MATCH, MATCH))
            addView(arrange, FrameLayout.LayoutParams(MATCH, MATCH))
        }
        setContentView(root)
        skin.edgeToEdge(this, root) { edges ->
            content.setPadding(edges.left, edges.top, edges.right, edges.bottom)
            arrange.fit(edges)
            val typing = edges.keyboard > 0
            if (typing != keyboard) {
                keyboard = typing
                handler.post {
                    paintParts()
                    if (!typing) {
                        paintGuess()
                        think()
                    } else if (body.hasFocus()) body.bringPointIntoView(body.selectionEnd)
                }
            }
        }
    }

    private fun buildBar(): View {
        val pick = skin.row().apply {
            background = skin.box(skin.raised, 14)
            setPadding(skin.dp(4), 0, skin.dp(4), 0)
            for ((k, name) in listOf(Kind.IDEA to "Fikir", Kind.TODO to "Yapılacak")) {
                val part = skin.label(14, 700, value = name).apply {
                    gravity = Gravity.CENTER
                    asButton { choose(k) }
                }
                kinds[k] = part
                addView(part, skin.size(0, 48, 1f))
            }
        }
        return skin.row().apply {
            setPadding(skin.dp(8), 0, skin.dp(8), 0)
            addView(skin.iconButton(R.drawable.ic_back, "Geri") { finish() }, skin.size(48, 48))
            addView(View(this@PageActivity), skin.size(0, 1, 1f))
            addView(pick, skin.size(minOf(210, resources.configuration.screenWidthDp - 120), WRAP))
            addView(View(this@PageActivity), skin.size(0, 1, 1f))
            lateinit var button: View
            button = skin.iconButton(R.drawable.ic_more, "Diğer") { menu(button) }
            addView(button, skin.size(48, 48))
        }
    }

    private fun buildTools(): View = skin.row().apply {
        setPadding(skin.dp(12), skin.dp(6), skin.dp(12), skin.dp(6))
        // Dar ekranda ya da büyük yazıda simge yazının üstüne çıkar, hiçbiri kesilmez.
        val tall = resources.configuration.run { screenWidthDp < 390 || fontScale > 1.05f }
        fun tool(icon: Int, name: String, strong: Boolean = false, onClick: () -> Unit) = addView(skin.row().apply {
            gravity = Gravity.CENTER
            if (tall) orientation = LinearLayout.VERTICAL
            background = skin.ripple(if (strong) skin.box(skin.primaryContainer, 12) else null, 12)
            addView(skin.icon(icon, if (strong) skin.onPrimaryContainer else skin.link), skin.size(19, 19, right = if (tall) 0 else 5))
            addView(skin.label(if (tall) 12 else 14, 700, if (strong) skin.onPrimaryContainer else skin.text, name).apply { setSingleLine() }, skin.size(WRAP, WRAP))
            contentDescription = name
            asButton(onClick)
        }, skin.size(0, if (tall) 54 else 48, 1f, left = 3, right = 3))
        tool(R.drawable.ic_box, "Madde") { item() }
        if (canSpeak) tool(R.drawable.ic_mic, "Sesle") { listen(BODY) }
        tool(R.drawable.ic_alarm, "Alarm") { if ((NoteStore.find(this@PageActivity.id)?.alarmAt ?: 0L) > 0) alarmMenu() else pickAlarm() }
        tool(R.drawable.ic_sort, "Düzenle", strong = true) { organize() }
    }

    /** Okurken alttaki kutu: fikre tarihiyle yazı, yapılacağa madde ekler. */
    private fun buildMore(): View {
        more = EditText(this).apply {
            skin.style(this, 16, 500, skin.text)
            setHintTextColor(skin.muted)
            background = null
            minHeight = skin.dp(56)
            setPadding(skin.dp(16), skin.dp(8), skin.dp(8), skin.dp(8))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_DONE
            setHorizontallyScrolling(false)
            maxLines = 5
            addTextChangedListener(onChange { paintMore() })
            setOnEditorActionListener { _, _, _ -> addMore(text.toString()); true }
            setOnFocusChangeListener { _, _ -> paintParts() }
        }
        moreButton = skin.iconButton(R.drawable.ic_add, "Ekle", skin.onVivid) {
            if (more.text.isBlank() && canSpeak) listen(MORE) else addMore(more.text.toString())
        }.apply {
            background = skin.ripple(InsetDrawable(skin.box(skin.vivid, 12), skin.dp(6)))
            setPadding(skin.dp(16), skin.dp(16), skin.dp(16), skin.dp(16))
        }
        return skin.row().apply {
            background = skin.box(skin.card, 18, skin.outline)
            addView(more, skin.size(0, WRAP, 1f))
            addView(moreButton, skin.size(56, 56).apply { gravity = Gravity.BOTTOM })
        }
    }

    private fun onChange(action: () -> Unit) = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
        override fun afterTextChanged(s: Editable?) = action()
    }

    // ---------------- Görünüm ----------------

    private fun fill(note: Note) {
        filling = true
        kind = if (note.kind == Kind.IDEA) Kind.IDEA else Kind.TODO
        auto = note.auto
        shown = note.guess
        title.setText(note.head.ifBlank { note.guess })
        body.show(note.text)
        filling = false
        dirty = false
        fillExtras(note.added)
        paintKind()
        paintState(note)
        paintParts()
    }

    private fun paintState(note: Note) {
        val on = note.waiting
        alarmChip.show(note.alarmAt > 0)
        alarmChip.text = when {
            on -> "Alarm ${formatWhen(note.dueAt)}"
            note.alarm == AlarmState.MISSED -> "Alarm kaçırıldı, ${formatWhen(note.alarmAt)}"
            note.alarm == AlarmState.RANG -> "Alarm çaldı, ${formatWhen(note.alarmAt)}"
            else -> "Alarm kapalı, ${formatWhen(note.alarmAt)}"
        }
        skin.paintChip(alarmChip, on)
    }

    private fun paintKind() {
        for ((k, view) in kinds) {
            val on = k == kind
            view.isSelected = on
            view.setTextColor(if (on) skin.text else skin.muted)
            view.background = skin.ripple(InsetDrawable(skin.box(if (on) skin.picked else 0, 10), 0, skin.dp(4), 0, skin.dp(4)))
        }
        more.hint = if (kind == Kind.IDEA) "Aklına gelen bir şey ekle" else "Madde ekle"
    }

    /** Yazarken araç çubuğu, okurken ekleme kutusu görünür. */
    private fun paintParts() {
        val adding = more.hasFocus()
        val typing = keyboard && !adding
        tools.show(typing || !adding && blank())
        saidSaved.show(typing)
        moreBox.show(!typing && !blank() || adding)
        progress.show(Page.progress(body.text.toString()))
        // Ekleme yokken yazının altındaki boşluğa dokunmak da yazıyı açar.
        (body.layoutParams as LinearLayout.LayoutParams).let {
            val weight = if (extras.childCount == 0) 1f else 0f
            if (it.weight != weight) body.layoutParams = it.apply { this.weight = weight }
        }
        paintMore()
    }

    private fun paintMore() {
        val speaking = more.text.isBlank() && canSpeak
        moreButton.setImageResource(if (speaking) R.drawable.ic_mic else R.drawable.ic_add)
        moreButton.contentDescription = if (speaking) "Sesle ekle" else "Ekle"
    }

    private fun fillExtras(added: List<Added>) {
        extras.removeAllViews()
        if (added.isEmpty()) return
        extras.addView(View(this).apply { setBackgroundColor(skin.outline) }, skin.size(MATCH, 1, top = 6))
        for (item in added) {
            extras.addView(skin.label(13, 700, skin.link, "${formatDay(item.at).capitalizeTr()} ekledin"), skin.size(MATCH, WRAP, top = 18))
            // Eklenen de yerinde düzeltilir; içi boşaltılırsa kalkar.
            extras.addView(EditText(this).apply {
                tag = item.at
                skin.style(this, 17, 500, skin.text)
                background = null
                setLineSpacing(0f, 1.25f)
                setPadding(0, skin.dp(4), 0, 0)
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                setText(item.text)
                addTextChangedListener(onChange { if (!filling) changed() })
            }, skin.size(MATCH, WRAP))
        }
    }

    private fun extrasNow(): List<Added> = (0 until extras.childCount).map(extras::getChildAt).filterIsInstance<EditText>()
        .map { Added(it.tag as Long, it.text.toString().trim()) }.filter { it.text.isNotEmpty() }

    private fun type(field: EditText) {
        field.requestFocus()
        field.setSelection(field.text.length)
        // Yeni açılan pencerede klavye ancak pencere öne geldikten sonra çıkabilir.
        handler.postDelayed({ getSystemService(InputMethodManager::class.java).showSoftInput(field, InputMethodManager.SHOW_IMPLICIT) }, if (hasWindowFocus()) 0 else 300)
    }

    private fun hideKeyboard() {
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(content.windowToken, 0)
        scroll.requestFocus()
    }

    // ---------------- Kayıt ----------------

    /** Yalnızca tahmin edilen başlık kaldıysa da not boştur. */
    private fun blank() = (title.text.isBlank() || title.text.toString() == shown) && body.text.isBlank() && extrasNow().isEmpty()

    private fun changed() {
        dirty = true
        progress.show(Page.progress(body.text.toString()))
        handler.removeCallbacks(saveSoon)
        handler.postDelayed(saveSoon, 600)
    }

    /** Var olan notun bütün yazısı silindiyse son dolu hali kalır; not ancak menüden silinir. */
    private fun save() {
        handler.removeCallbacks(saveSoon)
        if (!dirty || blank()) return
        dirty = false
        val text = body.text.toString().trimEnd()
        val head = title.text.toString().replace('\n', ' ').trim().let { if (it == shown.trim()) "" else it }
        val extra = extrasNow()
        if (NoteStore.find(id) == null) {
            if (!fresh) return
            id = NoteStore.nextId()
            store(NoteStore.save(NoteStore.notes + Note(id, kind, text, System.currentTimeMillis(), page = true, head = head, auto = auto, added = extra)))
            return
        }
        edit { it.copy(page = true, text = text, head = head, added = extra) }
    }

    private fun edit(change: (Note) -> Note) = store(NoteStore.change(setOf(id), change))

    private fun store(saved: Boolean) {
        Alarms.sync(this)
        if (!saved) tell("Kaydedilemedi. Telefonda boş yer kalmamış olabilir.")
    }

    /** Kaydedilmemiş not kaydedilir; boşsa null. */
    private fun saved(): Note? {
        dirty = dirty || id == 0L
        save()
        return NoteStore.find(id)
    }

    private fun tell(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    // ---------------- Model ----------------

    /** Yazmaya ara verildi: başlık boşsa yazıdan seçilir, tür elle seçilmediyse belirlenir. */
    private fun think() {
        val note = saved() ?: return
        val text = Page.plain(note.text)
        if (text.length < 25 || text == readFor || note.head.isNotEmpty() && !note.auto) return
        readFor = text
        val at = note.id
        Mind.ask(this, { it.title(text) to it.sort(text) }) { found ->
            val (name, sort) = found ?: return@ask
            if (!isDestroyed) save()
            NoteStore.change(setOf(at)) {
                if (Page.plain(it.text) != text) return@change it // bu arada yazı değişti, yeniden okunacak
                val guessed = if (sort.idea >= sort.todo) Kind.IDEA else Kind.TODO
                val turned = if (it.auto && it.kind != guessed) it.copy(kind = guessed, text = Page.turned(it.text, guessed)) else it
                turned.copy(guess = name)
            }
            if (isDestroyed) return@ask
            val now = NoteStore.find(at) ?: return@ask
            if (now.text != body.text.toString().trimEnd()) keepCursor { body.show(now.text) }
            if (auto && now.kind != Kind.ALARM) kind = now.kind
            paintKind()
            // Yazarken başlık yerinden oynamaz; klavye kapanınca yenilenir.
            if (!keyboard) paintGuess()
        }
    }

    private fun paintGuess() {
        val note = NoteStore.find(id) ?: return
        if (note.head.isNotEmpty() || dirty || note.guess == shown && title.text.isNotEmpty()) return
        filling = true
        shown = note.guess
        title.setText(note.guess)
        filling = false
    }

    private fun choose(picked: Kind) {
        auto = false
        if (picked == kind) { if (id != 0L) edit { it.copy(auto = false) }; return }
        kind = picked
        paintKind()
        val note = saved() ?: return
        edit { Rules.turned(it, picked) }
        val turned = NoteStore.find(note.id)?.text ?: return
        if (turned != note.text) keepCursor { body.show(turned) }
        paintParts()
    }

    private fun keepCursor(change: () -> Unit) {
        val at = body.selectionEnd
        filling = true
        change()
        filling = false
        if (body.hasFocus()) body.setSelection(at.coerceIn(0, body.text.length))
    }

    private fun organize() {
        val note = saved()
        if (note == null || Page.plain(note.text).isEmpty()) return tell("Önce bir şeyler yaz")
        if (working) return
        working = true
        val text = Page.plain(note.text)
        Mind.ask(this, { it.organize(text) }) { topics ->
            working = false
            if (isDestroyed || isFinishing) return@ask
            // Model okurken yazılanlar dışarıda kalmasın: yeni haliyle bir daha okunur.
            if (saved()?.let { Page.plain(it.text) } != text) return@ask organize()
            if (topics == null) return@ask tell("Bu telefonda düzenleme çalışmadı. Notun olduğu gibi duruyor.")
            if (topics.size == 1 && topics[0].parts.size < 2) return@ask tell("Bölünecek bir şey bulamadım, notun olduğu gibi kaldı")
            hideKeyboard()
            arrange.open(topics)
        }
    }

    private fun accept(topics: List<Topic>) {
        save()
        edit { Rules.arranged(it, topics) }
        NoteStore.find(id)?.let(::fill)
        readFor = Page.plain(body.text.toString())
        tell("Düzenlendi. Önceki hali menüde duruyor.")
    }

    private fun apart(topics: List<Topic>) {
        save()
        val note = NoteStore.find(id) ?: return
        val now = System.currentTimeMillis()
        val new = Rules.apart(note, topics, NoteStore.nextId(), now)
        // Alarmı ya da sonradan eklenenleri varsa asıl not açık kalır, hiçbiri arşivde unutulmaz.
        val stays = note.waiting || note.added.isNotEmpty()
        store(NoteStore.save(NoteStore.notes.map { if (it.id == id && !stays) Rules.toggled(it.copy(done = false), now) else it } + new))
        fresh = false
        tell("${new.size} ayrı not oldu. " + if (stays) "Asıl not da yerinde duruyor." else "Eski hali Arşiv'de.")
        finish()
    }

    // ---------------- Düğmeler ----------------

    private fun item() {
        if (!body.hasFocus()) type(body)
        val a = body.selectionStart.coerceAtLeast(0)
        body.apply(Page.listed(body.text.toString(), a, body.selectionEnd.coerceAtLeast(a), if (kind == Kind.IDEA) Page.Row.DOT else Page.Row.OPEN))
        paintParts()
    }

    private fun addMore(value: String) {
        val said = value.trim()
        if (said.isEmpty()) return
        val note = saved() ?: return
        more.setText("")
        if (kind == Kind.TODO) {
            edit { it.copy(page = true, text = Page.withItem(it.text, said.capitalizeTr())) }
            NoteStore.find(note.id)?.let { keepCursor { body.show(it.text) } }
        } else {
            edit { it.copy(page = true, added = it.added + Added(System.currentTimeMillis(), said.capitalizeTr())) }
            NoteStore.find(note.id)?.let { fillExtras(it.added) }
            scroll.post { scroll.smoothScrollTo(0, sheet.height) }
        }
        paintParts()
    }

    private fun menu(anchor: View) {
        val note = saved()
        PopupMenu(this, anchor, Gravity.END).apply {
            fun option(name: String, action: () -> Unit) = menu.add(name).setOnMenuItemClickListener { action(); true }
            if (note == null) option("Notu bırak") { finish() } else {
                option("Düzenle") { organize() }
                option(if (note.alarmAt > 0) "Alarmı değiştir" else "Alarm kur") { pickAlarm() }
                option("Paylaş") { share(note) }
                if (note.raw.isNotEmpty()) option("Önceki haline dön") {
                    edit { Rules.swapped(it) }
                    NoteStore.find(id)?.let(::fill)
                    tell("Önceki hali geldi. Düzenlenmiş hali de aynı yerden geri gelir.")
                }
                option(if (note.done) "Listeye geri getir" else "Arşivle") { leave(TOGGLE) }
                option("Sil") { leave(DELETE) }
            }
            show()
        }
    }

    /** Silme ve arşivleme ana ekranda yapılır; "Geri al" orada çıkar. */
    private fun leave(what: String) {
        fresh = false
        setResult(RESULT_OK, Intent().putExtra(ID, id).putExtra(DO, what))
        finish()
    }

    private fun share(note: Note) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, Page.shared(note))
        startActivity(Intent.createChooser(send, null))
    }

    private fun alarmMenu() {
        PopupMenu(this, if (alarmChip.visibility == View.VISIBLE) alarmChip else tools).apply {
            menu.add("Değiştir").setOnMenuItemClickListener { pickAlarm(); true }
            menu.add("Alarmı kaldır").setOnMenuItemClickListener { edit { Rules.reminded(it, 0) }; true }
            show()
        }
    }

    /** Önce gün, sonra saat. */
    private fun pickAlarm() {
        saved() ?: return tell("Önce bir şeyler yaz")
        val now = LocalDateTime.now(zone)
        val old = NoteStore.find(id)?.takeIf { it.waiting }?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(it.dueAt), zone) }
        val start = old ?: now.plusHours(1).withMinute(0)
        dialog = DatePickerDialog(this, { _, y, m, d ->
            val day = LocalDate.of(y, m + 1, d)
            dialog = TimePickerDialog(this, { _, h, min ->
                val at = day.atTime(LocalTime.of(h, min)).atZone(zone).toInstant().toEpochMilli()
                if (at <= System.currentTimeMillis()) tell("${formatDay(at).capitalizeTr()} ${formatClock(at)} geçti, alarm kurulmadı")
                else {
                    edit { Rules.reminded(it, at) }
                    tell("Alarm ${formatWhen(at)}")
                }
            }, start.hour, start.minute, true).apply { show() }
        }, start.year, start.monthValue - 1, start.dayOfMonth).apply {
            datePicker.minDate = now.toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
            show()
        }
    }

    private fun listen(where: Int) {
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(MainActivity.speech().putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR").putExtra(RecognizerIntent.EXTRA_PROMPT, "Aklındakini söyle"), where)
        } catch (_: ActivityNotFoundException) {
            tell("Bu telefonda konuşmayı yazıya çeviren bir uygulama yok")
        }
    }

    @Deprecated("Ek kütüphane kullanmadan sonuç almanın tek yolu")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(request, result, data)
        val said = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim().orEmpty()
        if (result != RESULT_OK || said.isEmpty()) return
        if (request == MORE) return addMore(said)
        val at = body.selectionEnd.let { if (it < 0) body.text.length else it }
        val before = body.text.getOrNull(at - 1)
        // Söylenen, imlecin yerine girer; cümle başındaysa büyük harfle başlar.
        val new = before == null || before == '\n' || body.text.substring(0, at).trimEnd().lastOrNull()?.let { it in ".!?" } == true
        val text = (if (before != null && !before.isWhitespace()) " " else "") + (if (new) said.capitalizeTr() else said)
        body.apply(Page.Fix(at, at, text))
        body.setSelection(minOf(body.text.length, at + text.length))
    }

    companion object {
        const val ID = "not"
        const val DO = "yap"
        const val DELETE = "sil"
        const val TOGGLE = "arsiv"
        private const val FRESH = "yeni"
        private const val KIND = "tur"
        private const val MORE_TEXT = "eklenecek"
        private const val TEXT = "yazi"
        private const val BODY = 1
        private const val MORE = 2

        fun open(context: Context, note: Note) = Intent(context, PageActivity::class.java).putExtra(ID, note.id)

        /** @param kind Belliyse türü sorulmaz; değilse yazılandan anlaşılır. */
        fun new(context: Context, kind: Kind?, text: String = "") =
            Intent(context, PageActivity::class.java).putExtra(TEXT, text).apply { if (kind != null) putExtra(KIND, kind.name) }
    }
}
