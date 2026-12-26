package com.yuererg.cabuknot.core

/** Uzun nota sonradan, tarihiyle eklenen yazı. */
data class Added(val at: Long, val text: String)

/** Uzun notun tek konusu: başlığı ve parçaları. */
data class Topic(val title: String, val parts: List<String>, /** Başlığı kullanıcı yazdı. */ val own: Boolean = false, /** Maddelerin üstünde düz yazı kalan giriş cümlesi. */ val lead: String = "")

/**
 * Uzun notun yazısı düz metindir; maddeler ve ara başlıklar satır başındaki işaretten anlaşılır.
 * Böylece not paylaşılınca, aranınca ya da eski sürümde açılınca da okunur kalır.
 */
object Page {
    enum class Row(val mark: String) { TEXT(""), OPEN("☐ "), DONE("☑ "), DOT("• "), HEAD("# ") }

    /** Bir düzeltme: [from] ile [to] arası [text] olur. */
    class Fix(val from: Int, val to: Int, val text: String)

    fun row(line: CharSequence): Row = Row.entries.firstOrNull { it != Row.TEXT && line.startsWith(it.mark) } ?: Row.TEXT

    fun words(line: String): String = line.removePrefix(row(line).mark)

    /** Not cümle değil sayfa mı: üç ve daha çok satır ya da uzun bir yazı. */
    fun long(text: String): Boolean = text.length > LONG || text.lineSequence().count { it.isNotBlank() } >= 3

    fun lineStart(text: CharSequence, at: Int): Int {
        var i = at.coerceIn(0, text.length)
        while (i > 0 && text[i - 1] != '\n') i--
        return i
    }

    fun lineEnd(text: CharSequence, at: Int): Int {
        var i = at.coerceIn(0, text.length)
        while (i < text.length && text[i] != '\n') i++
        return i
    }

    private fun lineRow(text: CharSequence, start: Int): Row = row(text.subSequence(start, minOf(start + 2, text.length)))

    /** Biten ve bütün maddeler; işaretli madde yoksa null. */
    fun progress(text: String): Pair<Int, Int>? {
        val rows = text.lineSequence().map(::row).toList()
        val done = rows.count { it == Row.DONE }
        val all = done + rows.count { it == Row.OPEN }
        return if (all == 0) null else done to all
    }

    /** [at] konumundaki satırın kutusu. */
    fun ticked(text: CharSequence, at: Int): Fix? {
        val start = lineStart(text, at)
        return when (lineRow(text, start)) {
            Row.OPEN -> Fix(start, start + 2, Row.DONE.mark)
            Row.DONE -> Fix(start, start + 2, Row.OPEN.mark)
            else -> null
        }
    }

    /** [at] konumuna satır sonu yazıldı: madde sürer, boş madde ise liste biter. */
    fun entered(text: CharSequence, at: Int): Fix? {
        val start = lineStart(text, at)
        val row = lineRow(text, start)
        if (row == Row.TEXT || row == Row.HEAD) return null
        if (text.subSequence(start + 2, at).isBlank()) return Fix(start, at + 1, "")
        // Satır ortadan bölünmüş olabilir; yarısı da maddedir.
        return Fix(at + 1, at + 1, if (row == Row.DONE) Row.OPEN.mark else row.mark)
    }

    /** İşaretin boşluğu silindi: işaretin kendisi de kalkar, satır düz yazı olur. */
    fun erased(text: CharSequence, at: Int, gone: Char = ' '): Fix? {
        val start = lineStart(text, at)
        if (gone != ' ' || at != start + 1 || start >= text.length) return null
        return if (Row.entries.any { it != Row.TEXT && it.mark[0] == text[start] }) Fix(start, start + 1, "") else null
    }

    /** "Madde" düğmesi: seçili satırlar madde olur, hepsi zaten maddeyse düz yazıya döner. */
    fun listed(text: String, from: Int, to: Int, mark: Row): Fix {
        val a = lineStart(text, minOf(from, to))
        val b = lineEnd(text, maxOf(from, to))
        val lines = text.substring(a, b).split('\n')
        val items = setOf(Row.OPEN, Row.DONE, Row.DOT)
        val full = lines.filter { it.isNotBlank() }
        val off = full.isNotEmpty() && full.all { row(it) in items }
        return Fix(a, b, lines.joinToString("\n") { line ->
            when {
                off -> words(line)
                line.isBlank() && lines.size > 1 -> line
                row(line) in items -> line
                else -> mark.mark + words(line)
            }
        })
    }

    /** Fikir ile yapılacak arasında geçince maddelerin işareti de değişir; bitmiş maddeler durur. */
    fun turned(text: String, kind: Kind): String {
        val (old, new) = if (kind == Kind.IDEA) Row.OPEN to Row.DOT else Row.DOT to Row.OPEN
        return text.split('\n').joinToString("\n") { if (row(it) == old) new.mark + words(it) else it }
    }

    /** Yeni madde, son maddenin altına; madde yoksa yazının sonuna. */
    fun withItem(text: String, item: String): String {
        val lines = text.trimEnd().split('\n').toMutableList()
        val line = Row.OPEN.mark + item.trim()
        if (text.isBlank()) return line
        val last = lines.indexOfLast { row(it) == Row.OPEN || row(it) == Row.DONE }
        if (last < 0) lines += line else lines.add(last + 1, line)
        return lines.joinToString("\n")
    }

    /** İşaretsiz yazı; model bunu okur. */
    fun plain(text: String): String = text.lineSequence().joinToString("\n", transform = ::words).trim()

    /** Konular yazıya dökülür. Tek konuda ara başlık olmaz; bitmiş maddeler bitmiş kalır. */
    fun written(topics: List<Topic>, kind: Kind, old: String = ""): String {
        val done = old.lineSequence().filter { row(it) == Row.DONE }.flatMap { words(it).split(SENTENCE) }.map(::bare).toSet()
        val mark = if (kind == Kind.TODO) Row.OPEN else Row.DOT
        return topics.joinToString("\n\n") { topic ->
            // Parça zaten başlığın kendisiyse iki kez yazılmaz.
            val parts = topic.parts.filter { topics.size == 1 || fold(it.trim(' ', '.', ':')) != fold(topic.title) }
            (listOf(Row.HEAD.mark + topic.title).filter { topics.size > 1 } + listOf(topic.lead.trim()).filter { it.isNotEmpty() } +
                parts.map { (if (bare(it) in done) Row.DONE.mark else mark.mark) + it.trim().capitalizeTr() }).joinToString("\n")
        }
    }

    /** Listedeki kartta başlığın altında görünen yazı; başlıkla aynı başlıyorsa tekrarı atılır. */
    fun preview(note: Note): String {
        val items = StringBuilder()
        var last = Row.TEXT
        for (line in note.text.lineSequence()) {
            val said = words(line).trim()
            if (said.isEmpty()) continue
            val row = row(line)
            if (items.isNotEmpty()) items.append(if (last != Row.TEXT && last != Row.HEAD && row != Row.TEXT && items.last().isLetterOrDigit()) ", " else if (last == Row.HEAD) ": " else if (items.last().isLetterOrDigit()) ". " else " ")
            items.append(said)
            last = row
            if (items.length > 400) break
        }
        val all = items.toString()
        val title = heading(note)
        if (!fold(all).startsWith(fold(title))) return all
        val rest = all.substring(title.length)
        // Başlık cümlenin ortasında bitiyorsa cümle bozulmasın.
        return if (rest.isEmpty() || rest.trimStart().firstOrNull()?.let { it in ".,:;!?" } == true) rest.trimStart('.', ',', ':', ';', '!', '?', ' ') else all
    }

    /** Kullanıcının başlığı, yoksa modelin yazıdan seçtiği, o da yoksa ilk satır. */
    fun heading(note: Note): String {
        note.head.ifBlank { note.guess }.takeIf { it.isNotBlank() }?.let { return it.trim() }
        val first = note.text.lineSequence().map { words(it).trim() }.firstOrNull { it.isNotEmpty() } ?: note.added.firstOrNull()?.text ?: "Başlıksız not"
        if (first.length <= 60) return first
        return first.take(60).substringBeforeLast(' ') + "…"
    }

    /** Paylaşılan hali. */
    fun shared(note: Note, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String = buildList {
        add(heading(note))
        note.text.lineSequence().joinToString("\n") { if (row(it) == Row.HEAD) words(it) else it }.trim().takeIf { it.isNotEmpty() && it != heading(note) }?.let(::add)
        note.added.forEach { add(formatDay(it.at, zone = zone).capitalizeTr() + ": " + it.text) }
    }.joinToString("\n\n")

    /** Aramada bakılan her şey. */
    fun searched(note: Note): String =
        if (note.head.isEmpty() && note.guess.isEmpty() && note.added.isEmpty()) note.text
        else (listOf(note.head, note.guess, note.text) + note.added.map { it.text }).joinToString("\n")

    private fun bare(s: String) = fold(s.trim(' ', '.', ',', '!', '?', ':', ';'))
    private val SENTENCE = Regex("[.!?]+\\s+")
    private const val LONG = 140
}
