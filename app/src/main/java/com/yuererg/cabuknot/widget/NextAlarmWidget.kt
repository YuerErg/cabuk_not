package com.yuererg.cabuknot.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.UserManager
import android.util.Log
import android.util.TypedValue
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
import com.yuererg.cabuknot.core.title
import com.yuererg.cabuknot.data.NoteStore
import com.yuererg.cabuknot.ui.Look
import java.time.LocalDate
import java.time.ZoneId

/** Ana ekranda sıradaki alarm. Dokununca uygulama, artıya dokununca yazma kutusu, mikrofona dokununca konuşma penceresi açılır. */
class NextAlarmWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    /** Widget büyütülüp küçültüldü. */
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = refresh(context)

    companion object {
        fun refresh(context: Context) {
            // Yeniden başlatmadan sonra kilit açılana kadar widget yoktur; alarmın kurulmasını engellemesin.
            if (!context.getSystemService(UserManager::class.java).isUserUnlocked) return
            try {
                val manager = AppWidgetManager.getInstance(context) ?: return
                val ids = manager.getAppWidgetIds(ComponentName(context, NextAlarmWidget::class.java))
                if (ids.isEmpty()) return
                for (id in ids) {
                    val width = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
                    manager.updateAppWidget(id, views(context, if (width > 0) width else USUAL_WIDTH))
                }
                refreshAtMidnight(context)
            } catch (e: RuntimeException) {
                Log.w("NextAlarmWidget", "Widget yenilenemedi", e)
            }
        }

        private const val USUAL_WIDTH = 320

        /** @param width dp. Yer daraldıkça önce notun yazısı, sonra gün gizlenir; düğmeler hep durur. */
        fun views(context: Context, width: Int = USUAL_WIDTH): RemoteViews {
            val next = Rules.nextAlarm(NoteStore.notes, emptySet())
            return RemoteViews(context.packageName, Look.current(context).widget).apply {
                setViewVisibility(R.id.clock, if (next == null) View.GONE else View.VISIBLE)
                setTextViewText(R.id.clock, next?.let { formatClock(it.dueAt) }.orEmpty())
                setTextViewText(R.id.day, next?.let { formatDay(it.dueAt).capitalizeTr() } ?: "Alarm yok")
                setTextViewText(R.id.text, next?.title ?: "Not eklemek için artıya dokun")
                val speaks = MainActivity.canSpeak(context)
                val room = width - if (speaks) 48 else 0
                setViewVisibility(R.id.text, if (room >= 230) View.VISIBLE else View.GONE)
                setViewVisibility(R.id.day, if (next == null || room >= 195) View.VISIBLE else View.GONE)
                setTextViewTextSize(R.id.clock, TypedValue.COMPLEX_UNIT_SP, if (room >= 170) 28f else 20f)
                setViewVisibility(R.id.speak, if (speaks) View.VISIBLE else View.GONE)
                setOnClickPendingIntent(R.id.speak, open(context, MainActivity.ACTION_SPEAK, 10))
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
