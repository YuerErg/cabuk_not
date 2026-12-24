package com.yuererg.cabuknot.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.UserManager
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import com.yuererg.cabuknot.MainActivity
import com.yuererg.cabuknot.R
import com.yuererg.cabuknot.alarm.Alarms
import com.yuererg.cabuknot.alarm.SystemReceiver
import com.yuererg.cabuknot.core.Rules
import com.yuererg.cabuknot.core.capitalizeTr
import com.yuererg.cabuknot.core.formatClock
import com.yuererg.cabuknot.core.formatDay
import com.yuererg.cabuknot.data.NoteStore
import java.time.LocalDate
import java.time.ZoneId

/** Ana ekranda sıradaki alarm. Dokununca uygulama, artıya dokununca yazma kutusu açılır. */
class NextAlarmWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    companion object {
        fun refresh(context: Context) {
            // Yeniden başlatmadan sonra kilit açılana kadar widget yoktur; alarmın kurulmasını engellemesin.
            if (!context.getSystemService(UserManager::class.java).isUserUnlocked) return
            try {
                val manager = AppWidgetManager.getInstance(context) ?: return
                val ids = manager.getAppWidgetIds(ComponentName(context, NextAlarmWidget::class.java))
                if (ids.isEmpty()) return
                manager.updateAppWidget(ids, views(context))
                refreshAtMidnight(context)
            } catch (e: RuntimeException) {
                Log.w("NextAlarmWidget", "Widget yenilenemedi", e)
            }
        }

        fun views(context: Context): RemoteViews {
            val next = Rules.nextAlarm(NoteStore.notes, emptySet())
            return RemoteViews(context.packageName, R.layout.widget).apply {
                setViewVisibility(R.id.clock, if (next == null) View.GONE else View.VISIBLE)
                setTextViewText(R.id.clock, next?.let { formatClock(it.dueAt) }.orEmpty())
                setTextViewText(R.id.day, next?.let { formatDay(it.dueAt).capitalizeTr() } ?: "Alarm yok")
                setTextViewText(R.id.text, next?.text ?: "Not eklemek için artıya dokun")
                setOnClickPendingIntent(R.id.root, open(context, Intent.ACTION_MAIN, 7))
                setOnClickPendingIntent(R.id.add, open(context, MainActivity.ACTION_COMPOSE, 8))
            }
        }

        private fun open(context: Context, action: String, code: Int) = PendingIntent.getActivity(
            context, code,
            Intent(context, MainActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), Alarms.FLAGS,
        )

        /** Telefonu uyandırmaz; gece yarısından sonra ekran ilk açıldığında çalışır. */
        private fun refreshAtMidnight(context: Context) {
            val midnight = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val intent = Intent(context, SystemReceiver::class.java).setAction(SystemReceiver.ACTION_NEW_DAY)
            context.getSystemService(AlarmManager::class.java)
                .set(AlarmManager.RTC, midnight + 1000, PendingIntent.getBroadcast(context, 9, intent, Alarms.FLAGS))
        }
    }
}
