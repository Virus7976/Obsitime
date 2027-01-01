package app.obsitime.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import app.obsi.core.time.Day
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.ui.GroupCard
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.RowAction
import app.obsitime.ObsiTimeApp
import app.obsitime.data.ASK_KIND
import app.obsitime.data.ASK_ALL_KIND
import app.obsitime.data.Alongside
import app.obsitime.data.AwakeDays
import app.obsitime.data.DayStart
import app.obsitime.data.PyramidOffers
import app.obsitime.data.BreakNudge
import app.obsitime.data.DayReview
import app.obsitime.data.DayTemplates
import app.obsitime.data.GOAL_KIND
import app.obsitime.data.LearnedSetup
import app.obsitime.data.MinEntry
import app.obsitime.data.OFF_CLOCK_KIND
import app.obsitime.data.SetupOffer
import app.obsitime.data.TEMPLATE_KIND
import app.obsitime.data.WeekRules
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * A visit to the app, for learned-setup offers: never in its first [QUIET_MS], and on one surface a visit at most
 * (Review the day, a path page or the entry sheet; the first that shows one keeps it). A visit starts when the app
 * comes back after [NEW_VISIT_MS] away.
 */
object OfferSession {
    const val QUIET_MS = 10_000L
    const val NEW_VISIT_MS = 30 * 60_000L

    @Volatile var startMs: Long = 0L
    @Volatile private var lastResume: Long = 0L
    @Volatile var surface: String? = null

    fun resumed(now: Long = System.currentTimeMillis()) {
        if (startMs == 0L || now - lastResume > NEW_VISIT_MS) { startMs = now; surface = null }
        lastResume = now
    }

    fun quiet(now: Long = System.currentTimeMillis()): Boolean = startMs == 0L || now - startMs < QUIET_MS

    /** True when [where] may show an offer this visit. */
    fun mayShow(where: String): Boolean = surface == null || surface == where
}

/** Where the surfaces are, for [OfferSession]. */
object OfferSurface {
    const val REVIEW = "review"
    const val PATH = "path"
    const val ENTRY = "entry"
}

/**
 * The one learned-setup offer for this surface now, or null: every evidence function over the last weeks, through
 * [LearnedSetup.pick]. [path] keeps the path page and the entry sheet to offers about that path. What is shown is
 * remembered (and counted against the limits) only when it is really shown here.
 */
@Composable
fun rememberLearnedOffer(
    surface: String,
    path: String? = null,
    review: List<DayReview.Block> = emptyList(),
    reviewDay: Day? = null,
    lowDay: Boolean = false,
    enabled: Boolean = true,
): SetupOffer? {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val phone by app.phone.state.collectAsState()
    val tick = rememberTickState(5_000L)
    val today = s.today?.date ?: todayYmd()
    val history = rememberDays(TimeDates.addDays(today, -LearnedSetup.READ_DAYS), TimeDates.addDays(today, -1)).orEmpty() + listOfNotNull(s.today)
    if (!enabled || !phone.setupTips || !s.vault || !s.loaded || history.isEmpty()) return null
    if (OfferSession.quiet(tick.value) || !OfferSession.mayShow(surface)) return null
    val date = TimeDates.parseYmd(today) ?: return null
    val pick = remember(history, s.shared, s.rows, s.clock, s.tasks, phone.learned, phone.shortGone, phone.cachedShared, review, reviewDay, lowDay, path) {
        runCatching {
            val off: (String) -> Boolean = { s.clock.isOff(it) }
            val src = LearnedSetup.Sources(
                date, history, s.shared, s.rows, s.clock, phone.shortGone,
                runCatching { DayTemplates.parse(phone.cachedShared) }.getOrDefault(emptyList()),
                review, reviewDay, WeekRules.current, { p -> s.rows[TimePaths.keyOf(p)]?.alongside == true },
                tasks = s.tasks, focus = path,
            )
            val t = LearnedSetup.Today(
                today, LearnedSetup.trackedDays(history, s.shared, date, off), LearnedSetup.firstUse(history, date),
                tipsOn = phone.setupTips, learnFrom = s.shared.learnFrom?.let { TimeDates.ymd(it) }.orEmpty(),
                lowDay = lowDay, shift = LearnedSetup.shift(history, s.shared, date, off),
                elsewhere = LearnedSetup.shownElsewhere(s.shared, phone.learned, date),
            )
            LearnedSetup.pick(phone.learned, LearnedSetup.candidates(src), t, { s.shared.hasDeclined(it) })
        }.getOrNull()
    } ?: return null
    val offer = pick.offer?.takeIf { o -> path == null || (o.path.isNotBlank() && TimePaths.keyOf(o.path) == TimePaths.keyOf(path)) }
    LaunchedEffect(offer?.id, pick.memory) {
        if (offer == null) return@LaunchedEffect
        OfferSession.surface = surface
        if (pick.memory != phone.learned) app.phone.update { it.copy(learned = pick.memory) }
        pick.decline.forEach { app.tracker.declineOffer(it) }
        app.tracker.offerShown(date)
    }
    return offer
}

/** Where a change made by an offer lives, in the row's "Done" words. */
fun offerHome(o: SetupOffer): String {
    val leaf = TimePaths.leafOf(o.path).ifEmpty { o.path }
    return when (o.kind) {
        SetupOffer.COUNTS_FOR -> "$leaf counts for ${TimePaths.leafOf(o.target).ifEmpty { o.target }}. In Paths › $leaf"
        OFF_CLOCK_KIND -> "$leaf is off the clock. In Paths › $leaf"
        ASK_KIND -> "$leaf asks for details. In Paths › $leaf"
        ASK_ALL_KIND -> "Asks when you stop. In Settings › Notifications"
        GOAL_KIND -> "Goal set. In Paths › $leaf"
        TEMPLATE_KIND -> "Template saved. In Settings › Plan"
        SetupOffer.DAYS_OFF -> "Days off set. In Settings › Plan"
        SetupOffer.FRESH_START -> "Learning from then on. In Settings › Storage"
        AwakeDays.KIND, BreakNudge.KIND -> "Set. In Settings › Reminders"
        MinEntry.KIND -> "Set. In Settings › Paths"
        PyramidOffers.DAILY_TASK -> "Daily task added. In Paths › $leaf"
        PyramidOffers.FLOOR -> "Minimum set. In Paths › $leaf"
        DayStart.KIND -> "Day start set. In Settings › Plan"
        Alongside.KIND -> "$leaf runs alongside. In Paths › $leaf"
        else -> "Set."
    }
}

/**
 * One learned-setup offer as one row, where the surface already looks: its words, Yes and Not now. Hold the row for
 * "Don't suggest this kind". After Yes the row says what changed and where it lives, with Undo, for 10 seconds; an
 * Undo then is a strong No. Nothing shows when there is no offer.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LearnedOfferRow(
    surface: String,
    say: Say,
    path: String? = null,
    review: List<DayReview.Block> = emptyList(),
    reviewDay: Day? = null,
    lowDay: Boolean = false,
    enabled: Boolean = true,
    /** In a card of its own (true), or as a row of the card it sits in. */
    card: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val tracker = app.tracker
    @Composable fun wrap(content: @Composable () -> Unit) = if (card) GroupCard(modifier) { content() } else content()
    var done by remember { mutableStateOf<Pair<SetupOffer, (() -> Unit)?>?>(null) }
    LaunchedEffect(done) { if (done != null) { delay(10_000); done = null } }
    val today = todayYmd()
    fun answer(o: SetupOffer, a: String) = app.phone.update { it.copy(learned = LearnedSetup.answer(it.learned, o.id, a, today)) }

    done?.let { (o, undo) ->
        wrap { ListRow(
            "Done. " + offerHome(o), icon = Icons.Rounded.Check,
            trailing = {
                if (undo != null) RowAction("Undo", {
                    done = null
                    undo()
                    answer(o, LearnedSetup.REMOVED)
                    tracker.declineOffer(o.id)
                })
            },
        ) }
        return
    }
    val o = rememberLearnedOffer(surface, path, review, reviewDay, lowDay, enabled) ?: return
    var menu by remember(o.id) { mutableStateOf(false) }
    fun no() { answer(o, LearnedSetup.NO); tracker.declineOffer(o.id) }
    fun muteKind() { menu = false; no(); tracker.declineKind(o.kind) }
    wrap { Box(
        Modifier.combinedClickable(onClick = {}, onLongClick = { menu = true }, onLongClickLabel = "More")
            .semantics { customActions = listOf(CustomAccessibilityAction("Don't suggest this kind") { muteKind(); true }) },
    ) {
        ListRow(
            o.text, icon = Icons.Rounded.Tune,
            trailing = {
                RowAction("Yes", {
                    answer(o, LearnedSetup.YES)
                    tracker.scope.launch {
                        runCatching { tracker.acceptOffer(o) }
                            .onSuccess { undo -> done = o to undo }
                            .onFailure { say.show("Could not save it") }
                    }
                })
                RowAction("Not now", { no() })
            },
        )
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Don't suggest this kind") }, onClick = { muteKind() })
        }
    } }
}

/** Today as a date (the logical day: Settings › Plan › Day starts at), for the Fresh start picker's default. */
fun todayDate(): LocalDate = LocalDate.parse(todayYmd())
