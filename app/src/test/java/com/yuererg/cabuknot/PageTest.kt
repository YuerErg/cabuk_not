package com.yuererg.cabuknot

import com.yuererg.cabuknot.core.Added
import com.yuererg.cabuknot.core.AlarmState
import com.yuererg.cabuknot.core.Items
import com.yuererg.cabuknot.core.Kind
import com.yuererg.cabuknot.core.Note
import com.yuererg.cabuknot.core.Page
import com.yuererg.cabuknot.core.Rules
import com.yuererg.cabuknot.core.Tab
import com.yuererg.cabuknot.core.Topic
import com.yuererg.cabuknot.core.title
import com.yuererg.cabuknot.data.NoteJson
import com.yuererg.cabuknot.mind.Net
import com.yuererg.cabuknot.mind.Pieces
import com.yuererg.cabuknot.mind.Reader
import java.io.File
import java.util.concurrent.Executors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageTest {
    private val now = 1_790_000_000_000L
    private fun page(text: String, kind: Kind = Kind.IDEA, head: String = "", guess: String = "") = Note(1, kind, text, now, page = true, head = head, guess = guess)
    private fun String.with(fix: Page.Fix?) = if (fix == null) this else replaceRange(fix.from, fix.to, fix.text)

    @Test fun `enter sürdürür, boş madde listeyi bitirir`() {
        fun enter(s: String, at: Int = s.length) = (s.substring(0, at) + "\n" + s.substring(at)).let { it.with(Page.entered(it, at)) }
        assertEquals("☐ süt\n☐ ", enter("☐ süt"))
        assertEquals("☑ süt\n☐ ", enter("☑ süt"))
        assertEquals("• süt\n• ", enter("• süt"))
        assertEquals("düz\n", enter("düz"))
        assertEquals("# Başlık\n", enter("# Başlık"))
        assertEquals("☐ süt\n", enter("☐ süt\n☐ "))
        assertEquals("☐ süt\n☐ al", enter("☐ sütal", 5))
    }

    @Test fun `işaretin boşluğu silinince madde düz yazı olur`() {
        assertEquals("a\nsüt", "a\n☐süt".with(Page.erased("a\n☐süt", 3)))
        assertNull(Page.erased("a\nsüt", 3))
        assertNull(Page.erased("a\n☐ süt", 5))
        assertNull(Page.erased("#", 1, 'a'))
    }

    @Test fun `kutu işaretlenir ve geri alınır`() {
        val s = "Liste\n☐ süt\n☑ ekmek"
        assertEquals("Liste\n☑ süt\n☑ ekmek", s.with(Page.ticked(s, 8)))
        assertEquals("Liste\n☐ süt\n☐ ekmek", s.with(Page.ticked(s, s.length)))
        assertNull(Page.ticked(s, 0))
        assertEquals(1 to 2, Page.progress(s))
        assertNull(Page.progress("• a\nb"))
    }

    @Test fun `madde düğmesi satırları açar ve kapar`() {
        val s = "süt\nekmek\n\nson"
        assertEquals("☐ süt\n☐ ekmek\n\nson", s.with(Page.listed(s, 0, 6, Page.Row.OPEN)))
        val t = "☑ süt\n☐ ekmek"
        assertEquals("süt\nekmek", t.with(Page.listed(t, 0, t.length, Page.Row.OPEN)))
        assertEquals("• ", "".with(Page.listed("", 0, 0, Page.Row.DOT)))
    }

    @Test fun `tür değişince maddeler döner, bitenler kalır`() {
        assertEquals("• a\n☑ b\nc", Page.turned("☐ a\n☑ b\nc", Kind.IDEA))
        assertEquals("☐ a\n☑ b\nc", Page.turned("• a\n☑ b\nc", Kind.TODO))
    }

    @Test fun `yeni madde son maddenin altına girer`() {
        assertEquals("a\n☐ b\n☐ c\nson", Page.withItem("a\n☐ b\nson", "c"))
        assertEquals("a\n☐ c", Page.withItem("a", "c "))
        assertEquals("☐ c", Page.withItem("", "c"))
    }

    @Test fun `düzenlenen not önceki haline döner`() {
        val note = page("a yap b yap\n☑ eski", Kind.TODO)
        val one = Rules.arranged(note, listOf(Topic("İşler", listOf("a yap", "b yap", "eski"))))
        assertEquals("☐ A yap\n☐ B yap\n☑ Eski", one.text)
        assertEquals("İşler", one.title)
        val back = Rules.swapped(one)
        assertEquals(note.text, back.text)
        assertEquals("", back.head)
        assertEquals(one.text, Rules.swapped(back).text)
        val again = Rules.arranged(one, listOf(Topic("Yeni ad", listOf("a yap"), own = true)))
        assertEquals(note.text, again.raw)
        assertEquals("Yeni ad", again.title)
        assertEquals(one.text, Rules.arranged(back, listOf(Topic("İşler", listOf("a yap")))).let { back.raw })
        assertEquals(note.text, Rules.arranged(back, listOf(Topic("İşler", listOf("a yap")))).raw)
        assertEquals("☑ Süt al.\n☑ Ekmek al\n☐ Yağ", Rules.arranged(page("☑ Süt al. Ekmek al\n☐ Yağ", Kind.TODO), listOf(Topic("M", listOf("Süt al.", "Ekmek al", "Yağ")))).text)
        val two = Rules.arranged(note, listOf(Topic("A", listOf("a yap")), Topic("B", listOf("b yap"))))
        assertEquals("# A\n☐ A yap\n\n# B\n☐ B yap", two.text)
        assertEquals(listOf("A", "B"), Rules.apart(note, listOf(Topic("A", listOf("a yap")), Topic("B", listOf("b yap"))), 5, now).map { it.title })
    }

    @Test fun `uzun notun alarmı türünü değiştirmez, bitti arşive göndermez`() {
        val n = Rules.reminded(page("uzun fikir"), now + 1000)
        assertEquals(Kind.IDEA, n.kind)
        for (tab in listOf(Tab.ALL, Tab.ALARM, Tab.IDEA)) assertEquals(listOf(n), Rules.visible(listOf(n), tab, ""))
        assertEquals(emptyList<Note>(), Rules.visible(listOf(n), Tab.TODO, ""))
        val rang = Rules.finished(n, now + 1000)
        assertFalse(rang.done)
        assertEquals(AlarmState.RANG, rang.alarm)
        assertEquals(AlarmState.WAITING, Rules.toggled(Rules.toggled(n, now), now).alarm)
        assertEquals(0L, Rules.reminded(n, 0).alarmAt)
    }

    @Test fun `kayıt gidip gelir, aramada başlık ve ekler bulunur`() {
        val n = page("☐ a\n☑ b", Kind.TODO, "Başlığım", "tahmin").copy(auto = true, added = listOf(Added(now, "sonra geldi")), raw = "a b", rawHead = "eski")
        assertEquals(listOf(n), NoteJson.read(NoteJson.write(listOf(n))).notes)
        for (q in listOf("basligim", "sonra", "tahmin")) assertEquals(1, Rules.visible(listOf(n), Tab.ALL, q).size)
        val plain = Note(2, Kind.TODO, "süt al", now)
        assertFalse(NoteJson.write(listOf(plain)).contains("sayfa"))
        assertEquals(listOf(plain), NoteJson.read(NoteJson.write(listOf(plain))).notes)
    }

    @Test fun `eski uzun notlar sayfadır, kısalar ve alarmlılar değildir`() {
        assertTrue(Note(1, Kind.TODO, "a\nb\nc", now).isPage)
        assertTrue(Note(1, Kind.TODO, "uzun ".repeat(40), now).isPage)
        assertFalse(Note(1, Kind.TODO, "süt al", now).isPage)
        assertFalse(Note(1, Kind.ALARM, "a\nb\nc", now, alarmAt = now).isPage)
    }

    @Test fun `kartta başlık iki kez yazılmaz`() {
        assertEquals("Güneş az geliyor.", Page.preview(page("Balkonda domates\nGüneş az geliyor.", head = "Balkonda domates")))
        assertEquals("Süt, ekmek", Page.preview(page("☐ Süt\n☑ ekmek", head = "Market")))
        assertEquals("Domates ekmek istiyorum", Page.preview(page("Domates ekmek istiyorum", guess = "Domates ekmek")))
        assertEquals("İlk satır", Page.heading(page("\n☐ İlk satır\niki")))
    }

    private val reader by lazy {
        val dir = listOf("src/main/assets", "app/src/main/assets").map(::File).first { it.isDirectory }
        Reader(File(dir, "model.bin").inputStream().use { Net(it, Executors.newFixedThreadPool(2) { r -> Thread(r).apply { isDaemon = true } }, 2) }, Pieces(File(dir, "sozluk.txt").readLines()))
    }

    @Test fun `model uzun fikri tanır, başlığı yazının içinden seçer`() {
        val idea = "Mahalledeki eski kitapları toplayıp durağa küçük bir kitaplık yapsak, insanlar beklerken okusa. Üstüne yağmur gelmesin diye saçak lazım."
        val sort = reader.sort(idea)
        assertTrue("${sort.alarm} ${sort.idea}", sort.idea > 0.9f && sort.alarm < 0.02f)
        assertTrue(idea.contains(reader.title(idea), ignoreCase = true))
        assertTrue(reader.sort("yarın saat 15.00te dişçi randevum var unutmadan bir saat önce haber ver bana lütfen").alarm > 0.5f)
    }

    @Test fun `düzenleme hiçbir harfi kaybetmez`() {
        fun letters(s: String) = s.filterNot { it.isWhitespace() }
        val note = "Balkona saksı alınması\nHer sabah sulanacak saksılar yazılacak. Liste asılacak\n\nMahalle takas dolabı\nKullanılmayan kitaplar kapının yanına konacak"
        val long = (1..40).joinToString("\n") { "$it numaralı satırda anlatılan iş için yeni bir düzen kurulacak ve sonra denenecek." }
        for (text in listOf(note, long, "tek", "a ".repeat(900), "x".repeat(3000), "🙂 emoji ile başlayan not\n\n\n•• garip ☐ işaret"))
            assertEquals(letters(text), letters(reader.organize(text).flatMap { it.parts }.joinToString("")))
    }

    private fun tidy(vararg parts: String) = Items.tidy(listOf(Topic("Başlık", parts.toList()))).single()

    @Test fun `giriş cümlesi madde olmaz, bağlama sözleri ve virgüller atılır`() {
        val t = tidy("Nikahtan önce salonu süslemem gerekiyor.", "Önce tüller gerilecek,", "sonra fiyonk bağlanacak,", "bir de ses düzeni denenecek.")
        assertEquals("Nikahtan önce salonu süslemem gerekiyor.", t.lead)
        assertEquals(listOf("tüller gerilecek", "fiyonk bağlanacak", "ses düzeni denenecek"), t.parts)
    }

    @Test fun `virgülle sürmeyen maddeler olduğu gibi kalır`() {
        val parts = listOf("Salonu süslemem gerekiyor.", "Önce tüller gerilecek.", "Sonra fiyonk bağlanacak.", "Bir de ses denenecek.")
        val t = tidy(*parts.toTypedArray())
        assertEquals("", t.lead)
        assertEquals(parts, t.parts)
        // İlk cümle bir işin bütününü söylemiyorsa madde kalır.
        assertEquals("", tidy("Musluk damlatıyordu.", "Usta aranacak,", "conta alınacak,", "vana açılacak.").lead)
        assertEquals("sonra", tidy("Tüller gerilecek,", "sonra,", "bitti.").parts[1])
    }

    @Test fun `model virgüllü işleri maddelere ayırır, başlığı girişten seçer`() {
        for ((note, title, items) in listOf(
            Triple("Nikahtan önce salonu süslemem gerekiyor. Önce tüller gerilecek, sonra sandalyelere fiyonk bağlanacak, girişe çiçek konacak, bir de ses düzeni denenecek.", "Salonu süsleme",
                listOf("tüller gerilecek", "sandalyelere fiyonk bağlanacak", "girişe çiçek konacak", "ses düzeni denenecek")),
            Triple("Annemin eski dikiş makinesini tamir ettirmem lazım. Kayışı değişecek, iğnesi yenilenecek, pedalı yağlanacak, bir de kutusu cilalanacak.", null,
                listOf("Kayışı değişecek", "iğnesi yenilenecek", "pedalı yağlanacak", "kutusu cilalanacak")),
        )) {
            val topic = Items.tidy(reader.organize(note)).single()
            assertEquals(note.substringBefore(". ") + ".", topic.lead)
            assertEquals(items, topic.parts)
            if (title != null) assertEquals(title, topic.title)
            assertTrue(topic.title, topic.title.split(" ").size in 2..6)
        }
    }
}