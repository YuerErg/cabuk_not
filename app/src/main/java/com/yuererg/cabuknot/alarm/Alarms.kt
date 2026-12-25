package com.yuererg.cabuknot.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.yuererg.cabuknot.MainActivity
import com.yuererg.cabuknot.core.Rules
import com.yuererg.cabuknot.data.NoteStore
import com.yuererg.cabuknot.widget.NextAlarmWidget

/**
 * Android'de her zaman tek alarm kuruludur: sıradaki. O çalınca bir sonraki kurulur.
 * Böylece silinen ya da ertelenen notlardan geriye başıboş alarm kalamaz.
 */
object Alarms {
    /** Notlar her değiştiğinde ve telefon/uygulama her başladığında çağrılır. */
    fun sync(context: Context) {
        val now = System.currentTimeMillis()
        val silent = Rules.toNotify(NoteStore.notes, now)
        if (silent.isNotEmpty()) {
            val shown = Notifications.canRemind(context)
            if (shown) Notifications.remind(context, silent)
            // Bildirimler kapalıysa kullanıcı görmemiştir; notta "kaçırıldı" yazar.
            NoteStore.change(silent.mapTo(HashSet()) { it.id }) { if (shown) Rules.stopped(it, now) else Rules.missed(it, now) }
        }
        Notifications.dropOldReminders(context)
        val late = Rules.overdue(NoteStore.notes, now, Ringing.ids)
        if (late.isNotEmpty()) {
            NoteStore.change(late.mapTo(HashSet()) { it.id }) { Rules.missed(it, now) }
            Notifications.missed(context, late)
        }
        val manager = context.getSystemService(AlarmManager::class.java)
        val fire = PendingIntent.getBroadcast(
            context, 1, Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_FIRE), FLAGS,
        )
        val next = Rules.nextAlarm(NoteStore.notes, Ringing.ids)
        NextAlarmWidget.refresh(context)
        if (next == null) {
            manager.cancel(fire)
            return
        }
        val at = maxOf(next.dueAt, now)
        try {
            val show = PendingIntent.getActivity(context, 2, Intent(context, MainActivity::class.java), FLAGS)
            manager.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), fire)
        } catch (_: SecurityException) {
            // Android 12'de kesin alarm izni kapatılmış: yaklaşık saatte çalar, ana ekranda uyarı görünür.
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fire)
        }
    }

    fun canBeExact(context: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
}
