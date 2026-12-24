package app.obsitime.ui

import android.app.Activity
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import app.obsi.core.time.TimePaths
import app.obsitime.ObsiTimeApp
import app.obsitime.system.Automation
import app.obsitime.system.Shortcuts
import app.obsitime.system.Trust
import kotlinx.coroutines.launch

/**
 * The launcher shortcuts' target: starts a path (or stops) and closes at once, showing nothing but a short
 * toast. Shortcuts must open an activity; this one has no window.
 *
 * It is exported (launchers start it), so a launch that is not ObsiTime's own ([Trust]) is treated like any other
 * app's request: it acts only while Settings › Export and import › Automation is on, else it does nothing and logs one
 * line, the same as the Automation broadcasts and links.
 */
class StartActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as ObsiTimeApp
        val action = intent?.action
        val path = TimePaths.cleanPath(intent?.getStringExtra(EXTRA_PATH).orEmpty())
        if (!Trust.allowed(Trust.isOurs(this), Automation.isOn(this))) {
            Log.i(Automation.TAG, "Automation is off: ignored $action from another app")
            finish()
            return
        }
        when {
            action == ACTION_STOP -> {
                app.tracker.scope.launch { app.tracker.stopNow() }
                Shortcuts.usedStop(this)
                Toast.makeText(this, "Stopped", Toast.LENGTH_SHORT).show()
            }
            path.isNotEmpty() -> {
                app.tracker.scope.launch { app.tracker.startNow(path) }
                Shortcuts.used(this, path)
                Toast.makeText(this, path, Toast.LENGTH_SHORT).show()
            }
        }
        finish()
    }

    companion object {
        const val ACTION_START = "app.obsitime.START"
        const val ACTION_STOP = "app.obsitime.STOP"
        const val EXTRA_PATH = "path"
    }
}
