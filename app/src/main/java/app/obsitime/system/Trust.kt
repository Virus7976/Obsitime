package app.obsitime.system

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.UUID

/**
 * Tells the app's own launches (its launcher shortcuts, pinned shortcuts and widgets) from other apps' ones.
 * [StartActivity][app.obsitime.ui.StartActivity] is exported because launchers start shortcuts; without this any
 * app could start and stop timers, whatever the Automation setting says.
 *
 * Our own intents carry a random token made once on this phone and never shown. A launch with the token, or
 * (Android 14+) one the system reports as started by this app itself (shortcuts run as the app that made them),
 * is ours. Anything else counts as another app and only acts while Automation is on.
 */
object Trust {
    const val EXTRA_TOKEN = "obsitime_token"
    private const val PREFS = "obsitime_trust"
    private const val KEY = "token"

    @Volatile private var cached: String? = null

    /** This phone's token, made the first time it is asked for. */
    fun token(context: Context): String {
        cached?.let { return it }
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val t = p.getString(KEY, null) ?: UUID.randomUUID().toString().also { p.edit().putString(KEY, it).apply() }
        cached = t
        return t
    }

    /** Puts the token on one of our own intents. */
    fun mark(context: Context, intent: Intent): Intent = intent.putExtra(EXTRA_TOKEN, token(context))

    /** True when [given] is this phone's token. Pure apart from the token read, so the rule is plain. */
    fun matches(given: String?, token: String): Boolean = !given.isNullOrEmpty() && given == token

    /** True when this launch came from ObsiTime itself (its shortcuts or widgets). */
    fun isOurs(activity: Activity): Boolean {
        val given = runCatching { activity.intent?.getStringExtra(EXTRA_TOKEN) }.getOrNull()
        if (matches(given, token(activity))) return true
        if (Build.VERSION.SDK_INT >= 34) {
            val from = runCatching { activity.launchedFromPackage }.getOrNull()
            if (from == activity.packageName) return true
        }
        return false
    }

    /** Whether a launch may act: ours, or another app's while Automation is on. */
    fun allowed(ours: Boolean, automationOn: Boolean): Boolean = ours || automationOn
}
