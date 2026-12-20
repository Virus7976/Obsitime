package app.obsitime.system

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import app.obsi.core.time.TimePaths
import app.obsitime.ObsiTimeApp
import app.obsitime.ui.PickActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The share sheet target (brief "An extension of the phone"): share text or a link into ObsiTime and it is added
 * to the running entry's note, with a toast; no screen opens. With nothing running the picker opens, so you can
 * start something first (the text is not kept: a note belongs to an entry).
 */
object ShareNote {
    /** The text a share carries: the subject and the text, a link kept whole, on one line, at most 500 characters. */
    fun textOf(subject: String?, text: String?): String {
        val t = text?.trim().orEmpty()
        val s = subject?.trim().orEmpty()
        val joined = when {
            t.isEmpty() -> s
            s.isEmpty() || t.contains(s) -> t
            else -> "$s $t"
        }
        return joined.replace(Regex("""\s+"""), " ").trim().take(500)
    }
}

class ShareNoteActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as ObsiTimeApp
        val i = intent
        val text = if (i?.action == Intent.ACTION_SEND) ShareNote.textOf(i.getStringExtra(Intent.EXTRA_SUBJECT), i.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()) else ""
        if (text.isEmpty()) {
            Toast.makeText(this, "Nothing to add", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        // A cold start has not read the log yet: read it, then add to what runs (the running entry when no id is given).
        app.tracker.scope.launch {
            if (!app.tracker.state.value.loaded) runCatching { app.tracker.refreshSync() }
            val added = runCatching { app.tracker.noteNow("", "", text, spoken = false) }.getOrNull()
            val run = app.tracker.state.value.running
            withContext(Dispatchers.Main) {
                if (added != null && run != null) {
                    Toast.makeText(app, "Added to ${TimePaths.leafOf(run.shown).ifEmpty { run.shown }}", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(app, "Start something, then share again", Toast.LENGTH_SHORT).show()
                    app.startActivity(Intent(app, PickActivity::class.java).putExtra("from", "share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        }
        finish()
    }
}
