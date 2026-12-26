package com.yuererg.cabuknot.core

/**
 * Bölünmüş notu listeye çevirir. "Evi toparlamam lazım. Önce salon silinecek, sonra lavabo ovulacak, bir de çay demlenecek."
 * notunda ilk cümle işin adıdır, madde olmaz; virgüller ve maddeleri bağlayan sözler listede gereksizdir.
 */
object Items {
    fun tidy(topics: List<Topic>): List<Topic> = topics.map(::tidy)

    private fun tidy(topic: Topic): Topic {
        val parts = topic.parts.map { it.trim() }
        val first = opening(parts)
        val items = parts.drop(first)
        return topic.copy(lead = parts.take(first).joinToString(" "), parts = items.mapIndexed { i, item ->
            val after = i > 0 && items[i - 1].endsWith(',')
            if (!after && !item.endsWith(',')) item else bare(item, after)
        })
    }

    /** Giriş cümlesinin harf sayısı; giriş yoksa 0. */
    fun lead(parts: List<String>): Int = opening(parts).let { n -> if (n == 0) 0 else parts.take(n).sumOf { it.length } + n - 1 }

    /** İlk kaç parça giriş cümlesi; cümle iki üç parçaya bölünmüş olabilir. */
    private fun opening(parts: List<String>): Int {
        val end = parts.take(3).indexOfFirst { it.last() in ".:,;!?" }
        if (end < 0 || parts.size - end <= 2 || !parts[end + 1].endsWith(',')) return 0
        return if (parts[end].endsWith(':') || parts[end].endsWith('.') && AIM.containsMatchIn(fold(parts[end]))) end + 1 else 0
    }
    /** Virgülle süren listenin maddesi: sondaki işaret ve baştaki bağlama sözü atılır. */
    private fun bare(item: String, after: Boolean): String {
        val said = if (item.endsWith(',') || after && item.endsWith('.') && !item.endsWith("..")) item.dropLast(1).trimEnd() else item
        val rest = LINK.find(fold(said))?.let { said.substring(it.value.length) } ?: return said
        return if (rest.trim().contains(' ')) rest else said
    }

    /** Yapılacak işin bütününü söyleyen cümlenin sonu. */
    private val AIM = Regex("(?:\\b(?:lazim|gerek|gerekiyor|gerekir|gerekli|sart|istiyorum|istiyoruz|var|diyorum|yapsam|yapsak)|[a-z](?:uyorum|iyorum|uyoruz|iyoruz|cagim|cegim|cagiz|cegiz|maliyim|meliyim|maliyiz|meliyiz))\\s*\\.$")
    private val LINK = Regex("^(?:bir de|son olarak|en son|ilk olarak|ilk once|once|sonra da|sonra|ardindan|ayrica|ve)\\s+")
}