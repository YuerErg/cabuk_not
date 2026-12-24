package com.yuererg.cabuknot.data

import com.yuererg.cabuknot.core.AlarmState
import com.yuererg.cabuknot.core.Kind
import com.yuererg.cabuknot.core.Note
import com.yuererg.cabuknot.core.Repeat
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

object NoteJson {
    fun write(notes: List<Note>): String {
        val list = JSONArray()
        for (n in notes) list.put(
            JSONObject().put("id", n.id).put("tur", n.kind.name).put("metin", n.text).put("kayit", n.createdAt)
                .put("alarm", n.alarmAt).put("ertelenen", n.snoozedTo).put("durum", n.alarm.name).put("bitti", n.done)
                .apply {
                    n.repeat?.let { put("tekrarGunler", it.days).put("tekrarAyGunu", it.monthDay).put("tekrarDakika", it.everyMin) }
                }
        )
        return JSONObject().put("surum", 1).put("notlar", list).toString()
    }

    /** Dosya bütünüyle okunamıyorsa hata verir; tek bir not bozuksa yalnızca o atlanır. */
    @Throws(JSONException::class)
    fun read(json: String): Result {
        val list = JSONObject(json).getJSONArray("notlar")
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
                    repeat = readRepeat(o),
                )
                notes[note.id] = note
            } catch (_: JSONException) {
                broken++
            } catch (_: IllegalArgumentException) {
                broken++
            }
        }
        return Result(notes.values.toList(), broken)
    }

    /** 1.0 sürümünün kayıtlarında bu alanlar yoktur. */
    private fun readRepeat(o: JSONObject): Repeat? {
        val repeat = Repeat(o.optInt("tekrarGunler") and Repeat.EVERY_DAY, o.optInt("tekrarAyGunu"), o.optInt("tekrarDakika"))
        return repeat.takeIf { it.days > 0 || it.monthDay in 1..31 || it.everyMin > 0 }
    }

    class Result(val notes: List<Note>, val broken: Int)
}
