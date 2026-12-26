package com.yuererg.cabuknot.core

/** Uygulamanın kurduğu kısa Türkçe sözler: ekler ve geçmiş zaman. */
object Say {
    private val VERBS = TASK_VERBS.split("|").toHashSet()

    /** "çamaşırı at" için "attım", "fırına koy" için "koydum". Sonu bilinen bir fiil değilse null. */
    fun did(step: String): String? {
        val verb = step.trim().split(' ').last().lowercase(java.util.Locale.forLanguageTag("tr-TR"))
        if (fold(verb) !in VERBS || verb.any { !it.isLetter() }) return null
        val vowel = when (verb.lastOrNull { it in "aıeioöuü" } ?: return null) {
            'a', 'ı' -> 'ı'
            'e', 'i' -> 'i'
            'o', 'u' -> 'u'
            else -> 'ü'
        }
        return verb + (if (verb.last() in "fstkçşhp") 't' else 'd') + vowel + 'm'
    }

    /** "16:12'de", "17:40'ta": ek, okunan son sayıya uyar. */
    fun at(clock: String): String {
        val (hour, minute) = clock.split(':').map { it.toInt() }
        val n = if (minute > 0) minute else hour
        val ending = when {
            n == 0 -> "da"
            n % 10 != 0 -> listOf("de", "de", "te", "te", "te", "da", "de", "de", "da")[n % 10 - 1]
            else -> listOf("da", "de", "da", "ta", "de")[n / 10 - 1]
        }
        return "$clock'$ending"
    }
}
