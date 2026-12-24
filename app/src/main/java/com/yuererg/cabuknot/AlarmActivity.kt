package com.yuererg.cabuknot

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.yuererg.cabuknot.alarm.AlarmService
import com.yuererg.cabuknot.alarm.Ringing
import com.yuererg.cabuknot.core.Rules
import com.yuererg.cabuknot.core.formatClock
import com.yuererg.cabuknot.ui.MATCH
import com.yuererg.cabuknot.ui.Skin
import com.yuererg.cabuknot.ui.WRAP

/** Alarm çalarken kilit ekranının üstünde açılır; çalan bütün notları gösterir. */
class AlarmActivity : Activity() {
    private lateinit var skin: Skin
    private lateinit var clock: TextView
    private lateinit var list: LinearLayout
    private val handler = Handler(Looper.getMainLooper())
    private val onRinging: () -> Unit = { refresh() }

    private val tick = object : Runnable {
        override fun run() {
            val now = formatClock(System.currentTimeMillis())
            if (clock.text.toString() != now) clock.text = now
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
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
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(list.apply { gravity = Gravity.CENTER }, MATCH, WRAP)
        }
        val content = skin.column().apply {
            setPadding(skin.dp(24), skin.dp(32), skin.dp(24), skin.dp(24))
            addView(skin.label(14, 700, skin.primary, "Alarm").apply { gravity = Gravity.CENTER }, skin.size(MATCH, WRAP))
            addView(clock, skin.size(MATCH, WRAP))
            addView(scroll, skin.size(MATCH, 0, 1f, top = 16, bottom = 16))
            addView(skin.label(14, 700, skin.muted, "Ertele"), skin.size(WRAP, WRAP, bottom = 8))
            addView(snoozeRow(0, 1), skin.size(MATCH, WRAP))
            addView(snoozeRow(2, 3), skin.size(MATCH, WRAP, top = 8))
            addView(
                skin.row(
                    skin.button("Durdur", skin.primaryContainer, skin.onPrimaryContainer) { send(AlarmService.ACTION_STOP) }
                        .apply { layoutParams = skin.size(0, 72, 1f, right = 8) },
                    skin.button("Bitti", skin.primary, skin.onPrimary) { send(AlarmService.ACTION_DONE) }
                        .apply { layoutParams = skin.size(0, 72, 1f) },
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
        val size = if (notes.size == 1) 28 else 20
        for (note in notes) list.addView(
            skin.label(size, 800, value = note.text).apply { gravity = Gravity.CENTER },
            skin.size(MATCH, WRAP, top = 8, bottom = 8),
        )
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
