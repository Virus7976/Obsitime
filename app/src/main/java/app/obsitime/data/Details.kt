package app.obsitime.data

import app.obsi.core.data.Omni
import app.obsi.core.time.Day
import app.obsi.core.time.DayEntry
import app.obsi.core.time.Lines
import app.obsi.core.time.TimeFrontmatter
import app.obsi.core.time.TimePaths

/**
 * Details are an entry's note and its #tags (the note format does not change: tags stay `#words` in the one-line
 * note, so Hours reads them as it always did). This is when to ask for them, which entries still lack them, the
 * tag you usually use on a path, and the `#` completion in the note box. No Android in it.
 *
 * Two settings live in the shared settings note (Obsi/ObsiTime/ObsiTime.md), so Hours on the desktop follows them:
 * - `ask-details: off | stop | evening` (default evening): never, when an entry stops, or in Review the day.
 * - the path table's `Ask` column: `yes` means always ask when this path stops (Reading asks which book).
 *
 * Core's TimeSettings is gaining these as fields; until that lands the app reads and writes the raw key and column
 * here. Swapping to core later is a change of [mode] and [askPaths] only.
 */
object Details {
    const val KEY = "ask-details"
    const val COLUMN = "Ask"

    enum class Mode(val id: String, val label: String) {
        OFF("off", "Never"),
        STOP("stop", "When it stops"),
        EVENING("evening", "In the evening review");

        companion object {
            fun of(v: String?): Mode = entries.firstOrNull { it.id.equals(v?.trim(), ignoreCase = true) } ?: when (v?.trim()?.lowercase()) {
                "never", "no", "false" -> OFF
                "stopped", "on-stop", "every-stop" -> STOP
                else -> EVENING
            }
        }
    }

    // ---------------------------------------------------------------- The shared settings note

    /** `ask-details` from the settings note's text. Missing, blank or unknown reads as the default (evening). */
    fun mode(sharedText: String?): Mode =
        Mode.of(sharedText?.let { runCatching { TimeFrontmatter.read(it)[KEY] as? String }.getOrNull() })

    /** The settings note with `ask-details` set. Only that key's line changes. */
    fun withMode(text: String, mode: Mode): String {
        val l = Lines(text)
        TimeFrontmatter.setKey(l, KEY, mode.id)
        return l.toString()
    }

    private val YES = Regex("^(yes|true|x|on|ask|✓)$", RegexOption.IGNORE_CASE)
    private val ROW = Regex("""^\s*\|""")
    private val RULE = Regex("""^\s*\|?\s*:?-{2,}""")

    /** A table row's cells, trimmed, `\|` read as `|` (as core reads the path table). */
    internal fun cells(line: String): List<String> {
        var t = line.trim()
        if (t.startsWith("|")) t = t.substring(1)
        if (t.endsWith("|") && !t.endsWith("\\|")) t = t.substring(0, t.length - 1)
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var i = 0
        while (i < t.length) {
            when {
                t[i] == '\\' && i + 1 < t.length && t[i + 1] == '|' -> { cur.append('|'); i++ }
                t[i] == '|' -> { out += cur.toString().trim(); cur.setLength(0) }
                else -> cur.append(t[i])
            }
            i++
        }
        out += cur.toString().trim()
        return out
    }

    /** The path table: header line, its columns (lower case), first and last row lines. Null when there is none. */
    private data class Table(val head: Int, val cols: List<String>, val first: Int, val last: Int)

    private fun table(l: Lines): Table? {
        for (i in 0 until l.length - 1) {
            if (!ROW.containsMatchIn(l[i])) continue
            val head = cells(l[i]).map { it.lowercase() }
            if ("path" !in head || !RULE.containsMatchIn(l[i + 1])) continue
            var last = i + 1
            while (last + 1 < l.length && ROW.containsMatchIn(l[last + 1])) last++
            return Table(i, head, i + 2, last)
        }
        return null
    }

    /** The path keys whose `Ask` cell says yes. */
    fun askPaths(sharedText: String?): Set<String> {
        if (sharedText.isNullOrEmpty()) return emptySet()
        return runCatching {
            val l = Lines(sharedText)
            val t = table(l) ?: return emptySet()
            val p = t.cols.indexOf("path")
            val a = t.cols.indexOf(COLUMN.lowercase())
            if (a < 0) return emptySet()
            (t.first..t.last).mapNotNull { i ->
                val c = cells(l[i])
                val path = TimePaths.cleanPath(c.getOrElse(p) { "" })
                if (path.isNotEmpty() && YES.matches(c.getOrElse(a) { "" })) TimePaths.keyOf(path) else null
            }.toSet()
        }.getOrDefault(emptySet())
    }

    private fun esc(s: String) = s.replace("|", "\\|")

    /**
     * The settings note with [path]'s `Ask` cell set to yes or blank. Adds the column at the end of the table when
     * it is missing, and a row for the path (other cells blank) when it has none. A note with no path table gets
     * one with the usual columns. Other cells keep their text.
     */
    fun withAsk(text: String, path: String, on: Boolean): String {
        val clean = TimePaths.cleanPath(path)
        if (clean.isEmpty()) return text
        val l = Lines(text)
        var t = table(l)
        if (t == null) {
            if (!on) return text
            var n = l.length
            while (n > 0 && l[n - 1].isBlank()) n--
            val add = ArrayList<String>()
            if (n > 0 && l[n - 1] != "---") add += ""
            add += "| Path | Colour | Goal | Keywords | Old names | $COLUMN |"
            add += "| ---- | ------ | ---- | -------- | --------- | --- |"
            l.insert(n, add)
            t = table(l)!!
        }
        if (COLUMN.lowercase() !in t.cols) {
            if (!on) return text
            fun widen(line: String, cell: String) = line.trimEnd().removeSuffix("|").trimEnd() + " | $cell |"
            l[t.head] = widen(l[t.head], COLUMN)
            l[t.head + 1] = widen(l[t.head + 1], "---")
            for (i in t.first..t.last) l[i] = widen(l[i], "")
            t = table(l)!!
        }
        val p = t.cols.indexOf("path")
        val a = t.cols.indexOf(COLUMN.lowercase())
        val key = TimePaths.keyOf(clean)
        for (i in t.first..t.last) {
            val c = cells(l[i]).toMutableList()
            if (TimePaths.keyOf(TimePaths.cleanPath(c.getOrElse(p) { "" })) != key) continue
            while (c.size < t.cols.size) c += ""
            val want = if (on) "yes" else ""
            if (c[a] == want) return text
            c[a] = want
            l[i] = "| " + c.joinToString(" | ") { esc(it) } + " |"
            return l.toString()
        }
        if (!on) return text
        val row = t.cols.mapIndexed { i, _ -> when (i) { p -> esc(clean); a -> "yes"; else -> "" } }
        l.insert(t.last + 1, "| " + row.joinToString(" | ") + " |")
        return l.toString()
    }

    // ---------------------------------------------------------------- When to ask

    /** True when the entry already has details: any note at all (words or tags). */
    fun has(note: String): Boolean = note.isNotBlank()

    /**
     * Ask for details as [e] stops? Never for an off-the-clock path (sleep) or an entry that has a note already.
     * A path marked Ask always asks; otherwise only in [Mode.STOP]. A run under [minMinutes] is a mis-tap, not asked.
     */
    fun askAtStop(mode: Mode, pathAsks: Boolean, offClock: Boolean, note: String, minutes: Int, minMinutes: Int = 2): Boolean =
        !offClock && !has(note) && minutes >= minMinutes && (pathAsks || mode == Mode.STOP)

    /** "date|id": one entry, for the asked-once and skipped lists. */
    fun keyOf(date: String, id: String) = "$date|$id"

    /**
     * The entries the evening review offers to fill in: ended, at least [minMinutes] long, no note, not off the
     * clock, not skipped before. Longest first, at most [limit].
     */
    fun missing(day: Day?, offClock: (String) -> Boolean = { false }, skipped: Set<String> = emptySet(), limit: Int = 5, minMinutes: Int = 5): List<DayEntry> =
        day?.entries.orEmpty()
            .filter { !it.running && it.min >= minMinutes && !has(it.note) && !offClock(it.shown) && keyOf(it.date.ifEmpty { day!!.date }, it.id) !in skipped }
            .sortedWith(compareByDescending<DayEntry> { it.min }.thenBy { it.start })
            .take(limit)

    /** Keeps only today's and yesterday's keys, so the skipped list never grows. */
    fun keepRecent(keys: List<String>, today: String, yesterday: String): List<String> =
        keys.filter { it.startsWith("$today|") || it.startsWith("$yesterday|") }.distinct()

    /**
     * The tag [path] usually has: when at least [minEntries] of its entries in [days] exist and at least half carry a
     * tag, its most used tag. Null otherwise (a path you rarely tag is not nagged).
     */
    fun usualTag(days: List<Day>, path: String, minEntries: Int = 3): String? {
        val key = TimePaths.keyOf(path)
        if (key.isEmpty()) return null
        val mine = days.flatMap { d -> d.entries.filter { TimePaths.keyOf(it.shown) == key && !it.running } }
        if (mine.size < minEntries) return null
        val tagged = mine.count { Tags.inNote(it.note).isNotEmpty() }
        if (tagged * 2 < mine.size) return null
        return Tags.forPath(days, path, 1).firstOrNull()
    }

    /** Minutes per tag of [entries] whose path is [path] or under it, biggest first ("#algebra 1h 40m"). */
    fun tagTotals(days: List<Day>, path: String): List<Pair<String, Int>> {
        val key = TimePaths.keyOf(path)
        val mine = days.map { d -> d.copy(entries = d.entries.filter { TimePaths.keyOf(it.shown).let { k -> k == key || k.startsWith("$key/") } }) }
        return ReviewMath.byTag(mine)
    }

    /** The last few notes written on [path] (their words, tags left out), newest first, each once. */
    fun recentNotes(days: List<Day>, path: String, limit: Int = 3): List<String> {
        val key = TimePaths.keyOf(path)
        return days.sortedByDescending { it.date }.flatMap { d -> d.entries.filter { TimePaths.keyOf(it.shown) == key }.sortedByDescending { it.start } }
            .map { Tags.words(it.note) }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }.take(limit)
    }

    // ---------------------------------------------------------------- Typing

    /**
     * A reply typed in the notification ("ch 3 #algebra"), or a tapped tag choice ("#algebra"), merged into the note
     * already there: new words go after the old ones, a tag already in the note is not written twice.
     */
    fun mergeReply(existing: String, typed: String): String {
        val add = typed.replace('\n', ' ').trim()
        if (add.isEmpty()) return existing
        val words = Tags.words(add)
        var out = existing.trim()
        if (words.isNotEmpty()) out = if (out.isEmpty()) words else "$out $words"
        for (t in Tags.inNote(add)) out = Tags.add(out, t)
        return out
    }

    /**
     * The `#tag` being typed where the cursor is: its start (the `#`) and the letters after it, or null when the
     * cursor is not right after a `#word` start.
     */
    fun tagAt(text: String, cursor: Int): Pair<Int, String>? {
        val c = cursor.coerceIn(0, text.length)
        var i = c
        while (i > 0 && (text[i - 1].isLetterOrDigit() || text[i - 1] in "_/-")) i--
        if (i == 0 || text[i - 1] != '#') return null
        val hash = i - 1
        if (hash > 0 && !text[hash - 1].isWhitespace()) return null
        // The cursor must end the word: a tag being edited in the middle is left to the keyboard.
        if (c < text.length && (text[c].isLetterOrDigit() || text[c] in "_/-")) return null
        return hash to text.substring(i, c)
    }

    /** [text] with the tag being typed at [hash]..[cursor] replaced by `#tag ` and where the cursor goes after it. */
    fun complete(text: String, hash: Int, cursor: Int, tag: String): Pair<String, Int> {
        val t = Tags.clean(tag)
        val before = text.substring(0, hash)
        val after = text.substring(cursor.coerceIn(hash, text.length)).trimStart()
        val put = "#$t "
        return (before + put + after) to (before.length + put.length)
    }

    /** Tags matching what is typed after `#`, Omni-style fuzzy (letters in order, best first). Empty typed = [offered] as is. */
    fun matchTags(typed: String, offered: List<String>, limit: Int = 6): List<String> {
        if (typed.isEmpty()) return offered.take(limit)
        return offered.mapNotNull { t -> Omni.fuzzy(t, typed)?.let { t to it.score } }
            .sortedByDescending { it.second }.map { it.first }
            .take(limit)
    }
}
