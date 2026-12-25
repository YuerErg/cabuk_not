package com.yuererg.cabuknot.data

import android.content.Context
import com.yuererg.cabuknot.core.MyDay
import com.yuererg.cabuknot.core.Place
import com.yuererg.cabuknot.core.fold

/** Türkiye'nin il ve ilçeleri; sınırların uç noktaları assets/yerler.txt dosyasındadır (licenses/Yerler.txt). */
object Places {
    private var all: List<Place>? = null

    /** Dosya sırasıyla: her ilin ardından ilçeleri gelir. */
    fun all(context: Context): List<Place> = all ?: read(context).also { all = it }

    private fun read(context: Context): List<Place> {
        var province = ""
        return context.assets.open("yerler.txt").bufferedReader().useLines { lines ->
            lines.filter { it.isNotBlank() }.map { line ->
                val name = line.substringBefore('|')
                val points = line.substringAfter('|').split(' ').map {
                    val (lat, lon) = it.split('.')
                    35 + lat.toInt(16) / 100.0 to 25 + lon.toInt(16) / 100.0
                }
                if (name.startsWith("*")) province = name.drop(1)
                Place(province, name.takeIf { !it.startsWith("*") }, points)
            }.toList()
        }
    }

    fun find(context: Context, province: String?, district: String?): Place? =
        if (province == null) null else all(context).firstOrNull { it.province == province && it.district == district }

    /** Seçili şehri [MyDay.place]'e koyar; seçilmediyse dosya hiç okunmaz. */
    fun load(context: Context) {
        val day = MyDay.current
        MyDay.place = runCatching { find(context, day.province, day.district) }.getOrNull()
    }

    /** "antep", "izmit", "kadıköy ist": resmî ad, halk arasındaki ad ya da ikisinin bir parçası. */
    fun search(context: Context, query: String): List<Place> {
        val places = all(context)
        val words = fold(query.trim()).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return places.filter { it.district == null }
        val nick = context.assets.open("yer_adlari.txt").bufferedReader().useLines { lines ->
            lines.filter { it.isNotBlank() }.map { it.split('|') }.filter { fold(it[0]).startsWith(words.joinToString(" ")) }
                .map { it[1] to it[2].ifEmpty { null } }.toSet()
        }
        val q = words.joinToString(" ")
        return places.filter { p ->
            (p.province to p.district) in nick || words.all { w -> fold(p.label).split(' ', ',', '(').any { it.startsWith(w) } }
        }.sortedBy { p ->
            // Adı tam uyan en üstte, sonra iller, sonra ilçeler.
            if (fold(p.district ?: p.province) == q) 0 else if ((p.province to p.district) in nick) 1 else if (p.district == null) 2 else 3
        }.take(60)
    }
}
