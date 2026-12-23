package app.obsitime

import app.obsi.core.nfc.NfcActions
import app.obsi.core.nfc.NfcOption
import app.obsi.core.nfc.NfcParam
import app.obsi.core.nfc.NfcResult
import app.obsi.core.nfc.ParamKind
import app.obsitime.data.Tracker

/**
 * ObsiTime's NFC tag actions: start, stop or switch a timer, and add a note to what runs. Any Obsi app's Tags screen
 * lists them; a tap runs them here in the background, with no screen.
 */
object TimeNfc {
    fun register(tracker: Tracker) {
        val paths: suspend (android.content.Context, String) -> List<NfcOption> = { _, _ ->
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
            val running = tracker.now()?.path
            if (running != null && running.equals(p, true)) { tracker.stopNow(); NfcResult.done("Stopped $p") }
            else { tracker.startNow(p, inApp = false); NfcResult.done("Started $p") }
        }
        NfcActions.register(
            "start", "Start", "Starts it, ending what runs. A tap while it already runs does nothing.",
            params = listOf(path, NfcParam("note", "Note", hint = "Added to it, #tags too", optional = true)), options = paths,
        ) { call ->
            val p = call.arg("path").trim().trim('/')
            if (p.isEmpty()) return@register NfcResult.fail("Pick what to track first.")
            if (tracker.now()?.path?.equals(p, true) == true) return@register NfcResult.done("$p is already running")
            tracker.startNow(p, inApp = false)
            val note = call.arg("note").trim()
            if (note.isNotEmpty()) tracker.noteNow("", "", note, false)
            NfcResult.done("Started $p")
        }
        NfcActions.register("stop", "Stop", "Stops what runs.") { _ ->
            val running = tracker.now()?.path ?: return@register NfcResult.done("Nothing was running")
            tracker.stopNow()
            NfcResult.done("Stopped $running")
        }
        NfcActions.register(
            "note", "Add a note", "Adds a note, #tags too, to what runs now.",
            params = listOf(NfcParam("text", "Note", hint = "Like #focus or Phone call")),
        ) { call ->
            val text = call.arg("text").trim()
            if (text.isEmpty()) return@register NfcResult.fail("Write the note first.")
            if (tracker.now() == null) return@register NfcResult.fail("Nothing is running to add a note to.")
            tracker.noteNow("", "", text, false)
            NfcResult.done("Added the note")
        }
    }
}
