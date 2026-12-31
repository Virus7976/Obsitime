package app.obsitime.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import app.obsi.core.obsidian.GitSync
import app.obsi.core.time.ChangedWhileWritingException
import app.obsi.core.time.TimeSafety
import app.obsi.core.time.UnsafeWriteException
import java.io.FileNotFoundException
import java.io.IOException

/**
 * Changes a daily note's plan lines or Hours' day properties (the rating, counts) in the vault. Core's vault writer
 * only ever writes time lines, so a plan line that moves, or an "improve" list that changes, would be refused there.
 * This writer works the same way (a fresh read, read again right before the write, read back after, put back when
 * the write did not land, GitSync told) but takes its own check: [edit] writes only when [allowed] says the change
 * touches nothing else (Plan.onlyPlanChanged, DayNote.onlyKeysChanged).
 */
class NoteEdit(private val context: Context, private val tree: () -> Uri?) {
    private val resolver get() = context.contentResolver

    /** The document of a vault path, or null when it is not there. */
    private fun find(path: String): Uri? {
        val t = tree() ?: throw IOException("No vault folder.")
        var id = DocumentsContract.getTreeDocumentId(t)
        val parts = path.split('/').filter { it.isNotEmpty() }
        for ((i, part) in parts.withIndex()) {
            var next: Pair<String, Boolean>? = null
            val cols = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE)
            resolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(t, id), cols, null, null, null)?.use { c ->
                while (c.moveToNext()) if (c.getString(1) == part) { next = c.getString(0) to (c.getString(2) == Document.MIME_TYPE_DIR); break }
            } ?: throw IOException("The vault folder cannot be read.")
            val (nid, dir) = next ?: return null
            if (i < parts.size - 1 && !dir) return null
            id = nid
        }
        return DocumentsContract.buildDocumentUriUsingTree(t, id)
    }

    private fun readBytes(uri: Uri, path: String): ByteArray =
        try { resolver.openInputStream(uri)?.use { it.readBytes() } } catch (_: FileNotFoundException) { null } ?: throw FileNotFoundException(path)

    private fun putBytes(uri: Uri, bytes: ByteArray) {
        val out = runCatching { resolver.openOutputStream(uri, "wt") }.getOrNull() ?: resolver.openOutputStream(uri, "rwt") ?: throw IOException("Could not write")
        out.use { it.write(bytes); it.flush() }
        val back = resolver.openInputStream(uri)?.use { it.readBytes() }
        if (back == null || !back.contentEquals(bytes)) throw IOException("The write did not land.")
    }

    /** Changes [path] with [fn] when [allowed] (old, new) agrees. False when the note is not there. */
    fun edit(path: String, allowed: (String, String) -> Boolean, fn: (String) -> String): Boolean {
        GitSync.beforeWrite(context)
        val uri = find(path) ?: return false
        repeat(3) {
            val bytes = readBytes(uri, path)
            if (!TimeSafety.roundTrips(bytes)) throw UnsafeWriteException("$path is not plain UTF-8 text, so ObsiTime left it as it was.")
            val text = String(bytes, Charsets.UTF_8)
            val next = fn(text)
            if (next == text) return true
            if (!allowed(text, next)) throw UnsafeWriteException("ObsiTime did not change $path: the change would have touched your own text.")
            if (!readBytes(uri, path).contentEquals(bytes)) return@repeat
            try {
                putBytes(uri, next.toByteArray(Charsets.UTF_8))
            } catch (e: Exception) {
                runCatching { putBytes(uri, bytes) }
                throw e
            }
            GitSync.wrote(context)
            return true
        }
        throw ChangedWhileWritingException(path)
    }
}
