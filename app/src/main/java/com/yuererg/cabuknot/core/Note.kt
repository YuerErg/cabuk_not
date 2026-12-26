package com.yuererg.cabuknot.core

enum class Kind { TODO, ALARM, IDEA }

/** Ana ekranın sekmeleri. Biten notlar yalnızca Arşiv'dedir. */
enum class Tab(val kind: Kind?) { ALL(null), ALARM(Kind.ALARM), TODO(Kind.TODO), IDEA(Kind.IDEA) }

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
    /** Bitirildiği an. 1.7 öncesinde bitenlerde bilinmez, 0'dır. */
    val doneAt: Long = 0,
    /** Zincir notun adımları; boşsa tek iştir. [text] o zaman da yazılan cümledir. */
    val steps: List<Step> = emptyList(),
    /** Sıradaki adım; öncekiler bitmiştir. */
    val step: Int = 0,
    /** Sıradaki adımın süresinin sayıldığı an. */
    val from: Long = 0,
    /** Sıradaki adımın alarmı çaldı, adım hâlâ bitmedi. */
    val rung: Boolean = false,
    /** Uzun not: kendi sayfasında açılır, listede kart olarak durur. Alarmı olsa da türü değişmez. */
    val page: Boolean = false,
    /** Kullanıcının yazdığı başlık. Boşsa [guess] görünür. */
    val head: String = "",
    /** Modelin yazının içinden seçtiği başlık. */
    val guess: String = "",
    /** Türü model seçti; kullanıcı kendisi seçince bir daha değişmez. */
    val auto: Boolean = false,
    val added: List<Added> = emptyList(),
    /** "Düzenle"den önceki yazı ve başlık; geri dönülebilsin diye saklanır. */
    val raw: String = "",
    val rawHead: String = "",
    /** Şu anki yazı düzenlenmiş hal; ikinci kez düzenlenince ilk yazılan hal ezilmesin. */
    val arranged: Boolean = false,
) {
    /** 1.9 öncesinin uzun notları da sayfada açılır. */
    val isPage get() = page || steps.isEmpty() && alarmAt == 0L && repeat == null && Page.long(text)
    /** Arşivde hangi günün altında duracağı. */
    val archivedAt get() = if (doneAt > 0) doneAt else createdAt
    val waiting get() = alarm == AlarmState.WAITING
    val dueAt get() = if (snoozedTo > 0) snoozedTo else alarmAt
}
