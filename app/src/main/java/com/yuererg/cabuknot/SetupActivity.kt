package com.yuererg.cabuknot

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.app.TimePickerDialog
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.yuererg.cabuknot.alarm.Alarms
import com.yuererg.cabuknot.alarm.Permission
import com.yuererg.cabuknot.core.Moment
import com.yuererg.cabuknot.core.Moments
import com.yuererg.cabuknot.core.MyDay
import com.yuererg.cabuknot.core.Quiet
import com.yuererg.cabuknot.data.NoteStore
import com.yuererg.cabuknot.widget.NextAlarmWidget
import com.yuererg.cabuknot.ui.Look
import com.yuererg.cabuknot.ui.MATCH
import com.yuererg.cabuknot.ui.Skin
import com.yuererg.cabuknot.ui.WRAP
import com.yuererg.cabuknot.ui.show

/** İlk açılışta ve ana ekrandaki ayar düğmesinden: alarm izinleri, tema, gece sessizliği ve Günüm. */
class SetupActivity : Activity() {
    private lateinit var skin: Skin
    private lateinit var list: LinearLayout
    private lateinit var next: TextView
    private lateinit var later: View
    private lateinit var quietSwitch: Switch
    private lateinit var quietTimes: View
    private lateinit var quietFrom: TextView
    private lateinit var quietTo: TextView
    private lateinit var dayList: LinearLayout
    private var dialog: Dialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(Look.current(this).style)
        super.onCreate(savedInstanceState)
        Permission.prefs(this).edit().putBoolean("kurulum", true).apply()
        skin = Skin(this)
        list = skin.column()
        dayList = skin.column()
        val missingAtStart = Permission.missing(this).any { it != Permission.AUTOSTART }
        next = skin.button("", skin.primary, skin.onPrimary) { proceed() }
        val content = skin.column().apply {
            setPadding(skin.dp(20), skin.dp(28), skin.dp(20), skin.dp(12))
            val permissions = skin.column().apply {
                addView(skin.label(if (missingAtStart) 26 else 20, 800, value = if (missingAtStart) "Alarm hep zamanında çalsın" else "Alarm izinleri"), skin.size(MATCH, WRAP))
                addView(
                    skin.label(15, 500, skin.muted, "Telefonlar pil için uygulamaları uyutur. Aşağıdakilere bir kez izin vermen yeterli."),
                    skin.size(MATCH, WRAP, top = 6, bottom = 14),
                )
                addView(list, skin.size(MATCH, WRAP))
            }
            // İzinler tamamsa ekran ayarlar için açılmıştır; izin listesi en alta iner.
            if (missingAtStart) addView(permissions, skin.size(MATCH, WRAP, bottom = 20))
            else addView(skin.label(26, 800, value = "Ayarlar"), skin.size(MATCH, WRAP, bottom = 14))
            addView(buildThemes(), skin.size(MATCH, WRAP))
            addView(buildQuiet(), skin.size(MATCH, WRAP, top = 14))
            addView(card("Günüm", "Saat yazmadığında bu vakitler kullanılır: “akşam süt al”, “uyanınca su iç”.", dayList), skin.size(MATCH, WRAP, top = 14))
            if (!missingAtStart) addView(permissions, skin.size(MATCH, WRAP, top = 24))
        }
        val root = skin.column().apply {
            setBackgroundColor(skin.background)
            addView(ScrollView(context).apply { id = android.R.id.list; addView(content) }, skin.size(MATCH, 0, 1f))
            addView(next, skin.size(MATCH, WRAP, left = 20, top = 8, right = 20))
            later = skin.textButton("Geç", skin.muted) { finish() }
            addView(later, skin.size(MATCH, 48, bottom = 8))
        }
        setContentView(root)
        skin.edgeToEdge(this, root)
    }

    /** Her tema kendi renkleriyle küçük bir örnek olarak durur; dokununca bütün uygulama ona geçer. */
    private fun buildThemes(): View {
        val tiles = skin.row()
        for ((i, look) in Look.entries.withIndex()) {
            val c = skin.sample(look)
            val on = look == skin.look
            fun bar(color: Int, width: Int) = View(this).apply { background = skin.box(skin.solid(color), 3); layoutParams = skin.size(width, 5, bottom = 4) }
            val sample = skin.column().apply {
                background = skin.box(skin.solid(c.background), 14).apply { setStroke(skin.dp(if (on) 3 else 1), if (on) skin.link else skin.rim) }
                setPadding(skin.dp(9), skin.dp(10), skin.dp(9), skin.dp(9))
                addView(skin.column(bar(c.text, 30), bar(c.link, 20)).apply {
                    background = skin.box(skin.solid(c.card), 6, skin.solid(c.outline))
                    setPadding(skin.dp(6), skin.dp(7), skin.dp(6), skin.dp(3))
                }, skin.size(MATCH, WRAP))
                addView(skin.row().apply {
                    for (color in listOf(c.vivid, c.accent, c.amberContainer)) addView(View(context).apply { background = skin.circle(skin.solid(color)) }, skin.size(12, 12, right = 4))
                }, skin.size(MATCH, WRAP, top = 8))
            }
            tiles.addView(skin.column().apply {
                background = skin.ripple(null, 14)
                addView(sample, skin.size(MATCH, WRAP))
                addView(skin.label(12, if (on) 800 else 600, if (on) skin.text else skin.muted, look.label).apply {
                    gravity = android.view.Gravity.CENTER
                    maxLines = 1
                    setAutoSizeTextTypeUniformWithConfiguration(8, 12, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
                }, skin.size(MATCH, 24, top = 4))
                isSelected = on
                contentDescription = "Tema: ${look.label}" + if (on) ", seçili" else ""
                setOnClickListener { choose(look) }
            }, skin.size(0, WRAP, 1f, right = if (i < Look.entries.size - 1) 8 else 0))
        }
        return skin.column().apply {
            background = skin.box(skin.card, 16)
            setPadding(skin.dp(16), skin.dp(14), skin.dp(16), skin.dp(12))
            addView(skin.label(16, 700, value = "Tema"), skin.size(MATCH, WRAP))
            addView(skin.label(13, 500, skin.muted, "Koyu hali telefonun koyu moduyla açılır."), skin.size(MATCH, WRAP, top = 2, bottom = 12))
            addView(tiles, skin.size(MATCH, WRAP))
        }
    }

    private fun choose(look: Look) {
        if (look == skin.look) return
        Look.choose(this, look)
        // Uygulama açılırken görünen boş pencere de yeni temanın renginde olsun.
        if (Build.VERSION.SDK_INT >= 31) splashScreen.setSplashScreenTheme(look.style)
        NextAlarmWidget.refresh(this)
        recreate()
    }

    private fun buildQuiet(): View {
        val detail = skin.label(13, 500, skin.muted, "4 saatten sık tekrarlar bu saatlerde çalmaz. Kendi yazdığın saatler ve ilaç gibi seyrek tekrarlar etkilenmez.")
        val (row, toggle) = skin.switchRow("Gece sessizliği", detail) { setQuiet(Quiet.current.copy(on = it)) }
        quietSwitch = toggle
        quietFrom = skin.chip("") { pick(Quiet.current.from) { setQuiet(Quiet.current.copy(from = it)) } }
        quietTo = skin.chip("") { pick(Quiet.current.to) { setQuiet(Quiet.current.copy(to = it)) } }
        quietTimes = skin.row(quietFrom, quietTo).apply {
            quietFrom.layoutParams = skin.size(0, 44, 1f, right = 8)
            quietTo.layoutParams = skin.size(0, 44, 1f)
        }
        return skin.column().apply {
            background = skin.box(skin.card, 16)
            setPadding(skin.dp(16), skin.dp(10), skin.dp(16), skin.dp(14))
            addView(row, skin.size(MATCH, WRAP))
            addView(quietTimes, skin.size(MATCH, WRAP, top = 10))
        }
    }

    private fun card(title: String, detail: String, content: View) = skin.column().apply {
        background = skin.box(skin.card, 16)
        setPadding(skin.dp(16), skin.dp(14), skin.dp(8), skin.dp(10))
        addView(skin.label(16, 700, value = title), skin.size(MATCH, WRAP, right = 8))
        addView(skin.label(13, 500, skin.muted, detail), skin.size(MATCH, WRAP, top = 2, right = 8, bottom = 6))
        addView(content, skin.size(MATCH, WRAP))
    }

    /** Solda ad ve açıklama, sağda değer; bütün satıra dokunulur. */
    private fun line(name: String, detail: String?, value: String, onClick: () -> Unit) = skin.row().apply {
        background = skin.ripple(null, 12)
        minimumHeight = skin.dp(48)
        setPadding(0, skin.dp(6), skin.dp(8), skin.dp(6))
        val texts = skin.column(skin.label(15, 600, value = name))
        if (detail != null) texts.addView(skin.label(12, 500, skin.muted, detail))
        addView(texts, skin.size(0, WRAP, 1f, right = 12))
        addView(skin.label(15, 700, skin.link, value), skin.size(WRAP, WRAP))
        contentDescription = listOfNotNull(name, value, detail).joinToString(", ")
        setOnClickListener { onClick() }
    }

    private fun showDay() {
        val day = MyDay.current
        dayList.removeAllViews()
        for (p in MyDay.PARTS) dayList.addView(
            line(p.label, null, Quiet.text(day.minute(p.key))) { pick(day.minute(p.key)) { setDay(MyDay.current.copy(parts = MyDay.current.parts + (p.key to it))) } },
            skin.size(MATCH, WRAP),
        )
        for ((i, m) in day.own.withIndex()) dayList.addView(
            line(m.name, "Şunları da anlar: " + (m.words + Moments.examples(m)).take(4).joinToString(", "), Quiet.text(m.minute)) { editMoment(i) },
            skin.size(MATCH, WRAP),
        )
        dayList.addView(skin.textButton("+ Vakit ekle") { editMoment(null) }, skin.size(WRAP, 48))
    }

    private fun input(hint: String, value: String) = EditText(this).apply {
        skin.style(this, 16, 500, skin.text)
        this.hint = hint
        setHintTextColor(skin.muted)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        background = skin.box(skin.background, 14)
        setPadding(skin.dp(14), skin.dp(12), skin.dp(14), skin.dp(12))
        setText(value)
        setSelection(value.length)
    }

    /** Vakit ekler ya da değiştirir. @param index Yeni vakitte null. */
    private fun editMoment(index: Int?) {
        val old = index?.let { MyDay.current.own.getOrNull(it) }
        var minute = old?.minute ?: (8 * 60 + 30)
        val name = input("Adı: uyanış, spor, okul çıkışı", old?.name.orEmpty())
        val words = input("Başka sözler, virgülle (isteğe bağlı)", old?.words.orEmpty().joinToString(", "))
        lateinit var clock: TextView
        clock = skin.chip("Saat ${Quiet.text(minute)}") { pick(minute) { minute = it; clock.text = "Saat ${Quiet.text(it)}" } }
        val problem = skin.label(13, 600, skin.error).apply { show(false) }
        val content = skin.column().apply {
            setPadding(skin.dp(24), skin.dp(12), skin.dp(24), 0)
            addView(name, skin.size(MATCH, WRAP))
            addView(clock, skin.size(WRAP, 44, top = 12))
            addView(words, skin.size(MATCH, WRAP, top = 12))
            addView(problem, skin.size(MATCH, WRAP, top = 8))
        }
        val window = AlertDialog.Builder(this).setTitle(if (old == null) "Vakit ekle" else "Vakti değiştir").setView(content)
            .setPositiveButton("Kaydet", null).setNegativeButton("Vazgeç", null)
            .apply { if (index != null) setNeutralButton("Sil") { _, _ -> setDay(MyDay.current.copy(own = MyDay.current.own.filterIndexed { i, _ -> i != index })) } }
            .create()
        dialog = window
        window.show()
        // Düğme burada bağlanır; böylece hatalı girişte pencere kapanmaz.
        window.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val text = name.text.toString().trim()
            val same = MyDay.current.own.withIndex().any { (i, m) -> i != index && Moments.plain(m.name) == Moments.plain(text) }
            val part = MyDay.PARTS.any { Moments.plain(it.label) == Moments.plain(text) }
            val error = when {
                Moments.plain(text).length < 2 -> "Bir ad yaz"
                same || part -> "Bu adda bir vakit zaten var"
                else -> null
            }
            if (error != null) {
                problem.text = error
                problem.show(true)
                return@setOnClickListener
            }
            val new = Moment(text, minute, words.text.split(',').map { it.trim() }.filter { it.isNotEmpty() })
            val own = MyDay.current.own
            setDay(MyDay.current.copy(own = if (index == null) own + new else own.mapIndexed { i, m -> if (i == index) new else m }))
            window.dismiss()
        }
    }

    private fun setDay(day: MyDay) {
        if (!NoteStore.setDay(day)) Toast.makeText(this, "Kaydedilemedi. Telefonda boş yer kalmamış olabilir.", Toast.LENGTH_LONG).show()
        Alarms.sync(this)
        refresh()
    }

    override fun onDestroy() {
        dialog?.dismiss()
        super.onDestroy()
    }

    private fun pick(minute: Int, onPick: (Int) -> Unit) =
        TimePickerDialog(this, { _, h, m -> onPick(h * 60 + m) }, minute / 60, minute % 60, true).show()

    private fun setQuiet(quiet: Quiet) {
        if (quiet.from == quiet.to) {
            Toast.makeText(this, "Başlangıç ve bitiş aynı olamaz", Toast.LENGTH_SHORT).show()
        } else {
            if (!NoteStore.setQuiet(quiet)) Toast.makeText(this, "Kaydedilemedi. Telefonda boş yer kalmamış olabilir.", Toast.LENGTH_LONG).show()
            Alarms.sync(this)
        }
        refresh()
    }

    /** Ayarlardan her dönüşte durumlar yeniden okunur. */
    override fun onResume() {
        super.onResume()
        refresh()
        Alarms.sync(this)
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        refresh()
    }

    private fun proceed() {
        val first = Permission.missing(this).firstOrNull()
        if (first == null) finish() else {
            first.ask(this)
            refresh()
        }
    }

    private fun refresh() {
        list.removeAllViews()
        for (p in Permission.entries.filter { it.exists() }) list.addView(row(p), skin.size(MATCH, WRAP, bottom = 10))
        val missing = Permission.missing(this)
        showDay()
        val quiet = Quiet.current
        quietSwitch.isChecked = quiet.on
        quietTimes.show(quiet.on)
        quietFrom.text = "Başlangıç ${Quiet.text(quiet.from)}"
        quietTo.text = "Bitiş ${Quiet.text(quiet.to)}"
        next.text = missing.firstOrNull()?.let { "${it.title}: izin ver" } ?: "Tamam"
        later.show(missing.isNotEmpty())
    }

    private fun row(p: Permission): LinearLayout {
        val done = p.granted(this)
        return skin.row().apply {
            background = skin.ripple(skin.box(skin.card, 16))
            setPadding(skin.dp(16), skin.dp(14), skin.dp(16), skin.dp(14))
            val mark = skin.icon(if (done) R.drawable.ic_done else R.drawable.ic_warning, if (done) skin.onAccent else skin.amber)
            if (done) mark.background = skin.circle(skin.accent)
            addView(mark, skin.size(26, 26, right = 14))
            addView(
                skin.column(skin.label(16, 700, value = p.title), skin.label(13, 500, skin.muted, p.reason)),
                skin.size(0, WRAP, 1f),
            )
            contentDescription = "${p.title}. ${p.reason} ${if (done) "Tamam" else "İzin vermek için dokun"}"
            // Otomatik başlatmanın gerçek durumu okunamadığı için o satır hep yeniden açılabilir.
            if (!done || p == Permission.AUTOSTART) setOnClickListener {
                p.ask(this@SetupActivity)
                refresh()
            }
        }
    }
}
