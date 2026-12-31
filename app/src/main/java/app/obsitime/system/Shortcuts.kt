package app.obsitime.system

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimePaths
import app.obsitime.ObsiTimeApp
import app.obsitime.R
import app.obsitime.ui.StartActivity

/**
 * The launcher shortcuts (long press on the icon): while something runs, **Stop** first, then the likeliest paths
 * for this hour and weekday; while idle, the top 4 paths. Each can be pinned to the home screen. A shortcut acts
 * and shows nothing but a toast (design §2). Every tap is reported to the launcher ([used]), so launchers that
 * learn from it (and Android's own suggestions) rank them too.
 *
 * Every intent carries the [Trust] token, so StartActivity knows a shortcut is ours even with Automation off.
 */
object Shortcuts {
    /** The dynamic Stop shortcut's id (not "stop": that was the old static one, now gone from shortcuts.xml). */
    const val STOP_ID = "stop-now"
    /** The "Plan today" entry in [plan]'s list. */
    const val PLAN = "plan:"
    /** The evening's "Review the day" entry in [plan]'s list, after Plan today. */
    const val REVIEW = "review:"
    /** Launchers show about four shortcuts with the static "Start…" one. */
    private const val MAX = 4

    @Volatile private var last: List<String> = emptyList()
    @Volatile private var pinsMarked = false

    fun idOf(path: String) = "path:" + TimePaths.keyOf(path)

    private fun startIntent(context: Context, path: String) =
        Trust.mark(context, Intent(context, StartActivity::class.java).setAction(StartActivity.ACTION_START).putExtra(StartActivity.EXTRA_PATH, path))

    fun info(context: Context, path: String, rank: Int = 0): ShortcutInfoCompat =
        ShortcutInfoCompat.Builder(context, idOf(path))
            .setShortLabel(TimePaths.leafOf(path).ifEmpty { path }.take(25))
            .setLongLabel("Start $path".take(45))
            .setIcon(IconCompat.createWithResource(context, R.drawable.ic_shortcut_path))
            .setIntent(startIntent(context, path))
            .setRank(rank)
            .build()

    private fun stopInfo(context: Context, running: String): ShortcutInfoCompat =
        ShortcutInfoCompat.Builder(context, STOP_ID)
            .setShortLabel("Stop")
            .setLongLabel("Stop ${TimePaths.leafOf(running).ifEmpty { running }}".take(45))
            .setIcon(IconCompat.createWithResource(context, R.drawable.ic_widget_stop))
            .setIntent(Trust.mark(context, Intent(context, StartActivity::class.java).setAction(StartActivity.ACTION_STOP)))
            .setRank(0)
            .build()

    /** Plan today: opens the Plan page on today. */
    private fun planInfo(context: Context, rank: Int): ShortcutInfoCompat =
        ShortcutInfoCompat.Builder(context, "plan-today")
            .setShortLabel(context.getString(R.string.shortcut_plan))
            .setLongLabel(context.getString(R.string.shortcut_plan_long))
            .setIcon(IconCompat.createWithResource(context, R.drawable.ic_shortcut_plan))
            .setIntent(Intent(context, app.obsitime.ui.MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra("open", "plan").addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
            .setRank(rank)
            .build()

    /** Review the day: opens the evening review (from the review time on, until the day is rated). */
    private fun reviewInfo(context: Context, rank: Int): ShortcutInfoCompat =
        ShortcutInfoCompat.Builder(context, "review-day")
            .setShortLabel(context.getString(R.string.shortcut_review))
            .setLongLabel(context.getString(R.string.shortcut_review_long))
            .setIcon(IconCompat.createWithResource(context, R.drawable.ic_shortcut_plan))
            .setIntent(Intent(context, app.obsitime.ui.MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra("open", RateNudge.OPEN).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
            .setRank(rank)
            .build()

    /**
     * What the icon's long press lists, in order: "stop:<path>" while [running], then paths. Pure, so the rule is
     * tested: archived paths and the running one never show, never one path twice, at most [max] in all.
     */
    fun plan(ranked: List<String>, rows: Map<String, PathRow>, running: String?, max: Int = MAX, withPlan: Boolean = false, withReview: Boolean = false): List<String> {
        val runKey = running?.let { TimePaths.keyOf(it) }
        val paths = ranked.filter { rows[TimePaths.keyOf(it)]?.archived != true && TimePaths.keyOf(it) != runKey }
            .distinctBy { TimePaths.keyOf(it) }
        // Plan today takes the last place, so Stop and the likeliest paths stay first.
        // Review the day, only in the evening, goes after it.
        val room = max - (if (withPlan) 1 else 0) - (if (withReview) 1 else 0)
        val head = if (running != null) listOf("stop:$running") + paths.take(room - 1) else paths.take(room)
        return head + listOfNotNull(PLAN.takeIf { withPlan }, REVIEW.takeIf { withReview })
    }

    /**
     * Sets the icon's shortcuts from [ranked] (the likeliest paths now, best first). Does nothing when nothing
     * changed. The running path is read from the tracker.
     */
    fun update(context: Context, ranked: List<String>, rows: Map<String, PathRow>) {
        val running = (context.applicationContext as? ObsiTimeApp)?.tracker?.state?.value?.running?.shown
        val app = context.applicationContext as? ObsiTimeApp
        val linked = app?.tracker?.treeUri() != null
        val want = plan(ranked, rows, running, withPlan = linked, withReview = linked && app?.tracker?.state?.value?.let { reviewDue(it.rating != null, it.rateAt) } == true)
        markPins(context)
        if (want == last) return
        last = want
        runCatching {
            val list = want.mapIndexed { i, w ->
                when {
                    w == PLAN -> planInfo(context, i)
                    w == REVIEW -> reviewInfo(context, i)
                    w.startsWith("stop:") -> stopInfo(context, w.removePrefix("stop:"))
                    else -> info(context, w, i)
                }
            }
            ShortcutManagerCompat.setDynamicShortcuts(context, list)
        }
    }

    /**
     * Once per run: pinned path shortcuts made before the token existed get it now (updateShortcuts reaches
     * pinned ones), so they keep working with Automation off on phones before Android 14.
     */
    private fun markPins(context: Context) {
        if (pinsMarked) return
        pinsMarked = true
        runCatching {
            val pins = ShortcutManagerCompat.getShortcuts(context, ShortcutManagerCompat.FLAG_MATCH_PINNED)
                .filter { it.id.startsWith("path:") }
                .mapNotNull { s -> s.intent?.getStringExtra(StartActivity.EXTRA_PATH)?.takeIf { it.isNotBlank() }?.let { info(context, it) } }
            if (pins.isNotEmpty()) ShortcutManagerCompat.updateShortcuts(context, pins)
        }
    }

    /** The evening: from the review time on, until the day is rated. */
    fun reviewDue(rated: Boolean, rateAt: Int, minute: Int = java.time.LocalTime.now().let { it.hour * 60 + it.minute }): Boolean = !rated && minute >= rateAt

    /** True when the launcher can pin a shortcut to the home screen. */
    fun canPin(context: Context) = ShortcutManagerCompat.isRequestPinShortcutSupported(context)

    /** Asks the launcher to pin [path] to the home screen. */
    fun pin(context: Context, path: String) {
        runCatching { ShortcutManagerCompat.requestPinShortcut(context, info(context, path), null) }
    }

    /** Tells the launcher a path was used, so it ranks it (and may suggest it). */
    fun used(context: Context, path: String) {
        runCatching { ShortcutManagerCompat.reportShortcutUsed(context, idOf(path)) }
    }

    /** Tells the launcher Stop was used. */
    fun usedStop(context: Context) {
        runCatching { ShortcutManagerCompat.reportShortcutUsed(context, STOP_ID) }
    }
}
