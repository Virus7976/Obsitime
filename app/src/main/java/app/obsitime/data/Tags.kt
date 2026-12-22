package app.obsitime.data

import app.obsi.core.time.Day

/**
 * Tags are `#words` in an entry's note (the file format does not change). The screens treat them as chips: these
 * read them out of a note, and add or take one out by editing the note text, so the note stays one plain line.
 * The tag rule is the background tagger's (core TimeTags): `#` after a space or at the start, then letters,
 * digits, `_`, `/` or `-`.
 */
object Tags {
    private val TAG = Regex("""(^|\s)#([\p{L}\p{N}_/-]+)""")
    private val BAD = Regex("""[^\p{L}\p{N}_/-]+""")

    /** The tags in a note, in the order written, each once (case ignored), as written the first time. */
    fun inNote(note: String): List<String> {
        val seen = HashSet<String>()
        return TAG.findAll(note).map { it.groupValues[2] }.filter { seen.add(it.lowercase()) }.toList()
    }

    /** "#Deep work" → "Deep-work": no hash, spaces become dashes, anything a tag cannot hold goes. */
    fun clean(tag: String): String = tag.trim().trimStart('#').trim().replace(Regex("""\s+"""), "-").replace(BAD, "").trim('-')

    fun has(note: String, tag: String): Boolean = inNote(note).any { it.equals(clean(tag), ignoreCase = true) }

    /** The note with `#tag` added at the end. Unchanged when the tag is empty or already there. */
    fun add(note: String, tag: String): String {
        val t = clean(tag)
        if (t.isEmpty() || has(note, t)) return note
        val base = note.trimEnd()
        return if (base.isEmpty()) "#$t" else "$base #$t"
    }

    /** The note with every `#tag` (case ignored) taken out, and the spaces it leaves tidied. */
    fun remove(note: String, tag: String): String {
        val t = clean(tag)
        if (t.isEmpty()) return note
        val out = TAG.replace(note) { m -> if (m.groupValues[2].equals(t, ignoreCase = true)) m.groupValues[1] else m.value }
        return out.replace(Regex("""[ \t]{2,}"""), " ").trim()
    }

    /**
     * Tags you already use that the note's words name but the note does not tag yet: "worked on focus stuff"
     * suggests #focus, "deep work" suggests #deep-work. Plain word matching, no AI; [known] keeps its order.
     */
    fun suggestIn(note: String, known: List<String>, limit: Int = 3): List<String> {
        val have = inNote(note).map { it.lowercase() }.toSet()
        val text = " " + words(note).lowercase().replace(Regex("""[^\p{L}\p{N}]+"""), " ") + " "
        if (text.isBlank()) return emptyList()
        val seen = HashSet<String>()
        return known.filter { t ->
            val k = t.lowercase()
            val spoken = k.substringAfterLast('/').replace(Regex("""[-_]+"""), " ").trim()
            spoken.length >= 3 && k !in have && seen.add(k) && " $spoken " in text
        }.take(limit)
    }

    /** Adds the tag when it is missing, else takes it out. */
    fun toggle(note: String, tag: String): String = if (has(note, tag)) remove(note, tag) else add(note, tag)

    /** The note without its tags: the words you wrote. */
    fun words(note: String): String = TAG.replace(note) { it.groupValues[1] }.replace(Regex("""[ \t]{2,}"""), " ").trim()

    /**
     * Tags used in these days, most used first (ties: the one used last first), each once.
     * The spelling is the latest one used.
     */
    fun recent(days: List<Day>, limit: Int = 12): List<String> {
        data class Count(var name: String, var n: Int, var last: String)
        val count = LinkedHashMap<String, Count>()
        for (d in days) for (e in d.entries) for (t in inNote(e.note)) {
            val c = count.getOrPut(t.lowercase()) { Count(t, 0, "") }
            c.n++
            val at = d.date + "%05d".format(e.start)
            if (at >= c.last) { c.last = at; c.name = t }
        }
        return count.values.sortedWith(compareByDescending<Count> { it.n }.thenByDescending { it.last }).take(limit).map { it.name }
    }

    /**
     * The tags used with one path, most used first (then the latest), as last written: the first chips the
     * entry and Stop sheets offer for that path. Paths match as [TimePaths.keyOf] does (case, slashes).
     */
    fun forPath(days: List<Day>, path: String, limit: Int = 12): List<String> {
        val key = app.obsi.core.time.TimePaths.keyOf(path)
        if (key.isEmpty()) return emptyList()
        val mine = days.map { d -> d.copy(entries = d.entries.filter { app.obsi.core.time.TimePaths.keyOf(it.shown) == key }) }
        return recent(mine, limit)
    }

    /** [path]'s own tags first, then the recent ones, each tag once. */
    fun offered(pathTags: List<String>, recent: List<String>): List<String> =
        (pathTags + recent).distinctBy { it.lowercase() }
}
