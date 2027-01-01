package app.obsitime.ui

import app.obsitime.data.Hm
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material3.Switch
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.obsi.core.time.Day
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.ui.Caption
import app.obsi.core.ui.GroupCard
import app.obsi.core.ui.GroupLabel
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.PillButton
import app.obsi.core.ui.RowAction
import app.obsi.core.ui.SheetHeader
import app.obsi.core.ui.SheetOrigin
import app.obsi.core.ui.SheetPages
import app.obsi.core.ui.SmoothSheet
import app.obsi.core.ui.Space
import app.obsi.core.ui.awaitOpen
import app.obsitime.ObsiTimeApp
import app.obsitime.data.CalFill
import app.obsitime.data.CalendarFill
import app.obsitime.data.Seg
import app.obsitime.data.WallClock
import app.obsitime.system.CalendarRead
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId

/** Remembers which path a calendar title means, so the next event with that title fills at once. */
fun rememberCalendarPath(app: ObsiTimeApp, title: String, path: String) {
    val k = CalendarFill.titleKey(title)
    if (k.isEmpty()) return
    app.phone.update { it.copy(calendarPaths = it.calendarPaths + (k to TimePaths.cleanPath(path))) }
}

/** "10:00–11:00 · Meetings", or "Pick a path" when the title means nothing yet. */
private fun fillLine(f: CalFill): String =
    "${Hm.of(f.start)}–${Hm.of(f.end)} · " + (f.path?.let { TimePaths.leafOf(it).ifEmpty { it } } ?: "Pick a path")

/**
 * The calendar's events inside one gap, in the Fill sheet. Without calendar access: one row that asks for it (the
 * only place it is asked), gone for good once refused. With access and no event in the gap: nothing at all.
 * [onFill] fills an event's part of the gap with its path; [onPick] asks for a path first.
 */
@Composable
fun CalendarGapRows(date: String, seg: Seg, onFill: (CalFill) -> Unit, onPick: (CalFill) -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as ObsiTimeApp
    val phone by app.phone.state.collectAsState()
    val s by app.tracker.state.collectAsState()
    var granted by remember { mutableStateOf(CalendarRead.granted(ctx)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        if (!ok) app.phone.update { it.copy(calendarOffer = false) }
    }
    if (!granted) {
        if (phone.calendarOffer) ListRow("Use your calendar", subtitle = "Fill this from an event", icon = Icons.Rounded.Event, onClick = { ask.launch(Manifest.permission.READ_CALENDAR) })
        return
    }
    val day = rememberDays(date, date)?.firstOrNull()
    var fills by remember(date, seg.start, seg.end) { mutableStateOf<List<CalFill>>(emptyList()) }
    LaunchedEffect(date, seg.start, seg.end, day, phone.calendarPaths, phone.calendarsOff, s.known) {
        val d = day ?: return@LaunchedEffect
        fills = withContext(Dispatchers.IO) {
            val zone = ZoneId.systemDefault()
            val events = CalendarRead.events(ctx, WallClock.msOf(date, seg.start, zone), WallClock.msOf(date, seg.end, zone), phone.calendarsOff.toSet())
            CalendarFill.forGap(events, d, seg.start, seg.end, zone, phone.calendarPaths, s.known)
        }
    }
    fills.forEach { f ->
        ListRow(
            f.title, subtitle = fillLine(f), icon = Icons.Rounded.Event,
            onClick = { if (f.path != null) onFill(f) else onPick(f) },
            trailing = if (f.path != null) ({ RowAction("Change", { onPick(f) }) }) else null,
        )
    }
}

/**
 * Fill gaps from your calendar, many days at once (Settings › Data). The events of the days, grouped by title:
 * each title says which path it fills (remembered, or guessed from your paths, or yours to pick), and a switch
 * leaves it out. One Fill writes them all, never over an entry; one Undo takes them all back.
 */
@Composable
fun CalendarFillSheet(from: String, to: String, say: Say, onDismiss: () -> Unit, origin: SheetOrigin? = null) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as ObsiTimeApp
    val phone by app.phone.state.collectAsState()
    val s by app.tracker.state.collectAsState()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var granted by remember { mutableStateOf(CalendarRead.granted(ctx)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> granted = ok }
    var plan by remember { mutableStateOf<List<CalFill>?>(null) }
    var calendars by remember { mutableStateOf<List<Pair<Long, String>>>(emptyList()) }
    var left by remember { mutableStateOf(setOf<String>()) }
    var page by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(granted, phone.calendarPaths, phone.calendarsOff, s.known, s.today) {
        if (!granted) return@LaunchedEffect
        val days: List<Day> = runCatching { app.tracker.freshDays(from, to) }.getOrDefault(emptyList())
        plan = withContext(Dispatchers.IO) {
            val zone = ZoneId.systemDefault()
            calendars = CalendarRead.calendars(ctx)
            val now = WallClock.pointOf(System.currentTimeMillis(), zone)
            val events = CalendarRead.events(ctx, WallClock.msOf(from, 0, zone), WallClock.msOf(to, TimeDates.DAY, zone), phone.calendarsOff.toSet())
            CalendarFill.plan(events, days, zone, phone.calendarPaths, s.known, now.first, now.second)
        }
    }
    val groups = plan.orEmpty().groupBy { CalendarFill.titleKey(it.title) }.entries.sortedByDescending { g -> g.value.sumOf { it.minutes } }
    val chosen = plan.orEmpty().filter { it.path != null && CalendarFill.titleKey(it.title) !in left }

    SmoothSheet(onDismissRequest = onDismiss, sheetState = sheet, origin = origin) {
        SheetPages(page, onBack = { page = null }) { p ->
            if (p != null) {
                val title = groups.firstOrNull { it.key == p }?.value?.firstOrNull()?.title ?: p
                TimePathPicker(
                    known = s.known, recents = s.recents, rows = s.rows, title = title,
                    onBack = { page = null }, ready = { sheet.awaitOpen() },
                    onPick = { path, _ -> rememberCalendarPath(app, title, path); left = left - p; page = null },
                )
                return@SheetPages
            }
            Column(Modifier.navigationBarsPadding().padding(horizontal = Space.gutter).padding(bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.m)) {
                val total = plan.orEmpty().sumOf { it.minutes }
                SheetHeader(
                    "From your calendar",
                    subtitle = when {
                        !granted -> "Read only, on this phone"
                        plan == null -> "Reading your calendar"
                        total == 0 -> "Nothing to fill"
                        else -> "${TimeDates.duration(total)} of untracked time had events"
                    },
                )
                if (!granted) {
                    Caption("ObsiTime reads your events to fill time you did not track. It never changes your calendar, and nothing leaves the phone.")
                    PillButton("Allow calendar", { ask.launch(Manifest.permission.READ_CALENDAR) }, Modifier.fillMaxWidth())
                    return@Column
                }
                Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Space.m)) {
                    if (plan != null && groups.isEmpty()) Caption("No events fall in your gaps here. Only time nothing covers is filled.")
                    if (groups.isNotEmpty()) GroupCard {
                        groups.forEach { (k, list) ->
                            val path = list.first().path
                            val on = k !in left && path != null
                            ListRow(
                                list.first().title,
                                subtitle = (if (list.size == 1) fillLine(list.first()) else "${list.size} times · ${TimeDates.duration(list.sumOf { it.minutes })}") +
                                    if (list.size > 1) " · " + (path?.let { TimePaths.leafOf(it).ifEmpty { it } } ?: "Pick a path") else "",
                                onClick = { page = k },
                                trailing = { Switch(checked = on, onCheckedChange = { want -> if (want && path == null) page = k else left = if (want) left - k else left + k }) },
                            )
                        }
                    }
                    // Only with more than one calendar: which ones count (a shared family calendar may not be yours).
                    if (calendars.size > 1) {
                        GroupLabel("Calendars")
                        GroupCard {
                            calendars.forEach { (id, name) ->
                                val on = id !in phone.calendarsOff
                                SwitchRow(name, null, on) { want ->
                                    app.phone.update { q -> q.copy(calendarsOff = if (want) q.calendarsOff - id else q.calendarsOff + id) }
                                }
                            }
                        }
                    }
                }
                PillButton(
                    if (chosen.isEmpty()) "Fill" else "Fill ${chosen.size}, ${TimeDates.duration(chosen.sumOf { it.minutes })}",
                    {
                        val list = chosen
                        onDismiss()
                        // The tracker's own scope: this sheet is gone before the write ends.
                        app.tracker.scope.launch(Dispatchers.Main) {
                            val added = app.tracker.addMany(list)
                            say.show(if (added.size == 1) "Filled 1 gap" else "Filled ${added.size} gaps", if (added.isNotEmpty()) "Undo" else null) {
                                app.tracker.scope.launch { app.tracker.removeMany(added) }
                            }
                        }
                    },
                    Modifier.fillMaxWidth(), enabled = chosen.isNotEmpty(),
                )
            }
        }
    }
}
