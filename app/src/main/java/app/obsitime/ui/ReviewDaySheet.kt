package app.obsitime.ui

import app.obsitime.data.Alongside
import app.obsitime.data.Hm
import app.obsitime.data.Details
import app.obsi.core.time.DayEntry
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.obsi.core.time.Day
import app.obsi.core.time.Gap
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.ui.GroupCard
import app.obsi.core.ui.GroupLabel
import app.obsi.core.ui.ListRow
import app.obsitime.system.WakeAlarm
import app.obsi.core.ui.ObsiField
import app.obsi.core.ui.Radius
import app.obsi.core.ui.RowAction
import app.obsi.core.ui.SheetHeader
import app.obsi.core.ui.SmoothSheet
import app.obsi.core.ui.Space
import app.obsi.core.ui.selectedFill
import app.obsitime.ObsiTimeApp
import app.obsitime.data.DayNote
import app.obsitime.data.DayReview
import app.obsitime.data.CountsFor
import app.obsitime.data.OfferDay
import app.obsitime.data.SetupOffer
import app.obsi.core.time.PathRow
import app.obsi.core.time.GapGuess
import app.obsitime.data.GoalNow
import app.obsitime.data.Plan
import app.obsitime.data.PlanGrid
import app.obsitime.data.Seg
import app.obsitime.data.SettingChoices
import app.obsitime.system.RateNudge
import kotlinx.coroutines.launch

private fun leafName(path: String) = TimePaths.leafOf(path).ifEmpty { path }

private fun blockCount(n: Int) = if (n == 1) "1 block" else "$n blocks"

/**
 * Review the day: one calm page from the evening on, opened from the time log's "Review the day" row, the Plan
 * page, the Review tab, the evening notification or the icon's long press. Three steps, top to bottom:
 *
 * 1. How it went: tracked time, each planned block kept, moved or missed, goals hit or open, and untracked gaps
 *    with a one-tap fill.
 * 2. Rate the day: the same scale and the same daily-note keys as Hours (day-rating, plan-kept, critical-minutes,
 *    improve), written by the tracker's own writer, so Hours reads it unchanged.
 * 3. Plan tomorrow: same as today, your usual day, or the Plan page on tomorrow.
 *
 * Every change says what it did on its own row, with Undo there, since a notice would sit under the sheet.
 */
@Composable
fun ReviewDaySheet(date: String, say: Say, onDismiss: () -> Unit) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val phone by app.phone.state.collectAsState()
    val tracker = app.tracker
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val ui = rememberCoroutineScope()
    val today = s.today?.date ?: todayYmd()
    val isToday = date == today
    val tomorrow = TimeDates.addDays(date, 1)
    val tick = rememberTickState(60_000L)
    val nowMin = if (isToday) minuteNow(tick.value) else null

    // Today comes live from the tracker; another day is read once.
    var note by remember { mutableStateOf<String?>(null) }
    var pastDay by remember { mutableStateOf<Day?>(null) }
    var loaded by remember { mutableStateOf(false) }
    val lines = remember { mutableStateListOf<String>() }
    var tomorrowPlan by remember { mutableStateOf<List<Plan.Item>?>(null) }
    LaunchedEffect(date) {
        note = runCatching { tracker.noteText(date) }.getOrNull()
        if (!isToday) pastDay = runCatching { tracker.days(date, date).firstOrNull() }.getOrNull()
        lines.clear()
        lines.addAll(note?.let { DayNote.rating(it) }?.improve.orEmpty().take(3))
        if (lines.isEmpty()) lines.add("")
        // Not read = unknown: Same as today and My usual day stay hidden rather than write over a plan.
        tomorrowPlan = runCatching { tracker.readPlan(tomorrow) }.getOrNull()
        loaded = true
    }
    val day = if (isToday) s.today else pastDay
    val notePlan = remember(note) { note?.let { Plan.parse(it) }.orEmpty() }
    val noteRating = remember(note) { note?.let { DayNote.rating(it) }?.rating }
    val plan = if (isToday && s.loaded) s.plan else notePlan
    var rated by remember { mutableStateOf<Int?>(null) }
    val was = rated ?: (if (isToday) s.rating?.rating else noteRating)
    val score = Plan.score(plan, day)
    val week = rememberWeekSoFar(s.today)
    val goals = remember(s.rows, s.today, week, s.counts, isToday) { if (isToday) GoalNow.all(s.rows, s.today, week, s.counts) else emptyList() }
    val summary = remember(plan, day, goals, nowMin, s.rows) { DayReview.summary(plan, day, goals, nowMin, s.rows) }
    val gaps = remember(day, nowMin) { DayReview.gaps(day, nowMin) }
    val past = rememberPast(date)

    // Learned setup, Counts for: a missed block another path mostly filled offers, on its own row, to count that
    // path for it. One offer a day at most, never in the first tracked days or on a day rated low, never again after
    // Not now or an Undo; the evidence is checked again every time it would show.
    var accepted by remember { mutableStateOf<Pair<SetupOffer, PathRow>?>(null) }
    LaunchedEffect(accepted) { if (accepted != null) { kotlinx.coroutines.delay(10_000); accepted = null } }
    val tracked = remember(past, day) { past.count { it.total > 0 } + (if ((day?.total ?: 0) > 0) 1 else 0) }
    val candidate = remember(summary, day, s.rows, s.shared.declinedOffers, accepted) {
        if (accepted != null) null
        else summary.blocks.firstNotNullOfOrNull { b -> CountsFor.evidence(b, day, s.rows, { p -> s.offClock(p) }, { id -> s.shared.hasDeclined(id) }) }
    }
    val seen = OfferDay.Seen(phone.offerDate, phone.offerId, phone.offerShows)
    val decision = candidate?.let { OfferDay.decide(seen, today, it.id, tracked, lowDay = (was ?: 5) <= 2) }
    val offer = candidate?.takeIf { decision?.first == OfferDay.Decision.SHOW }
    LaunchedEffect(candidate?.id, decision?.first) {
        val (d, next) = decision ?: return@LaunchedEffect
        when (d) {
            OfferDay.Decision.SHOW -> if (next != seen) app.phone.update { it.copy(offerDate = next.date, offerId = next.id, offerShows = next.shows) }
            OfferDay.Decision.DECLINE -> candidate?.let { tracker.declineOffer(it.id) }
            OfferDay.Decision.HIDE -> {}
        }
    }
    fun countIt(o: SetupOffer) {
        tracker.scope.launch {
            runCatching { tracker.countFor(o.path, o.target) }
                .onSuccess { before -> if (before != null) accepted = o to before }
                .onFailure { say.show("Could not save it") }
        }
    }
    val faces = s.shared.rating == "faces"
    val scroll = rememberScrollState()

    // Filled gaps, each with its entry id for Undo on the row.
    val filled = remember { mutableStateListOf<Triple<Seg, String, String>>() }
    var fillFor by remember { mutableStateOf<Seg?>(null) }
    var detailsFor by remember { mutableStateOf<DayEntry?>(null) }
    fun fill(seg: Seg, path: String) {
        val p = TimePaths.cleanPath(path)
        tracker.scope.launch {
            runCatching { tracker.addNow(date, p, seg.start, seg.end) }
                .onSuccess { id -> filled += Triple(seg, p, id) }
                .onFailure { say.show("Could not fill it") }
        }
    }

    fun save(r: Int) {
        val improve = lines.map { it.trim() }.filter { it.isNotEmpty() }
        rated = r
        tracker.scope.launch {
            runCatching { tracker.saveRating(date, r, improve, score.percent, if (score.critical > 0) score.criticalDone else null) }
                .onSuccess {
                    RateNudge.cancel(app)
                    // Rated today: the sheet moves on to tomorrow, still in hand. Another day is done here.
                    if (isToday) ui.launch { scroll.animateScrollTo(scroll.maxValue) } else {
                        onDismiss()
                        say.show("Rated ${ratingWords(r, s.shared.rating)}")
                    }
                }
                .onFailure { e -> rated = null; say.show(e.message?.takeIf { it.length < 120 } ?: "Rating not saved") }
        }
    }

    // Tomorrow, one tap: what was added, with Undo on the row.
    var planned by remember { mutableStateOf<Pair<String, List<Plan.Item>>?>(null) }
    fun planTomorrow(next: List<Plan.Item>, words: String) {
        val before = tomorrowPlan.orEmpty()
        tomorrowPlan = next
        planned = words to before
        tracker.scope.launch {
            runCatching { tracker.savePlan(tomorrow, next) }
                .onFailure { e -> tomorrowPlan = before; planned = null; say.show(e.message?.takeIf { it.length < 120 } ?: "Plan not saved") }
        }
    }
    val slot = phone.planSlot.takeIf { it in PlanGrid.SLOTS } ?: 30
    val usual = remember(tomorrow, s.rows, slot) {
        runCatching {
            val slots = tracker.usualSlots(tomorrow).sortedBy { it.minute }
            Plan.usualBlocks(slots.map { it.path to it.minute }, { p -> tracker.usualFor(p)?.median ?: 60 }, slot)
        }.getOrDefault(emptyList())
    }
    val choices: List<Pair<Int, String>> = if (faces) listOf(1 to "Bad", 3 to "OK", 5 to "Good") else (1..5).map { it to "$it" }

    SmoothSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(
            Modifier.navigationBarsPadding().imePadding().verticalScroll(scroll).padding(horizontal = Space.gutter).padding(bottom = Space.l),
            verticalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            val name = if (isToday) "today" else if (date == TimeDates.addDays(today, -1)) "yesterday" else date
            SheetHeader(
                if (isToday) "Review the day" else "Review $name",
                subtitle = listOfNotNull(
                    day?.takeIf { it.total > 0 }?.let { TimeDates.duration(it.total) + " tracked" } ?: "Nothing tracked",
                    // Alongside time is in the total in full; said on its own so the total reads right.
                    day?.let { d -> Alongside.line(listOf(d)) { p -> Alongside.isOn(p, s.rows) } },
                    score.percent?.let { "$it% of the plan kept" },
                ).joinToString(" · "),
            )

            // 1. How it went.
            if (plan.isNotEmpty()) {
                GroupLabel(summary.words?.let { "Plan · $it" } ?: "Plan")
                GroupCard {
                    summary.blocks.forEach { b ->
                        val p = b.item
                        val o = offer?.takeIf { TimePaths.keyOf(it.target) == TimePaths.keyOf(p.path) && b.status == DayReview.Status.MISSED }
                        val done = accepted?.takeIf { (a, _) -> TimePaths.keyOf(a.target) == TimePaths.keyOf(p.path) }
                        if (o != null) ListRow(
                            "${Hm.of(p.start)} ${leafName(p.path)}", icon = Icons.Rounded.Remove, subtitle = o.text,
                            trailing = {
                                RowAction("Yes", { countIt(o) })
                                RowAction("Not now", { tracker.declineOffer(o.id) })
                            },
                        ) else if (done != null) ListRow(
                            "${Hm.of(p.start)} ${leafName(p.path)}", icon = Icons.Rounded.Check,
                            subtitle = "Done. ${leafName(done.first.path)} counts for it now",
                            trailing = {
                                RowAction("Undo", {
                                    val (a, before) = done
                                    accepted = null
                                    tracker.undoCountsFor(a.path, a.target, before)
                                })
                            },
                        ) else ListRow(
                            "${Hm.of(p.start)} ${leafName(p.path)}",
                            icon = when (b.status) {
                                DayReview.Status.KEPT -> Icons.Rounded.Check
                                DayReview.Status.MOVED -> Icons.Rounded.SwapHoriz
                                DayReview.Status.MISSED -> Icons.Rounded.Remove
                                DayReview.Status.AHEAD -> Icons.Rounded.Schedule
                            },
                            subtitle = when (b.status) {
                                DayReview.Status.KEPT -> "Kept"
                                DayReview.Status.MOVED -> "Moved" + (b.movedTo?.let { " to ${Hm.of(it)}" } ?: "")
                                DayReview.Status.MISSED -> "Missed"
                                DayReview.Status.AHEAD -> "Still to come"
                            } + if (p.critical) " · critical" else "",
                            value = "${TimeDates.duration(b.inside + b.elsewhere)} of ${TimeDates.duration(b.length)}",
                        )
                    }
                }
            }
            if (goals.isNotEmpty()) {
                GroupLabel("Goals · ${summary.goalsHit.size} of ${goals.size} done")
                GroupCard {
                    (summary.goalsOpen + summary.goalsHit).forEach { g ->
                        ListRow(
                            leafName(g.path), subtitle = g.status, icon = Icons.Rounded.Flag, value = g.value,
                            trailing = { GoalRing(g, Modifier.padding(start = Space.s, end = Space.s)) },
                        )
                    }
                }
            }
            // The pyramid, today: the one thing, Try next, and daily tasks still open (tick late or Not today).
            if (isToday) ReviewPyramid(say)
            val openGaps = gaps.filter { g -> filled.none { it.first.start == g.start && it.first.end == g.end } }
            if (openGaps.isNotEmpty() || filled.isNotEmpty()) {
                GroupLabel("Untracked")
                GroupCard {
                    filled.forEach { (seg, p, id) ->
                        ListRow(
                            "Filled with ${leafName(p)}", subtitle = "${Hm.of(seg.start)}–${Hm.of(seg.end)}", icon = Icons.Rounded.Check,
                            trailing = {
                                RowAction("Undo", {
                                    filled.removeAll { it.third == id }
                                    tracker.scope.launch { runCatching { tracker.removeNow(date, id) } }
                                })
                            },
                        )
                    }
                    openGaps.forEach { seg ->
                        val guess = (if (isToday) s.guesses[seg.start] else null)?.path
                            ?: remember(date, seg.start, seg.end, past) { runCatching { GapGuess.guess(date, Gap(seg.start, seg.end), past)?.path }.getOrNull() }
                        GapRow(seg, guess, onFill = { fillFor = seg }, onGuess = guess?.let { g -> { fill(seg, g) } })
                    }
                }
            }

            // Add details: the day's longest entries with no note yet, one tap each to the note and your tags.
            if (s.askDetails == Details.Mode.EVENING && day != null) {
                val skipped = phone.detailsSkipped.toSet()
                val bare = remember(day, skipped, s.askPaths) { Details.missing(day, { s.offClock(it) }, skipped) }
                if (bare.isNotEmpty()) {
                    GroupLabel("Add details")
                    GroupCard {
                        bare.forEach { e ->
                            val usual = s.usualTag(e.shown)
                            ListRow(
                                "${Hm.of(e.start)} ${leafName(e.shown)}", icon = Icons.Rounded.EditNote,
                                subtitle = TimeDates.duration(e.min) + (usual?.let { " · usually #$it" } ?: ""),
                                onClick = { detailsFor = e },
                                trailing = { RowAction("Skip", { tracker.markAsked(e.date.ifEmpty { date }, e.id, skipped = true) }) },
                            )
                        }
                    }
                }
            }

            // 2. Rate the day.
            GroupLabel("How did ${if (isToday) "today" else "it"} feel?")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                choices.forEach { (value, label) ->
                    val picked = was?.let { if (faces) faceOf(it) == faceOf(value) else it == value } == true
                    Box(
                        Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(Radius.tile))
                            .background(if (picked) selectedFill() else MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable(enabled = loaded, onClickLabel = "Rate $label") { save(value) }
                            .semantics { contentDescription = (if (faces) label else "$value of 5") + if (picked) ", picked" else "" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(if (faces) label else "★$value", style = MaterialTheme.typography.titleMedium, color = if (picked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
            lines.forEachIndexed { i, v ->
                ObsiField(
                    v,
                    { t ->
                        lines[i] = t
                        if (i == lines.lastIndex && t.isNotBlank() && lines.size < 3) lines.add("")
                    },
                    label = if (i == 0) "What to improve" else "Improve ${i + 1}",
                    placeholder = if (i == 0) "Optional, saved with the rating" else null,
                    keyboardOptions = KeyboardOptions(imeAction = if (i < lines.lastIndex) ImeAction.Next else ImeAction.Done),
                )
            }

            // 3. Plan tomorrow.
            if (isToday) {
                GroupLabel("Tomorrow")
                GroupCard {
                    TomorrowOneThingRow(tomorrow, say)
                    val tp = tomorrowPlan
                    val same = tp?.let { DayReview.sameAs(it, plan) }
                    val sameAdds = same?.let { it.size - tp.size } ?: 0
                    val usualNext = tp?.let { Plan.placeFree(it, usual, 0) }
                    val usualAdds = usualNext?.let { it.size - tp.size } ?: 0
                    planned?.let { (words, before) ->
                        ListRow(words, icon = Icons.Rounded.Check, trailing = {
                            RowAction("Undo", { planTomorrow(before, ""); planned = null })
                        })
                    }
                    if (planned == null) {
                        if (sameAdds > 0) ListRow("Same as today", icon = Icons.Rounded.ContentCopy, value = blockCount(sameAdds), onClick = {
                            planTomorrow(same!!, "${blockCount(sameAdds)} from today")
                        })
                        if (usualAdds > 0) ListRow("My usual day", icon = Icons.Rounded.Repeat, value = blockCount(usualAdds), onClick = {
                            planTomorrow(usualNext!!, "${blockCount(usualAdds)} from your usual day")
                        })
                    }
                    ListRow(
                        "Plan tomorrow", icon = Icons.Rounded.CalendarMonth,
                        value = tp?.takeIf { it.isNotEmpty() }?.let { blockCount(it.size) },
                        onClick = { onDismiss(); PlanNav.plan(tomorrow = true) },
                    )
                    // The wake alarm for tomorrow, from the plan just made: its time, or that it is skipped.
                    if (phone.wakeOn) {
                        val n = phone.wakeNext?.takeIf { it.date == tomorrow }
                        ListRow(
                            if (n != null) "Alarm at ${WakeAlarm.clock(n.at)}" else "Alarm", icon = Icons.Rounded.Alarm,
                            value = when {
                                phone.wakeSkip == tomorrow -> "Skipped"
                                n != null -> WakeAlarm.leaf(n.path) ?: "No plan yet"
                                else -> "None"
                            },
                            onClick = { onDismiss(); MainActivity.link.value = Link(WakeAlarm.OPEN, "", "") },
                        )
                    }
                }
            }
        }
    }

    detailsFor?.let { e ->
        EntrySheet(draftOf(e), say, onClose = {
            detailsFor = null
            // Another day was read once: read it again so the entry just filled in leaves the list.
            if (!isToday) tracker.scope.launch { pastDay = runCatching { tracker.days(date, date).firstOrNull() }.getOrNull() ?: pastDay }
        })
    }
    fillFor?.let { seg ->
        val guess = remember(date, seg, past) { runCatching { GapGuess.guess(date, Gap(seg.start, seg.end), past)?.path }.getOrNull() }
        FillSheet(date, seg, guess, say, onClose = { fillFor = null }, onDetails = { fillFor = null })
    }
}

/**
 * The review's row where the day already shows (the Review tab): from the review time on, "Review the day", then
 * "Day rated" with the rating. Nothing before the evening.
 */
@Composable
fun ReviewDayRow(modifier: Modifier = Modifier) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.tracker.state.collectAsState()
    val tick = rememberTickState(60_000L)
    if (!s.vault) return
    val r = s.rating
    if (r == null && minuteNow(tick.value) < s.rateAt) return
    GroupCard(modifier) {
        ListRow(
            if (r == null) "Review the day" else "Day rated", icon = Icons.Rounded.Star,
            value = r?.let { ratingWords(it.rating, s.shared.rating) },
            onClick = { PlanNav.rate(s.today?.date ?: todayYmd()) },
        )
    }
}

/** Settings › Notifications: the evening review's reminder and its time (the phone's own, else Hours' rate time). */
@Composable
fun ReviewDaySettingRows() {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val phone by app.phone.state.collectAsState()
    // A hint of what to type, so 24-hour like the value itself.
    val shared = TimeDates.hhmm(DayNote.rateMinute(phone.cachedShared))
    TextRow("Evening notice at", phone.reviewAt, shared, subtitle = "Empty uses Rate the day from Hours") { v ->
        val t = if (v.isBlank()) "" else SettingChoices.clockOrNull(v) ?: return@TextRow
        app.phone.update { it.copy(reviewAt = t) }
        RateNudge.arm(app)
        app.tracker.refresh()
    }
    SwitchRow("Review the day", "How the day went against the plan, then plan tomorrow", phone.reviewNudge) { on ->
        app.phone.update { it.copy(reviewNudge = on) }
        if (!on) RateNudge.cancel(app)
        RateNudge.arm(app)
    }
}
