package com.yuererg.cabuknot

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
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
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import com.yuererg.cabuknot.alarm.Alarms
import com.yuererg.cabuknot.alarm.Notifications
import com.yuererg.cabuknot.alarm.Ringing
import com.yuererg.cabuknot.core.AlarmState
import com.yuererg.cabuknot.core.Entry
import com.yuererg.cabuknot.core.EntryParser
import com.yuererg.cabuknot.core.Kind
import com.yuererg.cabuknot.core.Note
import com.yuererg.cabuknot.core.Rules
import com.yuererg.cabuknot.core.fold
import com.yuererg.cabuknot.core.formatClock
import com.yuererg.cabuknot.core.formatDay
import com.yuererg.cabuknot.core.formatWhen
import com.yuererg.cabuknot.data.NoteStore
import com.yuererg.cabuknot.ui.MATCH
import com.yuererg.cabuknot.ui.NoteAdapter
import com.yuererg.cabuknot.ui.Skin
import com.yuererg.cabuknot.ui.WRAP
import com.yuererg.cabuknot.ui.editNote
import com.yuererg.cabuknot.ui.show

class MainActivity : Activity() {
    private lateinit var skin: Skin
    private lateinit var adapter: NoteAdapter

    private lateinit var summary: View
    private lateinit var nextTitle: TextView
    private lateinit var nextClock: TextView
    private lateinit var nextText: TextView
    private lateinit var searchBar: View
    private lateinit var search: EditText
    private lateinit var input: EditText
    private lateinit var helper: View
    private lateinit var preview: TextView
    private lateinit var alarmSwitch: TextView
    private lateinit var notice: View
    private lateinit var noticeTitle: TextView
    private lateinit var noticeText: TextView
    private lateinit var empty: TextView
    private lateinit var clearDone: TextView
    private lateinit var undoBar: View
    private lateinit var undoText: TextView
    private val tabs = mutableListOf<Pair<Kind?, TextView>>()

    private val handler = Handler(Looper.getMainLooper())
    private var tab: Kind? = null
    /** Cümlede saat bulundu ama kullanıcı alarm istemedi. */
    private var withoutAlarm = false
    private var alarmFound = false
    private var keyboard = false
    private var deleted: List<Note> = emptyList()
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
        adapter = NoteAdapter(skin, ::toggle, ::open) { delete(listOf(it)) }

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

        val root = FrameLayout(this).apply {
            setBackgroundColor(skin.background)
            addView(column, FrameLayout.LayoutParams(MATCH, MATCH))
            addView(undoBar, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM).apply {
                setMargins(skin.dp(20), 0, skin.dp(20), skin.dp(16))
            })
        }
        setContentView(root)
        skin.edgeToEdge(this, root) { open ->
            if (keyboard != open) {
                keyboard = open
                // Düzen hesaplanırken görünürlük değiştirilmez, hemen sonrasına bırakılır.
                handler.post { showParts() }
            }
        }

        savedInstanceState?.let { s ->
            tab = s.getString("sekme")?.let { name -> Kind.entries.firstOrNull { it.name == name } }
            input.setText(s.getString("yazi"))
            input.setSelection(input.text.length)
            withoutAlarm = s.getBoolean("alarmsiz")
            s.getString("arama")?.let { q ->
                searchBar.show(true)
                search.setText(q)
            }
        }
        if (savedInstanceState == null) receive(intent)
        NoteStore.listeners += onStore
        Ringing.listeners += onRinging
        refresh()
        refreshPreview()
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
                if (text.isBlank()) withoutAlarm = false
                refreshPreview()
            })
            setOnEditorActionListener { _, action, event ->
                if (action == EditorInfo.IME_ACTION_DONE || event?.action == KeyEvent.ACTION_DOWN) add()
                true
            }
            setOnFocusChangeListener { _, _ -> showParts() }
        }
        val addButton = skin.iconButton(R.drawable.ic_add, "Ekle", skin.onPrimary) { add() }.apply {
            background = skin.ripple(skin.box(skin.primary, 12))
        }
        return skin.row().apply {
            background = skin.box(skin.card, 16, skin.outline)
            addView(input, skin.size(0, WRAP, 1f))
            addView(addButton, skin.size(48, 48, left = 4, right = 4))
        }
    }

    /** Yazarken görünen bölüm: cümleden ne anlaşıldığı ve hazır süreler. */
    private fun buildHelper(): View {
        preview = skin.label(14, 700, skin.primary)
        alarmSwitch = skin.textButton("Alarmsız") {
            withoutAlarm = !withoutAlarm
            refreshPreview()
        }
        val chips = skin.row().apply { setPadding(skin.dp(20), 0, skin.dp(12), 0) }
        for ((label, delay) in listOf("+10 dk" to "10 dk sonra", "+30 dk" to "30 dk sonra", "+1 saat" to "1 saat sonra")) {
            chips.addView(skin.chip(label) { setInput(EntryParser.withDelay(input.text.toString(), delay)) }, skin.size(WRAP, 40, right = 8))
        }
        chips.addView(
            skin.chip("Fikir") { if (!fold(input.text.toString()).startsWith("fikir ")) setInput("Fikir " + input.text) },
            skin.size(WRAP, 40, right = 8),
        )
        return skin.column().apply {
            addView(skin.row().apply {
                minimumHeight = skin.dp(48)
                setPadding(skin.dp(20), 0, skin.dp(8), 0)
                addView(preview, skin.size(0, WRAP, 1f))
                addView(alarmSwitch, skin.size(WRAP, 48))
            }, skin.size(MATCH, WRAP))
            addView(sideways(chips), skin.size(MATCH, WRAP))
        }
    }

    private fun buildTabs(): View {
        val row = skin.row().apply { setPadding(skin.dp(20), 0, skin.dp(12), 0) }
        for (kind in listOf(null, Kind.ALARM, Kind.TODO, Kind.IDEA)) {
            val chip = skin.chip("") {
                tab = kind
                refresh()
            }
            tabs += kind to chip
            row.addView(chip, skin.size(WRAP, 40, right = 8))
        }
        return sideways(row)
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
        val list = ListView(this).apply {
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
        return skin.row().apply {
            background = skin.box(skin.text, 16)
            setPadding(skin.dp(16), 0, skin.dp(4), 0)
            elevation = skin.dp(6).toFloat()
            isClickable = true
            addView(undoText, skin.size(0, WRAP, 1f))
            addView(skin.textButton("Geri al", skin.background) { undo() }, skin.size(WRAP, 52))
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
            ACTION_COMPOSE -> ""
            else -> null
        } ?: return
        val text = shared.toString().replace(Regex("\\s+"), " ").trim().take(2000)
        if (searchOpen) closeSearch()
        if (text.isNotEmpty()) setInput(listOf(input.text.toString().trim(), text).filter { it.isNotEmpty() }.joinToString(" "))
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
        Alarms.sync(this)
        handler.removeCallbacks(everyHalfMinute)
        everyHalfMinute.run()
        openAlarmIfRinging()
    }

    override fun onPause() {
        resumed = false
        handler.removeCallbacks(everyHalfMinute)
        super.onPause()
    }

    override fun onDestroy() {
        NoteStore.listeners -= onStore
        Ringing.listeners -= onRinging
        handler.removeCallbacksAndMessages(null)
        dialog?.dismiss()
        super.onDestroy()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("sekme", tab?.name)
        out.putString("yazi", input.text.toString())
        out.putBoolean("alarmsiz", withoutAlarm)
        if (searchOpen) out.putString("arama", search.text.toString())
    }

    @Deprecated("Android 13 öncesi için de çalışan tek geri yöntemi")
    override fun onBackPressed() {
        @Suppress("DEPRECATION")
        when {
            searchOpen -> closeSearch()
            tab != null -> { tab = null; refresh() }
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
        val entries = EntryParser().parseAll(raw)
        alarmFound = entries.first().kind == Kind.ALARM
        return if (withoutAlarm && alarmFound) listOf(Entry(Kind.TODO, raw.trim())) else entries
    }

    private fun add() {
        if (input.text.isBlank()) return
        val now = System.currentTimeMillis()
        val firstId = NoteStore.nextId()
        val added = read().mapIndexed { i, entry ->
            Note(
                firstId + i, entry.kind, entry.text, now, entry.alarmAt,
                alarm = if (entry.kind == Kind.ALARM) AlarmState.WAITING else AlarmState.NONE, repeat = entry.repeat,
            )
        }
        val first = added.first()
        // Yeni not görünmeyen bir sekmeye düşüp kaybolmuş gibi durmasın.
        if (tab != null && tab != first.kind) tab = null
        if (searchOpen) closeSearch()
        input.setText("")
        store(NoteStore.save(NoteStore.notes + added))
        if (first.waiting) {
            Toast.makeText(this, "Alarm: " + added.joinToString(", ") { formatWhen(it.alarmAt) }, Toast.LENGTH_SHORT).show()
            if (!Notifications.allowed(this)) askNotifications(fromUser = false)
        }
    }

    private fun toggle(note: Note) {
        val now = System.currentTimeMillis()
        store(NoteStore.change(setOf(note.id)) { Rules.toggled(it, now) })
    }

    private fun open(note: Note) {
        if (dialog?.isShowing == true) return
        dialog = editNote(this, skin, note) { text, alarmAt, repeat ->
            val now = System.currentTimeMillis()
            store(NoteStore.change(setOf(note.id)) { Rules.edited(it, text, alarmAt, repeat, now) })
            if (NoteStore.find(note.id)?.waiting == true && !Notifications.allowed(this)) askNotifications(fromUser = false)
        }
    }

    private fun delete(notes: List<Note>) {
        if (notes.isEmpty()) return
        val ids = notes.mapTo(HashSet()) { it.id }
        // Peş peşe silinenler birlikte geri alınabilir.
        deleted = deleted + NoteStore.notes.filter { it.id in ids }
        store(NoteStore.save(NoteStore.notes.filter { it.id !in ids }))
        undoText.text = if (deleted.size == 1) "Not silindi" else "${deleted.size} not silindi"
        undoBar.show(true)
        handler.removeCallbacks(hideUndo)
        handler.postDelayed(hideUndo, 6_000)
    }

    private fun undo() {
        val back = deleted
        handler.removeCallbacks(hideUndo)
        hideUndo.run()
        store(NoteStore.save(NoteStore.notes + back.filter { NoteStore.find(it.id) == null }))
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
        adapter.notes = Rules.visible(all, tab, query)

        for ((kind, chip) in tabs) {
            val name = when (kind) {
                null -> "Tümü"
                Kind.ALARM -> "Alarmlar"
                Kind.TODO -> "Yapılacaklar"
                Kind.IDEA -> "Fikirler"
            }
            chip.text = "$name ${all.count { kind == null || it.kind == kind }}"
            skin.paintChip(chip, kind == tab)
        }

        empty.show(adapter.isEmpty)
        empty.text = when {
            query.isNotBlank() -> "“${query.trim()}” bulunamadı."
            tab == Kind.ALARM -> "Alarm yok. Sonuna saat yazılan not alarm olur: “ilaç 21.30”"
            tab == Kind.IDEA -> "Fikir yok. “Fikir” diye başlayan not buraya gelir."
            tab == Kind.TODO -> "Yapılacak bir şey yok."
            else -> "Aklındakini yaz, gerisini uygulama ayırsın:\n\n" +
                "“mehmeti ara 15.00” alarm kurar\n“1 saat sonra fırın” alarm kurar\n" +
                "“ekmek al” yapılacaklara gider\n“fikir yeni proje” fikirlere gider"
        }
        val doneCount = all.count { it.done }
        clearDone.show(doneCount > 0 && tab == null && query.isBlank())
        clearDone.text = "Bitenleri sil ($doneCount)"

        val next = Rules.nextAlarm(all, emptySet())
        nextTitle.text = if (next == null) "Çabuk Not" else "Sıradaki alarm, ${formatDay(next.dueAt)}"
        nextClock.text = if (next == null) "Alarm yok" else formatClock(next.dueAt)
        nextText.text = next?.text.orEmpty()
        nextText.show(next != null)
        showParts()
        refreshNotice()
    }

    /** Klavye açıkken küçük ekranda listeye yer kalsın diye başlık gizlenir. */
    private fun showParts() {
        summary.show(!keyboard && !searchOpen)
        helper.show(input.text.isNotBlank() || (keyboard && input.hasFocus()))
    }

    private fun refreshPreview() {
        val entries = read()
        val entry = entries.first()
        preview.setTextColor(if (entry.hint != null) skin.amber else skin.primary)
        preview.text = when {
            input.text.isBlank() -> "Saat yazarsan alarm kurulur"
            entry.kind == Kind.ALARM -> listOfNotNull(describe(entries), entry.hint).joinToString("\n")
            entry.kind == Kind.IDEA -> "Fikirlere eklenecek"
            else -> entry.hint ?: "Yapılacaklara eklenecek"
        }
        alarmSwitch.show(alarmFound)
        alarmSwitch.text = if (withoutAlarm) "Alarm kur" else "Alarmsız"
        showParts()
    }

    /** "Alarm bugün 15:00", "Alarm her gün 09:00, 21:00" */
    private fun describe(entries: List<Entry>): String {
        val repeat = entries.first().repeat ?: return "Alarm " + entries.joinToString(", ") { formatWhen(it.alarmAt) }
        if (repeat.everyMin > 0) return "Alarm ${repeat.label}, ilki ${formatWhen(entries.first().alarmAt)}"
        return "Alarm ${repeat.label} " + entries.map { formatClock(it.alarmAt) }.sorted().joinToString(", ")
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
        val found: Triple<String, String, () -> Unit>? = when {
            NoteStore.notes.none { it.waiting } -> null
            !Notifications.allowed(this) -> Triple(
                "Bildirimler kapalı", "Alarm çalar ama durdurma ekranı açılmaz. İzin vermek için dokun.",
            ) { askNotifications(fromUser = true) }
            !Alarms.canBeExact(this) -> Triple(
                "Alarm izni kapalı", "Alarm geç çalabilir. İzin vermek için dokun.",
            ) { if (Build.VERSION.SDK_INT >= 31) openSettings(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM) }
            !Notifications.canShowFullScreen(this) -> Triple(
                "Tam ekran izni kapalı", "Telefon kilitliyken alarm ekranı açılmaz. İzin vermek için dokun.",
            ) { if (Build.VERSION.SDK_INT >= 34) openSettings(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT) }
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

    /**
     * @param fromUser Uyarıya dokunuldu: Android izin penceresini artık göstermiyorsa ayarlar açılır.
     */
    private fun askNotifications(fromUser: Boolean) {
        val permission = Manifest.permission.POST_NOTIFICATIONS
        val prefs = getSharedPreferences("izin", Context.MODE_PRIVATE)
        val canAsk = Build.VERSION.SDK_INT >= 33 && checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED &&
            (!prefs.getBoolean("soruldu", false) || shouldShowRequestPermissionRationale(permission))
        if (canAsk) {
            prefs.edit().putBoolean("soruldu", true).apply()
            requestPermissions(arrayOf(permission), 1)
        } else if (fromUser) {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            runCatching { startActivity(intent) }.onFailure { openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS) }
        }
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        refreshNotice()
    }

    private fun openSettings(action: String) {
        val uri = Uri.fromParts("package", packageName, null)
        runCatching { startActivity(Intent(action, uri)) }.onFailure {
            runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri)) }
        }
    }

    companion object {
        /** Widget'taki artı: yazma kutusu klavyeyle açılır. */
        const val ACTION_COMPOSE = "com.yuererg.cabuknot.YAZ"
    }
}
