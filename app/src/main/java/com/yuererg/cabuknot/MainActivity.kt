package com.yuererg.cabuknot

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.drawable.InsetDrawable
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import com.yuererg.cabuknot.alarm.Alarms
import com.yuererg.cabuknot.alarm.Permission
import com.yuererg.cabuknot.alarm.Ringing
import com.yuererg.cabuknot.core.AlarmState
import com.yuererg.cabuknot.core.Entry
import com.yuererg.cabuknot.core.EntryParser
import com.yuererg.cabuknot.core.Kind
import com.yuererg.cabuknot.core.Moment
import com.yuererg.cabuknot.core.MyDay
import com.yuererg.cabuknot.core.Note
import com.yuererg.cabuknot.core.Quiet
import com.yuererg.cabuknot.core.Rules
import com.yuererg.cabuknot.core.Suggest
import com.yuererg.cabuknot.core.Suggestion
import com.yuererg.cabuknot.core.Tab
import com.yuererg.cabuknot.core.fold
import com.yuererg.cabuknot.core.formatClock
import com.yuererg.cabuknot.core.formatDay
import com.yuererg.cabuknot.core.formatWhen
import com.yuererg.cabuknot.data.NoteStore
import com.yuererg.cabuknot.ui.MATCH
import com.yuererg.cabuknot.ui.NoteAdapter
import com.yuererg.cabuknot.ui.NoteSheet
import com.yuererg.cabuknot.ui.Skin
import com.yuererg.cabuknot.ui.SwipeList
import com.yuererg.cabuknot.ui.WRAP
import com.yuererg.cabuknot.ui.pickPlace
import com.yuererg.cabuknot.ui.show

class MainActivity : Activity() {
    private lateinit var skin: Skin
    private lateinit var adapter: NoteAdapter
    private lateinit var sheet: NoteSheet

    private lateinit var summary: View
    private lateinit var nextTitle: TextView
    private lateinit var nextClock: TextView
    private lateinit var nextText: TextView
    private lateinit var searchBar: View
    private lateinit var search: EditText
    private lateinit var input: EditText
    private lateinit var addButton: ImageView
    private var canSpeak = false
    private lateinit var helper: View
    private lateinit var preview: TextView
    private lateinit var alarmSwitch: TextView
    private lateinit var silentSwitch: TextView
    private lateinit var choices: android.widget.LinearLayout
    private lateinit var choicesRow: View
    private var choicesFor: Entry? = null
    private lateinit var notice: View
    private lateinit var noticeTitle: TextView
    private lateinit var noticeText: TextView
    private lateinit var empty: TextView
    private lateinit var clearDone: TextView
    private lateinit var undoBar: View
    private lateinit var undoText: TextView
    private lateinit var undoButton: TextView
    /** Sesle eklenen notta "Saat seç" gibi ikinci bir seçenek. */
    private lateinit var undoMore: TextView
    private lateinit var suggestChip: TextView
    private lateinit var suggestRow: View
    private lateinit var ideaChip: TextView
    private val tabs = mutableListOf<Pair<Tab, TextView>>()
    private lateinit var list: SwipeList

    private val handler = Handler(Looper.getMainLooper())
    private var tab = Tab.ALL
    /** Cümlede saat bulundu ama kullanıcı alarm istemedi. */
    private var withoutAlarm = false
    private var alarmFound = false
    /** "Yalnızca bildirim" düğmesine basıldıysa açık ya da kapalı; boşsa cümlede yazan geçerlidir. */
    private var silentChoice: Boolean? = null
    private var silentNow = false
    /** "Fikir mi?" ya da "Yapılacak yap" düğmesine basıldıysa cümlenin gideceği yer. */
    private var kindChoice: Kind? = null
    /** Eklenmek üzere olan cümlenin önerisi ve düğmede görüneni. Öneri, yazmaya ara verilince çıkar. */
    private var suggested: Suggestion? = null
    private var offered: Suggestion? = null
    private val offerSuggestion = Runnable {
        offered = suggested
        paintSuggestion()
    }
    private var keyboard = false
    private var deleted: List<Note> = emptyList()
    private var undoAction: () -> Unit = {}
    private var moreAction: () -> Unit = {}
    private var noticeAction: () -> Unit = {}
    private var dialog: AlertDialog? = null
    private var resumed = false

    private val onStore: () -> Unit = { refresh() }
    private val onRinging: () -> Unit = { if (resumed) openAlarmIfRinging() }
    private val hideUndo = Runnable {
        deleted = emptyList()
        undoBar.show(false)
    }

    /** "bugün/yarın" yazıları, önizleme ve izin uyarısı ekran açık kaldıkça eskimesin. */
    private val everyHalfMinute = object : Runnable {
        override fun run() {
            refresh()
            refreshPreview()
            handler.postDelayed(this, 30_000)
        }
    }

    // ---------------- Ekranın kurulması ----------------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        skin = Skin(this)
        adapter = NoteAdapter(skin, ::toggle, ::open)
        sheet = NoteSheet(
            this, skin,
            change = { id, transform -> store(NoteStore.change(setOf(id), transform)) },
            onDelete = { delete(listOf(it)) }, onClosed = ::sheetClosed,
        )

        val column = skin.column()
        summary = buildSummary()
        searchBar = buildSearch()
        helper = buildHelper()
        notice = buildNotice()
        column.addView(summary, skin.size(MATCH, WRAP))
        column.addView(searchBar, skin.size(MATCH, WRAP, left = 20, top = 12, right = 20))
        column.addView(buildInput(), skin.size(MATCH, WRAP, left = 20, top = 12, right = 20))
        column.addView(helper, skin.size(MATCH, WRAP))
        column.addView(buildTabs(), skin.size(MATCH, WRAP, top = 12, bottom = 4))
        column.addView(notice, skin.size(MATCH, WRAP, left = 20, top = 8, right = 20, bottom = 4))
        column.addView(buildList(), skin.size(MATCH, 0, 1f))
        undoBar = buildUndo()

        val content = FrameLayout(this).apply {
            addView(column, FrameLayout.LayoutParams(MATCH, MATCH))
            addView(undoBar, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM).apply {
                setMargins(skin.dp(20), 0, skin.dp(20), skin.dp(16))
            })
        }
        val root = FrameLayout(this).apply {
            setBackgroundColor(skin.background)
            addView(content, FrameLayout.LayoutParams(MATCH, MATCH))
            addView(sheet, FrameLayout.LayoutParams(MATCH, MATCH))
        }
        setContentView(root)
        skin.edgeToEdge(this, root) { edges ->
            sheet.fit(edges)
            // Sekme açıkken klavye sekmenindir; arkadaki liste yerinden oynamaz.
            val typing = edges.keyboard > 0 && !sheet.isOpen
            content.setPadding(edges.left, edges.top, edges.right, if (typing) edges.bottom else edges.bars)
            content.importantForAccessibility =
                if (sheet.isOpen) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
            if (keyboard != typing) {
                keyboard = typing
                // Düzen hesaplanırken görünürlük değiştirilmez, hemen sonrasına bırakılır.
                handler.post { showParts() }
            }
        }

        savedInstanceState?.let { s ->
            tab = Tab.entries.firstOrNull { it.name == s.getString("sekme") } ?: Tab.ALL
            input.setText(s.getString("yazi"))
            input.setSelection(input.text.length)
            withoutAlarm = s.getBoolean("alarmsiz")
            if (s.containsKey("sessiz")) silentChoice = s.getBoolean("sessiz")
            kindChoice = s.getString("tur")?.let { name -> Kind.entries.firstOrNull { it.name == name } }
            s.getString("arama")?.let { q ->
                searchBar.show(true)
                search.setText(q)
            }
            NoteStore.find(s.getLong("acikNot"))?.let { note -> handler.post { open(note) } }
        }
        if (savedInstanceState == null) receive(intent)
        NoteStore.listeners += onStore
        Ringing.listeners += onRinging
        refresh()
        refreshPreview()
        // Paylaşımla ya da widget'tan gelindiyse araya girilmez, bir sonraki normal açılışa kalır.
        val firstOpen = savedInstanceState == null && intent.action == Intent.ACTION_MAIN && Ringing.ids.isEmpty() &&
            !Permission.prefs(this).getBoolean("kurulum", false)
        if (firstOpen && Permission.missing(this).isNotEmpty()) openSetup()
        NoteStore.problem?.let {
            NoteStore.problem = null
            dialog = AlertDialog.Builder(this).setMessage(it).setPositiveButton("Tamam", null).show()
        }
    }

    private fun buildSummary(): View {
        nextTitle = skin.label(14, 700, skin.muted)
        nextClock = skin.label(44, 800)
        nextText = skin.label(14, 500, skin.muted).apply { setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END }
        return skin.row().apply {
            setPadding(skin.dp(20), skin.dp(16), skin.dp(8), 0)
            gravity = Gravity.TOP
            // Sıradaki alarma dokununca notu açılır.
            addView(skin.column(nextTitle, nextClock, nextText).apply {
                background = skin.ripple(null, 12)
                setOnClickListener { Rules.nextAlarm(NoteStore.notes, emptySet())?.let(::open) }
            }, skin.size(0, WRAP, 1f))
            addView(skin.iconButton(R.drawable.ic_search, "Notlarda ara") { openSearch() }, skin.size(48, 48))
            addView(skin.iconButton(R.drawable.ic_settings, "Ayarlar") { openSetup() }, skin.size(48, 48))
        }
    }

    private fun field(hint: String): EditText = EditText(this).also {
        skin.style(it, 16, 500, skin.text)
        it.setHintTextColor(skin.muted)
        it.hint = hint
        it.background = null
        it.minHeight = skin.dp(56)
        it.setPadding(skin.dp(16), skin.dp(8), skin.dp(8), skin.dp(8))
    }

    private fun buildSearch(): View {
        search = field("Notlarda ara").apply {
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            addTextChangedListener(onChange { refresh() })
            setOnEditorActionListener { _, _, _ -> hideKeyboard(); true }
        }
        return skin.row().apply {
            background = skin.box(skin.raised, 16)
            addView(search, skin.size(0, WRAP, 1f))
            addView(skin.iconButton(R.drawable.ic_close, "Aramayı kapat") { closeSearch() }, skin.size(48, 48, right = 4))
            show(false)
        }
    }

    private fun buildInput(): View {
        input = field("mehmeti ara 15.00").apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_DONE
            // Uzun not satır satır görünür ama klavyedeki tuş "Bitti" olarak kalır.
            setHorizontallyScrolling(false)
            maxLines = 4
            addTextChangedListener(onChange {
                if (text.isBlank()) {
                    withoutAlarm = false
                    silentChoice = null
                    kindChoice = null
                }
                refreshPreview()
            })
            setOnEditorActionListener { _, action, event ->
                if (action == EditorInfo.IME_ACTION_DONE || event?.action == KeyEvent.ACTION_DOWN) add()
                true
            }
            setOnFocusChangeListener { _, _ -> showParts() }
        }
        // Kutu boşken mikrofon, yazı varken artı.
        addButton = skin.iconButton(R.drawable.ic_add, "Ekle", skin.onPrimary) { if (speaking) listen() else add() }.apply {
            // Dokunma alanı 56 dp, görünen yeşil 44 dp: üstte, altta ve sağda 6 dp boşluk kalır, köşesi (12) kutununkine (18) paraleldir.
            background = skin.ripple(InsetDrawable(skin.box(skin.primary, 12), skin.dp(6)))
            setPadding(skin.dp(16), skin.dp(16), skin.dp(16), skin.dp(16))
        }
        return skin.row().apply {
            background = skin.box(skin.card, 18, skin.outline)
            addView(input, skin.size(0, WRAP, 1f))
            addView(addButton, skin.size(56, 56).apply { gravity = Gravity.BOTTOM })
        }
    }

    /** Yazarken görünen bölüm: cümleden ne anlaşıldığı ve hazır süreler. */
    private fun buildHelper(): View {
        preview = skin.label(14, 700, skin.primary)
        alarmSwitch = skin.textButton("Alarmsız") {
            withoutAlarm = !withoutAlarm
            refreshPreview()
        }
        choices = skin.row().apply { setPadding(skin.dp(20), 0, skin.dp(12), skin.dp(8)) }
        choicesRow = sideways(choices)
        val chips = skin.row().apply { setPadding(skin.dp(20), 0, skin.dp(12), 0) }
        for ((label, delay) in listOf("+10 dk" to "10 dk sonra", "+30 dk" to "30 dk sonra", "+1 saat" to "1 saat sonra")) {
            chips.addView(skin.chip(label) { setInput(EntryParser.withDelay(input.text.toString(), delay)) }, skin.size(WRAP, 40, right = 8))
        }
        silentSwitch = skin.chip("Yalnızca bildirim") {
            silentChoice = !silentNow
            refreshPreview()
        }
        chips.addView(silentSwitch, 0, skin.size(WRAP, 40, right = 8))
        // Öneri çıkmasa da cümle elle öbür listeye gönderilebilir.
        ideaChip = skin.chip("Fikir") {
            kindChoice = if (fromInput().kind == Kind.IDEA) Kind.TODO else Kind.IDEA
            refreshPreview()
        }
        chips.addView(ideaChip, skin.size(WRAP, 40, right = 8))
        suggestChip = skin.chip("") { offered?.let(::accept) }.also { skin.paintChip(it, true) }
        suggestRow = skin.row().apply {
            setPadding(skin.dp(20), 0, skin.dp(20), skin.dp(8))
            addView(suggestChip, skin.size(WRAP, 44))
            show(false)
        }
        return skin.column().apply {
            addView(skin.row().apply {
                minimumHeight = skin.dp(48)
                setPadding(skin.dp(20), 0, skin.dp(8), 0)
                addView(preview, skin.size(0, WRAP, 1f))
                addView(alarmSwitch, skin.size(WRAP, 48))
            }, skin.size(MATCH, WRAP))
            addView(choicesRow, skin.size(MATCH, WRAP))
            addView(suggestRow, skin.size(MATCH, WRAP))
            addView(sideways(chips), skin.size(MATCH, WRAP))
        }
    }

    /** Arşiv sağda sabit durur; dar ekranda öteki sekmeler onun solunda kayar. */
    private fun buildTabs(): View {
        val row = skin.row().apply { setPadding(skin.dp(20), 0, 0, 0) }
        val strip = sideways(row)
        for (which in Tab.entries) {
            val chip = skin.chip("") {
                tab = which
                refresh()
                list.setSelection(0)
                revealTab()
            }
            chip.setPadding(skin.dp(9), 0, skin.dp(9), 0)
            tabs += which to chip
            if (which != Tab.ARCHIVE) row.addView(chip, skin.size(WRAP, 40, right = 6))
        }
        return skin.row().apply {
            addView(strip, skin.size(0, WRAP, 1f))
            addView(tabs.last().second, skin.size(WRAP, 40, right = 20))
        }
    }

    /** Seçilen sekmenin adı açılınca kenarda kesik kalmasın. */
    private fun revealTab() {
        val chip = tabs.first { it.first == tab }.second
        chip.post { chip.requestRectangleOnScreen(android.graphics.Rect(0, 0, chip.width, chip.height)) }
    }

    private fun sideways(content: View) = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        addView(content)
    }

    private fun buildNotice(): View {
        noticeTitle = skin.label(14, 700)
        noticeText = skin.label(13, 500, skin.muted)
        return skin.row().apply {
            background = skin.ripple(skin.box(skin.card, 16))
            setPadding(skin.dp(16), skin.dp(12), skin.dp(16), skin.dp(12))
            addView(skin.icon(R.drawable.ic_warning, skin.amber), skin.size(24, 24, right = 14))
            addView(skin.column(noticeTitle, noticeText), skin.size(0, WRAP, 1f))
            setOnClickListener { noticeAction() }
            show(false)
        }
    }

    private fun buildList(): View {
        empty = skin.label(16, 500, skin.muted).apply { setPadding(skin.dp(20), skin.dp(24), skin.dp(20), 0) }
        clearDone = skin.textButton("", skin.error) { delete(NoteStore.notes.filter { it.done }) }
        list = SwipeList(
            this, skin,
            onLeft = { id -> NoteStore.find(id)?.let { delete(listOf(it)) } }, onRight = { id -> NoteStore.find(id)?.let(::toggle) },
            mayRight = { id -> NoteStore.find(id)?.let(Rules::archivable) == true }, archived = { id -> NoteStore.find(id)?.done == true },
            onRefused = { Toast.makeText(this, "Tekrarlı alarm kaydırarak bitmez. Nota dokunup “Tekrarı bitir”e bas.", Toast.LENGTH_LONG).show() },
        ).apply {
            divider = null
            clipToPadding = false
            setPadding(0, 0, 0, skin.dp(88))
            // Satırların kendi dokunma dalgası var.
            selector = android.graphics.drawable.ColorDrawable(0)
            itemsCanFocus = true
            addFooterView(FrameLayout(context).apply {
                addView(clearDone, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER_HORIZONTAL))
            }, null, false)
            adapter = this@MainActivity.adapter
        }
        return FrameLayout(this).apply {
            addView(list, FrameLayout.LayoutParams(MATCH, MATCH))
            addView(empty, FrameLayout.LayoutParams(MATCH, WRAP))
        }
    }

    private fun buildUndo(): View {
        undoText = skin.label(14, 500, skin.background)
        undoText.maxLines = 5
        undoText.ellipsize = android.text.TextUtils.TruncateAt.END
        undoText.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        undoButton = skin.textButton("Geri al", skin.background) { undoAction() }
        undoMore = skin.textButton("", skin.background) { moreAction() }
        return skin.column().apply {
            background = skin.box(skin.text, 16)
            setPadding(skin.dp(16), 0, skin.dp(4), 0)
            elevation = skin.dp(6).toFloat()
            isClickable = true
            addView(skin.row().apply {
                addView(undoText, skin.size(0, WRAP, 1f, top = 8, bottom = 8))
                addView(undoButton, skin.size(WRAP, 52))
            }, skin.size(MATCH, WRAP))
            addView(undoMore, skin.size(WRAP, 48).apply { gravity = Gravity.END })
            show(false)
        }
    }

    private fun onChange(action: () -> Unit) = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
        override fun afterTextChanged(s: Editable?) = action()
    }

    // ---------------- Yaşam döngüsü ----------------

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receive(intent)
        refreshPreview()
    }

    /** Başka uygulamadan paylaşılan ya da seçilen yazı kutuya gelir; ne anlaşıldığı görülüp öyle eklenir. */
    private fun receive(intent: Intent) {
        // "Son uygulamalar"dan dönünce aynı yazı bir daha gelmesin.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val shared = when (intent.action) {
            Intent.ACTION_SEND -> intent.getCharSequenceExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)
            ACTION_COMPOSE, ACTION_SPEAK -> ""
            else -> null
        } ?: return
        val text = shared.toString().replace(Regex("\\s+"), " ").trim().take(2000)
        if (searchOpen) closeSearch()
        sheet.close()
        if (text.isNotEmpty()) setInput(listOf(input.text.toString().trim(), text).filter { it.isNotEmpty() }.joinToString(" "))
        if (intent.action == ACTION_SPEAK) {
            handler.post { listen() }
            return
        }
        input.requestFocus()
        if (intent.action == ACTION_COMPOSE) {
            // Klavye ancak pencere öne geldikten sonra açılabilir.
            handler.postDelayed({
                getSystemService(InputMethodManager::class.java).showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
            }, 300)
        }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        canSpeak = canSpeak(this)
        Alarms.sync(this)
        handler.removeCallbacks(everyHalfMinute)
        everyHalfMinute.run()
        openAlarmIfRinging()
    }

    override fun onPause() {
        resumed = false
        sheet.flush()
        handler.removeCallbacks(everyHalfMinute)
        super.onPause()
    }

    override fun onDestroy() {
        NoteStore.listeners -= onStore
        Ringing.listeners -= onRinging
        handler.removeCallbacksAndMessages(null)
        dialog?.dismiss()
        sheet.release()
        super.onDestroy()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        sheet.openId?.let { out.putLong("acikNot", it) }
        out.putString("sekme", tab.name)
        out.putString("yazi", input.text.toString())
        out.putBoolean("alarmsiz", withoutAlarm)
        silentChoice?.let { out.putBoolean("sessiz", it) }
        kindChoice?.let { out.putString("tur", it.name) }
        if (searchOpen) out.putString("arama", search.text.toString())
    }

    @Deprecated("Android 13 öncesi için de çalışan tek geri yöntemi")
    override fun onBackPressed() {
        @Suppress("DEPRECATION")
        when {
            sheet.isOpen -> sheet.close()
            searchOpen -> closeSearch()
            tab != Tab.ALL -> { tab = Tab.ALL; refresh() }
            else -> super.onBackPressed()
        }
    }

    /** Bildirim izni kapalıysa alarm ekranı kendiliğinden açılamaz; uygulama açılınca buradan susturulur. */
    private fun openAlarmIfRinging() {
        if (Ringing.ids.isNotEmpty()) startActivity(Intent(this, AlarmActivity::class.java))
    }

    // ---------------- Not işlemleri ----------------

    /** Çoğu cümleden bir, "9.00 ve 21.00 ilaç"tan iki sonuç çıkar. */
    private fun read(): List<Entry> {
        val raw = input.text.toString()
        val parsed = EntryParser().parseAll(raw)
        // Seçimini yapmış kullanıcıya bir daha sorulmaz.
        suggested = if (withoutAlarm || silentChoice != null || kindChoice != null) null
        else Suggest.of(raw, parsed.first())?.takeUnless { passed(it, raw) >= 2 }
        val entries = parsed.map { e ->
            if (e.kind == Kind.ALARM) e.copy(silent = silentChoice ?: e.silent)
            else kindChoice?.let { Entry(it, e.text) } ?: e
        }
        alarmFound = entries.first().kind == Kind.ALARM
        silentNow = entries.first().silent
        return if (withoutAlarm && alarmFound) listOf(Entry(kindChoice ?: Kind.TODO, raw.trim())) else entries
    }

    private fun add() {
        if (input.text.isBlank()) return
        val entries = read()
        val suggestion = suggested
        val raw = input.text.toString()
        input.setText("")
        val added = insert(entries)
        val first = added.first()
        val message = if (first.waiting) (if (first.silent) "Yalnızca bildirim: " else "Alarm: ") + added.joinToString(", ") { formatWhen(it.alarmAt) } else null
        // Silinen not hâlâ geri alınabiliyorsa o çubuğun yeri alınmaz.
        if (suggestion != null && deleted.isEmpty()) {
            pass(suggestion, raw, passed(suggestion, raw) + 1)
            val (where, button) = when (suggestion) {
                Suggestion.SILENT -> "Alarm kuruldu" to "Yalnızca bildirim"
                Suggestion.IDEA -> "Yapılacaklara eklendi" to "Fikir yap"
                Suggestion.TODO -> "Fikirlere eklendi" to "Yapılacak yap"
            }
            offerUndo(message ?: where, button) {
                pass(suggestion, raw, 0)
                store(NoteStore.change(added.mapTo(HashSet()) { it.id }) { if (suggestion == Suggestion.SILENT) it.copy(silent = true) else Rules.moved(it) })
            }
        } else if (message != null) Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun insert(entries: List<Entry>): List<Note> {
        val now = System.currentTimeMillis()
        val firstId = NoteStore.nextId()
        val added = entries.mapIndexed { i, entry ->
            Note(
                firstId + i, entry.kind, entry.text, now, entry.alarmAt,
                alarm = if (entry.kind == Kind.ALARM) AlarmState.WAITING else AlarmState.NONE, repeat = entry.repeat, silent = entry.silent,
            )
        }
        // Yeni not görünmeyen bir sekmeye düşüp kaybolmuş gibi durmasın.
        if (tab != Tab.ALL && tab.kind != added.first().kind) tab = Tab.ALL
        if (searchOpen) closeSearch()
        store(NoteStore.save(NoteStore.notes + added))
        return added
    }

    /** Aynı not için aynı öneri iki kez geçildiyse bir daha çıkmaz. Notun kendisi değil, özeti saklanır. */
    private fun passed(what: Suggestion, raw: String) = suggestions().getInt("$what ${fold(raw.trim()).hashCode()}", 0)

    private fun pass(what: Suggestion, raw: String, times: Int) = suggestions().run {
        val edit = edit()
        if (all.size > 500) edit.clear()
        edit.putInt("$what ${fold(raw.trim()).hashCode()}", times).apply()
    }

    private fun suggestions() = getSharedPreferences("oneri", MODE_PRIVATE)

    private fun fromInput(): Entry = read().first()

    private fun accept(what: Suggestion) {
        when (what) {
            Suggestion.SILENT -> silentChoice = true
            Suggestion.IDEA -> kindChoice = Kind.IDEA
            Suggestion.TODO -> kindChoice = Kind.TODO
        }
        refreshPreview()
    }

    private fun toggle(note: Note) {
        val now = System.currentTimeMillis()
        store(NoteStore.change(setOf(note.id)) { Rules.toggled(it, now) })
        deleted = emptyList()
        offerUndo(if (note.done) "Listeye geri geldi" else if (note.waiting) "Arşive gitti, alarmı kapandı" else "Arşive gitti") {
            store(NoteStore.change(setOf(note.id)) { Rules.restored(note, System.currentTimeMillis()) })
        }
    }

    private fun open(note: Note) {
        hideKeyboard()
        input.clearFocus()
        sheet.open(note)
    }

    /** Sekmedeki değişiklikler hemen uygulandığı için geri alma, kapandıktan sonra sunulur. */
    private fun sheetClosed(before: Note?) {
        if (before == null) return
        val now = NoteStore.find(before.id) ?: return
        val message = when {
            now.done && !before.done -> if (before.repeat != null) "Tekrar bitti, arşive gitti" else "Arşive gitti"
            now.kind != before.kind -> if (now.kind == Kind.IDEA) "Fikirlere taşındı" else "Yapılacaklara taşındı"
            else -> "Kaydedildi"
        }
        deleted = emptyList()
        offerUndo(message) { store(NoteStore.change(setOf(before.id)) { Rules.restored(before, System.currentTimeMillis()) }) }
    }

    private fun delete(notes: List<Note>) {
        if (notes.isEmpty()) return
        val ids = notes.mapTo(HashSet()) { it.id }
        // Peş peşe silinenler birlikte geri alınabilir.
        deleted = deleted + NoteStore.notes.filter { it.id in ids }
        store(NoteStore.save(NoteStore.notes.filter { it.id !in ids }))
        val back = deleted
        offerUndo(if (back.size == 1) "Not silindi" else "${back.size} not silindi") {
            val now = System.currentTimeMillis()
            store(NoteStore.save(NoteStore.notes + back.filter { NoteStore.find(it.id) == null }.map { Rules.restored(it, now) }))
        }
    }

    private fun offerUndo(message: String, button: String = "Geri al", more: Pair<String, () -> Unit>? = null, action: () -> Unit) {
        fun closing(then: () -> Unit) = {
            handler.removeCallbacks(hideUndo)
            hideUndo.run()
            then()
        }
        undoText.text = message
        undoButton.text = button
        undoAction = closing(action)
        undoMore.text = more?.first
        undoMore.show(more != null)
        moreAction = closing(more?.second ?: {})
        undoBar.show(true)
        handler.removeCallbacks(hideUndo)
        handler.postDelayed(hideUndo, 6_000)
    }

    // ---------------- Sesle not ----------------

    private val speaking get() = canSpeak && input.text.isBlank()

    /** Telefonun kendi konuşma penceresi açılır; uygulama mikrofonu kendisi kullanmadığı için izin istemez. */
    private fun listen() {
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(
                speech().putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
                    .putExtra(RecognizerIntent.EXTRA_PROMPT, "Notunu saatiyle söyle"),
                SPEECH,
            )
        } catch (_: ActivityNotFoundException) {
            canSpeak = false
            refreshPreview()
            Toast.makeText(this, "Bu telefonda konuşmayı yazıya çeviren bir uygulama yok", Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Ek kütüphane kullanmadan sonuç almanın tek yolu")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(request, result, data)
        if (request != SPEECH || result != RESULT_OK) return
        val said = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim().orEmpty()
        if (said.isNotEmpty()) addSpoken(said)
    }

    /**
     * Söylenen beklemeden eklenir; ne anlaşıldığı altta yazar ve oradan geri alınır.
     * Saati anlaşılmayan not yine de eklenir, "Saat seç" onu saat düğmeleriyle birlikte kutuya getirir.
     */
    private fun addSpoken(said: String) {
        val entries = EntryParser().parseAll(said)
        val first = entries.first()
        val suggestion = Suggest.of(said, first)?.takeUnless { passed(it, said) >= 2 }
        val added = insert(entries)
        val ids = added.mapTo(HashSet()) { it.id }
        fun takeBack() = store(NoteStore.save(NoteStore.notes.filter { it.id !in ids }))
        fun toInput() {
            // Kutuda yarım bir yazı varsa ezilmez; not kendi sekmesinde düzenlenir.
            if (input.text.isNotBlank()) return NoteStore.find(added.first().id)?.let(::open) ?: Unit
            takeBack()
            setInput(said)
            if (first.options.isEmpty() && !first.needsPlace) getSystemService(InputMethodManager::class.java).showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }
        val unclear = first.kind == Kind.TODO && (first.options.isNotEmpty() || first.wantsAlarm || first.hint == EntryParser.NEED_CLOCK)
        val more: Pair<String, () -> Unit>? = when {
            first.needsPlace -> "Şehir seç" to ::toInput
            unclear -> "Saat seç" to ::toInput
            suggestion != null -> {
                pass(suggestion, said, passed(suggestion, said) + 1)
                val name = when (suggestion) {
                    Suggestion.SILENT -> "Yalnızca bildirim yap"
                    Suggestion.IDEA -> "Fikir yap"
                    Suggestion.TODO -> "Yapılacak yap"
                }
                name to {
                    pass(suggestion, said, 0)
                    store(NoteStore.change(ids) { if (suggestion == Suggestion.SILENT) it.copy(silent = true) else Rules.moved(it) })
                }
            }
            else -> null
        }
        val where = when (first.kind) {
            Kind.ALARM -> listOfNotNull(describe(entries), first.hint).joinToString("\n")
            Kind.TODO -> "Yapılacaklara eklendi"
            Kind.IDEA -> "Fikirlere eklendi"
        }
        deleted = emptyList()
        offerUndo(added.joinToString(", ") { it.text }.let { if (it.length > 80) it.take(79) + "…" else it } + "\n" + where, more = more) { takeBack() }
    }

    private fun store(saved: Boolean) {
        Alarms.sync(this)
        refreshNotice()
        if (!saved) Toast.makeText(this, "Kaydedilemedi. Telefonda boş yer kalmamış olabilir.", Toast.LENGTH_LONG).show()
    }

    // ---------------- Ekranın yenilenmesi ----------------

    private val searchOpen get() = searchBar.visibility == View.VISIBLE

    private fun refresh() {
        val all = NoteStore.notes
        val query = if (searchOpen) search.text.toString() else ""
        adapter.show(Rules.visible(all, tab, query), tab == Tab.ARCHIVE)

        for ((which, chip) in tabs) {
            val (name, icon) = when (which) {
                Tab.ALL -> "Tümü" to 0
                Tab.ALARM -> "Alarm" to R.drawable.ic_alarm
                Tab.TODO -> "Yapılacak" to R.drawable.ic_todo
                Tab.IDEA -> "Fikir" to R.drawable.ic_idea
                Tab.ARCHIVE -> "Arşiv" to R.drawable.ic_archive
            }
            // Arşiv zamanla büyür; sayısı yalnızca içindeyken yazar.
            val count = if (which == Tab.ARCHIVE && which != tab) "" else Rules.count(all, which).toString()
            skin.paintTab(chip, icon, name, count, which == tab)
        }

        empty.show(adapter.isEmpty)
        empty.text = when {
            query.isNotBlank() -> "“${query.trim()}” bulunamadı."
            tab == Tab.ALARM -> "Alarm yok. Sonuna saat yazılan not alarm olur: “ilaç 21.30”"
            tab == Tab.IDEA -> "Fikir yok. “Fikir” diye başlayan not buraya gelir."
            tab == Tab.TODO -> "Yapılacak bir şey yok."
            tab == Tab.ARCHIVE -> "Arşiv boş. Bitirdiğin notlar gün gün burada durur."
            all.isNotEmpty() -> "Açık not kalmadı. Bitenler Arşiv'de."
            else -> "Aklındakini yaz, gerisini uygulama ayırsın:\n\n" +
                "“mehmeti ara 15.00” alarm kurar\n“1 saat sonra fırın” alarm kurar\n" +
                "“ekmek al” yapılacaklara gider\n“fikir yeni proje” fikirlere gider"
        }
        val doneCount = all.count { it.done }
        clearDone.show(doneCount > 0 && tab == Tab.ARCHIVE && query.isBlank())
        clearDone.text = "Arşivi boşalt ($doneCount)"

        val next = Rules.nextAlarm(all, emptySet())
        nextTitle.text = if (next == null) "Çabuk Not" else "Sıradaki alarm, ${formatDay(next.dueAt)}"
        nextClock.text = if (next == null) "Alarm yok" else formatClock(next.dueAt)
        nextText.text = next?.text.orEmpty()
        nextText.show(next != null)
        sheet.refresh()
        showParts()
        refreshNotice()
    }

    /** Klavye açıkken küçük ekranda listeye yer kalsın diye başlık gizlenir. */
    private fun showParts() {
        summary.show(!keyboard && !searchOpen)
        helper.show(input.text.isNotBlank() || (keyboard && input.hasFocus()))
    }

    private fun refreshPreview() {
        addButton.setImageResource(if (speaking) R.drawable.ic_mic else R.drawable.ic_add)
        addButton.contentDescription = if (speaking) "Sesle not" else "Ekle"
        val entries = read()
        val entry = entries.first()
        preview.setTextColor(if (entry.hint != null) skin.amber else skin.primary)
        preview.text = when {
            input.text.isBlank() -> "Saat yazarsan alarm kurulur"
            entry.kind == Kind.ALARM -> listOfNotNull(describe(entries), entry.hint).joinToString("\n")
            entry.kind == Kind.IDEA -> "Fikirlere eklenecek"
            else -> entry.hint ?: "Yapılacaklara eklenecek"
        }
        showChoices(entry)
        alarmSwitch.show(alarmFound)
        // Yazarken düğme yanıp sönmesin: öneri kalkınca hemen gider, yenisi kısa bir duraklamada gelir.
        handler.removeCallbacks(offerSuggestion)
        if (suggested != offered) {
            if (offered != null) offered = null
            if (suggested != null) handler.postDelayed(offerSuggestion, 400)
        }
        ideaChip.text = if (entry.kind == Kind.IDEA) "Yapılacak yap" else "Fikir"
        paintSuggestion()
        skin.paintChip(silentSwitch, silentNow)
        alarmSwitch.text = if (withoutAlarm) "Alarm kur" else "Alarmsız"
        showParts()
    }

    /** Önerilen düğme öne çıkar; aynı işi yapan sade düğme o sırada gizlenir. */
    private fun paintSuggestion() {
        val now = offered
        suggestRow.show(now != null && input.text.isNotBlank())
        if (now != null) suggestChip.text = when (now) {
            Suggestion.SILENT -> "Yalnızca bildirim olsun mu?"
            Suggestion.IDEA -> "Fikir mi?"
            Suggestion.TODO -> "Yapılacak yap"
        }
        silentSwitch.show(alarmFound && !withoutAlarm && now != Suggestion.SILENT)
        ideaChip.show(input.text.isNotBlank() && !(alarmFound && !withoutAlarm) && now != Suggestion.IDEA && now != Suggestion.TODO)
    }

    /** Saat belli değilse önerilen saatler, şehir gerekiyorsa seçme düğmesi. */
    private fun showChoices(entry: Entry) {
        choicesRow.show(entry.options.isNotEmpty() || entry.needsPlace)
        // Yazarken düğmeler boş yere yeniden kurulup dokunuşu kaçırmasın.
        if (choicesFor?.options == entry.options && choicesFor?.needsPlace == entry.needsPlace && choicesFor?.momentName == entry.momentName &&
            choicesFor?.shift == entry.shift) return
        choicesFor = entry
        choices.removeAllViews()
        for (minute in entry.options) {
            choices.addView(skin.chip(Quiet.text(minute)) { choose(entry, minute) }.also { skin.paintChip(it, true) }, skin.size(WRAP, 44, right = 8))
        }
        if (entry.needsPlace) {
            choices.addView(skin.chip("Şehir seç") {
                hideKeyboard()
                dialog = pickPlace(this, skin) { place ->
                    storeDay(MyDay.current.copy(province = place.province, district = place.district))
                    refreshPreview()
                }
            }.also { skin.paintChip(it, true) }, skin.size(WRAP, 44, right = 8))
        }
    }

    private fun choose(entry: Entry, minute: Int) {
        setInput(input.text.toString().trim() + " " + Quiet.text(minute))
        val name = entry.momentName ?: return
        val base = (minute - entry.shift).mod(1440)
        dialog = AlertDialog.Builder(this)
            .setMessage("Günüm'e “$name ${Quiet.text(base)}” olarak ekleyeyim mi? Bir daha sormam.")
            .setPositiveButton("Ekle") { _, _ -> storeDay(MyDay.current.copy(own = MyDay.current.own + Moment(name, base))) }
            .setNegativeButton("Yalnızca bu not", null)
            .show()
    }

    private fun storeDay(day: MyDay) = store(NoteStore.setDay(this, day))

    /** "Alarm bugün 15:00", "Alarm her gün 09:00, 21:00" */
    private fun describe(entries: List<Entry>): String {
        val name = if (entries.first().silent) "Yalnızca bildirim" else "Alarm"
        val repeat = entries.first().repeat ?: return "$name " + entries.joinToString(", ") { formatWhen(it.alarmAt) }
        if (repeat.everyMin > 0) return "$name ${repeat.label}, ilki ${formatWhen(entries.first().alarmAt)}"
        if (repeat.sky != null) return "$name ${repeat.label}, ilki ${formatWhen(entries.first().alarmAt)}"
        return "$name ${repeat.label} " + entries.map { formatClock(it.alarmAt) }.sorted().joinToString(", ")
    }

    private fun setInput(value: String) {
        withoutAlarm = false
        input.setText(value)
        input.setSelection(input.text.length)
        input.requestFocus()
    }

    private fun openSearch() {
        searchBar.show(true)
        showParts()
        search.requestFocus()
        getSystemService(InputMethodManager::class.java).showSoftInput(search, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun closeSearch() {
        hideKeyboard()
        searchBar.show(false)
        search.setText("")
        search.clearFocus()
        refresh()
    }

    private fun hideKeyboard() {
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(input.windowToken, 0)
    }

    // ---------------- Alarmı engelleyen ayarlar ----------------

    private fun refreshNotice() {
        val audio = getSystemService(AudioManager::class.java)
        val missing = Permission.missing(this).firstOrNull { it != Permission.AUTOSTART }
        val found: Triple<String, String, () -> Unit>? = when {
            NoteStore.notes.none { it.waiting } -> null
            missing != null -> Triple("İzin eksik: ${missing.title}", "${missing.missing} Düzeltmek için dokun.", ::openSetup)
            audio.getStreamVolume(AudioManager.STREAM_ALARM) == 0 -> Triple(
                "Alarm sesi kısık", "Alarm yalnızca titreşir. Sesi açmak için dokun.",
            ) { audio.adjustStreamVolume(AudioManager.STREAM_ALARM, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI) }
            else -> null
        }
        notice.show(found != null)
        if (found == null) return
        noticeTitle.text = found.first
        noticeText.text = found.second
        noticeAction = found.third
    }

    private fun openSetup() = startActivity(Intent(this, SetupActivity::class.java))

    companion object {
        /** Widget'taki artı: yazma kutusu klavyeyle açılır. */
        const val ACTION_COMPOSE = "com.yuererg.cabuknot.YAZ"

        /** Widget'taki mikrofon: konuşma penceresi açılır. */
        const val ACTION_SPEAK = "com.yuererg.cabuknot.KONUS"

        private const val SPEECH = 5

        private fun speech() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)

        /** Telefonda konuşmayı yazıya çeviren bir servis var mı? */
        fun canSpeak(context: Context): Boolean = speech().resolveActivity(context.packageManager) != null
    }
}
