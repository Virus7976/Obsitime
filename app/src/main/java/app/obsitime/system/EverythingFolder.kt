package app.obsitime.system

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.IOException

/**
 * Export everything's folder on the phone, through the folder picker (no storage permission needed): a new folder
 * "ObsiTime 2026-12-31" inside the one you pick, and reading such a folder back for Import everything.
 */
object EverythingFolder {
    /** Makes "[name]" (or "[name] (2)" when taken) in [tree] and writes [files] into it. Returns the folder's name. */
    fun write(c: Context, tree: Uri, name: String, files: Map<String, String>): String {
        val root = DocumentFile.fromTreeUri(c, tree) ?: throw IOException("Could not open that folder.")
        val taken = root.listFiles().mapNotNull { it.name }.toSet()
        var n = 1
        var folderName = name
        while (folderName in taken) { n++; folderName = "$name ($n)" }
        val dir = root.createDirectory(folderName) ?: throw IOException("Could not make a folder there.")
        for ((file, text) in files) {
            val mime = when {
                file.endsWith(".csv") -> "text/csv"
                file.endsWith(".json") -> "application/json"
                else -> "application/octet-stream"
            }
            val doc = dir.createFile(mime, file) ?: throw IOException("Could not write $file.")
            // Some folders add their own ending to a name they know ("entries.csv.csv"); put the name back.
            if (doc.name != file) runCatching { doc.renameTo(file) }
            c.contentResolver.openOutputStream(doc.uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } ?: throw IOException("Could not write $file.")
        }
        return folderName
    }

    /** The folder's files by name: a reader for [app.obsitime.data.Everything.read]. Files over 64 MB are not read. */
    fun reader(c: Context, tree: Uri): (String) -> String? {
        val root = DocumentFile.fromTreeUri(c, tree) ?: throw IOException("Could not open that folder.")
        val byName = root.listFiles().filter { it.isFile }.associateBy { it.name.orEmpty() }
        return { name ->
            byName[name]?.takeIf { it.length() < 64L * 1024 * 1024 }?.let { f ->
                runCatching { c.contentResolver.openInputStream(f.uri)?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
            }
        }
    }
}
