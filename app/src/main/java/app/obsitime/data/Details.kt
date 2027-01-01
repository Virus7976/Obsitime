package app.obsitime.data

import app.obsi.core.data.Omni
import app.obsi.core.time.Day
import app.obsi.core.time.DayEntry
import app.obsi.core.time.TimePaths

/**
 * Details are an entry's note and its #tags (the note format does not change: tags stay `#words` in the one-line
 * note, so Hours reads them as it always did). This is when to ask for them, which entries still lack them, the
 * tag you usually use on a path, and the `#` completion in the note box. No Android in it.
 *
 * Two settings live in the shared settings note (Obsi/ObsiTime/ObsiTime.md), so Hours on the desktop follows them,
 * read and written by core: `ask-details: off | stop | evening` (core TimeSettings.askDetails, default evening), and
 * the path table's `Ask` column (core PathRow.ask): a path that always asks when it stops (Reading asks which book).
 */
object Details {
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
