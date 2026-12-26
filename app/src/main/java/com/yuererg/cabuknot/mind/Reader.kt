package com.yuererg.cabuknot.mind

import com.yuererg.cabuknot.core.Topic
import com.yuererg.cabuknot.core.capitalizeTr
import kotlin.math.abs
import kotlin.math.exp

/** Uzun notun ne olduğu; toplamı 1. */
class Sort(val alarm: Float, val todo: Float, val idea: Float)

/** Uzun notu anlar: fikir mi iş mi, kaç konu var, başlıkları ne, nerede bölünür. Yazıyı değiştirmez. */
class Reader(private val net: Net, private val pieces: Pieces) {

    fun sort(text: String): Sort {
        val cut = pieces.cut(Pieces.plain(text).replace(SPACES, " ").trim(), 256)
        val out = net.apply("tur", net.read(cut.ids).copyOf(Net.SIZE), 1)
        soften(out, 0, 3)
        return Sort(out[0], out[1], out[2])
    }

    /** Bir okumanın sonucu; aynı yazının başlığı, sınırları ve parçaları bundan çıkar. */
    inner class Page(val text: String) {
        val plain = Pieces.plain(text)
        val cut = pieces.cut(plain)
        val hidden = net.read(cut.ids)
        val opens: FloatArray by lazy {
            val out = net.apply("parca", hidden, cut.size)
            FloatArray(cut.size) { soften(out, it * 2, 2); out[it * 2 + 1] }
        }

        private fun wordStart(j: Int) = cut.from[j] >= 0 && !plain[cut.from[j]].isBreak() && (cut.from[j] == 0 || plain[cut.from[j] - 1].isBreak())
        private fun wordEnd(j: Int) = cut.to[j] > 0 && !plain[cut.to[j] - 1].isBreak() && (cut.to[j] >= plain.length || plain[cut.to[j]].isBreak() || plain[cut.to[j]] in ".,;:!?")
        private fun Char.isBreak() = this == ' ' || this == '\n'

        /** Yeni konunun başladığı yerler ve ne kadar emin olunduğu. */
        fun borders(sure: Float = 0f): List<Pair<Int, Float>> {
            val at = (2 until cut.size - 1).filter { j ->
                wordStart(j) && (plain[cut.from[j] - 1] == '\n' || opens[j] > 0.35f || plain.substring(0, cut.from[j]).trimEnd().lastOrNull()?.let { it in ".!?" } == true)
            }
            if (at.isEmpty()) return emptyList()
            val size = Net.SIZE
            val total = FloatArray((cut.size + 1) * size)
            for (i in 0 until cut.size) for (c in 0 until size) total[(i + 1) * size + c] = total[i * size + c] + hidden[i * size + c]
            // Her pencere için: solun ve sağın ortalaması, farkı, çarpımı; en sonda kelimenin kendisi.
            val wide = size * (WINDOWS.size * 4 + 1)
            val x = FloatArray(at.size * wide)
            at.forEachIndexed { row, i ->
                WINDOWS.forEachIndexed { k, window ->
                    val a = maxOf(1, i - window)
                    val b = minOf(cut.size - 1, i + window)
                    val o = row * wide + k * size * 4
                    for (c in 0 until size) {
                        val l = (total[i * size + c] - total[a * size + c]) / maxOf(1, i - a)
                        val r = (total[b * size + c] - total[i * size + c]) / maxOf(1, b - i)
                        x[o + c] = l
                        x[o + size + c] = r
                        x[o + size * 2 + c] = abs(l - r)
                        x[o + size * 3 + c] = l * r
                    }
                }
                hidden.copyInto(x, (row + 1) * wide - size, i * size, (i + 1) * size)
            }
            val mid = net.apply("konu1", x, at.size)
            for (i in mid.indices) if (mid[i] < 0) mid[i] = 0f
            val out = net.apply("konu2", mid, at.size)
            return at.mapIndexed { i, j -> cut.from[j] to 1 / (1 + exp(-out[i])) }.filter { it.second > sure }
        }

        /** Birbirine çok yakın sınırlardan yalnızca en güçlüsü kalır. */
        fun topics(sure: Float = SURE): List<Int> {
            val kept = ArrayList<Int>()
            for ((at, _) in borders(sure).sortedByDescending { it.second })
                if (kept.all { words(minOf(at, it), maxOf(at, it)) > 5 } && words(0, at) > 2) kept += at
            return kept.sorted()
        }

        private fun words(a: Int, b: Int) = plain.substring(a, b).split(SPACES).count { it.isNotEmpty() }

        /** Notta aynen geçen, en çok 6 kelimelik başlık. */
        fun title(): String {
            val n = cut.size - 2
            if (n < 1) return text.trim().take(40)
            val out = net.apply("baslik", hidden.copyOfRange(Net.SIZE, (n + 1) * Net.SIZE), n)
            var best = Float.NEGATIVE_INFINITY
            var from = 0
            var to = minOf(40, text.length)
            for (a in 1..n) {
                if (!wordStart(a)) continue
                for (b in a until minOf(n + 1, a + 26)) {
                    if (cut.from[b] >= 0 && plain[cut.from[b]] == '\n') break
                    if (!wordEnd(b)) continue
                    if (words(cut.from[a], cut.to[b]) > 6) break
                    val score = out[(a - 1) * 2] + out[(b - 1) * 2 + 1]
                    if (score > best) { best = score; from = cut.from[a]; to = cut.to[b] }
                }
            }
            return text.substring(from, to).trim().capitalizeTr()
        }

        /** Cümle cümle, liste satırı satır. */
        fun parts(): List<String> {
            val at = sortedSetOf(0)
            for (j in 2 until cut.size - 1) if (wordStart(j) && (opens[j] > 0.5f || plain[cut.from[j] - 1] == '\n')) at += cut.from[j]
            val all = at.toList() + text.length
            return all.zipWithNext { a, b -> text.substring(a, b).trim() }.filter { it.isNotEmpty() }
        }
    }

    fun title(text: String): String = Page(text.trim().take(LONGEST)).title()

    /** Notu konularına ayırır; tek konuysa tek bölüm döner. Çok uzun yazı parça parça okunur, hiçbir satır atılmaz. */
    fun organize(text: String): List<Topic> {
        val sections = ArrayList<String>()
        for (piece in pieces(text.trim())) {
            val at = listOf(0) + Page(piece).topics() + piece.length
            at.zipWithNext { a, b -> piece.substring(a, b).trim() }.filterTo(sections) { it.isNotEmpty() }
        }
        return sections.map { s -> pieces(s).map { Page(it) }.let { pages -> Topic(pages.first().title(), pages.flatMap { it.parts() }) } }
    }

    /** Modelin bir kerede okuyabildiği uzunlukta, satır ya da cümle sonundan bölünmüş parçalar. */
    private fun pieces(text: String): List<String> {
        val out = ArrayList<String>()
        var rest = text
        while (rest.length > LONGEST) {
            val head = rest.substring(0, LONGEST)
            val end = head.lastIndexOf('\n').takeIf { it > LONGEST / 3 } ?: head.lastIndexOf(". ").takeIf { it > LONGEST / 3 }?.plus(1) ?: head.lastIndexOf(' ').takeIf { it > LONGEST / 3 } ?: LONGEST
            out += rest.substring(0, end)
            rest = rest.substring(end).trim()
        }
        return out + rest
    }

    private fun soften(x: FloatArray, at: Int, n: Int) {
        var top = Float.NEGATIVE_INFINITY
        for (i in at until at + n) top = maxOf(top, x[i])
        var sum = 0f
        for (i in at until at + n) { x[i] = exp(x[i] - top); sum += x[i] }
        for (i in at until at + n) x[i] /= sum
    }

    companion object {
        /** Sınırın iki yanına yakından ve uzaktan bakılır; model bu sırayla eğitildi. */
        private val WINDOWS = intArrayOf(12, 40)
        /** Konuya ayırmak için gereken güven. */
        const val SURE = 0.7f
        /** Harf; 512 parçaya her zaman sığar. */
        private const val LONGEST = 1400
        private val SPACES = Regex("\\s+")
    }
}
