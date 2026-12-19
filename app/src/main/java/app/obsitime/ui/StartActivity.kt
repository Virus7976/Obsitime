package app.obsitime.ui

import android.app.Activity
import android.os.Bundle
import android.widget.Toast
import app.obsi.core.time.TimePaths
import app.obsitime.ObsiTimeApp
import app.obsitime.system.Shortcuts
import kotlinx.coroutines.launch

/**
 * The launcher shortcuts' target: starts a path (or stops) and closes at once, showing nothing but a short
 * toast. Shortcuts must open an activity; this one has no window.
 */
class StartActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as ObsiTimeApp
        val path = TimePaths.cleanPath(intent?.getStringExtra(EXTRA_PATH).orEmpty())
        when {
            intent?.action == ACTION_STOP -> {
                app.tracker.scope.launch { app.tracker.stopNow() }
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
