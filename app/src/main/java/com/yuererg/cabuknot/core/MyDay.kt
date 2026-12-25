package com.yuererg.cabuknot.core

/** Kullanıcının eklediği vakit: "uyanış 08.30". [words] bu vakti anlatan, kendisinin yazdığı ek sözlerdir. */
data class Moment(val name: String, val minute: Int, val words: List<String> = emptyList())

/**
 * "Günüm": saat yazılmayan sözlerin hangi saate geldiği. Notlarla aynı dosyada saklanır.
 * @param parts Değiştirilmiş gün bölümleri; anahtarlar [PARTS]'takilerdir.
 * @param province Ezan, iftar, sahur için seçilen il; boşsa sorulur. [district] null ise bütün il.
 */
data class MyDay(
    val parts: Map<String, Int> = emptyMap(), val own: List<Moment> = emptyList(),
    val province: String? = null, val district: String? = null, val sahurLead: Int = 45,
) {
    fun minute(part: String): Int = parts[part] ?: PARTS.first { it.key == part }.minute

    class Part(val key: String, val label: String, val minute: Int)

    companion object {
        val PARTS = listOf(
            Part("sabah", "Sabah", 9 * 60), Part("ogle", "Öğle", 12 * 60 + 30), Part("ogleden sonra", "Öğleden sonra", 15 * 60),
            Part("ikindi", "İkindi", 16 * 60), Part("aksamustu", "Akşamüstü", 18 * 60), Part("aksam", "Akşam", 19 * 60), Part("gece", "Gece", 22 * 60),
        )

        /** Geçerli ayar; NoteStore dosyadan okur ve değiştirir. */
        var current = MyDay()

        /** [current]'taki il ve ilçenin sınırları; seçilmediyse null. */
        var place: Place? = null
    }
}
