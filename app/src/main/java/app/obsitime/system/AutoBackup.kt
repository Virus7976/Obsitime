package app.obsitime.system

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import app.obsitime.ObsiTimeApp
import app.obsitime.data.DataTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A quiet backup once a week into a folder you pick (Settings › Your data). Off until a folder is picked. It
 * writes one JSON backup (the same file as Make a backup) and keeps the newest [KEEP]; nothing shows unless it
 * fails twice. One inexact alarm that does not wake the phone; re-set after a restart or an update.
 */
object AutoBackup {
    private const val PREFS = "obsitime_data"
    private const val KEY_FOLDER = "backup_folder"
    private const val KEY_LAST = "backup_last"
    private const val KEY_FAILED = "backup_failed"
    const val ACTION = "app.obsitime.alarm.BACKUP"
    const val PREFIX = "ObsiTime backup "
    const val KEEP = 4
    private const val WEEK = 7L * 24 * 60 * 60 * 1000
    private const val DAY = 24L * 60 * 60 * 1000

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun folder(c: Context): Uri? = prefs(c).getString(KEY_FOLDER, null)?.let(Uri::parse)

    /** The folder's name as the phone shows it, or null when none is picked. */
    fun folderName(c: Context): String? = folder(c)?.let { runCatching { DocumentFile.fromTreeUri(c, it)?.name }.getOrNull() ?: "Folder" }

    /** When the last backup was made, in ms, or 0. */
    fun lastAt(c: Context): Long = prefs(c).getLong(KEY_LAST, 0L)

    /** True when the last try failed (shown on the row). */
    fun failed(c: Context): Boolean = prefs(c).getBoolean(KEY_FAILED, false)

    /** Picks the folder (keeping access across restarts), or turns the weekly backup off with null. */
    fun setFolder(c: Context, tree: Uri?) {
        val old = folder(c)
        if (old != null && old != tree) runCatching {
            c.contentResolver.releasePersistableUriPermission(old, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        if (tree != null) runCatching {
            c.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        prefs(c).edit().putString(KEY_FOLDER, tree?.toString()).putBoolean(KEY_FAILED, false).apply()
        arm(c)
    }

    private fun pi(c: Context, create: Boolean): PendingIntent? {
        val i = Intent(c, AutoBackupReceiver::class.java).setAction(ACTION)
        val flags = PendingIntent.FLAG_IMMUTABLE or if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE
        return PendingIntent.getBroadcast(c, ACTION.hashCode(), i, flags)
    }

    /** Sets the alarm for when the next backup is due (soon, when one is overdue), or clears it with no folder. */
    fun arm(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java) ?: return
        if (folder(c) == null) {
            pi(c, false)?.let { am.cancel(it); it.cancel() }
            return
        }
        val now = System.currentTimeMillis()
        val last = lastAt(c)
        val due = if (failed(c)) now + DAY else maxOf(now + 60_000L, last + WEEK)
        pi(c, true)?.let { runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC, due, it) } }
    }

    /** True when a week has passed since the last backup (an hour early is fine: alarms are inexact). */
    fun isDue(c: Context): Boolean = folder(c) != null && System.currentTimeMillis() - lastAt(c) >= WEEK - 60 * 60 * 1000L

    /** Makes a backup in the folder now. Returns the file name, or null when it could not. */
    suspend fun run(app: ObsiTimeApp): String? {
        val tree = folder(app) ?: return null
        val made = runCatching { DataTools(app).backup() }.getOrNull()
        val name = made?.let {
            withContext(Dispatchers.IO) {
                runCatching {
                    val dir = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
                    val doc = DocumentsContract.createDocument(app.contentResolver, dir, "application/json", it.name) ?: error("No file made")
                    app.contentResolver.openOutputStream(doc, "wt")!!.use { out -> out.write(it.text.toByteArray(Charsets.UTF_8)) }
                    prune(app, tree)
                    it.name
                }.onFailure { e -> Log.w(Automation.TAG, "Weekly backup failed", e) }.getOrNull()
            }
        }
        prefs(app).edit().apply {
            if (name != null) putLong(KEY_LAST, System.currentTimeMillis())
            putBoolean(KEY_FAILED, name == null)
        }.apply()
        arm(app)
        return name
    }

    /** A try that ran out of time: the next one is in a day, not in a minute. */
    fun timedOut(c: Context) {
        prefs(c).edit().putBoolean(KEY_FAILED, true).apply()
        arm(c)
    }

    /** Keeps the newest [KEEP] backups this made; older ones go. Other files in the folder are never touched. */
    private fun prune(c: Context, tree: Uri) {
        val files = DocumentFile.fromTreeUri(c, tree)?.listFiles().orEmpty()
            .filter { f -> f.isFile && f.name.orEmpty().let { it.startsWith(PREFIX) && it.endsWith(".json") } }
            .sortedByDescending { it.name }
        files.drop(KEEP).forEach { runCatching { it.delete() } }
    }
}

/** The weekly alarm, and a restart or an update (alarms do not live through those). */
class AutoBackupReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? ObsiTimeApp ?: return
        if (intent.action != AutoBackup.ACTION || !AutoBackup.isDue(app)) { AutoBackup.arm(app); return }
        val done = goAsync()
        app.tracker.scope.launch {
            try {
                // A broadcast in the background may run up to a minute; a slow vault waits for the next try.
                val finished = withTimeoutOrNull(50_000) { AutoBackup.run(app); true }
                if (finished == null) AutoBackup.timedOut(app)
            } finally { done.finish() }
        }
    }
}
