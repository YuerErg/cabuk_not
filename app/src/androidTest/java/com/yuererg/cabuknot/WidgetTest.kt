package com.yuererg.cabuknot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.Base64
import android.util.Log
import android.view.View
import android.widget.FrameLayout
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yuererg.cabuknot.core.EntryParser
import com.yuererg.cabuknot.core.Kind
import com.yuererg.cabuknot.core.AlarmState
import com.yuererg.cabuknot.core.Note
import com.yuererg.cabuknot.data.NoteStore
import com.yuererg.cabuknot.widget.NextAlarmWidget
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WidgetTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun widget() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            NoteStore.save(emptyList())
            draw("14-widget-bos")
            NoteStore.save(
                listOf(Note(1, Kind.ALARM, "Toplantı", 1, System.currentTimeMillis() + 86_400_000, alarm = AlarmState.WAITING))
            )
            draw("15-widget")
            NoteStore.save(emptyList())
        }
    }

    /** Cümle çözücünün kalıpları telefonun kendi ifade motorunda da aynı sonucu vermeli. */
    @Test fun parserOnDevice() {
        fun kind(s: String) = EntryParser().parse(s).let { "${it.kind} ${it.text} ${it.repeat?.label}" }
        assertEquals("ALARM ilaç her gün", kind("her gün 9.00 ilaç"))
        assertEquals("ALARM ARA null", kind("YARIN AKŞAM 8'DE ARA"))
        assertEquals("ALARM ara null", kind("sekize çeyrek kala ara"))
        assertEquals("ALARM ders her salı, perşembe", kind("salı ve perşembe günleri 14.00 ders"))
        assertEquals("ALARM fırın null", kind("1 saat 30 dk sonra fırın"))
        assertEquals("TODO süt ₺12.50 null", kind("süt ₺12.50"))
        assertEquals("TODO ekmek $12.50 null", kind("ekmek $12.50"))
        assertEquals("TODO Beste'yi ara null", kind("Beste'yi ara"))
        assertEquals("IDEA yeni proje null", kind("FİKİR: yeni proje"))
        assertEquals(2, EntryParser().parseAll("9.00 ve 21.00 ilaç").size)
    }

    private fun draw(name: String) {
        val d = context.resources.displayMetrics.density
        val w = (320 * d).toInt()
        val h = (72 * d).toInt()
        val view = NextAlarmWidget.views(context).apply(context, FrameLayout(context))
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, w, h)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val out = ByteArrayOutputStream()
        Bitmap.createScaledBitmap(bitmap, 480, 108, true).compress(Bitmap.CompressFormat.PNG, 100, out)
        val text = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        text.chunked(3000).forEachIndexed { i, part -> Log.i("EKRAN", "$name $i $part") }
    }
}
