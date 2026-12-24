package com.yuererg.cabuknot

import android.app.Activity
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.yuererg.cabuknot.alarm.Alarms
import com.yuererg.cabuknot.alarm.Permission
import com.yuererg.cabuknot.ui.MATCH
import com.yuererg.cabuknot.ui.Skin
import com.yuererg.cabuknot.ui.WRAP

/** İlk açılışta ve ana ekrandaki ayar düğmesinden: alarmın ihtiyaç duyduğu izinler tek listede. */
class SetupActivity : Activity() {
    private lateinit var skin: Skin
    private lateinit var list: LinearLayout
    private lateinit var next: TextView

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
        }
        val root = skin.column().apply {
            setBackgroundColor(skin.background)
            addView(ScrollView(context).apply { addView(content) }, skin.size(MATCH, 0, 1f))
            addView(next, skin.size(MATCH, WRAP, left = 20, top = 8, right = 20))
            addView(skin.textButton("Geç", skin.muted) { finish() }, skin.size(MATCH, 48, bottom = 8))
        }
        setContentView(root)
        skin.edgeToEdge(this, root)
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
        next.text = missing.firstOrNull()?.let { "${it.title}: izin ver" } ?: "Tamam"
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
