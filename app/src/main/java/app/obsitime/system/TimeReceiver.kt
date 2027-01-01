package app.obsitime.system

import app.obsitime.data.Hm
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.obsi.core.obsidian.GitSync
import app.obsi.core.time.notify.TimeActions
import app.obsi.core.time.notify.TimeActions.Act
import app.obsi.core.time.notify.TimeNotifications
import app.obsitime.ObsiTimeApp
import app.obsitime.widget.Widgets
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Every tap on a notification button, widget or alarm comes here. The work is held open with goAsync until
 * the file is written, so a tap on a closed app is never lost (and the widget changes when it lands).
 */
class TimeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? ObsiTimeApp ?: return
        // Any tap on a notice, widget or tile answers a ramping reminder sound; only an alarm leaves it playing.
        if (intent.action?.contains(".alarm.") != true && intent.action != TimeActions.ALARM_NUDGE) Ramp.stop()
        // The Tasks widget's Refresh: read the day note again (another device or Obsidian may have changed it).
        if (intent.action == Widgets.REFRESH) {
            refresh(app, intent)
            return
        }
        // Usual times: the alarm, and Stop asking / Undo on its card. Not core actions, so they are handled here.
        when (intent.action) {
            UsualNudge.ALARM -> { hold(app) { app.tracker.usualCheck() }; return }
            // Widget suggestions follow the clock: draw again (this sets the next half hour).
            Widgets.TICK -> { hold(app) { app.tracker.ensureLoaded(); Widgets.refreshAll(app) }; return }
            PlanBell.ALARM -> { hold(app) { app.tracker.ensureLoaded(); app.tracker.refreshSync(); PlanBell.ring(app) }; return }
            // An older version's own Review alarm: Review the day comes in the evening notice now.
            RateNudge.ALARM -> { RateNudge.arm(app); return }
            UsualNudge.OFF -> { intent.getStringExtra(TimeActions.EXTRA_PATH)?.let { UsualNudge.turnOff(app, it) }; return }
            UsualNudge.ON -> { intent.getStringExtra(TimeActions.EXTRA_PATH)?.let { UsualNudge.turnOn(app, it) }; return }
            Notices.NOT_NOW -> { app.tracker.notNow(); return }
            // Break reminders: the alarm, and Break 10 min / Snooze 15 on the running card.
            BreakNotice.ALARM -> { BreakNotice.fired(); hold(app) { app.tracker.breakCheck() }; return }
            BreakNotice.TAKE -> { hold(app) { app.tracker.takeBreak() }; return }
            BreakNotice.SNOOZE -> { app.tracker.snoozeBreak(); return }
            // The pyramid: Done: Read and +1 Dials on the running card, the evening card's one thing for tomorrow.
            in PyramidNotice.ACTIONS -> { hold(app) { PyramidNotice.handle(app, intent) }; return }
        }
        val extras = intent.extras?.let { b -> b.keySet().associateWith { k -> b.get(k)?.toString() } }.orEmpty()
        if (extras[TimeActions.EXTRA_FROM] == UsualNudge.FROM) UsualNudge.cancel(app)
        if (extras[TimeActions.EXTRA_FROM] == GoalNudge.FROM || extras[TimeActions.EXTRA_FROM] == EveningCard.FROM) GoalNudge.cancel(app)
        val act = TimeActions.route(intent.action, extras, TimeNotifications.typed(intent)) ?: return
        // A path started from a card after a stop ("Start Eating"): that card has done its job.
        if (act is Act.Start && extras[TimeActions.EXTRA_FROM] == "notification") {
            app.phone.value.lastStop?.let { TimeNotifications.cancelEntry(app, it.date, it.id) }
        }
        // A widget tap shows at once; the daily note is written after (a few seconds on a slow folder).
        if (extras[TimeActions.EXTRA_FROM] == "widget") when (act) {
            is Act.Start -> Widgets.preview(app, act.path)
            Act.Stop -> Widgets.preview(app, null)
            is Act.Toggle -> Widgets.preview(app, (TimeActions.resolveToggle(act.path, app.tracker.state.value.running?.shown) as? Act.Start)?.path)
            else -> {}
        }
        val done = goAsync()
        app.tracker.scope.launch {
            try {
                // A broadcast has about 10 seconds; a slow cloud folder must not get the app stopped.
                withTimeoutOrNull(9_000) { handle(app, act, extras[TimeActions.EXTRA_FROM]) }
                // Every start from a notification, widget or alarm teaches the launcher's ranking too.
                when (act) {
                    is Act.Start -> Shortcuts.used(app, act.path)
                    is Act.Toggle -> if (app.tracker.state.value.running != null) Shortcuts.used(app, act.path)
                    else -> {}
                }
            } finally {
                Widgets.settled(app)
                done.finish()
            }
        }
    }

    /** Runs [block] with the broadcast held open, within its time limit. */
    private fun hold(app: ObsiTimeApp, block: suspend () -> Unit) {
        val done = goAsync()
        app.tracker.scope.launch {
            try { withTimeoutOrNull(9_000) { block() } } finally { done.finish() }
        }
    }

    companion object {
        /** [from]: "widget", "notification" or null (an alarm, a shortcut, automation). */
        suspend fun handle(app: ObsiTimeApp, act: Act, from: String? = null) {
            val t = app.tracker
            when (act) {
                is Act.Start -> t.startNow(act.path, java.time.LocalDateTime.now().minusMinutes(act.minutesAgo.toLong()))
                Act.Stop -> t.stopNow()
                is Act.Toggle -> when (val a = TimeActions.resolveToggle(act.path, t.state.value.running?.shown)) {
                    is Act.Start -> t.startNow(a.path)
                    else -> t.stopNow()
                }
                is Act.Rate -> t.rateNow(act.date, act.id, act.rating, fromCard = from != "widget")
                is Act.Note -> {
                    val r = t.noteNow(act.date, act.id, act.text, spoken = false)
                    // The running notification keeps its place; a reflection card says it is saved and goes.
                    if (act.id.isNotEmpty() && r != null && t.state.value.running?.id != act.id) TimeNotifications.noteSaved(app, app.targets, act.date, act.id)
                    else t.refreshSync()
                }
                // The cards' button reads "Quiet today": it stops the nudges, it is not a day off.
                Act.DayOff -> t.quietToday()
                Act.Dismissed -> {
                    // A swiped-away running card stays away until the next start (a Live Update rule).
                    t.state.value.running?.let { r -> app.phone.update { it.copy(dismissedId = r.id) } }
                }
                Act.Nudge -> t.nudge()
                Act.Evening -> t.evening()
                Act.Midnight -> t.midnight()
                Act.WidgetTimeout -> Widgets.refreshAll(app)
            }
        }
    }
    /**
     * Widget Refresh, in steps. Android stops an app that holds one broadcast open for about 10 seconds, and
     * GitSync can take longer than that. So each step is its own short broadcast: ask GitSync, wait for it a
     * few seconds at a time (up to [SYNC_WAIT_MS] in all), then read the day note.
     */
    private fun refresh(app: ObsiTimeApp, intent: Intent) {
        val done = goAsync()
        val now = android.os.SystemClock.elapsedRealtime()
        val since = intent.getLongExtra(EXTRA_SINCE, 0L).takeIf { it > 0 } ?: now
        var step = intent.getStringExtra(EXTRA_STEP) ?: STEP_ASK
        var asked = intent.getLongExtra(EXTRA_ASKED, 0L)
        app.tracker.scope.launch {
            var next: String? = null
            try {
                if (step == STEP_ASK) {
                    Widgets.refreshing = true
                    Widgets.refreshNote = ""
                    val git = GitSync.enabled(app)
                    Widgets.refreshWord = if (git) "Syncing…" else "Updating…"
                    Widgets.refreshAll(app)
                    // With GitSync: pull first (changes made on the computer), then read.
                    if (git && GitSync.request(app)) { asked = GitSync.changes.value; step = STEP_WAIT }
                    else { if (git) Widgets.refreshNote = "GitSync did not start · "; step = STEP_READ }
                }
                if (step == STEP_WAIT) {
                    // GitSync says nothing back; its helper watches the repo and moves [GitSync.changes] when the
                    // sync lands. A new process starts at 0, which also counts as "moved": read anyway.
                    val left = SYNC_WAIT_MS - (android.os.SystemClock.elapsedRealtime() - since)
                    val answered = GitSync.changes.value != asked ||
                        withTimeoutOrNull(minOf(STEP_MS, left.coerceAtLeast(0))) { GitSync.changes.first { it != asked } } != null
                    next = when {
                        answered -> STEP_READ
                        android.os.SystemClock.elapsedRealtime() - since >= SYNC_WAIT_MS -> {
                            Widgets.refreshNote = "GitSync did not answer · "
                            STEP_READ
                        }
                        else -> STEP_WAIT
                    }
                    if (next == STEP_READ) { Widgets.refreshWord = "Updating…"; Widgets.refreshAll(app) }
                    return@launch
                }
                withTimeoutOrNull(STEP_MS) { app.tracker.refreshSync(recents = true) }
                // A fast read still shows the circle long enough to see that something happened.
                kotlinx.coroutines.delay((700 - (android.os.SystemClock.elapsedRealtime() - now)).coerceAtLeast(0))
            } finally {
                if (next != null) {
                    // The next step in a new broadcast, with a fresh time limit.
                    app.sendBroadcast(
                        Intent(Widgets.REFRESH).setPackage(app.packageName).setClass(app, TimeReceiver::class.java)
                            .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                            .putExtra(EXTRA_SINCE, since).putExtra(EXTRA_STEP, next).putExtra(EXTRA_ASKED, asked),
                    )
                } else {
                    Widgets.refreshing = false
                    Widgets.refreshAll(app)
                }
                done.finish()
            }
        }
    }
}

/** After a restart, a clock or time-zone change, or an update: the alarms again, and the running card. */
class SystemReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? ObsiTimeApp ?: return
        // After an update: notices left under an id an older version used would never be cleared.
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val nm = androidx.core.app.NotificationManagerCompat.from(app)
            TimeIds.OLD.forEach { runCatching { nm.cancel(it) } }
        }
        // The phone's 24-hour setting changes come as TIME_SET: every time shown follows it.
        Hm.sync(app)
        val done = goAsync()
        app.tracker.scope.launch {
            try {
                Alarms.armDaily(app)
                withTimeoutOrNull(9_000) { app.tracker.refreshSync(recents = true) }
            } finally { done.finish() }
        }
    }
}

private const val EXTRA_SINCE = "refreshSince"
private const val EXTRA_STEP = "refreshStep"
private const val EXTRA_ASKED = "refreshAsked"
private const val STEP_ASK = "ask"
private const val STEP_WAIT = "wait"
private const val STEP_READ = "read"
private const val STEP_MS = 7_000L
private const val SYNC_WAIT_MS = 25_000L
