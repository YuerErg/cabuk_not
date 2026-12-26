package com.yuererg.cabuknot

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.TextUtils
import android.text.style.AbsoluteSizeSpan
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.yuererg.cabuknot.alarm.AlarmService
import com.yuererg.cabuknot.alarm.Ringing
import com.yuererg.cabuknot.core.Chain
import com.yuererg.cabuknot.core.Note
import com.yuererg.cabuknot.core.Rules
import com.yuererg.cabuknot.core.Say
import com.yuererg.cabuknot.core.capitalizeTr
import com.yuererg.cabuknot.core.formatClock
import com.yuererg.cabuknot.core.title
import com.yuererg.cabuknot.ui.Look
import com.yuererg.cabuknot.ui.MATCH
import com.yuererg.cabuknot.ui.Skin
import com.yuererg.cabuknot.ui.WRAP
import com.yuererg.cabuknot.ui.show

/** Alarm çalarken kilit ekranının üstünde açılır; çalan bütün notları gösterir. */
class AlarmActivity : Activity() {
    private lateinit var skin: Skin
    private lateinit var clock: TextView
    private lateinit var list: LinearLayout
    private lateinit var heading: TextView
    private lateinit var done: TextView
    private lateinit var lateBox: View
    private lateinit var lateText: TextView
    private lateinit var restart: TextView
    private val handler = Handler(Looper.getMainLooper())
    private val onRinging: () -> Unit = { refresh() }

    private val tick = object : Runnable {
        override fun run() {
            val now = formatClock(System.currentTimeMillis())
            if (clock.text.toString() != now) {
                clock.text = now
                refreshTimes()
            }
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(Look.current(this).style)
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        skin = Skin(this)
        clock = skin.label(64, 800).apply { gravity = Gravity.CENTER }
        list = skin.column()
        heading = skin.label(14, 700, skin.link, "Alarm").apply { gravity = Gravity.CENTER }
        done = skin.button("Bitti", skin.primary, skin.onPrimary) { send(AlarmService.ACTION_DONE) }.apply {
            setSingleLine(false)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        lateText = skin.label(14, 700, skin.onAmber)
        restart = skin.button("", skin.card, skin.text) { send(AlarmService.ACTION_RESTART) }
        lateBox = skin.column().apply {
            background = skin.box(skin.amberContainer, 18)
            setPadding(skin.dp(16), skin.dp(14), skin.dp(16), skin.dp(16))
            addView(lateText, skin.size(MATCH, WRAP, bottom = 12))
            addView(restart, skin.size(MATCH, WRAP))
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            // Uyarı kutusu da kayan bölümdedir; küçük ekranda düğmeleri aşağı itmez.
            addView(skin.column().apply {
                gravity = Gravity.CENTER
                addView(list.apply { gravity = Gravity.CENTER }, skin.size(MATCH, WRAP))
                addView(lateBox, skin.size(MATCH, WRAP, top = 20))
            }, MATCH, WRAP)
        }
        val content = skin.column().apply {
            setPadding(skin.dp(24), skin.dp(32), skin.dp(24), skin.dp(24))
            addView(heading, skin.size(MATCH, WRAP))
            addView(clock, skin.size(MATCH, WRAP))
            addView(scroll, skin.size(MATCH, 0, 1f, top = 16, bottom = 16))
            addView(skin.label(14, 700, skin.muted, "Ertele"), skin.size(WRAP, WRAP, bottom = 8))
            addView(snoozeRow(0, 1), skin.size(MATCH, WRAP))
            addView(snoozeRow(2, 3), skin.size(MATCH, WRAP, top = 8))
            addView(
                skin.row(
                    skin.button("Durdur", skin.primaryContainer, skin.onPrimaryContainer) { send(AlarmService.ACTION_STOP) }
                        .apply { layoutParams = skin.size(0, MATCH, 1f, right = 8) },
                    done.apply { minHeight = skin.dp(72); layoutParams = skin.size(0, WRAP, 1f) },
                ),
                skin.size(MATCH, WRAP, top = 20),
            )
        }
        val root = skin.column().apply {
            setBackgroundColor(skin.background)
            addView(content, MATCH, MATCH)
        }
        setContentView(root)
        skin.edgeToEdge(this, root)
        Ringing.listeners += onRinging
        refresh()
    }

    override fun onStart() {
        super.onStart()
        handler.post(tick)
    }

    override fun onStop() {
        handler.removeCallbacks(tick)
        super.onStop()
    }

    override fun onDestroy() {
        Ringing.listeners -= onRinging
        super.onDestroy()
    }

    private fun refresh() {
        val notes = Ringing.notes
        // Bildirimden susturulduysa ya da ekran geç açıldıysa gösterecek bir şey kalmamıştır.
        if (notes.isEmpty()) {
            if (!isFinishing) finishAndRemoveTask()
            return
        }
        list.removeAllViews()
        refreshTimes()
        val chain = notes.singleOrNull()?.takeIf { it.steps.isNotEmpty() }
        if (chain != null) return showStep(chain)
        val size = if (notes.size == 1) 28 else 20
        for (note in notes) list.addView(
            skin.label(size, 800, value = note.title).apply { gravity = Gravity.CENTER },
            skin.size(MATCH, WRAP, top = 8, bottom = 8),
        )
    }

    /** Zincirde önceki adım, büyük yazıyla çalan adım ve altında sıradaki. */
    private fun showStep(note: Note) {
        val k = Chain.due(note)
        if (k > 0) {
            // İşaretlenmemiş adımın yanında tik olmaz.
            val tick = if (k == note.step) getDrawable(R.drawable.ic_done)!!.mutate().apply { setTint(skin.accent); setBounds(0, 0, skin.dp(18), skin.dp(18)) } else null
            list.addView(skin.label(16, 500, skin.muted, note.steps[k - 1].text.capitalizeTr()).apply {
                gravity = Gravity.CENTER
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                compoundDrawablePadding = skin.dp(8)
                setCompoundDrawables(tick, null, null, null)
            }, skin.size(WRAP, WRAP, bottom = 10))
        }
        list.addView(skin.label(34, 800, value = note.steps[k].text.capitalizeTr()).apply { gravity = Gravity.CENTER }, skin.size(MATCH, WRAP))
        list.addView(skin.label(16, 500, skin.muted, Chain.following(note)).apply { gravity = Gravity.CENTER }, skin.size(MATCH, WRAP, top = 10))
    }

    /** Ekran açık kaldıkça "şimdi başlarsa kaçta çalar" yazıları ilerler. */
    private fun refreshTimes() {
        val now = System.currentTimeMillis()
        val chain = Ringing.notes.singleOrNull()?.takeIf { it.steps.isNotEmpty() }
        val next = chain?.let { Chain.after(it, now) }
        done.text = if (next == null) (if (Ringing.notes.all { it.page }) "Tamam" else "Bitti") else SpannableStringBuilder("Bitti\n").append(next).apply { setSpan(AbsoluteSizeSpan(13, true), 5, length, 0) }
        heading.text = if (chain == null) "Alarm" else "Alarm, adım ${Chain.due(chain) + 1}/${chain.steps.size}"
        lateBox.show(chain != null && Chain.late(chain))
        if (chain == null || !Chain.late(chain)) return
        val k = Chain.due(chain)
        val before = chain.steps[k - 1].text
        lateText.text = "“${before.capitalizeTr()}” bitti diye işaretlenmedi. Geç başladıysan süreyi şimdi başlat."
        restart.text = "Şimdi ${Say.did(before) ?: "bitirdim"}, ${Say.at(formatClock(now + chain.steps[k].wait * 60_000))} çal"
    }

    private fun snoozeRow(first: Int, second: Int): LinearLayout = skin.row().apply {
        for (i in listOf(first, second)) {
            val label = Rules.snoozeOptions(System.currentTimeMillis())[i].first
            val button = skin.button(label, skin.raised, skin.text) {
                // Süre, ekran açıldığında değil dokunulduğunda başlar.
                send(AlarmService.ACTION_SNOOZE, Rules.snoozeOptions(System.currentTimeMillis())[i].second)
            }
            addView(button, skin.size(0, 56, 1f, right = if (i == first) 8 else 0))
        }
    }

    private fun send(action: String, until: Long = 0) {
        startService(Intent(this, AlarmService::class.java).setAction(action).putExtra(AlarmService.EXTRA_UNTIL, until))
    }
}
