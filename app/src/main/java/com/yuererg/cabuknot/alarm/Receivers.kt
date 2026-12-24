package com.yuererg.cabuknot.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import com.yuererg.cabuknot.core.Rules
import com.yuererg.cabuknot.data.NoteStore

/** Saati gelen alarm. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_FIRE) return
        // Servis başlayana kadar telefon yeniden uykuya dalmasın; süre dolunca kendiliğinden bırakılır.
        context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "CabukNot:baslat").acquire(15_000)
        try {
            context.startForegroundService(Intent(context, AlarmService::class.java).setAction(AlarmService.ACTION_RING))
        } catch (_: IllegalStateException) {
            // Kesin alarm izni yokken Android arka plandan servis başlatmaya izin vermeyebilir.
            ringWithNotification(context)
        }
    }

    companion object {
        const val ACTION_FIRE = "com.yuererg.cabuknot.CAL"

        /** Servis çalışamadığında: sesi bildirimin kendisi çalar. */
        fun ringWithNotification(context: Context) {
            val now = System.currentTimeMillis()
            val due = Rules.toRing(NoteStore.notes, now)
            Ringing.ids = emptySet()
            if (due.isNotEmpty()) {
                Notifications.fallback(context, due)
                NoteStore.change(due.mapTo(HashSet()) { it.id }) { Rules.stopped(it, now) }
            }
            Alarms.sync(context)
        }
    }
}

/** Telefon açılınca, saat değişince, uygulama güncellenince ya da alarm izni verilince alarmı yeniden kurar. */
class SystemReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action in ACTIONS || intent.action == ACTION_NEW_DAY) Alarms.sync(context)
    }

    companion object {
        /** Gece yarısı: widget'taki "yarın" yazısı "bugün" olur. */
        const val ACTION_NEW_DAY = "com.yuererg.cabuknot.YENI_GUN"

        private val ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED",
        )
    }
}
