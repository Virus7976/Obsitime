package app.obsitime.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.obsi.core.time.notify.TimeLinks
import app.obsitime.ObsiTimeApp
import kotlinx.coroutines.flow.MutableStateFlow

/** Where a notification or link asked the app to open: a day, an entry, or the day's gaps. */
data class Link(val open: String, val date: String, val entry: String)

/** The app's one screen: Today, Log and Review, and the pages behind them. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        take(intent)
        setContent { TimeTheme { TimeApp() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        take(intent)
    }

    override fun onResume() {
        super.onResume()
        // What the desktop or another device wrote meanwhile.
        (application as ObsiTimeApp).tracker.refresh(recents = true)
    }

    private fun take(i: Intent?) {
        val open = i?.getStringExtra(TimeLinks.EXTRA_OPEN) ?: return
        link.value = Link(open, i.getStringExtra(TimeLinks.EXTRA_DATE).orEmpty(), i.getStringExtra(TimeLinks.EXTRA_ENTRY).orEmpty())
    }

    companion object {
        /** The place to open, set by a notification tap; the screen opens it and clears it. */
        val link = MutableStateFlow<Link?>(null)
    }
}
