package app.obsitime.system

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import app.obsi.core.notify.NoticeKit
import app.obsi.core.time.Day
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.time.notify.TimeActions
import app.obsi.core.time.notify.TimeChannels
import app.obsi.core.time.notify.TimeLinks
import app.obsi.core.time.notify.TimeNotifications
import app.obsitime.ObsiTimeApp
import app.obsitime.data.NoticeWords
import app.obsitime.data.Plan
import app.obsitime.data.PlanNotice
import app.obsitime.notify.shared.ChannelSpec
import app.obsitime.notify.shared.NoticeChannels
import app.obsitime.notify.shared.NoticeStack
import app.obsitime.notify.shared.Phrase
import app.obsitime.notify.shared.PrefsPicks
import app.obsitime.notify.shared.Wording
import app.obsitime.notify.shared.Wordsmith

/**
 * ObsiTime's side of the shared notice conventions: its own channels (beside core's Running, How was it, Not
 * tracking and Evening check), the wording ([NoticeWords] through the shared [Wordsmith]), the reminders' group,
 * and the Not tracking and Evening check cards, built here in place of core's so they follow the plan and vary.
 * Same ids as core's, so core's cancelNudge and cancelEvening still clear them.
 */
object Notices {
    const val PLAN = "plan"
    const val USUAL = "usual"
    const val GOALS = "goal-reminders"
    /** The reminders' group: several stack under one summary. */
    const val GROUP = "obsitime.reminders"
    /** "Not now" on the Not tracking card: away for an hour. */
    const val NOT_NOW = "app.obsitime.action.NOT_NOW"
    private const val SUMMARY_ID = 7399

    val CHANNELS = listOf(
        ChannelSpec(PLAN, "Plan", "When a planned block starts or ends, with Start or Switch.", ChannelSpec.Kind.REMINDER, bypassDnd = true),
        ChannelSpec(USUAL, "Usual times", "Your usual task at the time you usually begin, with Start.", ChannelSpec.Kind.REMINDER, bypassDnd = true),
        ChannelSpec(RunAlarms.CHANNEL, "While a task runs", "Still going after a long time, focus time up, a goal or limit reached.", ChannelSpec.Kind.REMINDER, bypassDnd = true),
        ChannelSpec(GOALS, "Goals still open", "One evening word when a daily goal is behind, with Start.", ChannelSpec.Kind.REMINDER, bypassDnd = true),
    )

    /** Core's and ObsiTime's channels, made or renamed. Cheap; call before posting. */
    fun ensure(c: Context) {
        TimeChannels.ensure(c)
        NoticeChannels.ensure(c, "time", "Time", CHANNELS, retire = listOf("goals"))
    }

    @Volatile private var smith: Wordsmith? = null

    /** The wording picker, following Settings › Notifications › Wording. */
    fun words(app: ObsiTimeApp): Wordsmith = smith ?: Wordsmith(PrefsPicks(app), { Wording.of(app.phone.value.wording) }).also { smith = it }

    /** One phrase of [kind], or [fallback] when nothing fits (never a half-filled line). */
    fun say(app: ObsiTimeApp, kind: String, vars: Map<String, String>, fallback: Phrase): Phrase =
        words(app).say(kind, NoticeWords.ALL[kind].orEmpty(), vars) ?: fallback

    /** The summary over two or more reminders. Call after posting one. */
    fun settle(app: ObsiTimeApp) = NoticeStack.settle(app, TimeChannels.NUDGE, GROUP, SUMMARY_ID, app.targets.smallIcon, TimeNotifications.accent(app)) { n -> "$n reminders" }

    /** A task's name as the notices say it, cut for long names ([NoticeWords.name]). */
    fun leaf(path: String) = NoticeWords.name(path)

    // ------------------------------------------------------------ Not tracking

    /**
     * "Nothing tracked for 20m" in many words, with the plan first: a block planned now leads ("Planned now:
     * Reading") and is the first Start button. [paths]: the ranked suggestions (plan first, see Suggest).
     */
    fun nudge(app: ObsiTimeApp, minutes: Int, paths: List<String>, plan: List<Plan.Item>, minute: Int, last: String?, private: Boolean) {
        ensure(app)
        val nm = app.getSystemService(NotificationManager::class.java) ?: return
        if (!nm.areNotificationsEnabled()) return
        val t = app.targets
        val block = PlanNotice.holding(plan, minute)
        val gap = TimeDates.duration(minutes)
        val vars = mapOf("gap" to gap, "part" to NoticeWords.partOf(minute), "last" to last?.let(::leaf).orEmpty()) +
            (block?.let { mapOf("task" to leaf(it.path), "until" to TimeDates.hhmm(it.end)) } ?: emptyMap())
        val words = if (block != null) say(app, NoticeWords.NUDGE_PLAN, vars, Phrase("Planned now: ${leaf(block.path)}", "Nothing tracked for $gap"))
        else say(app, NoticeWords.NUDGE, vars, Phrase("Nothing tracked for $gap", "What are you doing?"))
        // Start the best pick (the plan's block when there is one), Switch for anything else, Not now for an hour.
        val top = (listOfNotNull(block?.path) + paths).firstOrNull()
        val notNow = NoticeKit.broadcast(app, t.receiver, 9203, NOT_NOW)
        val switch = TimeNotifications.activity(app, t.picker, 9204) { putString(TimeActions.EXTRA_FROM, "nudge") }
        fun base() = Notification.Builder(app, TimeChannels.NUDGE)
            .setSmallIcon(t.smallIcon)
            .setColor(TimeNotifications.accent(app))
            .setCategory(Notification.CATEGORY_REMINDER)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setGroup(GROUP)
            .setTimeoutAfter(30 * 60_000L)
        val b = base()
            .setContentTitle(words.title)
            .setContentText(words.text)
            .setVisibility(if (private) Notification.VISIBILITY_PRIVATE else Notification.VISIBILITY_PUBLIC)
            .setContentIntent(TimeNotifications.activity(app, t.picker, 9200) { putString(TimeActions.EXTRA_FROM, "nudge") })
        top?.let { p ->
            val pi = NoticeKit.broadcast(app, t.receiver, 9201, TimeActions.START) {
                putString(TimeActions.EXTRA_PATH, p)
                putString(TimeActions.EXTRA_FROM, "notification")
            }
            b.addAction(Notification.Action.Builder(null, TimeActions.startLabel(p), pi).build())
        }
        b.addAction(Notification.Action.Builder(null, "Switch", switch).build())
        b.addAction(Notification.Action.Builder(null, "Not now", notNow).build())
        // Hidden paths: the lock screen asks without naming one; Not now still works there.
        if (private) b.setPublicVersion(
            base().setContentTitle("Nothing tracked for $gap").setContentText("Unlock to pick")
                .addAction(Notification.Action.Builder(null, "Not now", notNow).build()).build(),
        )
        runCatching { nm.notify(TimeNotifications.NUDGE_ID, b.build()) }
        settle(app)
    }

    // ------------------------------------------------------------ Evening check

    /** "2h 10m not tracked today" in many words, with how much of the plan was kept when there was one. */
    fun evening(app: ObsiTimeApp, day: Day, plan: List<Plan.Item>, minute: Int) {
        ensure(app)
        val nm = app.getSystemService(NotificationManager::class.java) ?: return
        if (!nm.areNotificationsEnabled()) return
        val t = app.targets
        val untracked = TimeDates.duration(day.untracked)
        val vars = mapOf("untracked" to untracked, "part" to NoticeWords.partOf(minute), "kept" to PlanNotice.keptSoFar(plan, day, minute).orEmpty())
        val words = say(app, NoticeWords.EVENING, vars, Phrase("$untracked not tracked today", "Fill in what you remember"))
        val fill = TimeNotifications.activity(app, t.main, 9300) {
            putString(TimeLinks.EXTRA_OPEN, TimeLinks.OPEN_GAPS)
            putString(TimeLinks.EXTRA_DATE, day.date)
        }
        val untilMidnight = java.time.Duration.between(java.time.LocalDateTime.now(), java.time.LocalDate.now().plusDays(1).atStartOfDay()).toMillis()
        val b = Notification.Builder(app, TimeChannels.EVENING)
            .setSmallIcon(t.smallIcon)
            .setColor(TimeNotifications.accent(app))
            .setContentTitle(words.title)
            .setContentText(words.text)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setGroup(GROUP)
            .setContentIntent(fill)
            .addAction(Notification.Action.Builder(null, "Fill in", fill).build())
            .addAction(Notification.Action.Builder(null, "Quiet today", NoticeKit.broadcast(app, t.receiver, 9301, TimeActions.DAY_OFF)).build())
            // Gone at midnight: "not tracked today" means nothing tomorrow.
            .setTimeoutAfter(untilMidnight.coerceAtLeast(60_000L))
        runCatching { nm.notify(TimeNotifications.EVENING_ID, b.build()) }
        settle(app)
    }
}
