package com.yuererg.cabuknot.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.yuererg.cabuknot.AlarmActivity
import com.yuererg.cabuknot.MainActivity
import com.yuererg.cabuknot.R
import com.yuererg.cabuknot.core.Chain
import com.yuererg.cabuknot.core.Note
import com.yuererg.cabuknot.core.Page
import com.yuererg.cabuknot.core.capitalizeTr
import com.yuererg.cabuknot.core.formatWhen
import com.yuererg.cabuknot.core.title
import com.yuererg.cabuknot.data.NoteStore
import com.yuererg.cabuknot.ui.Look

object Notifications {
    const val RINGING_ID = 1
    private const val FALLBACK_ID = 2
    private const val MISSED_ID = 3
    private const val REMIND_ID = 4

    private const val ALARM = "alarm"
    private const val FALLBACK = "alarm_yedek"
    private const val MISSED = "kacirilan"
    private const val REMIND = "sessiz"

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
        // Sesi telefonun kendi bildirim sesidir; telefon sessizdeyken çalmaz.
        val remind = NotificationChannel(REMIND, "Yalnızca bildirim", NotificationManager.IMPORTANCE_HIGH).apply {
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager(context).createNotificationChannels(listOf(alarm, fallback, missed, remind))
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
        val title = if (notes.size > 1) "${notes.size} hatırlatma" else notes.firstOrNull()?.title ?: "Alarm"
        val body = if (notes.size > 1) notes.joinToString("\n") { it.title } else notes.firstOrNull()?.takeIf { it.steps.isNotEmpty() }?.let(Chain::following) ?: "Alarm çalıyor"
        return Notification.Builder(context, ALARM)
            .setSmallIcon(R.drawable.ic_alarm)
            .setColor(context.getColor(Look.current(context).brand))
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
            .setColor(context.getColor(Look.current(context).brand))
            .setContentTitle("Alarm")
            .setContentText(notes.joinToString(", ") { it.title })
            .setStyle(Notification.BigTextStyle().bigText(notes.joinToString("\n") { it.title }))
            .setCategory(Notification.CATEGORY_ALARM)
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .build(),
    )

    fun canRemind(context: Context): Boolean {
        val m = manager(context)
        return m.areNotificationsEnabled() && m.getNotificationChannel(REMIND)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    /** Her notun tek bildirimi olur: tekrarlıda yenisi eskisinin yerine geçer. */
    fun remind(context: Context, notes: List<Note>) = notes.forEach { note ->
        manager(context).notify(
            note.id.toString(), REMIND_ID,
            Notification.Builder(context, REMIND)
                .setSmallIcon(R.drawable.ic_alarm)
                .setColor(context.getColor(Look.current(context).brand))
                .setContentTitle(note.title)
                .setContentText(formatWhen(note.dueAt).capitalizeTr())
                .setStyle(Notification.BigTextStyle().bigText(if (note.isPage) Page.preview(note) else if (note.steps.isEmpty()) note.text else Chain.following(note)))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(openApp(context))
                .setAutoCancel(true)
                .addAction(answer(context, R.drawable.ic_snooze, "30 dk ertele", AlarmReceiver.ACTION_LATER, note.id))
                .addAction(answer(context, R.drawable.ic_done, "Bitti", AlarmReceiver.ACTION_DONE, note.id))
                .build(),
        )
    }

    private fun answer(context: Context, icon: Int, label: String, action: String, id: Long): Notification.Action {
        // Adres farklı olmasa bütün bildirimlerin düğmesi son nota bağlanırdı.
        val intent = Intent(context, AlarmReceiver::class.java).setAction(action).setData(Uri.parse("cabuknot://not/$id"))
        return Notification.Action.Builder(
            Icon.createWithResource(context, icon), label, PendingIntent.getBroadcast(context, 11, intent, Alarms.FLAGS),
        ).build()
    }

    fun dropReminder(context: Context, id: Long) = manager(context).cancel(id.toString(), REMIND_ID)

    /** Silinen ya da uygulamada bitirilen notun bildirimi ortada kalmasın. */
    fun dropOldReminders(context: Context) {
        val shown = runCatching { manager(context).activeNotifications }.getOrNull() ?: return
        for (n in shown) {
            if (n.id != REMIND_ID) continue
            val note = n.tag?.toLongOrNull()?.let(NoteStore::find)
            if (note == null || note.done || !note.silent) manager(context).cancel(n.tag, REMIND_ID)
        }
    }

    fun missed(context: Context, notes: List<Note>) = notes.forEach { note ->
        manager(context).notify(
            note.id.toString(), MISSED_ID,
            Notification.Builder(context, MISSED)
                .setSmallIcon(R.drawable.ic_alarm)
                .setColor(context.getColor(Look.current(context).brand))
                .setContentTitle("Kaçırılan alarm: ${note.title}")
                .setContentText(formatWhen(note.dueAt))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setContentIntent(openApp(context))
                .setAutoCancel(true)
                .build(),
        )
    }
}
