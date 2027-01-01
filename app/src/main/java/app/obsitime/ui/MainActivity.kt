package app.obsitime.ui

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import android.view.Menu
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.obsi.core.time.notify.TimeLinks
import app.obsitime.ObsiTimeApp
import app.obsitime.system.WakeRingService
import app.obsitime.data.KeyMap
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
        // Opening the app answers a ramping "nothing tracked" sound.
        app.obsitime.system.Ramp.stop()
        // Learned-setup offers never show in the first seconds of a visit.
        OfferSession.resumed()
        // The phone's 24-hour setting may have changed while away.
        app.obsitime.data.Hm.sync(this)
        // What the desktop or another device wrote meanwhile.
        (application as ObsiTimeApp).tracker.refresh(recents = true)
        // The wake alarm is ringing but its notice was swiped away or not allowed: opening the app shows it.
        if (WakeRingService.ringing.value != null) {
            runCatching { startActivity(Intent(this, WakeRingActivity::class.java)) }
        }
    }

    /**
     * Ctrl shortcuts from a hardware keyboard (see [KeyMap]). Android asks here only for a key no view used,
     * so a text box keeps Ctrl + A, C, V and the rest.
     */
    override fun onKeyShortcut(keyCode: Int, event: KeyEvent): Boolean {
        val name = KeyEvent.keyCodeToString(keyCode)
        val action = KeyMap.of(event.isCtrlPressed, event.isShiftPressed, event.isAltPressed, name)
            ?: return super.onKeyShortcut(keyCode, event)
        // While typing in a text box (search, a note) only the harmless ones work: Ctrl + S must not stop the timer.
        val typing = getSystemService(android.view.inputmethod.InputMethodManager::class.java)?.isAcceptingText == true
        if (typing && action !in KeyMap.whileTyping) return super.onKeyShortcut(keyCode, event)
        keys.tryEmit(action)
        return true
    }

    /** The same shortcuts in Android's own list (Meta + /, or Ctrl + Alt + / on some keyboards). */
    override fun onProvideKeyboardShortcuts(data: MutableList<KeyboardShortcutGroup>, menu: Menu?, deviceId: Int) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        val codes = mapOf(
            "enter" to KeyEvent.KEYCODE_ENTER, "s" to KeyEvent.KEYCODE_S, "r" to KeyEvent.KEYCODE_R, "n" to KeyEvent.KEYCODE_N,
            "d" to KeyEvent.KEYCODE_D, "f" to KeyEvent.KEYCODE_F, "1" to KeyEvent.KEYCODE_1, "2" to KeyEvent.KEYCODE_2,
            "comma" to KeyEvent.KEYCODE_COMMA, "slash" to KeyEvent.KEYCODE_SLASH,
            "p" to KeyEvent.KEYCODE_P, "t" to KeyEvent.KEYCODE_T, "h" to KeyEvent.KEYCODE_H,
        )
        val list = KeyMap.all.mapNotNull { s -> codes[s.key]?.let { KeyboardShortcutInfo(s.what, it, KeyEvent.META_CTRL_ON) } }
        data.add(KeyboardShortcutGroup("ObsiTime", list))
    }

    private fun take(i: Intent?) {
        val open = i?.getStringExtra(TimeLinks.EXTRA_OPEN) ?: return
        link.value = Link(open, i.getStringExtra(TimeLinks.EXTRA_DATE).orEmpty(), i.getStringExtra(TimeLinks.EXTRA_ENTRY).orEmpty())
    }

    companion object {
        /** The place to open, set by a notification tap; the screen opens it and clears it. */
        val link = MutableStateFlow<Link?>(null)

        /** Keyboard shortcuts as they come; App acts on each once. */
        val keys = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 4)
    }
}
