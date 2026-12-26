package com.yuererg.cabuknot.alarm

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.Log
import com.yuererg.cabuknot.R
import com.yuererg.cabuknot.core.Chain
import com.yuererg.cabuknot.core.Note
import com.yuererg.cabuknot.core.Rules
import com.yuererg.cabuknot.data.NoteStore

/** Alarm çalarken açık kalan servis: ses, titreşim ve bildirim buradadır. */
class AlarmService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var volume = 0f
    private var lastStart = 0

    /** Ses kısık başlar, dokuz saniyede tam açılır. Telefonun ses ayarına dokunulmaz. */
    private val louder = object : Runnable {
        override fun run() {
            val inCall = getSystemService(AudioManager::class.java).mode.let {
                it == AudioManager.MODE_IN_CALL || it == AudioManager.MODE_IN_COMMUNICATION
            }
            volume = (volume + 0.1f).coerceAtMost(1f)
            val v = if (inCall) 0.1f else volume
            player?.setVolume(v, v)
            handler.postDelayed(this, 1000)
        }
    }

    private val giveUp = Runnable {
        val missed = Ringing.notes
        val now = System.currentTimeMillis()
        finish { Rules.missed(it, now) }
        Notifications.missed(this, missed)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStart = startId
        val now = System.currentTimeMillis()
        when (intent?.action) {
            ACTION_STOP -> finish { Rules.stopped(it, now) }
            ACTION_DONE -> finish { Rules.finished(it, now) }
            ACTION_RESTART -> finish { if (it.steps.isEmpty()) it else Chain.restarted(it, now) }
            ACTION_SNOOZE -> {
                val until = maxOf(intent.getLongExtra(EXTRA_UNTIL, 0), now + Rules.SNOOZE_MS)
                finish { Rules.snoozed(it, until, now) }
            }
            else -> ring()
        }
        // Çalarken sistem servisi kapatırsa yeniden başlatsın.
        return if (Ringing.ids.isEmpty()) START_NOT_STICKY else START_STICKY
    }

    private fun ring() {
        val due = Rules.toRing(NoteStore.notes, System.currentTimeMillis()).map { it.id }
        val fresh = due.any { it !in Ringing.ids }
        val all = Ringing.ids + due
        // Android, başlatılan servisin her durumda bildirim göstermesini ister; boşsa hemen kapanır.
        if (!goForeground(NoteStore.notes.filter { it.id in all })) {
            silence()
            AlarmReceiver.ringWithNotification(this)
            stopSelf(lastStart)
            return
        }
        if (all.isEmpty()) {
            finish { it }
            return
        }
        Ringing.ids = all
        Alarms.sync(this)
        if (!fresh && player != null) return
        holdAwake()
        startSound()
        startVibration()
        handler.removeCallbacks(giveUp)
        handler.postDelayed(giveUp, Rules.RING_LIMIT_MS)
    }

    private fun goForeground(notes: List<Note>): Boolean = try {
        val notification = Notifications.ringing(this, notes)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(Notifications.RINGING_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(Notifications.RINGING_ID, notification)
        }
        true
    } catch (e: RuntimeException) {
        Log.e(TAG, "Alarm servisi öne alınamadı", e)
        false
    }

    /** Çalan bütün alarmları [result] ile sonuçlandırıp servisi kapatır. */
    private fun finish(result: (Note) -> Note) {
        silence()
        val ids = Ringing.ids
        if (ids.isNotEmpty()) NoteStore.change(ids, result)
        Ringing.ids = emptySet()
        Alarms.sync(this)
        stopForeground(STOP_FOREGROUND_REMOVE)
        // Bu sırada yeni bir alarm geldiyse lastStart eskidir ve servis açık kalır.
        stopSelf(lastStart)
    }

    private fun startSound() {
        if (player != null) return
        val sources = listOf(
            Settings.System.DEFAULT_ALARM_ALERT_URI,
            Uri.parse("android.resource://$packageName/${R.raw.alarm_bell}"),
        )
        for (uri in sources) {
            val p = MediaPlayer()
            try {
                p.setAudioAttributes(ALARM_AUDIO)
                p.setDataSource(this, uri)
                p.isLooping = true
                p.setVolume(0.1f, 0.1f)
                p.prepare()
                p.start()
                player = p
                break
            } catch (e: Exception) {
                // Kullanıcının alarm sesi "yok" ya da silinmiş olabilir: uygulamanın kendi zili denenir.
                Log.w(TAG, "Ses açılamadı: $uri", e)
                p.release()
            }
        }
        volume = 0f
        handler.removeCallbacks(louder)
        handler.post(louder)
    }

    private fun startVibration() {
        if (vibrator != null) return
        val v = if (Build.VERSION.SDK_INT >= 31) {
            getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(VIBRATOR_SERVICE) as Vibrator
        }
        val effect = VibrationEffect.createWaveform(longArrayOf(0, 600, 500), 0)
        if (Build.VERSION.SDK_INT >= 33) {
            v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            v.vibrate(effect, ALARM_AUDIO)
        }
        vibrator = v
    }

    private fun holdAwake() {
        val lock = wakeLock ?: getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "CabukNot:caliyor")
            .apply { setReferenceCounted(false) }.also { wakeLock = it }
        lock.acquire(Rules.RING_LIMIT_MS + 30_000)
    }

    private fun silence() {
        handler.removeCallbacksAndMessages(null)
        player?.release()
        player = null
        vibrator?.cancel()
        vibrator = null
        wakeLock?.let { if (it.isHeld) it.release() }
    }

    override fun onDestroy() {
        silence()
        Ringing.ids = emptySet()
        super.onDestroy()
    }

    companion object {
        const val ACTION_RING = "com.yuererg.cabuknot.BASLAT"
        const val ACTION_STOP = "com.yuererg.cabuknot.DURDUR"
        const val ACTION_DONE = "com.yuererg.cabuknot.BITTI"

        /** Zincirde "Şimdi attım": önceki iş yeni bitti, çalan adımın süresi baştan başlar. */
        const val ACTION_RESTART = "com.yuererg.cabuknot.BASTAN"

        /** Ertelenen an; verilmezse 5 dakika sonrası. */
        const val EXTRA_UNTIL = "ne_zaman"
        const val ACTION_SNOOZE = "com.yuererg.cabuknot.ERTELE"
        private const val TAG = "AlarmService"
        private val ALARM_AUDIO: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }
}
