package app.obsitime.system

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import app.obsitime.data.WorkingHours
import java.io.File
import java.io.InputStream
import java.util.zip.GZIPInputStream

/**
 * Reads a WorkingHours backup (`.wh`): a gzipped SQLite database. It is unpacked into the cache, opened read
 * only, read into plain rows ([WorkingHours.Db]) and deleted again. The running timer (Settings.WatchStarted)
 * is not read.
 */
object WorkingHoursFile {
    /** True for a gzip stream (the first two bytes 1F 8B). */
    fun isGzip(head: ByteArray): Boolean = head.size >= 2 && head[0] == 0x1F.toByte() && head[1] == 0x8B.toByte()

    /** Reads the backup at [uri]. Throws with a plain message when it is not a WorkingHours backup. */
    fun read(context: Context, uri: Uri): WorkingHours.Db {
        val tmp = File(context.cacheDir, "workinghours-import.db")
        try {
            context.contentResolver.openInputStream(uri)?.use { raw -> unpack(raw, tmp) } ?: throw IllegalArgumentException("Could not open that file.")
            val db = runCatching { SQLiteDatabase.openDatabase(tmp.path, null, SQLiteDatabase.OPEN_READONLY) }.getOrNull()
                ?: throw IllegalArgumentException("That file is not a WorkingHours backup.")
            return db.use { read(it) }
        } finally {
            tmp.delete()
            File(tmp.path + "-journal").delete()
        }
    }

    private fun unpack(raw: InputStream, to: File) {
        val buffered = raw.buffered()
        buffered.mark(4)
        val head = ByteArray(2)
        val n = buffered.read(head)
        buffered.reset()
        val input: InputStream = if (n == 2 && isGzip(head)) GZIPInputStream(buffered) else buffered
        to.outputStream().use { out -> input.copyTo(out) }
    }

    private fun Cursor.str(name: String): String = getColumnIndex(name).takeIf { it >= 0 && !isNull(it) }?.let { getString(it) }.orEmpty()
    private fun Cursor.long(name: String): Long = getColumnIndex(name).takeIf { it >= 0 && !isNull(it) }?.let { getLong(it) } ?: 0L
    private fun Cursor.bool(name: String): Boolean = long(name) != 0L

    private fun read(db: SQLiteDatabase): WorkingHours.Db {
        val have = HashSet<String>()
        db.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { c -> while (c.moveToNext()) have += c.getString(0) }
        if ("WorkUnits" !in have || "Projects" !in have) throw IllegalArgumentException("That file is not a WorkingHours backup.")

        val projects = ArrayList<WorkingHours.Project>()
        db.rawQuery("SELECT * FROM Projects", null).use { c ->
            while (c.moveToNext()) projects += WorkingHours.Project(c.long("ProjectId"), c.str("Name"), c.str("Color"), c.long("SortIndex").toInt(), c.bool("Hidden"))
        }
        val tags = ArrayList<WorkingHours.Tag>()
        if ("Tags" in have) db.rawQuery("SELECT * FROM Tags", null).use { c ->
            while (c.moveToNext()) tags += WorkingHours.Tag(c.long("TagId"), c.str("Value"), c.str("Color"), c.long("SortIndex").toInt(), c.bool("Hidden"))
        }
        val unitTags = HashMap<Long, MutableList<Long>>()
        if ("WorkUnitTags" in have) db.rawQuery("SELECT WorkUnitId, TagId FROM WorkUnitTags", null).use { c ->
            while (c.moveToNext()) unitTags.getOrPut(c.getLong(0)) { ArrayList() } += c.getLong(1)
        }
        val units = ArrayList<WorkingHours.WorkUnit>()
        db.rawQuery("SELECT * FROM WorkUnits", null).use { c ->
            while (c.moveToNext()) {
                val id = c.long("WorkUnitId")
                units += WorkingHours.WorkUnit(
                    id, c.long("ProjectId"), c.long("Start"), c.long("End"), c.long("Duration"),
                    c.str("Description"), c.str("Details"), unitTags[id].orEmpty(),
                )
            }
        }
        return WorkingHours.Db(projects, tags, units)
    }
}
