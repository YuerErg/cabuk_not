package com.yuererg.cabuknot.mind

import java.io.DataInputStream
import java.io.InputStream
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Küçük dil modeli (4 katman, 256 boyut), dış kütüphane kullanmadan.
 *
 * Ağırlıklar dosyada satır satır 8 bittir. Sözlük tablosu bellekte de öyle durur, katmanlar açılırken ondalığa çevrilir.
 * Gövde: ytu-ce-cosmos/turkish-mini-bert-uncased (MIT). Görev başları bu uygulama için eğitildi.
 */
class Net(input: InputStream, private val pool: ExecutorService?, private val hands: Int) {
    /** Devrik ağırlık: [w]'de her girişin bütün çıkışlara etkisi yan yana durur; iç döngü telefonun vektör birimine uyar. */
    private class Layer(val inputs: Int, val outputs: Int, val w: FloatArray, val b: FloatArray)

    private lateinit var words: ByteArray
    private lateinit var wordScale: FloatArray
    private val tables = HashMap<String, FloatArray>()
    private val layers = HashMap<String, Layer>()

    init {
        val data = DataInputStream(input.buffered(1 shl 16))
        val sign = ByteArray(4).also(data::readFully)
        require(String(sign) == "CNM1") { "Model dosyası tanınmadı" }
        val shapes = HashMap<String, Pair<Int, Int>>()
        repeat(data.readInt()) {
            val name = String(ByteArray(data.readByte().toInt()).also(data::readFully))
            val small = data.readByte().toInt() == 1
            val rows = data.readInt()
            val columns = data.readInt()
            fun floats(n: Int): FloatArray {
                val raw = ByteArray(n * 4).also(data::readFully)
                val all = FloatArray(n)
                java.nio.ByteBuffer.wrap(raw).asFloatBuffer().get(all)
                return all
            }
            if (!small) tables[name] = floats(columns) else {
                val scale = floats(rows)
                val raw = ByteArray(rows * columns).also(data::readFully)
                if (name == "emb") { words = raw; wordScale = scale } else {
                    val turned = name != "pos" && name != "tip"
                    val all = FloatArray(raw.size)
                    for (r in 0 until rows) for (c in 0 until columns) all[if (turned) c * rows + r else r * columns + c] = raw[r * columns + c] * scale[r]
                    tables[name] = all
                    shapes[name] = rows to columns
                }
            }
        }
        for ((name, shape) in shapes) tables[name + "b"]?.let { layers[name] = Layer(shape.second, shape.first, tables.remove(name)!!, it) }
    }

    /** Her parçanın gizli dizisi, uç uca. */
    fun read(ids: IntArray): FloatArray {
        val n = ids.size
        val x = FloatArray(n * SIZE)
        val place = tables.getValue("pos")
        val type = tables.getValue("tip")
        for (i in 0 until n) for (c in 0 until SIZE) x[i * SIZE + c] = words[ids[i] * SIZE + c] * wordScale[ids[i]] + place[i * SIZE + c] + type[c]
        level(x, n, "en")
        for (k in 0 until DEPTH) {
            val seen = look(x, n, k)
            for (i in x.indices) x[i] += seen[i]
            level(x, n, "n$k")
            val wide = apply("f$k", x, n)
            for (i in wide.indices) wide[i] = gelu(wide[i])
            val back = apply("g$k", wide, n)
            for (i in x.indices) x[i] += back[i]
            level(x, n, "m$k")
        }
        return x
    }

    private fun look(x: FloatArray, n: Int, k: Int): FloatArray {
        val q = apply("q$k", x, n)
        val key = apply("k$k", x, n)
        val v = apply("v$k", x, n)
        val out = FloatArray(n * SIZE)
        val part = SIZE / HEADS
        val shrink = 1f / sqrt(part.toFloat())
        shared(n) { a, b ->
            val s = FloatArray(n)
            for (i in a until b) for (h in 0 until HEADS) {
                val at = i * SIZE + h * part
                var top = Float.NEGATIVE_INFINITY
                for (j in 0 until n) {
                    var sum = 0f
                    val o = j * SIZE + h * part
                    var c = 0
                    while (c < part) { sum += q[at + c] * key[o + c] + q[at + c + 1] * key[o + c + 1] + q[at + c + 2] * key[o + c + 2] + q[at + c + 3] * key[o + c + 3]; c += 4 }
                    s[j] = sum * shrink
                    if (s[j] > top) top = s[j]
                }
                var total = 0f
                for (j in 0 until n) { s[j] = exp(s[j] - top); total += s[j] }
                for (j in 0 until n) {
                    val w = s[j] / total
                    if (w < 1e-7f) continue
                    val o = j * SIZE + h * part
                    for (c in 0 until part) out[at + c] += w * v[o + c]
                }
            }
        }
        return apply("o$k", out, n)
    }

    /** [x]'in n satırına tek katman uygular. */
    fun apply(name: String, x: FloatArray, n: Int): FloatArray {
        val l = layers.getValue(name)
        val out = FloatArray(n * l.outputs)
        shared(n) { a, b ->
            val sum = FloatArray(l.outputs)
            for (i in a until b) {
                l.b.copyInto(sum)
                var c = 0
                while (c + 3 < l.inputs) {
                    add4(sum, l.w, c * l.outputs, l.outputs, x[i * l.inputs + c], x[i * l.inputs + c + 1], x[i * l.inputs + c + 2], x[i * l.inputs + c + 3])
                    c += 4
                }
                while (c < l.inputs) { add1(sum, l.w, c * l.outputs, l.outputs, x[i * l.inputs + c]); c++ }
                sum.copyInto(out, i * l.outputs)
            }
        }
        return out
    }

    private fun add4(sum: FloatArray, w: FloatArray, at: Int, n: Int, a: Float, b: Float, c: Float, d: Float) {
        val p2 = at + n
        val p3 = p2 + n
        val p4 = p3 + n
        for (i in 0 until n) sum[i] = sum[i] + a * w[at + i] + b * w[p2 + i] + c * w[p3 + i] + d * w[p4 + i]
    }

    private fun add1(sum: FloatArray, w: FloatArray, at: Int, n: Int, a: Float) {
        for (i in 0 until n) sum[i] = sum[i] + a * w[at + i]
    }

    private fun level(x: FloatArray, n: Int, name: String) {
        val w = tables.getValue(name)
        val b = tables.getValue(name + "b")
        for (i in 0 until n) {
            val at = i * SIZE
            var mean = 0f
            for (c in 0 until SIZE) mean += x[at + c]
            mean /= SIZE
            var spread = 0f
            for (c in 0 until SIZE) { val d = x[at + c] - mean; spread += d * d }
            val k = 1f / sqrt(spread / SIZE + 1e-12f)
            for (c in 0 until SIZE) x[at + c] = (x[at + c] - mean) * k * w[c] + b[c]
        }
    }

    /** Uzun yazıda satırlar çekirdeklere paylaştırılır. */
    private fun shared(n: Int, work: (Int, Int) -> Unit) {
        if (pool == null || hands < 2 || n < 24) return work(0, n)
        val step = (n + hands - 1) / hands
        pool.invokeAll((0 until n step step).map { a -> Callable { work(a, minOf(n, a + step)) } }).forEach { it.get() }
    }

    companion object {
        const val SIZE = 256
        private const val HEADS = 4
        private const val DEPTH = 4
        private const val EDGE = 8f
        private const val STEPS = 4096
        private val CURVE = FloatArray(STEPS + 2) { i ->
            val x = -EDGE + i * 2 * EDGE / STEPS
            (x * 0.5 * (1 + erf(x / sqrt(2.0)))).toFloat()
        }

        private fun gelu(x: Float): Float {
            if (x <= -EDGE) return 0f
            if (x >= EDGE) return x
            val p = (x + EDGE) * (STEPS / (2 * EDGE))
            val i = p.toInt()
            return CURVE[i] + (CURVE[i + 1] - CURVE[i]) * (p - i)
        }

        private fun erf(x: Double): Double {
            val t = 1 / (1 + 0.3275911 * abs(x))
            val y = 1 - (((((1.061405429 * t - 1.453152027) * t) + 1.421413741) * t - 0.284496736) * t + 0.254829592) * t * exp(-x * x)
            return if (x < 0) -y else y
        }
    }
}
