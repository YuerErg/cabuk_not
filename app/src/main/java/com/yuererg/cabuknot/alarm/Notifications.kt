package com.yuererg.cabuknot.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.os.Build
import android.provider.Settings
import com.yuererg.cabuknot.AlarmActivity
import com.yuererg.cabuknot.MainActivity
import com.yuererg.cabuknot.R
import com.yuererg.cabuknot.core.Note
import com.yuererg.cabuknot.core.formatWhen

object Notifications {
    const val RINGING_ID = 1
    private const val FALLBACK_ID = 2
    private const val MISSED_ID = 3

    private const val ALARM = "alarm"
    private const val FALLBACK = "alarm_yedek"
    private const val MISSED = "kacirilan"

    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)

    fun createChannels(context: Context) {
        val alarm = NotificationChannel(ALARM, "Çalan alarm", NotificationManager.IMPORTANCE_HIGH).apply {
            // Ses ve titreşimi AlarmService yönetir.
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        val fallback = NotificationChannel(FALLBACK, "Alarm (izin eksikken)", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(
                Settings.System.DEFAULT_ALARM_ALERT_URI,
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
            )
            enableVibration(true)
        }
        val missed = NotificationChannel(MISSED, "Kaçırılan alarmlar", NotificationManager.IMPORTANCE_DEFAULT)
        manager(context).createNotificationChannels(listOf(alarm, fallback, missed))
    }

    /** Bildirimler ya da yalnızca alarm kanalı kapatılmışsa alarm ekranı açılamaz. */
    fun allowed(context: Context): Boolean {
        val m = manager(context)
        return m.areNotificationsEnabled() &&
            m.getNotificationChannel(ALARM)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun canShowFullScreen(context: Context): Boolean =
        Build.VERSION.SDK_INT < 34 || manager(context).canUseFullScreenIntent()

    fun ringing(context: Context, notes: List<Note>): Notification {
        val open = PendingIntent.getActivity(
            context, 3, Intent(context, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), Alarms.FLAGS,
        )
        val title = if (notes.size > 1) "${notes.size} hatırlatma" else notes.firstOrNull()?.text ?: "Alarm"
        val body = if (notes.size > 1) notes.joinToString("\n") { it.text } else "Alarm çalıyor"
        return Notification.Builder(context, ALARM)
            .setSmallIcon(R.drawable.ic_alarm)
            .setColor(context.getColor(R.color.brand))
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setContentIntent(open)
            .setFullScreenIntent(open, true)
            .addAction(action(context, R.drawable.ic_snooze, "5 dk ertele", AlarmService.ACTION_SNOOZE, 4))
            .addAction(action(context, R.drawable.ic_close, "Durdur", AlarmService.ACTION_STOP, 5))
            .addAction(action(context, R.drawable.ic_done, "Bitti", AlarmService.ACTION_DONE, 6))
            .build()
    }

    private fun action(context: Context, icon: Int, label: String, action: String, code: Int): Notification.Action {
        val intent = Intent(context, AlarmService::class.java).setAction(action)
        return Notification.Action.Builder(
            Icon.createWithResource(context, icon), label, PendingIntent.getService(context, code, intent, Alarms.FLAGS),
        ).build()
    }

    private fun openApp(context: Context) =
        PendingIntent.getActivity(context, 2, Intent(context, MainActivity::class.java), Alarms.FLAGS)

    fun fallback(context: Context, notes: List<Note>) = manager(context).notify(
        FALLBACK_ID,
        Notification.Builder(context, FALLBACK)
            .setSmallIcon(R.drawable.ic_alarm)
            .setColor(context.getColor(R.color.brand))
            .setContentTitle("Alarm")
            .setContentText(notes.joinToString(", ") { it.text })
            .setStyle(Notification.BigTextStyle().bigText(notes.joinToString("\n") { it.text }))
            .setCategory(Notification.CATEGORY_ALARM)
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .build(),
    )

    fun missed(context: Context, notes: List<Note>) = notes.forEach { note ->
        manager(context).notify(
            note.id.toString(), MISSED_ID,
            Notification.Builder(context, MISSED)
                .setSmallIcon(R.drawable.ic_alarm)
                .setColor(context.getColor(R.color.brand))
                .setContentTitle("Kaçırılan alarm: ${note.text}")
                .setContentText(formatWhen(note.dueAt))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setContentIntent(openApp(context))
                .setAutoCancel(true)
                .build(),
        )
    }
}
