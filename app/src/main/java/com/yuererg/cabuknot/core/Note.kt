package com.yuererg.cabuknot.core

enum class Kind { TODO, ALARM, IDEA }

/** Alarmın durumu. Alarmı olmayan notlarda her zaman NONE. */
enum class AlarmState { NONE, WAITING, RANG, MISSED }

data class Note(
    val id: Long,
    val kind: Kind,
    val text: String,
    val createdAt: Long,
    /** Kullanıcının seçtiği saat. */
    val alarmAt: Long = 0,
    /** Ertelendiyse çalacağı yeni saat, yoksa 0. */
    val snoozedTo: Long = 0,
    val alarm: AlarmState = AlarmState.NONE,
    val done: Boolean = false,
    /** Doluysa alarm susturulunca sıradaki güne kurulur. */
    val repeat: Repeat? = null,
    /** Alarm çalmaz; bir kez bildirim sesiyle bildirim gelir. */
    val silent: Boolean = false,
) {
    val waiting get() = alarm == AlarmState.WAITING
    val dueAt get() = if (snoozedTo > 0) snoozedTo else alarmAt
}
