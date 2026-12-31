package app.obsitime.system

import app.obsitime.data.EveningDigest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.obsi.core.notify.NoticeKit
import app.obsi.core.time.TimePaths
import app.obsi.core.time.notify.TimeActions
import app.obsi.core.time.notify.TimeLinks
import app.obsi.core.time.notify.TimeNotifications
import app.obsitime.ObsiTimeApp
import app.obsitime.data.GoalNow
import app.obsitime.data.NoticeWords
import app.obsitime.data.PlanNotice
import app.obsitime.notify.shared.Phrase
import app.obsitime.ui.MainActivity
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * "Goals still open" (Settings › Goals, off by default): a part of the one evening notice ([EveningCard]) when a
 * daily goal (time or count) is not reached yet: "Reading: 40m to go today", with Start for a single time goal.
 * Nothing on a day every goal is met, on "Quiet today", or for the goal whose path runs now.
 * The receiver stays only to clear the alarm an older version set.
 */
class GoalNudge : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION) arm(context)
    }

    /** The goals part of the evening notice: its title and line, and the one time goal's path for Start. */
    data class Part(val title: String, val text: String, val startPath: String?)

    companion object {
        private const val ACTION = "app.obsitime.GOAL_NUDGE"
        private const val NOTE = 7311
        /** [TimeActions.EXTRA_FROM] on an older version's Start, so the receiver takes the card away. */
        const val FROM = "goal"

        /** An older version's card goes, and the evening notice drops its goals once one is started from it. */
        fun cancel(context: Context) {
            NotificationManagerCompat.from(context).cancel(NOTE)
            val app = context.applicationContext as? ObsiTimeApp ?: return
            EveningCard.redraw(app) { EveningDigest.goalStarted(it) }
        }

        /** Takes an older version's own alarm away and sets the evening notice's (goals come in it). */
        fun arm(context: Context) {
            val am = context.getSystemService(AlarmManager::class.java)
            val i = Intent(context, GoalNudge::class.java).setAction(ACTION)
            PendingIntent.getBroadcast(context, ACTION.hashCode(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE)
                ?.let { runCatching { am?.cancel(it) }; it.cancel() }
            Alarms.armEvening(context)
        }

        /** What the evening notice says about goals today, or null when it should say nothing. Reads the state as it is. */
        fun part(app: ObsiTimeApp): Part? {
            val p = app.phone.value
            if (!p.goalNudge) return null
            val s = app.tracker.state.value
            val day = s.today ?: return null
            if (p.quietDate == day.date) return null
            val running = s.running?.shown
            // What runs now is being worked on: no need to say so.
            val behind = GoalNow.behind(GoalNow.all(s.rows, day, null, s.counts))
                .filter { running == null || it.count || !TimePaths.isUnder(running, it.path) }
            val (title, text) = GoalNow.nudgeWords(behind) ?: return null
            val minute = LocalDateTime.now().let { it.hour * 60 + it.minute }
            val words = Notices.say(app, if (behind.size == 1) NoticeWords.BEHIND else NoticeWords.BEHIND_MANY, behindVars(app, behind, s.plan, minute), Phrase(title, text))
            return Part(words.title, words.text, behind.singleOrNull()?.takeIf { !it.count }?.path)
        }

        /**
         * The words' values: one goal ("Reading", "30m", planned at "19:00" when the plan still has it today, its
         * streak), or several ("2", "Reading 30m to go, Pushups 5 more"). Never says "not planned": just leaves it out.
         */
        fun behindVars(app: ObsiTimeApp, behind: List<app.obsitime.data.GoalNowItem>, plan: List<app.obsitime.data.Plan.Item>, minute: Int): Map<String, String> =
            behindVars(behind, plan, minute, { app.tracker.streakFor(it) })

        fun behindVars(behind: List<app.obsitime.data.GoalNowItem>, plan: List<app.obsitime.data.Plan.Item>, minute: Int, streak: (String) -> Int): Map<String, String> {
            fun left(i: app.obsitime.data.GoalNowItem) = if (i.count) "${i.left}" else app.obsi.core.time.TimeDates.duration(i.left)
            val one = behind.singleOrNull()
            return if (one != null) buildMap {
                put("task", Notices.leaf(one.path))
                put("left", left(one))
                put("words", one.words.replaceFirstChar { it.lowercase() })
                put("part", NoticeWords.partOf(minute))
                if (!one.count) PlanNotice.plannedAt(plan, one.path, minute)?.takeIf { it != "now" }?.let { put("plannedAt", it) }
                streak(one.path).takeIf { it >= 2 }?.let { put("streak", "$it") }
            } else mapOf(
                "count" to "${behind.size}",
                "list" to behind.joinToString(", ") { i -> Notices.leaf(i.path) + " " + (if (i.count) "${i.left} more" else app.obsi.core.time.TimeDates.duration(i.left) + " to go") },
            )
        }
    }
}
