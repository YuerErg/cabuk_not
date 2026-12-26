package com.yuererg.cabuknot.mind

/** Yazıyı modelin sözlüğündeki parçalara böler: "çiftliği" -> "çiftliği" ya da "çift", "##liği". */
class Pieces(words: List<String>) {
    private val ids = HashMap<String, Int>(words.size * 2).apply { words.forEachIndexed { i, w -> put(w, i) } }
    private val unknown = ids.getValue("[UNK]")
    private val start = ids.getValue("[CLS]")
    private val end = ids.getValue("[SEP]")
    private val line = words.indexOfFirst { it.startsWith("[unused") }.takeIf { it >= 0 } ?: words.indexOf("¶").takeIf { it >= 0 } ?: end

    /** [ids] ve her parçanın yazıdaki yeri; baştaki ve sondaki işaretin yeri -1. */
    class Cut(val ids: IntArray, val from: IntArray, val to: IntArray) {
        val size get() = ids.size
    }

    /** @param text [plain] ile sadeleştirilmiş yazı. Satır sonu ayrı bir parçadır. */
    fun cut(text: String, most: Int = MOST): Cut {
        val id = ArrayList<Int>()
        val from = ArrayList<Int>()
        val to = ArrayList<Int>()
        fun put(i: Int, a: Int, b: Int) { id += i; from += a; to += b }
        put(start, -1, -1)
        var i = 0
        while (i < text.length && id.size < most) {
            val c = text[i]
            when {
                c == '\n' -> { put(line, i, i + 1); i++ }
                c.isWhitespace() || c.isISOControl() -> i++
                mark(c) -> { put(ids[c.toString()] ?: unknown, i, i + 1); i++ }
                else -> {
                    var j = i
                    while (j < text.length && !text[j].isWhitespace() && !mark(text[j])) j++
                    word(text, i, j, ::put)
                    i = j
                }
            }
        }
        while (id.size > most - 1) { id.removeAt(id.lastIndex); from.removeAt(from.lastIndex); to.removeAt(to.lastIndex) }
        put(end, -1, -1)
        return Cut(id.toIntArray(), from.toIntArray(), to.toIntArray())
    }

    private fun word(text: String, a: Int, b: Int, put: (Int, Int, Int) -> Unit) {
        val found = ArrayList<IntArray>()
        var i = a
        while (i < b) {
            var j = b
            var hit = -1
            while (j > i) {
                hit = ids[(if (i > a) "##" else "") + text.substring(i, j)] ?: -1
                if (hit >= 0) break
                j--
            }
            if (hit < 0 || b - a > 100) return put(unknown, a, b)
            found += intArrayOf(hit, i, j)
            i = j
        }
        for ((hit, x, y) in found) put(hit, x, y)
    }

    private fun mark(c: Char): Boolean = c.code in 33..47 || c.code in 58..64 || c.code in 91..96 || c.code in 123..126 || when (c.category) {
        CharCategory.CONNECTOR_PUNCTUATION, CharCategory.DASH_PUNCTUATION, CharCategory.START_PUNCTUATION, CharCategory.END_PUNCTUATION,
        CharCategory.INITIAL_QUOTE_PUNCTUATION, CharCategory.FINAL_QUOTE_PUNCTUATION, CharCategory.OTHER_PUNCTUATION -> true
        else -> false
    }

    companion object {
        const val MOST = 512

        /** Türkçe küçük harf; uzunluk değişmez, yerler asıl yazıyla aynı kalır. */
        fun plain(s: String): String = buildString(s.length) {
            for (c in s) append(if (c == 'İ') 'i' else if (c == 'I') 'ı' else c.lowercaseChar())
        }
    }
}
