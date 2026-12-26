package com.yuererg.cabuknot.data

import com.yuererg.cabuknot.core.Added
import com.yuererg.cabuknot.core.AlarmState
import com.yuererg.cabuknot.core.Kind
import com.yuererg.cabuknot.core.Moment
import com.yuererg.cabuknot.core.MyDay
import com.yuererg.cabuknot.core.Note
import com.yuererg.cabuknot.core.Quiet
import com.yuererg.cabuknot.core.Repeat
import com.yuererg.cabuknot.core.Step
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

object NoteJson {
    fun write(notes: List<Note>, quiet: Quiet = Quiet(), day: MyDay = MyDay()): String {
        val list = JSONArray()
        for (n in notes) list.put(
            JSONObject().put("id", n.id).put("tur", n.kind.name).put("metin", n.text).put("kayit", n.createdAt)
                .put("alarm", n.alarmAt).put("ertelenen", n.snoozedTo).put("durum", n.alarm.name).put("bitti", n.done).put("bitis", n.doneAt).put("sessiz", n.silent)
                .apply {
                    if (n.steps.isNotEmpty()) {
                        put("adimlar", JSONArray().apply { n.steps.forEach { put(JSONObject().put("metin", it.text).put("bekle", it.wait).put("saat", it.at)) } })
                        put("adim", n.step).put("adimBas", n.from).put("adimCaldi", n.rung)
                    }
                    if (n.page) put("sayfa", true)
                    if (n.auto) put("turuModelden", true)
                    if (n.head.isNotEmpty()) put("baslik", n.head)
                    if (n.guess.isNotEmpty()) put("baslikTahmini", n.guess)
                    if (n.raw.isNotEmpty()) put("onceki", n.raw).put("oncekiBaslik", n.rawHead).put("duzenli", n.arranged)
                    if (n.added.isNotEmpty()) put("ekler", JSONArray().apply { n.added.forEach { put(JSONObject().put("an", it.at).put("metin", it.text)) } })
                    n.repeat?.let {
                        put("tekrarGunler", it.days).put("tekrarAyGunu", it.monthDay).put("tekrarDakika", it.everyMin).put("gecede", it.night)
                            .put("tekrarYilGunu", it.yearDay).put("tekrarSonGun", it.until)
                        if (it.untilMin > 0) put("tekrarSonSaat", it.untilMin)
                    }
                }
        )
        val night = JSONObject().put("acik", quiet.on).put("bas", quiet.from).put("son", quiet.to)
        return JSONObject().put("surum", 1).put("gece", night).put("gunum", writeDay(day)).put("notlar", list).toString()
    }

    private fun writeDay(day: MyDay) = JSONObject()
        .put("bolumler", JSONObject().apply { day.parts.forEach { (key, minute) -> put(key, minute) } })
        .put("vakitler", JSONArray().apply {
            for (m in day.own) put(JSONObject().put("ad", m.name).put("saat", m.minute).put("sozler", JSONArray().apply { m.words.forEach { put(it) } }))
        })

    private fun readDay(o: JSONObject?): MyDay {
        if (o == null) return MyDay()
        val parts = o.optJSONObject("bolumler")
        val own = o.optJSONArray("vakitler") ?: JSONArray()
        return MyDay(
            parts = MyDay.PARTS.mapNotNull { p -> parts?.optInt(p.key, -1)?.takeIf { it in 0..1439 }?.let { p.key to it } }.toMap(),
            own = (0 until own.length()).mapNotNull { i ->
                val m = own.optJSONObject(i) ?: return@mapNotNull null
                val words = m.optJSONArray("sozler") ?: JSONArray()
                val minute = m.optInt("saat", -1)
                if (m.optString("ad").isBlank() || minute !in 0..1439) null
                else Moment(m.optString("ad"), minute, (0 until words.length()).map { words.optString(it) }.filter { it.isNotBlank() })
            },
        )
    }

    /** Dosya bütünüyle okunamıyorsa hata verir; tek bir not bozuksa yalnızca o atlanır. */
    @Throws(JSONException::class)
    fun read(json: String): Result {
        val whole = JSONObject(json)
        val list = whole.getJSONArray("notlar")
        val notes = LinkedHashMap<Long, Note>()
        var broken = 0
        for (i in 0 until list.length()) {
            try {
                val o = list.getJSONObject(i)
                val note = Note(
                    id = o.getLong("id"),
                    kind = Kind.valueOf(o.getString("tur")),
                    text = o.getString("metin"),
                    createdAt = o.getLong("kayit"),
                    alarmAt = o.optLong("alarm"),
                    snoozedTo = o.optLong("ertelenen"),
                    alarm = AlarmState.valueOf(o.optString("durum", AlarmState.NONE.name)),
                    done = o.optBoolean("bitti"),
                    repeat = readRepeat(o), silent = o.optBoolean("sessiz"), doneAt = o.optLong("bitis"),
                ).let { readSteps(it, o) }.let { readPage(it, o) }
                notes[note.id] = note
            } catch (_: JSONException) {
                broken++
            } catch (_: IllegalArgumentException) {
                broken++
            }
        }
        return Result(notes.values.toList(), broken, readQuiet(whole.optJSONObject("gece")), readDay(whole.optJSONObject("gunum")))
    }

    /** 1.8 öncesinin kayıtlarında yoktur. Bozuk zincir tek nota döner, not kaybolmaz. */
    private fun readSteps(note: Note, o: JSONObject): Note {
        val list = o.optJSONArray("adimlar") ?: return note
        val steps = (0 until list.length()).mapNotNull { i ->
            val s = list.optJSONObject(i) ?: return@mapNotNull null
            s.optString("metin").takeIf { it.isNotBlank() }?.let { Step(it, s.optLong("bekle").coerceAtLeast(0), s.optLong("saat").coerceAtLeast(0)) }
        }
        if (steps.size < 2 || steps.size != list.length() || note.repeat != null) return note
        return note.copy(steps = steps, step = o.optInt("adim").coerceIn(0, steps.size), from = o.optLong("adimBas"), rung = o.optBoolean("adimCaldi"))
    }

    /** 1.9 öncesinin kayıtlarında yoktur. */
    private fun readPage(note: Note, o: JSONObject): Note {
        val list = o.optJSONArray("ekler") ?: JSONArray()
        return note.copy(
            page = o.optBoolean("sayfa") && note.steps.isEmpty(), auto = o.optBoolean("turuModelden"), head = o.optString("baslik"), guess = o.optString("baslikTahmini"),
            raw = o.optString("onceki"), rawHead = o.optString("oncekiBaslik"), arranged = o.optBoolean("duzenli"),
            added = (0 until list.length()).mapNotNull { i -> list.optJSONObject(i)?.takeIf { it.optString("metin").isNotBlank() }?.let { Added(it.optLong("an"), it.optString("metin")) } },
        )
    }

    /** 1.4 öncesinin kayıtlarında yoktur. */
    private fun readQuiet(o: JSONObject?): Quiet {
        val usual = Quiet()
        if (o == null) return usual
        val from = o.optInt("bas", usual.from)
        val to = o.optInt("son", usual.to)
        return if (from in 0..1439 && to in 0..1439) Quiet(o.optBoolean("acik", true), from, to) else usual
    }

    /** 1.0 sürümünün kayıtlarında bu alanlar yoktur. 1.8'de ezana bağlı kurulmuş tekrar, en son çaldığı saatte sabit kalır. */
    private fun readRepeat(o: JSONObject): Repeat? {
        val repeat = Repeat(o.optInt("tekrarGunler") and Repeat.EVERY_DAY, o.optInt("tekrarAyGunu"), o.optInt("tekrarDakika"), o.optBoolean("gecede"),
            o.optInt("tekrarYilGunu").takeIf { it / 100 in 1..12 && it % 100 in 1..java.time.Month.of(it / 100).maxLength() } ?: 0,
            o.optLong("tekrarSonGun").coerceAtLeast(0), o.optLong("tekrarSonSaat").coerceAtLeast(0),
        )
        return repeat.takeIf { it.days > 0 || it.monthDay in 1..31 || it.everyMin > 0 || it.yearDay > 0 }
    }

    class Result(val notes: List<Note>, val broken: Int, val quiet: Quiet, val day: MyDay)
}
