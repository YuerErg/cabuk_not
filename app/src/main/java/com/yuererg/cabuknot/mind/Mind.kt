package com.yuererg.cabuknot.mind

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.LruCache
import com.yuererg.cabuknot.core.Page
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Modeli arka planda çalıştırır. İlk istekte açılır, bir süre kullanılmayınca bellekten çıkar; uygulamanın açılışını beklemez.
 * Model açılamazsa bütün cevaplar boş gelir, notlar yine çalışır.
 */
object Mind {
    private const val IDLE_MS = 90_000L
    private val main = Handler(Looper.getMainLooper())
    private val hands = if (Runtime.getRuntime().availableProcessors() >= 4) 2 else 1
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "model").apply { isDaemon = true } }
    private val pool = Executors.newFixedThreadPool(hands) { Thread(it, "model-el").apply { isDaemon = true } }
    private var reader: Reader? = null // yalnızca worker dokunur
    private var broken = false
    private val sorts = LruCache<String, Sort>(40)
    private val rest = Runnable { worker.execute { reader = null } }

    /** [then] ana iş parçacığında çağrılır; model çalışmadıysa boş gelir. */
    fun <T : Any> ask(context: Context, work: (Reader) -> T, then: (T?) -> Unit) {
        val app = context.applicationContext
        stay()
        worker.execute {
            val answer = run(app, work)
            main.post { then(answer) }
        }
    }

    /** Yazı alarm mı, iş mi, fikir mi? Aynı yazı ikinci kez okunmaz. */
    fun sort(context: Context, text: String, then: (Sort?) -> Unit) {
        val plain = Page.plain(text)
        sorts[plain]?.let { return then(it) }
        ask(context, { it.sort(plain) }) { s ->
            if (s != null) sorts.put(plain, s)
            then(s)
        }
    }

    /** Ekle'ye basıldı ve cevap henüz gelmedi: en çok [wait] kadar beklenir. */
    fun sortNow(context: Context, text: String, wait: Long): Sort? {
        val plain = Page.plain(text)
        sorts[plain]?.let { return it }
        val app = context.applicationContext
        stay()
        val task = worker.submit(Callable { run(app) { it.sort(plain) } })
        return runCatching { task.get(wait, TimeUnit.MILLISECONDS) }.getOrNull()?.also { sorts.put(plain, it) }
    }

    private fun stay() {
        main.removeCallbacks(rest)
        main.postDelayed(rest, IDLE_MS)
    }

    private fun <T : Any> run(app: Context, work: (Reader) -> T): T? {
        if (broken) return null
        return try {
            work(reader ?: open(app).also { reader = it })
        } catch (e: Exception) {
            Log.e("Mind", "Model çalışmadı", e)
            null
        } catch (e: OutOfMemoryError) {
            Log.e("Mind", "Modele bellek yetmedi", e)
            reader = null
            broken = true
            null
        }
    }

    private fun open(app: Context): Reader {
        val words = app.assets.open("sozluk.txt").bufferedReader().use { it.readLines() }
        return Reader(app.assets.open("model.bin").use { Net(it, pool, hands) }, Pieces(words))
    }
}
