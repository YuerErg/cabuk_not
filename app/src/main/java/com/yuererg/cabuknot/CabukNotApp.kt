package com.yuererg.cabuknot

import android.app.Application
import com.yuererg.cabuknot.alarm.Alarms
import com.yuererg.cabuknot.alarm.Notifications
import com.yuererg.cabuknot.data.NoteStore

class CabukNotApp : Application() {
    override fun onCreate() {
        super.onCreate()
        NoteStore.init(this)
        Notifications.createChannels(this)
        // "Zorla durdur" ya da pil temizleyici alarmları silmiş olabilir; uygulama her başladığında yeniden kurulur.
        Alarms.sync(this)
    }
}
