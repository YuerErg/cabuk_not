package com.yuererg.cabuknot.data

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import com.yuererg.cabuknot.core.MyDay
import com.yuererg.cabuknot.core.Note
import com.yuererg.cabuknot.core.Quiet
import com.yuererg.cabuknot.core.Rules
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArraySet
import org.json.JSONException

/**
 * Notların tek kaynağı. Yalnızca ana iş parçacığından kullanılır.
 *
 * Dosya "cihaz korumalı" alandadır: telefon gece yeniden başlar ve kilidi hiç açılmazsa da alarmlar
 * okunup çalınabilir. AtomicFile yarım kalan yazmada önceki sağlam hali geri getirir.
 */
object NoteStore {
    private const val TAG = "NoteStore"
    private var file: AtomicFile? = null

    var notes: List<Note> = emptyList()
        private set

    /** Kayıt dosyası bozuk çıktıysa kullanıcıya bir kez gösterilecek açıklama. */
    var problem: String? = null

    val listeners = CopyOnWriteArraySet<() -> Unit>()

    fun init(context: Context) {
        if (file != null) return
        val dir = context.applicationContext.createDeviceProtectedStorageContext().filesDir
        val f = File(dir, "notlar.json")
        val atomic = AtomicFile(f)
        file = atomic
        val bytes = try {
            atomic.readFully()
        } catch (_: IOException) {
            if (f.exists()) setAside(f)
            return
        }
        try {
            val result = NoteJson.read(String(bytes, Charsets.UTF_8))
            notes = result.notes
            Quiet.current = result.quiet
            MyDay.current = result.day
            Places.load(context)
            if (result.broken > 0) setAside(f, copy = true)
        } catch (e: JSONException) {
            Log.e(TAG, "Kayıt okunamadı", e)
            setAside(f)
        }
    }

    /** Okunamayan dosyanın üstüne yazılmaz; adı değiştirilip saklanır. */
    private fun setAside(f: File, copy: Boolean = false) {
        val target = File(f.parentFile, "notlar-bozuk-${System.currentTimeMillis()}.json")
        val kept = runCatching { if (copy) f.copyTo(target).exists() else f.renameTo(target) }.getOrDefault(false)
        problem = "Kayıtların bir kısmı okunamadı." + if (kept) " Bozuk dosya silinmedi, telefonda saklandı." else ""
    }

    fun nextId(): Long = maxOf(System.currentTimeMillis(), (notes.maxOfOrNull { it.id } ?: 0) + 1)

    fun find(id: Long): Note? = notes.firstOrNull { it.id == id }

    /**
     * Diske yazılamasa bile bellekteki hal güncellenir; yoksa susturulan alarm yeniden çalardı.
     * @return Diske yazıldıysa true.
     */
    fun save(updated: List<Note>): Boolean {
        notes = updated
        val saved = write(NoteJson.write(updated, Quiet.current, MyDay.current).toByteArray(Charsets.UTF_8))
        listeners.forEach { it() }
        return saved
    }

    /** [ids] içindeki notları değiştirir. */
    fun change(ids: Set<Long>, transform: (Note) -> Note): Boolean =
        save(notes.map { if (it.id in ids) transform(it) else it })

    /** Gece sessizliği değişti; kurulu sık tekrarlar hemen yeni saatlere uyar. */
    fun setQuiet(quiet: Quiet, now: Long = System.currentTimeMillis()): Boolean {
        val old = Quiet.current
        Quiet.current = quiet
        return save(notes.map { note -> note.repeat?.let { Rules.requieted(note, it.quiet(old), now) } ?: note })
    }

    /** Günüm değişti. Kurulu alarmlar yerinde kalır; yalnızca ezana ve güneşe bağlı tekrarlar yeni şehre uyar. */
    fun setDay(context: Context, day: MyDay, now: Long = System.currentTimeMillis()): Boolean {
        val old = MyDay.current
        MyDay.current = day
        val moved = old.province != day.province || old.district != day.district || old.sahurLead != day.sahurLead
        if (moved) Places.load(context)
        return save(if (moved) notes.map { Rules.replaced(it, now) } else notes)
    }

    private fun write(bytes: ByteArray): Boolean {
        val target = file ?: return false
        val out = try {
            target.startWrite()
        } catch (e: IOException) {
            Log.e(TAG, "Kayıt açılamadı", e)
            return false
        }
        return try {
            out.write(bytes)
            target.finishWrite(out)
            true
        } catch (e: IOException) {
            Log.e(TAG, "Kayıt yazılamadı", e)
            target.failWrite(out)
            false
        }
    }
}
