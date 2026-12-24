package com.yuererg.cabuknot

import android.app.Activity
import android.app.TimePickerDialog
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.yuererg.cabuknot.alarm.Alarms
import com.yuererg.cabuknot.alarm.Permission
import com.yuererg.cabuknot.core.Quiet
import com.yuererg.cabuknot.data.NoteStore
import com.yuererg.cabuknot.ui.MATCH
import com.yuererg.cabuknot.ui.Skin
import com.yuererg.cabuknot.ui.WRAP
import com.yuererg.cabuknot.ui.show

/** İlk açılışta ve ana ekrandaki ayar düğmesinden: alarm izinleri ve gece sessizliği. */
class SetupActivity : Activity() {
    private lateinit var skin: Skin
    private lateinit var list: LinearLayout
    private lateinit var next: TextView
    private lateinit var later: View
    private lateinit var quietSwitch: Switch
    private lateinit var quietTimes: View
    private lateinit var quietFrom: TextView
    private lateinit var quietTo: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Permission.prefs(this).edit().putBoolean("kurulum", true).apply()
        skin = Skin(this)
        list = skin.column()
        next = skin.button("", skin.primary, skin.onPrimary) { proceed() }
        val content = skin.column().apply {
            setPadding(skin.dp(20), skin.dp(28), skin.dp(20), skin.dp(12))
            addView(skin.label(26, 800, value = "Alarm hep zamanında çalsın"), skin.size(MATCH, WRAP))
            addView(
                skin.label(16, 500, skin.muted, "Telefonlar pil için uygulamaları uyutur. Aşağıdakilere bir kez izin vermen yeterli."),
                skin.size(MATCH, WRAP, top = 8, bottom = 16),
            )
            addView(list, skin.size(MATCH, WRAP))
            addView(buildQuiet(), skin.size(MATCH, WRAP, top = 14))
        }
        val root = skin.column().apply {
            setBackgroundColor(skin.background)
            addView(ScrollView(context).apply { addView(content) }, skin.size(MATCH, 0, 1f))
            addView(next, skin.size(MATCH, WRAP, left = 20, top = 8, right = 20))
            later = skin.textButton("Geç", skin.muted) { finish() }
            addView(later, skin.size(MATCH, 48, bottom = 8))
        }
        setContentView(root)
        skin.edgeToEdge(this, root)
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
            val mark = skin.icon(if (done) R.drawable.ic_done else R.drawable.ic_warning, if (done) skin.onPrimary else skin.amber)
            if (done) mark.background = skin.circle(skin.primary)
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
