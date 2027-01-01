package app.obsitime.ui

import app.obsitime.data.MinEntry
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import app.obsi.core.time.DayEntry
import app.obsi.core.time.TimePaths
import app.obsitime.ObsiTimeApp
import app.obsitime.data.StopResult

/**
 * The entry sheet over the home screen, for a widget's running row: path, start, tags and note of what runs now,
 * saved while it keeps running. With [MODE_STOP] (the widget's ■) it stops first, then shows the same "How did it
 * go?" sheet as Stop in the app. Nothing else is on screen; closing the sheet closes this.
 */
class EntryActivity : ComponentActivity() {
    companion object {
        const val EXTRA_MODE = "mode"
        const val MODE_EDIT = "edit"
        const val MODE_STOP = "stop"

        fun intent(context: Context, mode: String): Intent =
            Intent(context, EntryActivity::class.java).putExtra(EXTRA_MODE, mode)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true)
        val app = application as ObsiTimeApp
        val mode = intent.getStringExtra(EXTRA_MODE) ?: MODE_EDIT
        app.tracker.refresh(recents = true)
        // A turn of the phone must not stop a second time.
        val stopDone = savedInstanceState?.getBoolean("stopped") == true
        setContent {
            TimeTheme {
                val s by app.tracker.state.collectAsState()
                val scope = rememberCoroutineScope()
                // Messages after the sheet closes would have nowhere to show; the sheet's own ones go to a toast.
                fun toast(text: String) = Toast.makeText(this@EntryActivity, text, Toast.LENGTH_SHORT).show()
                val say = remember { Say(SnackbarHostState(), scope) { toast(it) } }
                when (mode) {
                    MODE_STOP -> {
                        var asking by remember { mutableStateOf(false) }
                        LaunchedEffect(Unit) {
                            if (stopDone) { finish(); return@LaunchedEffect }
                            stopped = true
                            when (val r = app.tracker.stopInApp()) {
                                is StopResult.Ended ->
                                    if (app.tracker.asking.value?.entry?.id == r.entry.id) asking = true
                                    else { toast("Stopped ${TimePaths.leafOf(r.entry.shown)}"); finish() }
                                is StopResult.Short -> { toast(MinEntry.words(r.min)); finish() }
                                StopResult.NotRunning -> finish()
                            }
                        }
                        // The same one-step-at-a-time questions as a Stop in the app.
                        if (asking) AfterStopHost(say, onClose = { finish() })
                    }
                    else -> {
                        // Waits for the first read, so a cold start does not close before it knows what runs.
                        if (s.loaded) {
                            val run = s.running
                            // Taken once: the sheet edits this entry even as the clock moves.
                            val draft = remember(run?.id) { run?.let(::draftOf) }
                            if (draft == null) LaunchedEffect(Unit) { toast("Nothing is running"); finish() }
                            else EntrySheet(draft, say, onClose = { finish() })
                        }
                    }
                }
            }
        }
    }

    private var stopped = false

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("stopped", stopped)
    }
}
