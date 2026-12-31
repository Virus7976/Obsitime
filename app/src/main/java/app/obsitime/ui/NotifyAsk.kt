package app.obsitime.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.obsitime.ObsiTimeApp

/**
 * Android 13+ notifications, asked for where they matter: the first Start (with one sentence on a snackbar and
 * Allow), and when a reminder is turned on (the phone's own ask at once). Once refused for good, Android shows no
 * dialog any more, so Allow opens the app's notification page instead (told apart by how fast the answer came).
 */
class NotifyAsk internal constructor(private val allowed: () -> Boolean, private val launch: () -> Unit, private val app: ObsiTimeApp) {
    val needed: Boolean get() = Build.VERSION.SDK_INT >= 33 && !allowed()

    /** A reminder was just turned on: ask now when notifications are off. */
    fun forReminder() { if (needed) launch() }

    /** The first Start: one sentence and Allow, once per install. */
    fun forFirstStart(say: Say?) {
        if (!needed || app.phone.value.notifyAsked) return
        app.phone.update { it.copy(notifyAsked = true) }
        say?.show("Allow notifications to see the timer in the shade and on the lock screen.", "Allow") { launch() }
    }
}

@Composable
fun rememberNotifyAsk(): NotifyAsk {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as ObsiTimeApp
    val asked = remember { longArrayOf(0L) }
    val allowed = { Build.VERSION.SDK_INT < 33 || ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        // An answer in under half a second means Android showed nothing (refused before): open the app's page.
        if (!ok && SystemClock.elapsedRealtime() - asked[0] < 500) runCatching {
            ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        if (ok) app.tracker.refresh()
    }
    return remember {
        NotifyAsk(allowed, {
            asked[0] = SystemClock.elapsedRealtime()
            runCatching { ask.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }, app)
    }
}
