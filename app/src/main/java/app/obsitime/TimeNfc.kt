package app.obsitime

import app.obsi.core.nfc.NfcActions
import app.obsi.core.nfc.NfcOption
import app.obsi.core.nfc.NfcParam
import app.obsi.core.nfc.NfcResult
import app.obsi.core.nfc.ParamKind
import app.obsi.core.time.TimePaths
import app.obsitime.data.Tracker

/**
 * ObsiTime's NFC tag actions: start, stop or switch a timer, and add a note to what runs. Any Obsi app's Tags screen
 * lists them; a tap runs them here in the background, with no screen. Every action reads the vault first when the
 * app was just started by the tap, so "what runs" is never taken from an empty, not-yet-read state. Paths compare as
 * [Tracker.startNow] does ([TimePaths.keyOf]), and each notice says what really happened.
 */
object TimeNfc {
    fun register(tracker: Tracker) {
        val paths: suspend (android.content.Context, String) -> List<NfcOption> = { _, _ ->
            tracker.ensureLoaded()
            val s = tracker.state.value
            (s.lastUsed + s.recents + s.known).filter { it.isNotBlank() }.distinctBy { it.lowercase() }.take(80).map { NfcOption(it, it) }
        }
        val path = NfcParam("path", "What", ParamKind.Pick, hint = "Like Work or School/Math", typed = true)
        NfcActions.register(
            "toggle", "Start or stop", "Starts it; a tap while it runs stops it. Switches from anything else.",
            params = listOf(path), options = paths,
        ) { call ->
            val p = call.arg("path").trim().trim('/')
            if (p.isEmpty()) return@register NfcResult.fail("Pick what to track first.")
            tracker.ensureLoaded()
            val running = tracker.now()?.path
            if (running != null && same(running, p)) {
                tracker.stopNow()
                if (tracker.now() == null) NfcResult.done("Stopped $running") else NfcResult.fail("Could not stop $running.")
            } else start(tracker, p)
        }
        NfcActions.register(
            "start", "Start", "Starts it, ending what runs. A tap while it already runs does nothing.",
            params = listOf(path, NfcParam("note", "Note", hint = "Added to it, #tags too", optional = true)), options = paths,
        ) { call ->
            val p = call.arg("path").trim().trim('/')
            if (p.isEmpty()) return@register NfcResult.fail("Pick what to track first.")
            tracker.ensureLoaded()
            tracker.now()?.path?.let { if (same(it, p)) return@register NfcResult.done("$it is already running") }
            val out = start(tracker, p)
            val note = call.arg("note").trim()
            if (out.ok && note.isNotEmpty()) tracker.noteNow("", "", note, false)
            out
        }
        NfcActions.register("stop", "Stop", "Stops what runs.") { _ ->
            tracker.ensureLoaded()
            val running = tracker.now()?.path ?: return@register NfcResult.done("Nothing was running")
            tracker.stopNow()
            if (tracker.now() == null) NfcResult.done("Stopped $running") else NfcResult.fail("Could not stop $running.")
        }
        NfcActions.register(
            "note", "Add a note", "Adds a note, #tags too, to what runs now.",
            params = listOf(NfcParam("text", "Note", hint = "Like #focus or Phone call")),
        ) { call ->
            val text = call.arg("text").trim()
            if (text.isEmpty()) return@register NfcResult.fail("Write the note first.")
            tracker.ensureLoaded()
            if (tracker.now() == null) return@register NfcResult.fail("Nothing is running to add a note to.")
            val added = tracker.noteNow("", "", text, false)
            if (added != null) NfcResult.done("Added the note") else NfcResult.fail("Could not add the note.")
        }
    }

    /** The same path as the tracker sees it: case and stray characters do not count. */
    fun same(a: String, b: String): Boolean = TimePaths.keyOf(a.trim().trim('/')) == TimePaths.keyOf(b.trim().trim('/'))

    /** Starts [p] and says so only when it now runs. */
    private suspend fun start(tracker: Tracker, p: String): NfcResult {
        tracker.startNow(p, inApp = false)
        val now = tracker.now()?.path
        return if (now != null && same(now, p)) NfcResult.done("Started $now") else NfcResult.fail("Could not start $p.")
    }
}
