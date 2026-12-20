package app.obsitime.data

import java.io.File

/**
 * Copies of files as they were before an import (or a restore) changed them, kept in the app's own storage.
 * One copy per file until [clear]: so the copy is always the file from before the first import that touched it,
 * however many imports came after. `index.tsv` lists "where, path, copy"; "-" marks a file that was not there.
 */
class Snapshots(private val dir: File) {
    private val index get() = File(dir, "index.tsv")

    private fun rows(): List<List<String>> =
        runCatching { if (index.isFile) index.readLines().map { it.split('\t') }.filter { it.size == 3 } else emptyList() }.getOrDefault(emptyList())

    /** Keeps [path] as it is now ([text] null: not there yet), unless a copy is kept already. */
    fun take(where: String, path: String, text: String?) {
        runCatching {
            val had = rows()
            if (had.any { it[0] == where && it[1] == path }) return
            dir.mkdirs()
            val name = if (text == null) "-" else "%05d.md".format(had.size + 1)
            if (text != null) File(dir, name).writeText(text, Charsets.UTF_8)
            index.appendText("$where\t$path\t$name\n")
        }
    }

    /** The kept copy of [path]: its text, "" for a file that was not there, or null when none is kept. */
    fun copyOf(where: String, path: String): String? {
        val r = rows().firstOrNull { it[0] == where && it[1] == path } ?: return null
        return if (r[2] == "-") "" else runCatching { File(dir, r[2]).readText(Charsets.UTF_8) }.getOrNull()
    }

    /** How many files have a copy kept. */
    fun count(): Int = rows().size

    /** Forgets every copy (after an Undo that took every line out). */
    fun clear() { runCatching { dir.deleteRecursively() } }
}
