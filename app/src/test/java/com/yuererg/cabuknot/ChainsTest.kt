package com.yuererg.cabuknot

import com.yuererg.cabuknot.core.Chains
import com.yuererg.cabuknot.core.EntryParser
import com.yuererg.cabuknot.core.Kind
import com.yuererg.cabuknot.core.Step
import com.yuererg.cabuknot.core.Talk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ErrorCollector
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Birbirini bekleyen işler: "çamaşırı at 1 saat sonra as" */
class ChainsTest {
    private val zone = ZoneId.of("Europe/Istanbul")
    private val parser = EntryParser(zone)
    private val now = ms("2026-12-25T10:00")
    @get:Rule val errors = ErrorCollector()

    private fun ms(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()

    /** zincirler.txt: cümle|Z bölünür, O bölmek önerilir, B bölünmez|adım@bekleme. Bugün 25 Aralık 2026 cuma 10:00. */
    @Test fun `zincir listesi`() {
        val format = DateTimeFormatter.ofPattern("dd.MM HH.mm")
        val chains = Chains(zone) { s -> parser.parseAll(s, now).singleOrNull()?.takeIf { it.kind == Kind.ALARM } }
        val lines = javaClass.getResourceAsStream("/zincirler.txt")!!.bufferedReader().readLines().filter { it.isNotBlank() }
        assertTrue(lines.size > 150)
        for (line in lines) try {
            val (sentence, kind, steps) = line.split("|")
            val found = chains.find(Talk.edge(sentence).core, now)
            val actual = found?.steps?.joinToString(";") {
                it.text + "@" + if (it.at > 0) LocalDateTime.ofInstant(Instant.ofEpochMilli(it.at), zone).format(format) else if (it.wait > 0) "+${it.wait}" else "-"
            }
            assertEquals(sentence, listOf(kind, steps), listOf(if (found == null) "B" else if (found.sure) "Z" else "O", actual ?: "-"))
        } catch (e: AssertionError) { errors.addError(e) }
    }

    /** "Bitti"ye hiç basılmasa da süre cümlenin yazıldığı andan işler. */
    @Test fun `basilmazsa alarm kacmaz`() {
        val plan = Chains.plan(listOf(Step("çamaşırı at"), Step("as", 60), Step("katla", at = ms("2026-12-25T19:00"))), now)
        assertEquals(listOf(0L, ms("2026-12-25T11:00"), ms("2026-12-25T19:00")), plan)
        val e = parser.parseAll("çamaşırı at 1 saat sonra as 2 saat sonra topla", now).single()
        assertEquals(ms("2026-12-25T11:00"), e.alarmAt)
        assertEquals(3, e.steps.size)
    }
}
