package app.obsitime.system

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import app.obsi.core.time.TimePaths
import app.obsi.core.time.notify.TimeActions
import app.obsi.core.time.notify.TimeActions.Act
import app.obsitime.ObsiTimeApp
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.net.URI
import java.net.URLDecoder

/**
 * Other apps start and stop timers (Settings › Your data › Automation): Tasker, Automate, MacroDroid, an NFC tag.
 * Off by default. When off, every request is ignored with one log line, so a stray broadcast or link never
 * changes your log.
 *
 * Broadcasts (send them to the package `app.obsitime`):
 * - `app.obsitime.action.START`, extra `path`, optional `minutes_ago`
 * - `app.obsitime.action.STOP`
 * - `app.obsitime.action.TOGGLE`, extra `path`
 *
 * Links: `obsitime://start?path=School/Math&minutes_ago=5`, `obsitime://stop`, `obsitime://toggle?path=…`.
 *
 * Both end in the same handler as the notification and widget buttons ([TimeReceiver.handle]).
 */
object Automation {
    const val TAG = "ObsiTime"
    const val EXTRA_MINUTES_AGO = "minutes_ago"
    private const val PREFS = "obsitime_automation"
    private const val KEY_ON = "on"

    fun isOn(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ON, false)

    fun setOn(context: Context, on: Boolean) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ON, on).apply()

    private val ACTIONS = setOf(TimeActions.START, TimeActions.STOP, TimeActions.TOGGLE)

    /**
     * What a broadcast asks for, or null when the setting is off or it asks for nothing we do. Only start, stop
     * and toggle are taken from outside; `minutes_ago` (or `ago`) moves a start back, up to a day.
     */
    fun fromBroadcast(on: Boolean, action: String?, extras: Map<String, String?>): Act? {
        if (!on || action !in ACTIONS) return null
        val ago = extras[EXTRA_MINUTES_AGO] ?: extras[TimeActions.EXTRA_AGO]
        return TimeActions.route(action, mapOf(TimeActions.EXTRA_PATH to extras[TimeActions.EXTRA_PATH], TimeActions.EXTRA_AGO to ago))
    }

    /** What a link asks for (`obsitime://start?path=…`), or null when off or not one of ours. */
    fun fromLink(on: Boolean, link: String?): Act? {
        if (!on || link.isNullOrBlank()) return null
        val u = runCatching { URI(link.trim().replace(" ", "%20")) }.getOrNull() ?: return null
        if (!u.scheme.equals("obsitime", true)) return null
        val query = u.rawQuery.orEmpty().split('&').filter { it.isNotEmpty() }.associate { kv ->
            val k = kv.substringBefore('=')
            val v = kv.substringAfter('=', "")
            decode(k) to decode(v)
        }
        val action = when (u.host?.lowercase() ?: u.schemeSpecificPart.trimStart('/').substringBefore('?').lowercase()) {
            "start" -> TimeActions.START
            "stop" -> TimeActions.STOP
            "toggle" -> TimeActions.TOGGLE
            else -> return null
        }
        return fromBroadcast(true, action, query)
    }

    private fun decode(s: String) = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)

    /** Runs an asked-for action through the same handler as the notification buttons. */
    suspend fun run(app: ObsiTimeApp, act: Act) {
        withTimeoutOrNull(9_000) { TimeReceiver.handle(app, act) }
        if (act is Act.Start) Shortcuts.used(app, act.path)
    }

    /** Lines shown on the page, ready to copy. */
    fun examples(path: String): List<Pair<String, String>> {
        val p = TimePaths.cleanPath(path).ifEmpty { "School/Math" }
        val q = p.replace(" ", "%20")
        return listOf(
            "Start from a computer" to "adb shell am broadcast -a ${TimeActions.START} -p app.obsitime --es path \"$p\"",
            "Stop from a computer" to "adb shell am broadcast -a ${TimeActions.STOP} -p app.obsitime",
            "Start, 10 minutes ago" to "adb shell am broadcast -a ${TimeActions.START} -p app.obsitime --es path \"$p\" --es minutes_ago 10",
            "Start link" to "obsitime://start?path=$q",
            "Stop link" to "obsitime://stop",
            "Toggle link" to "obsitime://toggle?path=$q",
        )
    }

    /** Tasker's Send Intent action, field by field. */
    fun tasker(path: String): String {
        val p = TimePaths.cleanPath(path).ifEmpty { "School/Math" }
        return "Action: ${TimeActions.START}\nExtra: path:$p\nPackage: app.obsitime\nTarget: Broadcast Receiver"
    }
}

/** The broadcasts from other apps. Exported, and does nothing while Automation is off. */
class AutomationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? ObsiTimeApp ?: return
        val extras = intent.extras?.let { b -> b.keySet().associateWith { k -> b.get(k)?.toString() } }.orEmpty()
        val on = Automation.isOn(context)
        val act = Automation.fromBroadcast(on, intent.action, extras)
        if (act == null) {
            Log.i(Automation.TAG, if (!on) "Automation is off: ignored ${intent.action}" else "Automation: nothing to do for ${intent.action}")
            return
        }
        val done = goAsync()
        app.tracker.scope.launch {
            try { Automation.run(app, act) } finally { done.finish() }
        }
    }
}

/** The `obsitime://` links (an NFC tag, a browser, a launcher). No window: it acts and closes. */
class AutomationLinkActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as ObsiTimeApp
        val link = intent?.dataString
        val on = Automation.isOn(this)
        val act = Automation.fromLink(on, link)
        if (act == null) Log.i(Automation.TAG, if (!on) "Automation is off: ignored $link" else "Automation: not a link we know: $link")
        else app.tracker.scope.launch { Automation.run(app, act) }
        finish()
    }
}
