package com.yuererg.cabuknot.core

/**
 * Sadeleştirilmiş cümle ve her harfinin asıl cümledeki yeri. Değişen bir parçanın bütün harfleri,
 * yerine geçtiği parçanın tamamını gösterir; böylece nottan her zaman doğru yer çıkarılır.
 */
class Mapped private constructor(val s: String, private val from: IntArray, private val to: IntArray) {
    constructor(s: String) : this(s, IntArray(s.length) { it }, IntArray(s.length) { it })

    fun original(range: IntRange): IntRange = from[range.first]..to[range.last]

    /** [new] null dönerse o eşleşme olduğu gibi kalır. */
    fun replace(pattern: Regex, new: (MatchResult) -> String?): Mapped {
        val out = StringBuilder()
        val f = ArrayList<Int>()
        val t = ArrayList<Int>()
        var at = 0
        // Silinen parça ("şöyle bi") ardından gelene eklenir; o nottan çıkarsa bu da çıkar.
        var dropped = -1
        fun keep(end: Int) {
            while (at < end) {
                out.append(s[at]); f += if (dropped >= 0) dropped else from[at]; t += to[at]; at++
                dropped = -1
            }
        }
        for (m in pattern.findAll(s)) {
            if (m.value.isEmpty()) continue
            val text = new(m) ?: continue
            keep(m.range.first)
            if (text.isNotEmpty()) {
                val span = original(m.range)
                out.append(text)
                repeat(text.length) { f += if (dropped >= 0) dropped else span.first; t += span.last }
                dropped = -1
            } else if (dropped < 0) dropped = from[m.range.first]
            at = m.range.last + 1
        }
        if (at == 0) return this
        keep(s.length)
        return Mapped(out.toString(), f.toIntArray(), t.toIntArray())
    }

    fun replace(range: IntRange, text: String): Mapped {
        val span = original(range)
        val tail = range.last + 1
        return Mapped(
            s.replaceRange(range, text),
            from.copyOfRange(0, range.first) + IntArray(text.length) { span.first } + from.copyOfRange(tail, s.length),
            to.copyOfRange(0, range.first) + IntArray(text.length) { span.last } + to.copyOfRange(tail, s.length),
        )
    }
}
