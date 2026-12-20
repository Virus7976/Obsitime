package app.obsitime.data

import app.obsi.core.time.Lines
import app.obsi.core.time.Place
import app.obsi.core.time.StorageMode
import app.obsi.core.time.TimeDoc
import app.obsi.core.time.TimeIo
import app.obsi.core.time.TimePaths
import app.obsi.core.time.TimeSettings
import app.obsi.core.time.TimeShared
import app.obsi.core.time.TimeStore
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

/**
 * [TimeIo] over a folder in the app's own storage. With no vault linked, ObsiTime keeps its time here, in the
 * same text the vault gets, so tracking works from the first tap. Each write goes to a new file first and then
 * takes the old one's place, so a write cut off half way never leaves half a file.
 */
class FileTimeIo(private val root: File) : TimeIo {
    private fun file(path: String) = File(root, path)

    override fun read(path: String): String? = file(path).takeIf { it.isFile }?.readText(Charsets.UTF_8)

    @Synchronized
    override fun process(path: String, fn: (String) -> String) {
        val f = file(path)
        val text = f.takeIf { it.isFile }?.readText(Charsets.UTF_8) ?: throw FileNotFoundException(path)
        val next = fn(text)
        if (next != text) write(f, next)
    }

    @Synchronized
    override fun create(path: String, text: String) {
        val f = file(path)
        check(!f.exists()) { "Exists $path" }
        write(f, text)
    }

    override fun list(folder: String): List<String> {
        val dir = if (folder.isEmpty()) root else file(folder)
        if (!dir.isDirectory) return emptyList()
        return dir.walkTopDown().filter { it.isFile && it.name.endsWith(".md") }
            .map { it.relativeTo(root).invariantSeparatorsPath }.sorted().toList()
    }

    override fun mtime(path: String): Long = file(path).lastModified()

    override fun size(path: String): Long = file(path).takeIf { it.isFile }?.length() ?: -1L

    @Synchronized
    override fun delete(path: String): Boolean {
        val f = file(path)
        return !f.exists() || f.delete()
    }

    private fun write(f: File, text: String) {
        val dir = f.parentFile ?: root
        dir.mkdirs()
        val tmp = File(dir, f.name + ".tmp")
        tmp.writeText(text, Charsets.UTF_8)
        if (tmp.renameTo(f)) return
        // Some file systems will not rename over a file that is there.
        f.delete()
        if (!tmp.renameTo(f)) throw IOException("Could not save on the phone.")
    }
}

/**
 * Time kept on the phone while no vault is linked, and its move into the vault once one is.
 *
 * The phone store is core's [TimeStore] over a [FileTimeIo], run with [pinned] settings: daily-note mode with no
 * notes made, so every entry lands in its one Waiting file (`Obsi/ObsiTime/Waiting.md`), the same file and lines
 * the vault's own waiting list uses. Moving them in is then the vault's normal add, one entry at a time.
 */
object PhoneLog {
    /** The folder under the app's files. */
    const val FOLDER = "time-phone"

    /** The settings a phone-only store runs with: every entry in its Waiting file, and no notes made. */
    fun pinned(s: TimeSettings): TimeSettings = s.copy(storage = StorageMode.DailyNote, createDaily = false)

    /** How many entries are on the phone only. */
    fun count(phone: TimeStore): Int = runCatching { phone.waitingEntries().size }.getOrDefault(0)

    /**
     * Moves every entry kept on the phone into the vault, oldest first, keeping each one's id. An entry the vault
     * already has (a move cut off after the vault write) is not written again, only taken off the phone, so a
     * move run twice never makes a copy. A write that fails stops the move; what is left stays on the phone and
     * goes next time. Settings made on the phone go too: the whole file when the vault has none, else only the
     * paths the vault does not know yet. Imported time moves file by file: an archive file ("Imported from
     * WorkingHours.md") the vault does not have is copied whole; else its lines are added to the vault's copy.
     * Returns how many entries moved.
     */
    fun flushInto(phone: TimeStore, phoneIo: TimeIo, vault: TimeStore, vaultIo: TimeIo): Int {
        val phoneShared = phoneIo.read(TimeShared.SHARED_PATH)
        if (phoneShared != null) {
            if (vaultIo.read(TimeShared.SHARED_PATH) == null) {
                vaultIo.create(TimeShared.SHARED_PATH, phoneShared)
                vault.loadShared()
            } else {
                val have = vault.rowMap()
                for (r in TimeShared.readRows(phoneShared)) if (TimePaths.keyOf(r.path) !in have) vault.saveRow(r)
            }
        }
        val list = phone.waitingEntries().sortedWith(compareBy({ it.date }, { it.start }))
        var moved = 0
        for (e in list) {
            val there = vault.readDate(e.date).entries.any { it.id == e.id }
            if (!there) vault.add(e.date, e.copy(device = "", date = "", line = -1), e.id)
            phone.remove(e.date, e.id)
            moved++
        }
        moved += flushArchives(phone, phoneIo, vault, vaultIo)
        return moved
    }

    /** Moves the phone's archive files into the vault (see [flushInto]). Returns how many entries moved. */
    private fun flushArchives(phone: TimeStore, phoneIo: TimeIo, vault: TimeStore, vaultIo: TimeIo): Int {
        var moved = 0
        for (f in phone.archiveEntries()) {
            val text = phoneIo.read(f.path) ?: continue
            if (vaultIo.read(f.path) == null) vaultIo.create(f.path, text)
            else vaultIo.process(f.path) { t ->
                val l = Lines(t)
                val have = TimeDoc.parseDoc(l).entries.map { "${it.device}|${it.date}|${it.id}" }.toHashSet()
                for (e in f.entries) if (have.add("${e.device}|${e.date}|${e.id}")) {
                    // The region keeps the marker form it has.
                    val hidden = TimeDoc.findRegions(l).firstOrNull { it.device == e.device }?.hidden ?: !vault.shared.listEntries
                    TimeDoc.putEntry(l, e.device, e.date, e, Place("", true, hidden))
                }
                l.toString()
            }
            // Only once every line is in the vault's copy does the phone's go.
            val there = TimeDoc.parseDoc(vaultIo.read(f.path).orEmpty()).entries.map { "${it.device}|${it.date}|${it.id}" }.toHashSet()
            if (f.entries.all { "${it.device}|${it.date}|${it.id}" in there }) {
                phoneIo.delete(f.path)
                moved += f.entries.size
            }
        }
        vault.clearCache()
        phone.clearCache()
        return moved
    }
}
