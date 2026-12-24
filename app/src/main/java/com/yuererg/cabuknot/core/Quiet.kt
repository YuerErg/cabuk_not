package com.yuererg.cabuknot.core

import java.time.LocalTime

/**
 * Sık tekrarların susacağı saatler; gün içindeki dakika olarak, [from] dahil, [to] hariç.
 * Ayarlardan değişir ve notlarla aynı dosyada saklanır.
 */
data class Quiet(val on: Boolean = true, val from: Int = 23 * 60, val to: Int = 8 * 60) {

    fun covers(time: LocalTime): Boolean {
        val minute = time.hour * 60 + time.minute
        return on && if (from <= to) minute in from until to else minute >= from || minute < to
    }

    /** "23.00-08.00" */
    val label get() = "${text(from)}-${text(to)}"

    companion object {
        val OFF = Quiet(on = false)

        /** Geçerli ayar. NoteStore dosyadan okur ve değiştirir. */
        var current = Quiet()

        fun text(minute: Int) = "%02d.%02d".format(java.util.Locale.ROOT, minute / 60, minute % 60)
    }
}
