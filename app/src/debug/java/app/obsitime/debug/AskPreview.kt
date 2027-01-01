package app.obsitime.debug

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import app.obsi.core.time.DayEntry
import app.obsi.core.time.Entry
import app.obsitime.data.AfterStop
import app.obsitime.ui.Say
import app.obsitime.ui.StopSheet
import app.obsitime.ui.TimeTheme

/**
 * Debug builds only. The after-stop sheet on a made-up entry, to look at its steps and motion. Starts, stops and
 * switches nothing. Skip through it (or close the app) to write nothing; a rating or note it saves goes to an id
 * that is in no note. adb shell am start -n app.obsitime/.debug.AskPreview (extra string "steps": "rate", "details")
 */
class AskPreview : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val steps = when (intent.getStringExtra("steps")) {
            "rate" -> listOf(AfterStop.Step.RATE)
            "details" -> listOf(AfterStop.Step.DETAILS)
            else -> listOf(AfterStop.Step.RATE, AfterStop.Step.DETAILS)
        }
        val e = DayEntry(Entry("askpreview", 9 * 60, 9 * 60 + 42, "School/Math", null, ""), "School/Math", 9 * 60 + 42, false, 42)
        setContent {
            TimeTheme {
                val scope = rememberCoroutineScope()
                val say = remember { Say(SnackbarHostState(), scope) { Toast.makeText(this, it, Toast.LENGTH_SHORT).show() } }
                StopSheet(e, steps, say, onClose = { finish() })
            }
        }
    }
}
