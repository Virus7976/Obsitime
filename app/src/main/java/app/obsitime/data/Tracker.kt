package app.obsitime.data

import app.obsi.core.time.TimeOffClock
import app.obsi.core.time.TimeLine
import app.obsitime.notify.shared.Phrase
import app.obsitime.system.WakeRingService
import app.obsitime.system.WakeAlarm
import app.obsitime.system.GoalNudge
import app.obsitime.system.EveningCard
import app.obsitime.ui.PALETTE as TimePalette
import app.obsitime.system.DndPass
import android.net.Uri
import app.obsi.core.ai.Ai
import app.obsi.core.ai.NoteTidy
import app.obsi.core.ai.TimeCorrection
import app.obsi.core.ai.TimeCorrections
import app.obsi.core.ai.TimeTagIdeas
import app.obsi.core.ai.TimeTags
import app.obsi.core.time.TimeConflict
import app.obsi.core.time.Aim
import app.obsi.core.time.Aims
import app.obsi.core.time.DailyTask
import app.obsi.core.time.DailyTasks
import app.obsi.core.time.Funnel
import app.obsi.core.time.OneThing
import app.obsi.core.time.OneThingDone
import app.obsi.core.time.OneThings
import app.obsi.core.time.TaskBlock
import app.obsi.core.time.TaskFormat
import app.obsi.core.time.TaskOp
import kotlinx.coroutines.flow.receiveAsFlow
import app.obsi.core.time.DailyConfig
import app.obsi.core.time.DailyFiles
import app.obsi.core.time.DailyNote
import app.obsi.core.time.Day
import app.obsi.core.time.DayEntry
import app.obsi.core.time.Edit
import app.obsi.core.time.Entry
import app.obsi.core.time.FileTimeMemo
import app.obsi.core.time.GapGuess
import app.obsi.core.time.Guess
import app.obsi.core.time.Lines
import app.obsi.core.time.NextPaths
import app.obsi.core.time.Now
import app.obsi.core.time.PathRow
import app.obsi.core.time.PlainFormatter
import app.obsi.core.time.SafTimeIo
import app.obsi.core.time.StorageMode
import app.obsi.core.time.StoreEnv
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimeDoc
import app.obsi.core.time.TimeIo
import app.obsi.core.time.TimeNow
import app.obsi.core.time.TimePaths
import app.obsi.core.time.TimeSettings
import app.obsi.core.time.TimeShare
import app.obsi.core.time.TimeShared
import app.obsi.core.time.TimeStore
import app.obsi.core.time.notify.TimeActions
import app.obsi.core.time.notify.TimeNotifications
import app.obsi.core.ui.Onboarding
import app.obsitime.ObsiTimeApp
import app.obsitime.system.Alarms
import app.obsitime.system.Buzzer
import app.obsitime.system.PlanBell
import app.obsitime.system.AutoTag
import app.obsitime.system.RunAlarms
import app.obsitime.system.BreakNotice
import app.obsitime.system.RunningNotice
import app.obsitime.system.Shortcuts
import app.obsitime.system.TimeTile
import app.obsitime.system.UsualNudge
import app.obsitime.system.Notices
import app.obsitime.system.Ramp
import app.obsitime.system.RateNudge
import app.obsitime.system.DetailsNotice
import app.obsitime.widget.Widgets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** A change the background made to an entry, shown in Today with Undo (design §6). */
data class AiChange(
    val date: String,
    val id: String,
    /** "Moved to School/Math/Homework", "Tidied your note", "Tagged #focus". */
    val text: String,
    val before: Entry,
    val after: Entry,
)

/** What a Stop from the app's own screen did: an ended entry for the Stop sheet, or a run too short to keep. */
sealed class StopResult {
    data class Ended(val entry: DayEntry) : StopResult()

    /**
     * Too short to keep (under a minute, or under Shortest entry to keep), so it was dropped. [run] is what it was,
     * [minutes] how long it ran and [min] the setting, for Keep and the words ([MinEntry.words]).
     */
    data class Short(val run: DayEntry, val minutes: Int = 0, val min: Int = 1) : StopResult()

    object NotRunning : StopResult()
}

/** The days kept in memory ([Tracker.cachedDays]); [version] bumps when one changes, [from] is the oldest kept warm. */
data class History(val version: Long = 0, val from: String = "")

/** Everything the screens, widgets and notification show. */
data class TrackState(
    /** A vault folder is linked. Without one, entries are kept on the phone ([PhoneLog]) and tracking works the same. */
    val vault: Boolean = false,
    /** Entries kept on the phone that are not in the vault yet. */
    val onPhone: Int = 0,
    /** The first read is done. */
    val loaded: Boolean = false,
    /** Before the first read: the days and the running entry come from [LastSeen], the copy kept at the last read. */
    val seen: Boolean = false,
    val running: DayEntry? = null,
    val runningStartMs: Long = 0L,
    val today: Day? = null,
    val recents: List<String> = emptyList(),
    val known: List<String> = emptyList(),
    val rows: Map<String, PathRow> = emptyMap(),
    val shared: TimeSettings = TimeShared.DEFAULT,
    /** Entries waiting for their daily notes (Obsi/ObsiTime/Waiting.md). */
    val waiting: Int = 0,
    /** The last write that failed, in plain words. */
    val error: String? = null,
    val changes: List<AiChange> = emptyList(),
    /** Today's plan from the daily note (made here or in Hours on the desktop). */
    val plan: List<Plan.Item> = emptyList(),
    /** Today's rating from the daily note's properties (Rate the day), or null when not rated. */
    val rating: DayNote.Rating? = null,
    /** Today's count goals and counts ("Outreach 3 of 5"). */
    val counts: List<DayNote.Count> = emptyList(),
    /** The minute "Rate the day" shows from (the shared `rate-at`, 20:00 by default). */
    val rateAt: Int = 20 * 60,
    /** Faint one-tap path chips by "date|id". */
    val ideas: Map<String, String> = emptyMap(),
    /** Best guesses for today's gaps, by gap start minute. */
    val guesses: Map<Int, Guess> = emptyMap(),
    /** The user's own #tags, for the background tagger. */
    val tags: List<String> = emptyList(),
    /** The #tags used in the last two weeks, most used first, as written: the chips the Stop and entry sheets offer. */
    val recentTags: List<String> = emptyList(),
    /** Paths by when they were last used, newest first (last two weeks): the widget's "Last used" order. */
    val lastUsed: List<String> = emptyList(),
    /** The last day each path was done in the last two weeks, by path key ("3 days ago" in the picker). */
    val lastDate: Map<String, String> = emptyMap(),
    /** Each path's own tags of the last two weeks, most used first, by [TimePaths.keyOf]. */
    val pathTags: Map<String, List<String>> = emptyMap(),
    /** The likeliest next paths for this hour and weekday (core NextPaths): shortcuts, nudges, the picker. */
    val next: List<String> = emptyList(),
    /** The Off the clock switches ([OffClock]): which paths fill the day but never count. */
    val clock: TimeOffClock.Clock = TimeOffClock.Clock(),
    /** When to ask for an entry's note and tags (the shared `ask-details`, [Details]). */
    val askDetails: Details.Mode = Details.Mode.EVENING,
    /** Paths that always ask for details when they stop (the path table's Ask column), by path key. */
    val askPaths: Set<String> = emptySet(),
    /** The tag each path usually has (last two weeks, [Details.usualTag]), by path key. */
    val usualTags: Map<String, String> = emptyMap(),
    /** Alongside paths running now, beside [running] or alone ([Alongside]). */
    val alongside: List<Alongside.Run> = emptyList(),
    /** The daily tasks in the settings note ([app.obsi.core.time.DailyTasks]), in list order: the pyramid's bottom. */
    val tasks: List<app.obsi.core.time.DailyTask> = emptyList(),
    /** The aims in the settings note ([app.obsi.core.time.Aims]): the pyramid's top. */
    val aims: List<app.obsi.core.time.Aim> = emptyList(),
    /** The daily tasks due today with their state in today's note ([Pyramid.today]). */
    val todayTasks: List<Pyramid.TodayTask> = emptyList(),
    /** Today's one thing, from its note's front matter. */
    val oneThing: app.obsi.core.time.OneThing = app.obsi.core.time.OneThing(),
    /** The one thing done by itself today (its task ticked, its critical block kept, its count reached), else null. */
    val oneThingAuto: app.obsi.core.time.OneThingDone? = null,
    /** Yesterday's one thing, for the morning suggestion when it was not done. */
    val yesterdayThing: app.obsi.core.time.OneThing = app.obsi.core.time.OneThing(),
    /** Yesterday's first "What to improve" line: today's Try next. Blank when none. */
    val tryNext: String = "",
    /** Funnel steps by path key (the path table's Counts column, core Funnel). */
    val funnels: Map<String, List<String>> = emptyMap(),
    /** Today's number per funnel step, by path key, in step order. */
    val funnelToday: Map<String, List<Int>> = emptyMap(),
) {
    /** The tag chips for an entry on [path]: the tags most used with it first, then the recent ones. */
    fun tagsFor(path: String): List<String> =
        Tags.offered(pathTags[app.obsi.core.time.TimePaths.keyOf(path)].orEmpty(), recentTags)

    /** Every tag the pickers offer for [path]: its own, the recent ones, then the rest of yours. */
    fun allTagsFor(path: String): List<String> = Tags.offered(tagsFor(path), tags)

    /** The tag [path] usually has, or null. */
    fun usualTag(path: String): String? = usualTags[app.obsi.core.time.TimePaths.keyOf(path)]

    /** True when [path] always asks for details as it stops. */
    fun asks(path: String): Boolean = app.obsi.core.time.TimePaths.keyOf(path) in askPaths

    /**
     * An off-the-clock path (sleep) is never asked for details. The flag itself comes with the "Off the clock" path
     * setting; until it lands here nothing is off the clock. One place to wire it.
     */
    fun offClock(path: String): Boolean = clock.isOff(path)
}

/**
 * The tracker: every change to the time log goes through here, one at a time, and every surface (screens,
 * notification, widgets, tile, shortcuts, the other Obsi apps) is told afterwards. Reads and writes go through
 * core's [TimeStore] over the vault folder, so the phone writes exactly what the desktop plugin writes.
 * With no vault linked, the same store runs over a folder in the app's storage ([PhoneLog]), and those entries
 * move into the vault the first time one is linked.
 *
 * A tap feels instant: the notification and widgets change first, the file write follows.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class Tracker(private val app: ObsiTimeApp) {
    private val zone: ZoneId get() = ZoneId.systemDefault()
    private val io = SafTimeIo(app) { treeUri() }
    /** Writes the plan and Hours' day properties, which core's [io] (time lines only) would refuse. */
    private val noteEdit = NoteEdit(app) { treeUri() }
    @Volatile private var daily = DailyConfig("", "YYYY-MM-DD", "", "default")
    @Volatile private var templateFormats = "" to ""
    /** The last two weeks as last read, for ranking what comes after a stop. */
    @Volatile private var recentDays: List<Day> = emptyList()
    private val _notices = kotlinx.coroutines.channels.Channel<String>(4, kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST)

    /** Short messages for the screen, like "Merged a sync conflict in 2026-12-21". Each waits for a screen, shown once. */
    val notices: kotlinx.coroutines.flow.Flow<String> = _notices.receiveAsFlow()
    private val vaultStore = TimeStore(
        StoreEnv(
            io = io,
            fmt = PlainFormatter,
            device = { app.phone.value.device },
            daily = { daily },
            templateFormats = { templateFormats },
            zone = ZoneId.systemDefault().id,
            onConflictMerged = { p, n -> _notices.trySend(TimeConflict.mergedText(p, n)) },
            // What each time file looked like before GitSync pulled, kept in app storage, so a merge keeps the
            // line that changed (see Before in core's TimeConflict).
            memo = FileTimeMemo(File(app.filesDir, "time-memo")),
        ),
    )
    /** The phone's own copy while no vault is linked. Runs with [PhoneLog.pinned] settings: all in one Waiting file. */
    private val phoneIo = FileTimeIo(File(app.filesDir, PhoneLog.FOLDER))
    private val phoneStore = TimeStore(
        StoreEnv(
            io = phoneIo,
            fmt = PlainFormatter,
            device = { app.phone.value.device },
            daily = { DailyConfig("", "YYYY-MM-DD", "", "default") },
            zone = ZoneId.systemDefault().id,
        ),
    )
    /** The settings as chosen on the phone (before pinning), shown on screen while no vault is linked. */
    @Volatile private var phoneShared: TimeSettings = TimeShared.DEFAULT
    private val linked: Boolean get() = treeUri() != null
    /** Where time is read and written now: the vault when one is linked, else the phone. */
    val store: TimeStore get() = if (linked) vaultStore else phoneStore
    /** One write at a time, in tap order. */
    private val worker = Dispatchers.IO.limitedParallelism(1)
    // A failed write in a job started from a widget, tile or picker shows as [TrackState.error], never a crash.
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + kotlinx.coroutines.CoroutineExceptionHandler { _, e ->
        _state.update { it.copy(error = plain(e)) }
    })
    private val corrections by lazy { TimeCorrections(app.filesDir) }

    private val _state = MutableStateFlow(TrackState())
    val state: StateFlow<TrackState> = _state.asStateFlow()

    // ------------------------------------------------------------ The days, kept warm

    /**
     * Every day read so far, kept in memory, so Today, Log, Review and the sheets draw at once and never wait on
     * the vault. The first read at start fills the last [WARM_DAYS] days; the rest of the year follows in the
     * background, a window at a time, so taps never queue behind a long read. A change re-reads only the days it
     * touched (and the days either side, for entries that run past midnight). Opening the app again re-reads the
     * recent window in small jobs, because the desktop may have written; the old days stay on screen until then.
     */
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Day>()
    /** Days a change touched since the last sync. */
    private val dirty: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    /** The oldest day kept warm; "" before the first read. Days older than it are cached only when asked for. */
    @Volatile private var warmFrom = ""
    /** The recent window must be read again (the app opened, a new day, the desktop may have written). */
    @Volatile private var stale = true
    /** Everything kept must be read again (another vault, an import, a rename, a move). */
    @Volatile private var deep = false
    private val _history = MutableStateFlow(History())
    /** Bumps whenever a kept day changes. Read days with [cachedDays]. */
    val history: StateFlow<History> = _history.asStateFlow()

    /**
     * Days from..to straight from memory, or null when one of them has not been read yet. Never blocks. These are
     * the days as you see them: with Day starts at (04:00) each holds its small hours from the next date ([DayStart]).
     */
    fun cachedDays(from: String, to: String): List<Day>? {
        val start = DayStart.current
        if (start == 0) return cachedCal(from, to)
        if (to < from) return emptyList()
        val (a, b) = calSpan(from, to)
        val cal = cachedCal(a, b) ?: return null
        return counted(DayStart.days(cal, from, to, start, store.nowPoint()))
    }

    /** The calendar dates the days from..to are built from: the day before (its night spills in) to the day after. */
    private fun calSpan(from: String, to: String): Pair<String, String> {
        val calToday = store.nowPoint().date
        return TimeDates.addDays(from, -1) to maxOf(from, minOf(TimeDates.addDays(to, 1), calToday))
    }

    /** An entry by its note's date and id, from memory: it may sit in the day before as you see it. */
    fun cachedEntry(date: String, id: String): DayEntry? =
        cachedDays(TimeDates.addDays(date, -1), date)?.flatMap { it.entries }?.firstOrNull { it.date == date && it.id == id }
            ?: cache[date]?.entries?.firstOrNull { it.id == id }

    /** An entry by its note's date and id, read when it is not in memory. */
    suspend fun entry(date: String, id: String): DayEntry? =
        cachedEntry(date, id) ?: work { counted(store.days(date, date)).firstOrNull()?.entries?.firstOrNull { it.id == id } }

    /** Calendar days from..to straight from memory (as core builds them), or null when one is not read yet. */
    private fun cachedCal(from: String, to: String): List<Day>? {
        if (to < from) return emptyList()
        val n = TimeDates.daysBetween(from, to)
        val out = ArrayList<Day>(n + 1)
        // Before the first read, only the kept copy is in memory (showLastSeen): show what it has, gaps and all,
        // rather than nothing. Once read, a gap means "not read yet" again, and the caller warms the window.
        val early = _state.value.let { it.seen && !it.loaded }
        for (i in 0..n) out += cache[TimeDates.addDays(from, i)] ?: if (early) continue else return null
        return out
    }

    /** Reads days from..to into memory if they are not there yet (off the main thread), then [then] once they are. */
    fun warm(from: String, to: String, then: (() -> Unit)? = null) {
        if (cachedDays(from, to) != null) return
        scope.launch {
            runCatching { days(from, to) }
            // Only once they really are in memory, so a read that keeps failing never loops.
            if (then != null && cachedDays(from, to) != null) runCatching { then() }
        }
    }

    private fun touch(date: String) {
        dirty += date
        dirty += TimeDates.addDays(date, -1)
        dirty += TimeDates.addDays(date, 1)
    }

    private fun sEdit(date: String, id: String, change: Edit) { touch(date); store.edit(date, id, change) }
    private fun sRemove(date: String, id: String) { touch(date); store.remove(date, id) }
    private fun sAdd(date: String, e: Entry, id: String = ""): Entry {
        // A day as you see it (Day starts at) counts its small hours past 1440: an entry there goes in the next
        // date's note at its clock time, where core and Hours expect it.
        val at = DayStart.calendar(date, e.start)
        val shift = TimeDates.daysBetween(date, at.date) * TimeDates.DAY
        val fixed = if (shift == 0) e else e.copy(start = at.minute, end = e.end?.let { it - shift })
        touch(at.date)
        return store.add(at.date, fixed, id)
    }

    private fun keep(days: List<Day>) {
        if (days.isEmpty()) return
        for (d in days) { cache[d.date] = d; dirty -= d.date }
        _history.update { it.copy(version = it.version + 1, from = warmFrom) }
    }

    /** Brings the kept days up to date. Runs on the worker, after the change that called it. */
    private fun syncHistory() {
        val today = store.nowPoint().date
        if (stale || warmFrom.isEmpty()) {
            // The recent window again, a few days per job, newest first, so a tap never waits long behind it.
            // Older kept days stay (the desktop seldom changes them) unless the change was deep (another vault,
            // an import, a rename): then they go and the background reads them again.
            val from = TimeDates.addDays(today, -WARM_DAYS)
            if (deep || warmFrom.isEmpty()) {
                cache.keys.retainAll { it >= from && it <= today }
                warmFrom = from
            } else warmFrom = minOf(warmFrom, from)
            stale = false
            deep = false
            dirty.clear()
            reread(today, from, today)
            return
        }
        val todo = dirty.filter { cache.containsKey(it) || it == today }.sorted()
        dirty.clear()
        if (todo.isEmpty()) return
        // One read per run of days next to each other.
        var i = 0
        val got = ArrayList<Day>()
        while (i < todo.size) {
            var j = i
            while (j + 1 < todo.size && todo[j + 1] == TimeDates.addDays(todo[j], 1)) j++
            got += counted(store.days(todo[i], todo[j]))
            i = j + 1
        }
        keep(got)
    }

    /** Reads from..to again, [CHUNK] days per job, newest first; then carries on with the rest of the year. */
    private fun reread(today: String, from: String, to: String) {
        scope.launch {
            runCatching {
                work {
                    if (stale) return@work // a newer reload starts over
                    val a = maxOf(from, TimeDates.addDays(to, -(CHUNK - 1)))
                    keep(counted(store.days(a, to)))
                    if (a > from) reread(today, from, TimeDates.addDays(a, -1)) else warmRest(today)
                }
            }
        }
    }

    /** The rest of the year, a window at a time, each its own job so taps go first. */
    private fun warmRest(today: String) {
        val floor = TimeDates.addDays(today, -YEAR_DAYS)
        if (warmFrom <= floor) return
        scope.launch {
            runCatching {
                work {
                    if (stale || warmFrom <= floor) return@work
                    val to = TimeDates.addDays(warmFrom, -1)
                    val from = maxOf(floor, TimeDates.addDays(warmFrom, -WARM_STEP))
                    val read = counted(store.days(from, to))
                    warmFrom = from
                    keep(read)
                    warmRest(today)
                }
            }
        }
    }

    init {
        // The settings and paths read last time, so the first screen and widgets show at once.
        val cached = app.phone.value.cachedShared
        if (cached.isNotEmpty()) runCatching {
            vaultStore.adopt(TimeShared.readShared(cached), TimeShared.readRows(cached))
            OffClock.current = TimeOffClock.read(cached)
            _state.update { it.copy(shared = vaultStore.shared, rows = vaultStore.rowMap(), known = vaultStore.knownPaths(), clock = OffClock.current) }
            useSetup(vaultStore.shared, _state.value.rows)
        }
        preparePhone()
        runCatching { showLastSeen() }
        RunAlarms.watchScreen(app)
    }

    /**
     * Before the first read: the days and the running entry as they were at the last read, so the time log draws
     * them in its first frame. The read that follows replaces them (it re-reads the recent window as "stale").
     */
    private fun showLastSeen() {
        val f = File(app.filesDir, LastSeen.FILE)
        if (!f.isFile) return
        val now = LocalDateTime.now()
        val today = TimeDates.ymd(now)
        val days = LastSeen.decode(f.readText(Charsets.UTF_8), today, now.hour * 60 + now.minute, vaultStore.aliases) ?: return
        if (_state.value.loaded) return
        for (d in counted(days)) cache.putIfAbsent(d.date, d)
        _history.update { it.copy(version = it.version + 1) }
        val run = days.flatMap { it.entries }.lastOrNull { it.running }
        _state.update {
            if (it.loaded) it else it.copy(
                seen = true, today = days.lastOrNull { d -> d.date == today }, running = run,
                runningStartMs = run?.let { r -> WallClock.startMs(r.date, r.start, zone, System.currentTimeMillis()) } ?: 0L,
            )
        }
    }

    @Volatile private var lastSeenText: String? = null

    /** Keeps the newest days as read now for [showLastSeen] on the next cold start. Only writes when they changed. */
    private fun keepLastSeen(today: String) {
        val text = LastSeen.encode(cache, today) ?: return
        if (text == lastSeenText) return
        val f = File(app.filesDir, LastSeen.FILE)
        val tmp = File(app.filesDir, LastSeen.FILE + ".tmp")
        tmp.writeText(text, Charsets.UTF_8)
        if (tmp.renameTo(f) || run { f.delete(); tmp.renameTo(f) }) lastSeenText = text
    }

    /** Reads the phone's settings (or takes the vault's last ones), then pins them so every entry goes to Waiting. */
    private fun preparePhone() {
        runCatching {
            if (phoneIo.read(TimeShared.SHARED_PATH) != null) phoneStore.loadShared() else phoneStore.adopt(vaultStore.shared, vaultStore.rows)
        }
        phoneShared = phoneStore.shared
        phoneStore.adopt(PhoneLog.pinned(phoneShared), phoneStore.rows)
        if (!linked) runCatching { useClock(TimeOffClock.read(phoneIo.read(TimeShared.SHARED_PATH))) }
    }

    /** The settings file as just read from the vault: kept for the next cold start, and its Off the clock switches. */
    private fun sharedRead(t: String) {
        app.phone.update { it.copy(cachedShared = t) }
        useClock(TimeOffClock.read(t))
    }

    /** Takes new Off the clock switches: the days kept in memory are counted again (from their entries, no read). */
    private fun useClock(c: TimeOffClock.Clock) {
        if (c == OffClock.current && _state.value.clock == c) return
        OffClock.current = c
        for ((k, d) in cache) cache[k] = OffClock.count(d, c)
        _state.update { s -> s.copy(clock = c, today = s.today?.let { OffClock.count(it, c) }) }
        _history.update { it.copy(version = it.version + 1) }
    }

    /** The week start, days off and Counts for in force, for the goals, streaks and plan math that read them. */
    private fun useSetup(s: TimeSettings, rows: Map<String, PathRow>) {
        WeekRules.use(s)
        if (Alongside.rows != rows) Alongside.rows = rows
        // A new day start regroups every kept day: the screens read them again.
        val was = DayStart.current
        DayStart.use(s)
        if (DayStart.current != was) _history.update { it.copy(version = it.version + 1) }
        if (CountsFor.rows != rows) CountsFor.rows = rows
    }

    /**
     * Once per phone: the old phone-only "Week starts on Sunday" becomes the shared `week-start: sun`, so Hours and
     * every screen agree. A week start already set to something other than Monday (by Hours) is kept.
     */
    private fun moveWeekStart() {
        val p = app.phone.value
        if (p.weekStartMoved) return
        app.phone.update { it.copy(weekStartMoved = true) }
        val day = WeekRules.moveFrom(p.planWeekMonday, false, _state.value.shared.weekStart) ?: return
        setShared("weekStart") { it.copy(weekStart = day) }
    }

    /** Days as they count: off-the-clock time leaves the totals ([OffClock.count]). */
    private fun counted(days: List<Day>): List<Day> = OffClock.countAll(days)

    /** Sets a path Off the clock (true), counting (false), or back to following its parent (null). */
    fun setOffClock(path: String, off: Boolean?) = launch {
        editSettings { st -> st.editShared { l -> TimeOffClock.write(l, path, off) } }
        if (!linked) runCatching { useClock(TimeOffClock.read(phoneIo.read(TimeShared.SHARED_PATH))) }
        afterShared()
    }

    /**
     * Changes the settings file of where time goes now. On the phone the file is made from the settings as
     * chosen (not the pinned ones), so they carry into the vault unchanged later.
     */
    private fun editSettings(fn: (TimeStore) -> Unit) {
        if (linked) { fn(vaultStore); return }
        if (phoneIo.read(TimeShared.SHARED_PATH) == null) phoneIo.create(TimeShared.SHARED_PATH, TimeShared.newSharedFile(phoneShared))
        fn(phoneStore)
        preparePhone()
    }

    /** Forgets the vault's cached folder listings (the phone needs none). */
    private fun clearCache() { if (linked) io.clear() }

    fun treeUri(): Uri? {
        val s = app.settings.value
        return s.vaultFolders[Onboarding.linkedVault(s)]?.let(Uri::parse)
    }

    private suspend fun <T> work(fn: suspend () -> T): T = withContext(worker) { fn() }

    /** Runs [fn] off the main thread; a failure shows as [TrackState.error] instead of crashing. */
    fun launch(fn: suspend () -> Unit) = scope.launch {
        runCatching { work { fn() } }.onFailure { e -> _state.update { it.copy(error = plain(e)) } }
    }

    private fun plain(e: Throwable): String = when (e) {
        is java.io.FileNotFoundException -> "A note could not be found. Check the vault folder in Settings."
        is java.io.IOException -> e.message?.takeIf { it.length < 120 } ?: "Could not write to the vault."
        is IllegalArgumentException -> e.message ?: "That did not work."
        else -> "Could not save: ${e.javaClass.simpleName}"
    }

    fun clearError() = _state.update { it.copy(error = null) }

    // ------------------------------------------------------------ Reading

    /** Reads Obsidian's daily-note and template settings, the shared settings, then today. */
    suspend fun load() = work {
        stale = true; deep = true
        if (!linked) { preparePhone(); refreshNow(recents = true); return@work }
        io.clear()
        daily = DailyNote.dailyConfig(
            DailyFiles(io.readOrNull(DailyNote.DAILY_NOTES_JSON), io.readOrNull(DailyNote.PERIODIC_NOTES_JSON), io.readOrNull(DailyNote.COMMUNITY_PLUGINS_JSON)),
        )
        templateFormats = io.readOrNull(".obsidian/templates.json")?.let { t ->
            runCatching {
                val o = Json.parseToJsonElement(t).jsonObject
                (o["dateFormat"]?.jsonPrimitive?.contentOrNull.orEmpty()) to (o["timeFormat"]?.jsonPrimitive?.contentOrNull.orEmpty())
            }.getOrNull()
        } ?: ("" to "")
        // How the vault writes tasks (the Tasks plugin's date format and global filter), for the daily tasks block.
        taskFormat = runCatching { TaskFormat.fromTasksPlugin(io.readOrNull(Pyramid.TASKS_PLUGIN_JSON)) }.getOrDefault(TaskFormat.EMOJI)
        store.loadShared()
        // Time kept on the phone before the vault was linked goes in now. What fails stays and is tried next time.
        runCatching { PhoneLog.flushInto(phoneStore, phoneIo, vaultStore, io) }
            .onFailure { e -> _state.update { it.copy(error = plain(e)) } }
        io.readOrNull(TimeShared.SHARED_PATH)?.let { t -> sharedRead(t) }
        store.noteZone()
        runCatching { store.flushWaiting() }
        refreshNow(recents = true)
        // Rate the day follows the shared time, which the desktop may have changed.
        runCatching { RateNudge.arm(app) }
    }

    /**
     * Reads the vault once if nothing has been read yet. A tag tap or another app can arrive on a cold start before
     * the first [load] has finished; without this they see "nothing runs" and act on it. Safe to call from many
     * places at once: the check runs again inside the one-at-a-time worker, so the vault is read only once.
     */
    suspend fun ensureLoaded() {
        if (_state.value.loaded) return
        runCatching { work { if (!_state.value.loaded) load() } }
    }

    /** Reads today (and the last two weeks, for recents) again. Call after any change. */
    private suspend fun refreshNow(recents: Boolean = false) {
        readMs = System.currentTimeMillis()
        // An alongside run that was waiting for the log's running entry to end (ended here or on the desktop).
        runCatching { flushAlong() }
        // Day starts at: the settings as read now decide which day it is, before anything reads "today".
        DayStart.use(if (linked) store.shared else phoneShared)
        val start = DayStart.current
        val calNow = store.nowPoint()
        // The day as you see it: with a 04:00 start, 01:30 is still yesterday, and it holds the small hours of today.
        val today = DayStart.point(calNow, start).date
        val days = counted(
            if (recents) store.days(TimeDates.addDays(today, -13), calNow.date)
            else if (start == 0) listOf(store.day(today))
            else store.days(TimeDates.addDays(today, -1), calNow.date),
        )
        val day = if (start == 0) days.last() else counted(DayStart.days(days, today, today, start, calNow)).first()
        val run = store.running()
        val nowP = store.nowPoint()
        // The minute of today as you see it (past 1440 in the small hours with a day start), for the plan.
        val lmin = DayStart.point(nowP, start).minute
        if (recents) recentDays = days
        // An entry that ran past midnight changes the day it started on too.
        _state.value.running?.date?.let { if (it != today) touch(it) }
        run?.date?.let { if (it != today) touch(it) }
        if (recents) learnedNext = NextPaths.rank(learning(days), nowP.date, nowP.minute, store.rowMap(), limit = 6, exclude = listOfNotNull(run?.shown))
        val rec = if (recents) store.rankRecents(days) else _state.value.recents
        val tags = if (recents) days.flatMap { d -> d.entries.flatMap { TimeTags.tagsIn(it.note) } }.distinct() else _state.value.tags
        val recentTags = if (recents) Tags.recent(days, 24) else _state.value.recentTags
        val lastUsed = if (recents) days.flatMap { d -> d.entries.map { d.date + "%05d".format(it.start) to it.shown } }
            .sortedByDescending { it.first }.map { it.second }.distinctBy { TimePaths.keyOf(it) } else _state.value.lastUsed
        val lastDate = if (recents) buildMap { days.forEach { d -> d.entries.forEach { put(TimePaths.keyOf(it.shown), d.date) } } } else _state.value.lastDate
        val pathTags = if (recents) days.flatMap { d -> d.entries.map { it.shown } }.distinctBy { TimePaths.keyOf(it) }
            .associate { TimePaths.keyOf(it) to Tags.forPath(days, it) }.filterValues { it.isNotEmpty() } else _state.value.pathTags
        val past = if (recents) days.filter { it.date < today } else emptyList()
        // The plan, rating and counts in today's note: one read of a file the day's read just touched.
        val note = if (linked) runCatching { io.read(store.dailyPathFor(today)) }.getOrNull() else null
        val plan = note?.let { runCatching { Plan.parse(it) }.getOrNull() }.orEmpty().let { p -> runCatching { autoFillToday(today, lmin, p) }.getOrDefault(p) }
        val rating = note?.let { runCatching { DayNote.rating(it) }.getOrNull() }
        val counts = runCatching { DayNote.counts(store.rowMap().values, note, today) }.getOrDefault(emptyList())
        // The pyramid: daily tasks and aims from the settings note, today's ticks and one thing from today's note.
        val pyr = runCatching { pyramidNow(today, note, day, plan, counts, recents) }.getOrNull()
        val rateAt = DayReview.reviewMinute(app.phone.value.reviewAt, if (linked) app.phone.value.cachedShared else null)
        val usualTags = if (recents) pathTags.keys.mapNotNull { k -> Details.usualTag(learning(days), k)?.let { k to it } }.toMap() else _state.value.usualTags
        if (recents) learnedGuesses = day.gaps.mapNotNull { g -> GapGuess.guess(day.date, g, learning(past))?.let { g.start to it } }.toMap()
        // The plan first, then goals still open, the usual task for now, then habit: one order for every suggestion.
        val next = suggestions(plan, lmin, day, run?.shown, counts, learnedNext, recents = rec)
        // A gap the plan had a block in is offered as that block; else what you usually did then.
        val guesses = day.gaps.mapNotNull { g ->
            val learned = learnedGuesses[g.start]
            Suggest.gap(plan, g.start, g.end, learned?.path)?.let { path -> g.start to (if (learned?.path == path) learned else Guess(path, 0)) }
        }.toMap()
        _state.update {
            it.copy(
                vault = linked, loaded = true, seen = false, running = run, runningStartMs = run?.let { r -> WallClock.startMs(r.date, r.start, zone, System.currentTimeMillis()) } ?: 0L,
                today = day, recents = rec, known = store.knownPaths(), rows = store.rowMap(), shared = if (linked) store.shared else phoneShared,
                waiting = if (linked) runCatching { store.waitingEntries().size }.getOrDefault(0) else 0,
                onPhone = PhoneLog.count(phoneStore), tags = tags, recentTags = recentTags, pathTags = pathTags, lastUsed = lastUsed, lastDate = lastDate, guesses = guesses, next = next, plan = plan,
                rating = rating, counts = counts, rateAt = rateAt,
                askDetails = Details.Mode.of(it.shared.askDetails), askPaths = it.rows.values.filter { r -> r.ask }.map { r -> TimePaths.keyOf(r.path) }.toSet(),
                usualTags = usualTags, alongside = Alongside.runs(app.phone.value.alongRuns),
            ).let { st -> pyr?.let { p -> p(st) } ?: st }
        }
        useSetup(_state.value.shared, _state.value.rows)
        moveWeekStart()
        publish()
        runCatching { PlanBell.arm(app, today, plan) }
        // A plan synced in from another device: the wake alarm looks again (at most every 10 minutes from here).
        runCatching { WakeAlarm.soon(app, force = false) }
        keep(days)
        runCatching { keepLastSeen(calNow.date) }
        // The days a change touched, and the whole window when it is stale, after the screens have the new today.
        if (stale || dirty.isNotEmpty()) scope.launch { runCatching { work { syncHistory() } } }
    }

    // ------------------------------------------------------------ The plan, Rate the day and counts (as Hours)

    /** A date's plan from its daily note. Empty with no vault, no note or no plan. */
    suspend fun readPlan(date: String): List<Plan.Item> = work {
        if (!linked) emptyList() else Plan.parse(io.readOrNull(store.dailyPathFor(date)).orEmpty())
    }

    /** A date's rating from its daily note, or null when it is not rated. */
    suspend fun readRating(date: String): DayNote.Rating? = work {
        if (!linked) null else io.readOrNull(store.dailyPathFor(date))?.let(DayNote::rating)
    }

    /**
     * Writes a date's plan into its daily note (made from the template when missing), as Hours' savePlan does. Only
     * the plan's own lines change; anything else would be refused.
     */
    suspend fun savePlan(date: String, plan: List<Plan.Item>) = work {
        require(linked) { "Link your vault to keep a plan." }
        val path = store.dailyPathFor(date)
        if (io.readOrNull(path) == null) {
            if (plan.isEmpty()) return@work
            store.ensureDaily(date)
            if (io.readOrNull(path) == null) io.create(path, Plan.write("", plan))
        }
        noteEdit.edit(path, Plan::onlyPlanChanged) { t -> Plan.write(t, plan) }
        io.clear()
        tasksAlong(date)
        refreshNow()
        // The wake alarm follows the plan's first block.
        WakeAlarm.soon(app)
    }

    /**
     * The day templates in the shared settings note ([DayTemplates]). Empty with no vault or none saved; a note that
     * cannot be read gives the last copy the phone saw.
     */
    suspend fun readTemplates(): List<DayTemplates.Template> = work {
        if (!linked) return@work emptyList()
        val text = runCatching { io.readOrNull(TimeShared.SHARED_PATH) }.getOrNull() ?: app.phone.value.cachedShared
        runCatching { DayTemplates.parse(text) }.getOrDefault(emptyList())
    }

    /**
     * Fills [date] with [blocks] only when its note, read again now, has no plan (Fill empty days by themselves).
     * A note that cannot be read is never treated as empty. True when the blocks were written.
     */
    suspend fun fillIfEmpty(date: String, blocks: List<Plan.Item>): Boolean = work {
        if (!linked || blocks.isEmpty()) return@work false
        io.clear()
        val path = store.dailyPathFor(date)
        var wrote = false
        if (io.readOrNull(path) == null) {
            store.ensureDaily(date)
            if (io.readOrNull(path) == null) { io.create(path, Plan.write("", blocks)); wrote = true }
        }
        if (!wrote) {
            val fresh = io.readOrNull(path) ?: return@work false
            if (Plan.parse(fresh).isNotEmpty()) return@work false
            wrote = noteEdit.edit(path, Plan::onlyPlanChanged) { tx -> if (Plan.parse(tx).isEmpty()) Plan.write(tx, blocks) else tx }
        }
        io.clear()
        refreshNow()
        WakeAlarm.soon(app)
        wrote
    }

    /**
     * Settings › Plan › Fill empty days by themselves: today's plan, when empty, takes its weekday's template from now
     * on, once (a day emptied by hand afterwards stays empty). Returns the plan as it is now.
     */
    private fun autoFillToday(today: String, minute: Int, plan: List<Plan.Item>): List<Plan.Item> {
        val p = app.phone.value
        if (!linked || !p.planFillEmpty || plan.isNotEmpty() || today in p.planFilled || store.shared.isDayOff(today)) return plan
        val t = DayTemplates.defaultFor(DayTemplates.parse(p.cachedShared), today) ?: return plan
        val blocks = DayTemplates.apply(emptyList(), t.blocks, minute / 30 * 30, replace = false)
        app.phone.update { it.copy(planFilled = DayTemplates.keepFilled(it.planFilled, listOf(today), today)) }
        if (blocks.isEmpty()) return plan
        val path = store.dailyPathFor(today)
        if (io.readOrNull(path) == null) store.ensureDaily(today)
        if (io.readOrNull(path) == null) io.create(path, Plan.write("", blocks))
        else if (!noteEdit.edit(path, Plan::onlyPlanChanged) { tx -> if (Plan.parse(tx).isEmpty()) Plan.write(tx, blocks) else tx }) return plan
        io.clear()
        _notices.trySend("Planned today as ${t.name}")
        return runCatching { Plan.parse(io.readOrNull(path).orEmpty()) }.getOrDefault(blocks)
    }

    /** Sets the day templates. Only their own section of the settings note changes; anything else would be refused. */
    suspend fun saveTemplates(templates: List<DayTemplates.Template>) = work {
        require(linked) { "Link your vault to keep day templates." }
        if (io.readOrNull(TimeShared.SHARED_PATH) == null) {
            if (templates.isEmpty()) return@work
            io.create(TimeShared.SHARED_PATH, DayTemplates.write(TimeShared.newSharedFile(store.shared), templates))
        } else noteEdit.edit(TimeShared.SHARED_PATH, DayTemplates::onlyTemplatesChanged) { t -> DayTemplates.write(t, templates) }
        io.clear()
        io.readOrNull(TimeShared.SHARED_PATH)?.let { t -> sharedRead(t) }
    }

    /** Saves the day's rating and how the plan went into the note's properties (Hours' saveDayRating). */
    suspend fun saveRating(date: String, rating: Int, improve: List<String>, planKept: Int?, critical: Int?) = work {
        require(linked) { "Link your vault to rate the day." }
        val path = store.ensureDaily(date) ?: throw IllegalArgumentException("Turn on Make the daily note in Storage, or make the day's note first.")
        val keys = setOf(DayNote.RATING, DayNote.PLAN_KEPT, DayNote.CRITICAL, DayNote.IMPROVE)
        noteEdit.edit(path, { a, b -> DayNote.onlyKeysChanged(a, b, keys) }) { t -> DayNote.writeRating(t, rating, improve, planKept, critical) }
        io.clear()
        tasksAlong(date)
        RateNudge.cancel(app)
        refreshNow()
    }

    /** Saves only a day's "improve" lines, so what you type is kept with or without a rating. */
    suspend fun saveImprove(date: String, improve: List<String>) = work {
        require(linked) { "Link your vault to save this." }
        val path = store.ensureDaily(date) ?: throw IllegalArgumentException("Turn on Make the daily note in Storage, or make the day's note first.")
        noteEdit.edit(path, { a, b -> DayNote.onlyKeysChanged(a, b, setOf(DayNote.IMPROVE)) }) { t -> DayNote.writeImprove(t, improve) }
        io.clear()
        refreshNow()
    }

    /** Puts a day's rating keys back as they were before a save (Undo). */
    suspend fun restoreRating(date: String, before: String) = work {
        val path = store.dailyPathFor(date)
        val keys = setOf(DayNote.RATING, DayNote.PLAN_KEPT, DayNote.CRITICAL, DayNote.IMPROVE)
        noteEdit.edit(path, { a, b -> DayNote.onlyKeysChanged(a, b, keys) }) { t -> DayNote.copyKeys(before, t, keys) }
        io.clear()
        refreshNow()
    }

    /** The day's note as it is now, for Undo of a rating. */
    suspend fun noteText(date: String): String? = work { if (!linked) null else io.readOrNull(store.dailyPathFor(date)) }

    /** Adds [by] (1 or -1) to a count in today's daily note (Hours' addCount). */
    suspend fun addCount(key: String, by: Int) = work {
        require(linked) { "Link your vault to count." }
        val date = todayDate()
        val path = store.ensureDaily(date) ?: throw IllegalArgumentException("Turn on Make the daily note in Storage, or make today's note first.")
        noteEdit.edit(path, { a, b -> DayNote.onlyKeysChanged(a, b, setOf(key)) }) { t -> DayNote.addCount(t, key, by) }
        io.clear()
        tasksAlong(date)
        refreshNow()
    }

    // ------------------------------------------------------------ The pyramid: daily tasks, aims, the one thing

    /** How the vault writes tasks, from the Tasks plugin's settings (read at each [load]). */
    @Volatile private var taskFormat = TaskFormat.EMOJI
    /** Yesterday's one thing and Try next, read once a day: (today, one thing, first improve line). */
    @Volatile private var yesterdayRead: Triple<String, OneThing, String>? = null

    private fun sharedNow(): TimeSettings = if (linked) store.shared else phoneShared

    private fun isOff(d: LocalDate): Boolean = sharedNow().isDayOff(d)

    /**
     * Tasks with `⏱` that tracked time must not tick on [date]: unticked by hand, or ticked by it once already
     * ([Pyramid.held], kept on the phone so a restart never ticks again what you unticked).
     */
    private fun unticked(date: String): Set<String> = Pyramid.held(app.phone.value.autoHeld, date)

    /** Today's tasks as [noteText] has them. */
    private fun tasksIn(date: String, noteText: String?, tasks: List<DailyTask>, day: Day?): List<Pyramid.TodayTask> {
        val d = TimeDates.parseYmd(date) ?: return emptyList()
        val marks = noteText?.let { runCatching { TaskBlock.read(it, tasks, taskFormat) }.getOrNull() }.orEmpty()
        return Pyramid.today(tasks, d, ::isOff, marks, { p -> day?.rolled?.get(TimePaths.keyOf(p)) ?: 0 }, unticked(date))
    }

    /** The pyramid's part of the state for [today], from what refreshNow just read. Returns the change to apply. */
    private fun pyramidNow(today: String, note: String?, day: Day?, plan: List<Plan.Item>, counts: List<DayNote.Count>, recents: Boolean): (TrackState) -> TrackState {
        val text = if (linked) app.phone.value.cachedShared else ""
        val tasks = runCatching { DailyTasks.parse(text) }.getOrDefault(emptyList())
        val aims = runCatching { Aims.parse(text) }.getOrDefault(emptyList())
        val funnels = runCatching { Funnel.readSteps(text) }.getOrDefault(emptyMap())
        val list = tasksIn(today, note, tasks, day)
        val one = note?.let { runCatching { OneThings.read(it) }.getOrNull() } ?: OneThing()
        val auto = runCatching { Pyramid.autoDone(one, list, plan, day, counts) }.getOrNull()
        val funnelToday = funnels.mapValues { (k, steps) -> runCatching { Funnel.values(note.orEmpty(), k, steps) }.getOrDefault(steps.map { 0 }) }
        var y = yesterdayRead
        if (linked && (y == null || y.first != today || recents)) {
            val yNote = runCatching { io.readOrNull(store.dailyPathFor(TimeDates.addDays(today, -1))) }.getOrNull()
            y = Triple(today, yNote?.let { runCatching { OneThings.read(it) }.getOrNull() } ?: OneThing(), Pyramid.tryNext(yNote))
            yesterdayRead = y
        }
        return { st ->
            st.copy(
                tasks = tasks, aims = aims, todayTasks = list, oneThing = one, oneThingAuto = auto,
                yesterdayThing = y?.second ?: OneThing(), tryNext = y?.third.orEmpty(),
                funnels = funnels, funnelToday = funnelToday,
            )
        }
    }

    private fun needVault() = require(linked) { "Link your vault to keep daily tasks and aims." }

    private fun dailyOrThrow(date: String): String =
        store.ensureDaily(date) ?: throw IllegalArgumentException("Turn on Make the daily note in Storage, or make the day's note first.")

    /**
     * Ticks, skips (Not today) or unticks a daily task on [date]: its line in the obsi-tasks block, or your own matching
     * Tasks line elsewhere in the note (box and date only). The first tick makes the block. A tap is a reason to write,
     * so the day's note is made when it is missing (if the setting allows).
     */
    suspend fun tickTask(name: String, op: TaskOp, date: String = todayDate()) = work {
        needVault()
        val tasks = _state.value.tasks
        val task = DailyTasks.find(tasks, name) ?: return@work
        val d = TimeDates.parseYmd(date) ?: return@work
        val due = DailyTasks.dueOn(tasks, d, ::isOff)
        val k = DailyTasks.key(task.name)
        // An untick of a task done by tracked time stays unticked today.
        if (task.minutes > 0 && op == TaskOp.Untick) app.phone.update { it.copy(autoHeld = Pyramid.hold(it.autoHeld, date, listOf(k))) }
        val path = dailyOrThrow(date)
        noteEdit.edit(path, TaskBlock::onlyTaskLinesChanged) { t -> TaskBlock.apply(t, task, op, d, taskFormat, due) }
        io.clear()
        refreshNow()
    }

    /**
     * Writes today's tasks into [date]'s note because the note is being written anyway (a plan, a rating, a count,
     * time in a daily note): an open line for each task due, ticked for those done by tracked time. Never makes a
     * note, never fails the write it follows.
     */
    private fun tasksAlong(date: String) {
        if (!linked || date != todayDate()) return
        runCatching {
            val tasks = _state.value.tasks
            if (tasks.isEmpty()) return
            val path = store.dailyPathFor(date)
            if (io.readOrNull(path) == null) return
            val d = TimeDates.parseYmd(date) ?: return
            val day = _state.value.today?.takeIf { it.date == date }
            var ticked: List<String> = emptyList()
            noteEdit.edit(path, TaskBlock::onlyTaskLinesChanged) { t ->
                val list = tasksIn(date, t, tasks, day)
                ticked = list.filter { it.auto }.map { it.key }
                Pyramid.writeAlong(t, list, d, taskFormat)
            }
            io.clear()
            // Ticked by tracked time once: if it is open later, you unticked it, so it is never ticked again today.
            if (ticked.isNotEmpty()) app.phone.update { it.copy(autoHeld = Pyramid.hold(it.autoHeld, date, ticked)) }
        }
    }

    /** Changes the settings note through [fn] when [guard] agrees, then reads it again. */
    private suspend fun editPyramid(guard: (String, String) -> Boolean, fn: (String) -> String) {
        needVault()
        if (io.readOrNull(TimeShared.SHARED_PATH) == null) io.create(TimeShared.SHARED_PATH, fn(TimeShared.newSharedFile(store.shared)))
        else noteEdit.edit(TimeShared.SHARED_PATH, guard, fn)
        io.clear()
        store.loadShared()
        afterShared()
    }

    /** Adds or changes a daily task ([oldName] is its name before, for a rename that keeps older notes counting). */
    suspend fun saveTask(task: DailyTask, oldName: String = task.name) = work {
        editPyramid(Pyramid::onlyTasksChanged) { t -> DailyTasks.setTask(t, task, oldName) }
    }

    suspend fun removeTask(name: String) = work { editPyramid(Pyramid::onlyTasksChanged) { t -> DailyTasks.removeTask(t, name) } }

    /** The whole list in a new order (a drag). */
    suspend fun saveTasks(list: List<DailyTask>) = work { editPyramid(Pyramid::onlyTasksChanged) { t -> DailyTasks.write(t, list) } }

    suspend fun saveAim(aim: Aim, oldName: String = aim.name) = work {
        editPyramid(Pyramid::onlyAimsChanged) { t -> Aims.setAim(t, aim, oldName) }
    }

    suspend fun removeAim(name: String) = work { editPyramid(Pyramid::onlyAimsChanged) { t -> Aims.removeAim(t, name) } }

    /** Moves [path] under the aim called [to] (null: under none), out of any other aim. */
    suspend fun movePathToAim(path: String, to: String?) = work {
        val before = _state.value.aims
        val after = Pyramid.movePath(before, path, to)
        val changed = Pyramid.changed(before, after)
        if (changed.isEmpty()) return@work
        editPyramid(Pyramid::onlyAimsChanged) { t -> changed.fold(t) { acc, a -> Aims.setAim(acc, a) } }
    }

    /** Ticks or unticks step [index] of an aim: one line, as in a daily note. */
    suspend fun tickStep(aim: String, index: Int, done: Boolean) = work {
        val op = if (done) TaskOp.Tick else TaskOp.Untick
        editPyramid(Pyramid::onlyAimsChanged) { t -> Aims.editStep(t, aim, index, op, LocalDate.parse(todayDate()), taskFormat) }
    }

    /** Daily tasks and aims follow a renamed path (tasks by their `**Path**`, aims by their Paths line). */
    private fun carryPyramid(from: String, to: String) {
        if (!linked || from.isEmpty() || to.isEmpty()) return
        val text = io.readOrNull(TimeShared.SHARED_PATH) ?: return
        fun moved(p: String) = if (p.isNotEmpty() && TimePaths.isUnder(p, from)) to + TimePaths.cleanPath(p).substring(TimePaths.cleanPath(from).length) else p
        val tasks = DailyTasks.parse(text)
        val nextTasks = tasks.map { it.copy(path = moved(it.path)) }
        if (nextTasks != tasks) runCatching { noteEdit.edit(TimeShared.SHARED_PATH, Pyramid::onlyTasksChanged) { t -> DailyTasks.write(t, nextTasks) } }
        val aims = Aims.parse(io.readOrNull(TimeShared.SHARED_PATH) ?: return)
        val nextAims = aims.map { a -> a.copy(paths = a.paths.map(::moved).distinctBy { TimePaths.keyOf(it) }) }
        val changed = Pyramid.changed(aims, nextAims)
        if (changed.isNotEmpty()) runCatching { noteEdit.edit(TimeShared.SHARED_PATH, Pyramid::onlyAimsChanged) { t -> changed.fold(t) { acc, a -> Aims.setAim(acc, a) } } }
        io.clear()
    }

    /** [date]'s one thing, read from its note (empty when none). */
    suspend fun readOneThing(date: String): OneThing = work {
        if (!linked) OneThing() else io.readOrNull(store.dailyPathFor(date))?.let { OneThings.read(it) } ?: OneThing()
    }

    /**
     * Sets [date]'s one thing (and how it went, what was in the way, whether Try next was kept) in its note's front
     * matter. Setting one makes the note when it is missing; clearing never does.
     */
    suspend fun setOneThing(date: String, o: OneThing) = work {
        needVault()
        val empty = !o.isSet && o.path.isBlank() && o.done == null && o.inTheWay.isBlank() && o.tried == null
        val path = if (empty) store.dailyPathFor(date).takeIf { io.readOrNull(it) != null } ?: return@work else dailyOrThrow(date)
        val keys = OneThings.KEYS.toSet()
        noteEdit.edit(path, { a, b -> DayNote.onlyKeysChanged(a, b, keys) }) { t -> OneThings.write(t, o) }
        io.clear()
        if (o.isSet && date != todayDate()) app.phone.update { it.copy(oneThingFor = date) }
        tasksAlong(date)
        if (date == TimeDates.addDays(todayDate(), -1)) yesterdayRead = null
        refreshNow()
    }

    /** +[by] on one funnel step of [path] in today's note (Dials, Pitches…). */
    suspend fun addStep(path: String, step: String, by: Int = 1) = work {
        needVault()
        val date = todayDate()
        val note = dailyOrThrow(date)
        val key = Funnel.stepKey(path, step)
        noteEdit.edit(note, { a, b -> DayNote.onlyKeysChanged(a, b, setOf(key)) }) { t -> Funnel.add(t, path, step, by) }
        io.clear()
        tasksAlong(date)
        refreshNow()
    }

    /** Sets a path's funnel steps (the path table's Counts column; empty takes them away). */
    fun setSteps(path: String, steps: List<String>) = launch {
        needVault()
        editSettings { st ->
            if (st.rowMap()[TimePaths.keyOf(path)] == null) st.saveRow(PathRow.empty(TimePaths.cleanPath(path)))
            st.editShared { l -> Funnel.setSteps(l, path, steps) }
        }
        afterShared()
    }

    /** Yes on a learned offer of the pyramid: a daily task, or the floor as the path's weekly minimum. */
    suspend fun acceptPyramidOffer(o: SetupOffer) {
        when (o.kind) {
            PyramidOffers.DAILY_TASK -> saveTask(PyramidOffers.taskFor(o))
            PyramidOffers.FLOOR -> work {
                val row = store.row(o.path)
                editSettings { it.saveRow(row.copy(path = TimePaths.cleanPath(o.path), goal = o.target)) }
                afterShared()
            }
        }
    }

    /** Undo of [acceptPyramidOffer]. */
    suspend fun undoPyramidOffer(o: SetupOffer) {
        when (o.kind) {
            PyramidOffers.DAILY_TASK -> removeTask(PyramidOffers.taskFor(o).name)
            PyramidOffers.FLOOR -> work {
                val row = store.row(o.path)
                editSettings { it.saveRow(row.copy(path = TimePaths.cleanPath(o.path), goal = "")) }
                afterShared()
            }
        }
    }

    /** What comes after [path] now: the plan first, then goals, then what usually follows it. The cards' actions. */
    private fun nextAfter(path: String): List<String> {
        val n = store.nowPoint()
        val learned = NextPaths.rank(learning(recentDays), n.date, n.minute, store.rowMap(), limit = 4, exclude = listOf(path), after = path)
        val s = _state.value
        return suggestions(s.plan, DayStart.point(n).minute, s.today, path, s.counts, learned, limit = 4, usual = false)
    }

    /**
     * What the widgets put first, as Widget suggestions says ([WidgetPicks]), ranked for the minute it is now from
     * memory only (the last two weeks as last read, with today as it is now): never a file read, so each redraw is
     * cheap. Learn from me keeps the one order ([suggestions]): a block planned now, open goals and the usual task
     * lead, then what you usually start at this time and day, and after what runs or what you just stopped.
     * My pinned paths: nothing. Fresh start's "learn from" holds for both others.
     */
    fun widgetPicks(nowMs: Long = System.currentTimeMillis()): List<String> {
        val s = _state.value
        val p = app.phone.value
        val mode = WidgetPicks.of(p.widgetPicks)
        if (mode == WidgetPicks.PINNED) return emptyList()
        return runCatching {
            val run = s.running?.shown
            val days = learning(WidgetPicks.withToday(recentDays, s.today))
            if (mode == WidgetPicks.RECENT) return@runCatching WidgetPicks.lastUsed(days, run, s.rows)
            val n = store.nowPoint()
            val learned = WidgetPicks.learned(days, n.date, n.minute, s.rows, run, WidgetPicks.after(run, p.lastStop, nowMs))
            suggestions(s.plan, DayStart.point(n).minute, s.today, run, s.counts, learned, recents = s.recents)
        }.getOrDefault(s.next)
    }

    @Volatile private var learnedNext: List<String> = emptyList()
    @Volatile private var learnedGuesses: Map<Int, Guess> = emptyMap()

    /** [Suggest.rank] with today's goals and usual task filled in. Never throws: habit alone is the fallback. */
    private fun suggestions(plan: List<Plan.Item>, minute: Int, day: Day?, running: String?, counts: List<DayNote.Count>, learned: List<String>, limit: Int = 6, usual: Boolean = true, recents: List<String> = emptyList()): List<String> =
        runCatching {
            val rows = store.rowMap()
            val goals = Suggest.goalPaths(GoalNow.all(rows, day, null, counts))
            val usualNow = if (!usual || !app.phone.value.usual || day == null) emptyList()
            else listOfNotNull(runCatching { SmartPick.usualNow(usualSlots(day.date), minute, day, running) }.getOrNull())
            // Off-the-clock paths (Sleep) only near their own time: never the top chip at noon.
            val slots = day?.let { runCatching { usualSlots(it.date) }.getOrNull() }.orEmpty()
            val awake = store.shared.awake
            Suggest.rank(plan, minute, day, running, goals, usualNow, OffClock.offered(learned, minute, slots, awake), limit, recents = OffClock.offered(recents, minute, slots, awake))
        }.getOrDefault(learned)

    /** Reads again from the vault: on app open and resume, and from a widget or alarm. */
    fun refresh(recents: Boolean = false) = launch { clearCache(); if (recents) stale = true; refreshNow(recents) }

    @Volatile private var readMs = 0L

    /**
     * Another Obsi app asked what runs: read the vault again when the last read is older than [maxAgeMs], so a timer
     * started or stopped on another device (and synced in) shows up without opening ObsiTime. The broadcast from
     * [publish] brings the answer to the app that asked.
     */
    fun refreshIfOld(maxAgeMs: Long = 20_000L) {
        if (!_state.value.loaded) return
        val t = System.currentTimeMillis()
        if (t - readMs < maxAgeMs) return
        readMs = t
        refresh()
    }

    suspend fun refreshSync(recents: Boolean = false) = work { clearCache(); if (recents) stale = true; refreshNow(recents) }

    /** The file times seen at the last [refreshIfChanged], with the date, so a new day reads again too. */
    @Volatile private var seenStamp: String? = null

    /**
     * Reads again when a file the screens show changed since the last look: today's and yesterday's time files, the
     * shared settings note (Hours writes it) and Waiting. Costs a few file-time lookups when nothing changed, so it
     * runs every few seconds while the app is on screen and after each sync (core's SyncTriggers). True when it read.
     */
    suspend fun refreshIfChanged(): Boolean {
        if (!_state.value.loaded) return false
        val (stamp, newest) = withContext(Dispatchers.IO) { runCatching { fileStamp() }.getOrNull() } ?: return false
        val seen = seenStamp
        if (stamp == seen) return false
        seenStamp = stamp
        // The first look since the app started (often in the background, from an unlock): read only when a file
        // changed after the last read.
        if (seen == null && newest <= readMs) return false
        refreshSync(recents = true)
        return true
    }

    /** The files' times with the date, and the newest time. */
    private fun fileStamp(): Pair<String, Long> {
        if (!linked) return "phone" to 0L // entries kept on the phone: nothing syncs in
        val s = vaultStore
        val today = s.nowPoint().date
        val paths = listOf(
            s.sourceFor(today).path, s.sourceFor(TimeDates.addDays(today, -1)).path, TimeShared.SHARED_PATH, TimeStore.WAITING_PATH,
        ).distinct()
        val times = paths.map { io.mtime(it) }
        return today + ":" + times.joinToString(",") to (times.maxOrNull() ?: 0L)
    }

    /**
     * The daily notes folder of the linked vault and how many daily notes are in it, read fresh from Obsidian's
     * settings (for the first run: "Found your daily notes in Daily"). Null with no vault or when it cannot read.
     */
    suspend fun dailyNotesFound(): Pair<String, Int>? = work {
        if (!linked) return@work null
        runCatching {
            io.clear()
            val d = DailyNote.dailyConfig(
                DailyFiles(io.readOrNull(DailyNote.DAILY_NOTES_JSON), io.readOrNull(DailyNote.PERIODIC_NOTES_JSON), io.readOrNull(DailyNote.COMMUNITY_PLUGINS_JSON)),
            )
            val s = store.shared
            val c = DailyConfig(s.dailyFolder.ifEmpty { d.folder }, s.dailyFormat.ifEmpty { d.format }.ifEmpty { "YYYY-MM-DD" }, s.dailyTemplate.ifEmpty { d.template }, d.source)
            c.folder to io.list(c.folder).count { DailyNote.dateOfDaily(it, c, PlainFormatter) != null }
        }.getOrNull()
    }

    /** The days from..to, for Log and Review. */
    suspend fun days(from: String, to: String): List<Day> =
        cachedDays(from, to) ?: work {
            cachedDays(from, to) ?: run {
                val start = DayStart.current
                if (start == 0) counted(store.days(from, to)).also { keep(it) }
                else {
                    val (a, b) = calSpan(from, to)
                    val cal = counted(store.days(a, b)).also { keep(it) }
                    counted(DayStart.days(cal, from, to, start, store.nowPoint()))
                }
            }
        }

    /** The days read fresh from the store (today refreshed first), never from the cache: for planning writes. */
    suspend fun freshDays(from: String, to: String): List<Day> = work {
        refreshNow()
        counted(store.days(from, to)).also { keep(it) }
    }

    /** A wall-clock minute of [date] as a real moment, right on the two daylight-saving days too ([WallClock]). */
    fun msOf(date: String, minute: Int): Long = WallClock.msOf(date, minute, zone)

    /** What runs now, for the other Obsi apps. */
    fun now(): TimeNow? = _state.value.running?.let { r ->
        TimeNow(r.shown, TimePaths.colourOf(r.shown, _state.value.rows), _state.value.runningStartMs)
    }

    // ------------------------------------------------------------ Telling every surface

    /** Notification, widgets, tile, launcher shortcuts and the other Obsi apps, all from the state now. */
    private fun publish() {
        val s = _state.value
        val p = app.phone.value
        val run = s.running
        if (run != null && run.id != p.dismissedId) {
            // Today's minutes before this entry: they do not change while it runs, so the text never goes stale.
            val earlier = s.today?.let { d -> (d.total - OffClock.counted(d.entries.filter { it.running }).sumOf { it.min }).coerceAtLeast(0) } ?: 0
            // The two likeliest next paths go on the card as Start buttons, so a switch needs no unlock or search.
            val learned = runCatching { nextAfter(run.shown) }.getOrDefault(emptyList()).ifEmpty { s.next }
            val planned = Plan.after(s.plan, nowMinute(), run.shown)?.path
            val next = (listOfNotNull(planned) + learned).distinctBy { TimePaths.keyOf(it) }
            // The goal of what runs, in words that stay true while it runs ("1h goal at 10:35").
            val goal = runCatching { GoalNow.runningLine(run, s.rows, s.today, weekSoFar(), s.runningStartMs) }.getOrNull()
            // Alongside paths running with it go on the same line: "Podcast alongside".
            val along = s.alongside.joinToString(", ") { TimePaths.leafOf(it.path).ifEmpty { it.path } }.ifEmpty { null }?.let { "$it alongside" }
            val planLine = listOfNotNull(runCatching { PlanNotice.runningLine(s.plan, nowMinute(), run.shown) }.getOrNull(), along)
                .joinToString(" · ").ifBlank { null }
            // The pyramid on the card: the one thing when it runs, Done: for its daily task, +1 for its funnel steps.
            val one = s.oneThing
            val onePath = Pyramid.oneThingPath(one, s.todayTasks)
            val oneLine = if (one.isSet && one.done == null && s.oneThingAuto == null && onePath.isNotBlank() && TimePaths.isUnder(run.shown, onePath))
                RunningNotice.oneThingLine(s.today?.entries.orEmpty().filter { !it.running && TimePaths.isUnder(it.shown, onePath) }.sumOf { it.min }) else null
            val taskDone = Pyramid.forRunning(s.todayTasks, run.shown)?.task?.name
            val funnel = s.funnels.entries.filter { (k, _) -> TimePaths.isUnder(run.shown, k) }.maxByOrNull { it.key.length }
            val funnelPath = funnel?.key?.let { k -> TimePaths.ancestors(run.shown).firstOrNull { TimePaths.keyOf(it) == k } ?: k }.orEmpty()
            RunningNotice.post(
                app, app.targets, run, s.runningStartMs, earlier, s.recents, p.privateLock, p.liveUpdate, next, full = p.lockFull, goal = goal, plan = planLine,
                breakLine = runCatching { breakLine() }.getOrNull(), oneThing = oneLine, taskDone = taskDone, steps = funnel?.value.orEmpty(), stepsPath = funnelPath,
            )
        } else TimeNotifications.cancelRunning(app)
        runCatching { armBreak() }
        Widgets.readAt = System.currentTimeMillis()
        Widgets.refreshAll(app)
        TimeTile.ask(app)
        Shortcuts.update(app, s.next.ifEmpty { s.recents }, s.rows)
        TimeShare.tell(app, now())
        RunAlarms.follow(
            app, run?.id, s.runningStartMs, run?.let { usualFor(it.shown) },
            // The same lateness goalUp allows: a goal just passed keeps its alarm (same key, so no re-arm, no second ping).
            run?.let { GoalPing.next(it, s.rows, s.today, s.runningStartMs, System.currentTimeMillis(), lateMs = 90 * 60_000L) },
            offClock = run?.let { OffClock.current.isOff(it) } == true,
        )
        // Something new started (here, on the widget or the desktop): a usual-time card has had its answer.
        if (run != null && run.id != lastRunId) UsualNudge.cancel(app)
        lastRunId = run?.id.orEmpty()
        runCatching { armUsual() }
    }

    @Volatile private var lastRunId = ""

    // ------------------------------------------------------------ Break reminders

    private fun alongside(path: String, rows: Map<String, PathRow>): Boolean = rows[TimePaths.keyOf(path)]?.alongside == true

    /**
     * When the stretch that runs now began (ms), from today and yesterday as kept in memory (never a read), or null
     * when nothing runs or what runs is off the clock or a break ([BreakNudge.stretchStart]).
     */
    private fun breakStretch(nowMs: Long = System.currentTimeMillis()): Long? {
        val s = _state.value
        val today = s.today ?: return null
        val days = listOfNotNull(cache[TimeDates.addDays(today.date, -1)], today)
        val spans = days.flatMap { d ->
            d.entries.map { e ->
                BreakNudge.Span(msOf(d.date, e.start), if (e.running) nowMs else msOf(d.date, e.until), e.shown, OffClock.current.isOff(e), alongside(e.shown, s.rows))
            }
        }
        return BreakNudge.stretchStart(spans, nowMs)
    }

    /** The break line for the running card, while it is showing for the stretch that still runs. */
    private fun breakLine(): String? {
        val p = app.phone.value
        if (!p.breakShowing || p.breakText.isBlank()) return null
        val from = breakStretch() ?: return null
        return p.breakText.takeIf { from == p.breakShownFor }
    }

    /** The break alarm for the stretch that runs (or Snooze 15's end), or none. After every change. */
    private fun armBreak() {
        val s = _state.value
        val p = app.phone.value
        val after = s.shared.breakAfterMinutes()
        val from = if (s.running == null || after == null) null else breakStretch()
        // A new stretch (or none): the line and the snooze belonged to the old one.
        if ((p.breakShowing || p.breakSnooze > 0L) && from != p.breakShownFor) app.phone.update { it.copy(breakShowing = false, breakSnooze = 0L) }
        val q = app.phone.value
        val due = BreakNudge.dueAt(from, after)
        val at = when {
            due == null -> null
            q.breakShownFor == from && q.breakSnooze > 0L -> q.breakSnooze
            q.breakShownFor == from -> null
            else -> due
        }
        BreakNotice.arm(app, at)
    }

    /** The break alarm: "2h without a break" goes on the running card, when nothing stands in the way. */
    suspend fun breakCheck() {
        if (!_state.value.loaded) runCatching { load() }
        work {
            clearCache()
            refreshNow()
            val s = _state.value
            val run = s.running ?: return@work
            val p = app.phone.value
            val now = System.currentTimeMillis()
            val from = breakStretch(now)
            val np = store.nowPoint()
            val why = BreakNudge.block(
                s.shared.breakAfterMinutes(), from, now, awake = s.shared.isAwakeAt(np.date, np.minute), dnd = DndPass.hidesNudge(app),
                critical = PlanBells.inCritical(s.plan, DayStart.point(np).minute), shownFor = p.breakShownFor, snooze = p.breakSnooze,
            )
            if (why == null && from != null) {
                val long = BreakNudge.long(((now - from) / 60_000L).toInt())
                val w = Notices.say(app, NoticeWords.BREAK, mapOf("long" to long, "task" to NoticeWords.name(run.shown)), Phrase("$long without a break"))
                app.phone.update { it.copy(breakShownFor = from, breakSnooze = 0L, breakShowing = true, breakText = w.title) }
                publish()
                // The running card is quiet by design; the line gets the phone's task-change buzz, when that is on.
                if (Buzz.clean(p.buzz) != Buzz.OFF) Buzzer.play(app, Buzz.Event.BLOCK, p.buzz)
            } else if (BreakNudge.retries(why)) BreakNotice.arm(app, now + BreakNudge.RETRY_MIN * 60_000L)
        }
    }

    /** Break 10 min: starts your Break path (with a ping when the 10 minutes are up), or pauses when there is none. */
    suspend fun takeBreak() {
        app.phone.update { it.copy(breakShowing = false, breakSnooze = 0L) }
        val path = BreakNudge.breakPath(_state.value.known)
        if (path == null) { stopNow(); return }
        startNow(path)
        _state.value.running?.takeIf { TimePaths.keyOf(it.shown) == TimePaths.keyOf(path) }?.let { r ->
            RunAlarms.focus(app, r.id, BreakNudge.BREAK_MIN)
            app.phone.update { it.copy(focusId = r.id, focusMinutes = BreakNudge.BREAK_MIN) }
        }
    }

    /** Snooze 15: the line goes, and comes back once in 15 minutes if the stretch still runs. */
    fun snoozeBreak() {
        app.phone.update { it.copy(breakShowing = false, breakSnooze = System.currentTimeMillis() + BreakNudge.SNOOZE_MIN * 60_000L) }
        refresh()
    }

    // ------------------------------------------------------------ Usual times

    @Volatile private var usualMemo: Pair<String, List<UsualSlot>>? = null

    /** The usual times of [date], learned from the six weeks before it as kept in memory (never a read). */
    fun usualSlots(date: String): List<UsualSlot> {
        val p = app.phone.value
        val rows = _state.value.rows
        val key = "$date|${_history.value.version}|${p.usualOff}|${rows.hashCode()}|${store.shared.learnFrom}"
        usualMemo?.takeIf { it.first == key }?.let { return it.second }
        val days = learning((1..UsualTimes.WEEKS * 7).mapNotNull { cache[TimeDates.addDays(date, -it)] })
        val off = p.usualOff.map { TimePaths.keyOf(it) }.toSet()
        return UsualTimes.learn(days, date, rows, off).also { usualMemo = key to it }
    }

    private fun askedToday(date: String): Set<String> =
        app.phone.value.usualAsked.filter { it.startsWith("$date|") }.map { it.substringAfter('|') }.toSet()

    /** The alarm for the next usual time today (or none), after every change. */
    private fun armUsual() {
        val plan = Plan.slots(_state.value.plan)
        if (!app.phone.value.usual && plan.isEmpty()) { UsualNudge.disarm(app); return }
        val now = DayStart.point(store.nowPoint())
        val slots = plan + if (app.phone.value.usual) usualSlots(now.date) else emptyList()
        val asked = askedToday(now.date)
        UsualNudge.arm(app, now.date, slots, now.minute, asked, usualRetry(now.date, now.minute, slots, asked))
    }

    /**
     * A usual time due now but held back (what runs has not run half an hour, or Do Not Disturb, or outside awake
     * hours): the minute to look again, within the slot's window, so it is not lost until the next usual time.
     * Days off and Quiet today last all day, so they never retry. From memory only.
     */
    private fun usualRetry(date: String, minute: Int, slots: List<UsualSlot>, asked: Set<String>): Int? {
        val s = _state.value
        if (s.shared.isDayOff(date) || app.phone.value.quietDate == date) return null
        val run = s.running
        val pending = UsualTimes.due(slots, minute, s.today, run?.shown, asked) ?: return null
        val settled = run == null || System.currentTimeMillis() - s.runningStartMs >= 30 * 60_000L
        val settleAt = if (settled) null else WallClock.pointOf(s.runningStartMs + 30 * 60_000L, zone).let { (d, m) -> if (d == date) m else minute + 1 }
        return UsualTimes.retryAt(pending, minute, settleAt)
    }

    /**
     * The usual-time alarm: offers the usual task when it is due and nothing stands in the way. While something
     * else runs it asks only once that has run half an hour, so it never interrupts what you just started.
     */
    suspend fun usualCheck(): Boolean {
        if (!app.phone.value.usual && _state.value.plan.isEmpty()) { UsualNudge.disarm(app); return false }
        if (!_state.value.loaded) runCatching { load() }
        return work {
            clearCache()
            refreshNow()
            val p = app.phone.value
            val s = _state.value
            val cal = store.nowPoint()
            val now = DayStart.point(cal)
            // Six weeks before today, read once when a cold start has not warmed them yet.
            val from = TimeDates.addDays(now.date, -UsualTimes.WEEKS * 7)
            val to = TimeDates.addDays(now.date, -1)
            if (cachedDays(from, to) == null) runCatching { keep(counted(store.days(from, to))) }
            usualMemo = null
            // The plan comes first and works even with Suggest the usual task off; learned times only with it on.
            val planSlots = Plan.slots(s.plan)
            val slots = planSlots + if (p.usual) usualSlots(now.date) else emptyList()
            val asked = askedToday(now.date)
            val run = s.running
            val blocked = s.shared.isDayOff(now.date) || !s.shared.isAwakeAt(cal.date, cal.minute) ||
                p.quietDate == now.date || DndPass.hidesNudge(app) ||
                // The wake alarm is ringing for this block: it says it already.
                WakeRingService.ringing.value != null
            val settled = run == null || System.currentTimeMillis() - s.runningStartMs >= 30 * 60_000L
            // A planned block is offered even while something runs: switching on time is the point of a plan.
            val slot = if (blocked) null else UsualTimes.due(planSlots, now.minute, s.today, run?.shown, asked)
                ?: if (!settled) null else UsualTimes.due(slots.filterNot { Plan.isPlanned(it) }, now.minute, s.today, run?.shown, asked)
            if (slot != null) {
                val runMinutes = if (run == null) 0 else ((System.currentTimeMillis() - s.runningStartMs) / 60_000L).toInt()
                UsualNudge.post(app, slot, now.date, switching = run != null, private = p.privateLock, running = run?.shown, runMinutes = runMinutes)
                val mark = now.date + "|" + UsualTimes.askKey(slot)
                app.phone.update { q -> q.copy(usualAsked = q.usualAsked.filter { it.startsWith(now.date + "|") } + mark) }
            }
            val askedNow = asked + listOfNotNull(slot?.let { UsualTimes.askKey(it) })
            UsualNudge.arm(app, now.date, slots, now.minute, askedNow, usualRetry(now.date, now.minute, slots, askedNow))
            slot != null
        }
    }

    /**
     * How long [path] usually runs, from the last six weeks kept in memory (never a read), so Left running can
     * ask when this path has gone on longer than it ever does. Null with too little history.
     */
    fun usualFor(path: String): UsualLength.Usual? {
        val today = _state.value.today?.date ?: return null
        val days = learning((1..42).mapNotNull { cache[TimeDates.addDays(today, -it)] } + listOfNotNull(_state.value.today))
        return UsualLength.of(days, path)
    }

    /** Days in a row [path]'s daily goal was met, today counted once met, from memory (never a read). 0 with none. */
    fun streakFor(path: String): Int = runCatching {
        val today = _state.value.today ?: return 0
        val (at, g) = GoalNow.goalFor(path, _state.value.rows) ?: return 0
        // The days as you see them (Day starts at), else the calendar days kept.
        val days = (cachedDays(TimeDates.addDays(today.date, -42), TimeDates.addDays(today.date, -1))
            ?: (1..42).mapNotNull { cache[TimeDates.addDays(today.date, -it)] }.reversed()) + today
        Streaks.of(g, at, days, today.date)
    }.getOrDefault(0)

    // ------------------------------------------------------------ Alongside

    /** True when [path] runs alongside ([Alongside]): it starts beside what runs instead of ending it. */
    fun runsAlongside(path: String): Boolean = Alongside.isOn(path, _state.value.rows.ifEmpty { store.rowMap() })

    private fun alongStart(p: String, tap: LocalDateTime) {
        if (Alongside.find(Alongside.runs(app.phone.value.alongRuns), p) != null) return
        val r = Alongside.Run(p, TimeDates.ymd(tap), TimeDates.minuteOf(tap), tap.atZone(zone).toInstant().toEpochMilli())
        app.phone.update { it.copy(alongRuns = it.alongRuns + Alongside.encodeRun(r)) }
        Buzzer.play(app, Buzz.Event.START)
    }

    /**
     * Stops the alongside run of [path] at [at]. Returns what it keeps, or null when it was too short to keep (under
     * Shortest entry to keep, as a normal stop) or did not run.
     */
    suspend fun stopAlongside(path: String, at: LocalDateTime = LocalDateTime.now()): Alongside.Done? = work {
        alongStop(path, at).also { refreshNow() }
    }

    private fun alongStop(path: String, at: LocalDateTime): Alongside.Done? {
        if (Alongside.find(Alongside.runs(app.phone.value.alongRuns), path) == null) return null
        // The run leaves and its entry joins the waiting list in one write: killed in between, nothing is lost.
        var d: Alongside.Done? = null
        val id = TimeLine.newId()
        app.phone.update { p ->
            val (runs, dones, got) = Alongside.stopIn(p.alongRuns, p.alongDone, path, TimeDates.ymd(at), TimeDates.minuteOf(at), MinEntry.of(store.shared), id)
            d = got
            p.copy(alongRuns = runs, alongDone = dones)
        }
        Buzzer.play(app, Buzz.Event.STOP)
        flushAlong()
        return d
    }

    /**
     * Writes the finished alongside runs that no open entry in the log would be cut by; the rest wait. Each leaves
     * the list as soon as it is in; one whose id is already in its note went in before the app was stopped.
     */
    private fun flushAlong() {
        val waiting = app.phone.value.alongDone
        if (waiting.isEmpty()) return
        val run = runCatching { store.running() }.getOrNull()
        for (s in waiting) {
            val d = Alongside.decodeDone(s)
            val written = d == null || (Alongside.writable(d, run?.date, run?.start) && runCatching {
                if (d.id.isEmpty() || find(d.date, d.id) == null) sAdd(d.date, Entry("", d.start, d.end, d.path, null, ""), d.id)
            }.isSuccess)
            if (written) app.phone.update { p -> p.copy(alongDone = p.alongDone - s) }
        }
    }

    /** Today as you see it (Day starts at): with a 04:00 start, 01:30 is still yesterday. */
    fun todayDate(): String = DayStart.point(store.nowPoint()).date

    /** The minute of today as you see it: past 1440 in the small hours with a day start. For the plan. */
    private fun nowMinute(): Int = DayStart.point(store.nowPoint()).minute

    // ------------------------------------------------------------ Changes

    /** Starts [path] (ending what runs), [minutesAgo] minutes back. From the app's own screens. */
    fun start(path: String, minutesAgo: Int = 0) {
        val tap = LocalDateTime.now().minusMinutes(minutesAgo.toLong())
        launch { startNow(path, tap, inApp = true) }
    }

    /**
     * [inApp]: started on the app's own screen, where the after-stop sheet asks about the one it ended, so no notification.
     * Tapping the path that already runs does nothing: it would only split it in two.
     */
    suspend fun startNow(path: String, tap: LocalDateTime = LocalDateTime.now(), inApp: Boolean = false) = work {
        val p = TimePaths.cleanPath(path)
        if (p.isEmpty()) return@work
        // An alongside path runs beside what runs (kept on the phone until it stops): nothing else changes.
        if (runsAlongside(p)) {
            alongStart(p, tap)
            refreshNow()
            return@work
        }
        val run = store.running()
        if (run != null && TimePaths.keyOf(run.shown) == TimePaths.keyOf(p) && java.time.Duration.between(tap, LocalDateTime.now()).abs().toMinutes() < 1) {
            refreshNow()
            return@work
        }
        // One "How was it?" at a time: the card for the last stop has had its chance.
        app.phone.value.lastStop?.let { TimeNotifications.cancelEntry(app, it.date, it.id) }
        TimeNotifications.cancelNudge(app)
        Alarms.cancel(app, TimeActions.ALARM_NUDGE)
        app.phone.update { it.copy(dismissedId = "", gapSince = 0L, nudgeStep = 0, nudgeSnooze = 0L) }
        Ramp.stop()
        val fresh = autoColour(p)
        val started = store.start(p, tap)
        Buzz.eventOf(run != null, true)?.let { Buzzer.play(app, it) }
        started.ended?.let { ended(it, inApp) }
        runCatching { flushAlong() }
        if (fresh && linked) io.readOrNull(TimeShared.SHARED_PATH)?.let { t -> sharedRead(t) }
        refreshNow(recents = true)
    }

    /**
     * A path whose first level was never used and has no colour gets one of its own (the first of the set not
     * taken yet), so every new path is easy to tell apart. Its children take it, lighter. True when one was set.
     */
    private fun autoColour(p: String): Boolean {
        val st = _state.value
        val root = TimePaths.segments(p).firstOrNull() ?: return false
        val rootKey = TimePaths.keyOf(root)
        if (st.known.any { TimePaths.keyOf(TimePaths.segments(it).firstOrNull().orEmpty()) == rootKey }) return false
        if (st.rows.containsKey(rootKey) || TimePaths.colourOf(p, st.rows).isNotEmpty()) return false
        val used = st.rows.values.map { it.colour.lowercase() }.toSet()
        val hex = TimePalette.firstOrNull { it !in used } ?: TimePalette[Math.floorMod(rootKey.hashCode(), TimePalette.size)]
        return runCatching { editSettings { it.saveRow(PathRow.empty(root).copy(colour = hex)) } }.isSuccess
    }

    fun stop() = launch { stopNow() }

    suspend fun stopNow() = work {
        // The notification goes at once; the write follows.
        TimeNotifications.cancelRunning(app)
        val was = store.running()
        // Stop with only alongside paths running (the card's or widget's Stop): they stop.
        if (was == null) Alongside.runs(app.phone.value.alongRuns).forEach { runCatching { alongStop(it.path, LocalDateTime.now()) } }
        val ended = store.stop(LocalDateTime.now())
        runCatching { flushAlong() }
        if (was != null) Buzzer.play(app, Buzz.Event.STOP)
        if (ended != null) ended(ended)
        // Time went into a daily note: the day's tasks go with it.
        if (ended != null && store.shared.storage == StorageMode.DailyNote) tasksAlong(todayDate())
        // Watch the gap: the first nudge in 20 minutes, if nothing starts.
        val now = System.currentTimeMillis()
        app.phone.update { it.copy(gapSince = now, nudgeStep = 0) }
        NotTracking.at(0, app.phone.value.notTrackingAfter)?.let { Alarms.set(app, TimeActions.ALARM_NUDGE, now + it * 60_000L) }
        refreshNow()
    }

    /**
     * After an entry ended: the reflection, if this entry should be asked about, and the widget's rating row.
     * [inApp]: stopped on the app's own screen, where the Stop sheet asks instead of a notification.
     */
    private fun ended(e: DayEntry, inApp: Boolean = false) {
        // Off the clock (sleep): no "How was it?" or note card when it ends.
        val off = OffClock.current.isOff(e)
        val ask = !off && AfterStop.askRating(e.min, e.rating, store.shared)
        val now = System.currentTimeMillis()
        // In the app the questions come one at a time in the after-stop sheet ([asking]), for a Stop and a switch alike.
        if (inApp) {
            app.phone.update { it.copy(lastStop = null) }
            val steps = stepsAfter(e)
            if (steps.isNotEmpty()) askAbout(e, steps)
            return
        }
        app.phone.update { it.copy(lastStop = if (ask) LastStop(e.date, e.id, e.shown, e.min, now) else null) }
        if (ask) {
            TimeNotifications.reflect(app, app.targets, e, app.phone.value.privateLock, nextAfter(e.shown))
            Alarms.set(app, TimeActions.ALARM_WIDGET, now + WidgetState.RATE_MS + 1_000, wake = false)
        } else if (!off && asksDetails(e)) {
            askDetailsCard(e.date, e.id, e.shown, e.min, null)
        } else if (!off && _state.value.askDetails != Details.Mode.OFF && AfterStop.askNote(e.min, e.entry.note, store.shared)) {
            TimeNotifications.askNote(app, app.targets, e.date, e.id, null, app.phone.value.privateLock, nextAfter(e.shown), e.shown)
        }
    }

    /** What the app asks, one step at a time, about an entry that just ended there: the after-stop sheet. */
    data class Ask(val entry: DayEntry, val steps: List<AfterStop.Step>)

    private val _asking = MutableStateFlow<Ask?>(null)

    /** The after-stop sheet's entry and steps, or null. Set by a Stop or a switch in the app; the app shows it. */
    val asking: StateFlow<Ask?> = _asking.asStateFlow()

    /** What a Stop or a switch of [e] asks ([AfterStop.steps]). */
    fun stepsAfter(e: DayEntry): List<AfterStop.Step> =
        AfterStop.steps(e.min, e.rating, e.note, store.shared, OffClock.current.isOff(e), asksDetails(e))

    /** Opens the after-stop sheet on [e] with [steps]. Details asked here are never asked again. */
    fun askAbout(e: DayEntry, steps: List<AfterStop.Step>) {
        if (steps.isEmpty()) return
        if (AfterStop.Step.DETAILS in steps) markAsked(e.date, e.id)
        _asking.value = Ask(e, steps)
    }

    /** The after-stop sheet on [id] closed (or its entry runs again). */
    fun doneAsking(id: String) = _asking.update { if (it?.entry?.id == id) null else it }

    /** The 1×1 widget: stop when this path runs, else start it. */
    fun toggle(path: String) = launch {
        // An alongside path toggles on its own, whatever else runs.
        if (runsAlongside(path)) {
            if (Alongside.find(Alongside.runs(app.phone.value.alongRuns), path) != null) work { alongStop(path, LocalDateTime.now()); refreshNow() }
            else startNow(path)
            return@launch
        }
        when (val a = TimeActions.resolveToggle(path, _state.value.running?.shown)) {
            is TimeActions.Act.Stop -> stopNow()
            is TimeActions.Act.Start -> startNow(a.path)
            else -> {}
        }
    }

    // ------------------------------------------------------------ The app's own screens (1.0)

    /**
     * Stop from the app's screen: the same write as [stopNow], but no reflection notification, because the Stop
     * sheet asks. A run under `min-entry` is dropped by the store (a mis-tap); it comes back as [StopResult.Short]
     * so the screen can offer Keep. [at] stops at an earlier time ("Stop at…").
     */
    suspend fun stopInApp(at: LocalDateTime = LocalDateTime.now()): StopResult = work { stopCore(at, inApp = true) }

    /** Stop at a time from outside the screens (Left running's "Stop at 15:40"): the usual reflection follows. */
    suspend fun stopAtNow(at: LocalDateTime): StopResult = work { stopCore(at, inApp = false) }

    private suspend fun stopCore(at: LocalDateTime, inApp: Boolean): StopResult {
        val run = store.running()
        TimeNotifications.cancelRunning(app)
        val done = store.stop(at)
        runCatching { flushAlong() }
        if (run != null) Buzzer.play(app, Buzz.Event.STOP)
        if (done != null) ended(done, inApp)
        if (done != null && store.shared.storage == StorageMode.DailyNote) tasksAlong(todayDate())
        val now = System.currentTimeMillis()
        app.phone.update { it.copy(gapSince = now, nudgeStep = 0) }
        NotTracking.at(0, app.phone.value.notTrackingAfter)?.let { Alarms.set(app, TimeActions.ALARM_NUDGE, now + it * 60_000L) }
        refreshNow()
        return when {
            done != null -> StopResult.Ended(done)
            run != null -> StopResult.Short(run, ranFor(run, at), MinEntry.of(store.shared))
            else -> StopResult.NotRunning
        }
    }

    /** Keep on the "Under a minute" notice: the run comes back as long as it ran (at least a minute), with its id and note. */
    fun keepShort(run: DayEntry, minutes: Int = 0) = launch {
        sAdd(run.date, run.entry.copy(end = MinEntry.keptEnd(run.start, minutes), device = "", date = "", line = -1), run.id)
        refreshNow()
    }

    /**
     * How long [run] had run at [at], in minutes: what Keep gives back after core's store dropped it. Core's stop
     * drops a run shorter than `min-entry` (Settings › Storage) itself, so the stop comes back empty.
     */
    private fun ranFor(run: DayEntry, at: LocalDateTime): Int =
        (TimeDates.daysBetween(run.date, TimeDates.ymd(at.toLocalDate())) * TimeDates.DAY + at.hour * 60 + at.minute - run.start).coerceAtLeast(0)

    /** True when the Stop sheet should open after a stop in the app ("How was it" is not Never, or it asks for details). */
    fun asksAfterStop(e: DayEntry? = null): Boolean =
        TimeShared.askAfter(_state.value.shared.ask) != Int.MAX_VALUE || (e != null && asksDetails(e))

    // ------------------------------------------------------------ Details (note and tags)

    /** Should [e], just stopped, ask for its note and tags ([Details.askAtStop])? Asked once per entry. */
    fun asksDetails(e: DayEntry): Boolean {
        val st = _state.value
        val key = Details.keyOf(e.date, e.id)
        if (key in app.phone.value.detailsAsked) return false
        return Details.askAtStop(st.askDetails, st.asks(e.shown), st.offClock(e.shown), e.note, e.min)
    }

    /** Remembers that [date]/[id] was asked (at the stop) or skipped (in the review), so it is never asked again. */
    fun markAsked(date: String, id: String, skipped: Boolean = false) {
        val today = store.nowPoint().date
        val y = TimeDates.addDays(today, -1)
        val k = Details.keyOf(date, id)
        app.phone.update { p ->
            p.copy(
                detailsAsked = Details.keepRecent(p.detailsAsked + k, today, y),
                detailsSkipped = if (skipped) Details.keepRecent(p.detailsSkipped + k, today, y) else Details.keepRecent(p.detailsSkipped, today, y),
            )
        }
    }

    /** The "Add details" card in the shade: typed reply or a tag choice saves at once ([DetailsNotice]). */
    private fun askDetailsCard(date: String, id: String, path: String, minutes: Int, rating: Int?) {
        markAsked(date, id)
        val st = _state.value
        val usual = st.usualTag(path)
        val chips = listOfNotNull(usual) + st.tagsFor(path)
        runCatching { DetailsNotice.post(app, app.targets, date, id, path, minutes, rating, chips.distinctBy { it.lowercase() }, app.phone.value.privateLock) }
    }

    /** Settings › Notifications › Ask for details (the shared `ask-details`). */
    fun setAskDetails(mode: Details.Mode) = setShared("askDetails") { it.copy(askDetails = mode.id) }

    /** A path's own "Runs alongside" (the path table's Alongside column, [Alongside]). */
    fun setAlongside(path: String, on: Boolean) = launch {
        editSettings { st -> st.editShared { l -> PathRowEdit.apply(l, path) { it.copy(alongside = on) } } }
        afterShared()
    }

    /** A path's own "Always ask for details" (the path table's Ask column). */
    fun setAsk(path: String, on: Boolean) = launch {
        editSettings { st -> st.editShared { l -> PathRowEdit.apply(l, path) { it.copy(ask = on) } } }
        afterShared()
    }

    /**
     * Save on the Stop sheet: the rating (null leaves it as it is) and the note as edited (tags are in it).
     * A new note gets the background's path and tag ideas, like a spoken one.
     */
    fun saveStop(date: String, id: String, rating: Int?, note: String, before: String, path: String? = null) = launch {
        val n = note.trim()
        val change = Edit(rating = rating, note = n.takeIf { it != before.trim() }, path = path)
        if (change.rating != null || change.note != null || change.path != null) sEdit(date, id, change)
        refreshNow()
        if (change.note != null && n.isNotEmpty()) scope.launch { runCatching { work { afterNote(date, id, n, false) } } }
    }

    /** Takes back what runs now as if it never started. Returns it, so Undo can put it back running. */
    suspend fun discardRunning(): Pair<String, Entry>? = work {
        val r = store.running() ?: return@work null
        val e = find(r.date, r.id) ?: return@work null
        TimeNotifications.cancelRunning(app)
        sRemove(r.date, r.id)
        refreshNow()
        r.date to e
    }

    /** Starts [path] now and pings once after [minutes] ("Start for 25 min"). The entry runs on until Stop. */
    fun startFor(path: String, minutes: Int) = launch {
        startNow(path, inApp = true)
        _state.value.running?.let { r ->
            RunAlarms.focus(app, r.id, minutes)
            app.phone.update { it.copy(focusId = r.id, focusMinutes = minutes) }
        }
    }

    /**
     * Saves an entry from the entry sheet: [id] empty adds a new one (Add past entry). [trims] are the overlaps the
     * sheet showed; they are applied first. Returns what the trims removed, for Undo.
     */
    suspend fun saveEntry(date: String, id: String, path: String, start: Int, end: Int?, rating: Int?, note: String, trims: List<Trim>): List<Pair<String, Entry>> = work {
        val gone = applyTrims(trims)
        val clean = note.trim()
        // The note changed: the background may move or tag it, as after any saved note.
        var tagFor: String? = null
        if (id.isEmpty()) {
            if (end != null) sAdd(date, Entry("", start, end, path, rating, clean)).let { if (clean.isNotEmpty()) tagFor = it.id }
        } else {
            val before = find(date, id)?.note
            sEdit(date, id, Edit(path = path, start = start, end = end, rating = rating, clearRating = rating == null, note = clean))
            if (clean.isNotEmpty() && clean != before) tagFor = id
        }
        refreshNow(recents = true)
        tagFor?.let { i -> scope.launch { runCatching { work { afterNote(date, i, clean, spoken = false) } } } }
        gone
    }

    private fun applyTrims(trims: List<Trim>): List<Pair<String, Entry>> {
        val gone = ArrayList<Pair<String, Entry>>()
        for (t in trims) {
            val o = t.other
            when (t) {
                is Trim.End -> sEdit(o.date, o.id, Edit(end = t.end))
                is Trim.Start -> sEdit(o.date, o.id, Edit(start = t.start))
                is Trim.Remove -> find(o.date, o.id)?.let { e -> sRemove(o.date, o.id); gone += o.date to e }
                is Trim.Cut -> {
                    val tail = o.until
                    sEdit(o.date, o.id, Edit(end = t.cutFrom))
                    sAdd(o.date, Entry("", t.cutTo, tail, o.path, o.rating, o.note))
                }
            }
        }
        return gone
    }

    /** One change to many entries (the pick bar), then one refresh. [change] gets each entry as it is now. */
    suspend fun editMany(keys: List<Pair<String, String>>, change: (Entry) -> Edit?): List<Pair<String, Entry>> = work {
        val before = ArrayList<Pair<String, Entry>>()
        for ((date, id) in keys) {
            val e = find(date, id) ?: continue
            val c = change(e) ?: continue
            runCatching { sEdit(date, id, c); before += date to e }
        }
        refreshNow(recents = true)
        before
    }

    /**
     * Shifts entries [by] minutes ([BulkShift]), each read as a counted day entry so an open-ended one closed by the
     * next start gets an explicit end. Returns Undo's entries and the ids given an end here (Undo opens them again).
     */
    suspend fun shiftMany(keys: List<Pair<String, String>>, by: Int, today: String, nowMinute: Int): Pair<List<Pair<String, Entry>>, Set<String>> = work {
        val before = ArrayList<Pair<String, Entry>>()
        val closed = HashSet<String>()
        for ((date, id) in keys) {
            val d = store.day(date).entries.firstOrNull { it.id == id } ?: continue
            val until = d.until.takeIf { d.end == null && !d.running }
            val c = BulkShift.edit(d.entry, by, today, nowMinute, until) ?: continue
            runCatching {
                sEdit(date, id, c)
                before += date to d.entry
                if (until != null) closed += id
            }
        }
        refreshNow(recents = true)
        before to closed
    }

    /**
     * Puts entries back as they were before [editMany] (its Undo): path, rating, note and times. An end is put
     * back only when there was one, so an entry stopped since is never opened again; [reopen] are the ids the
     * change itself gave an end ([shiftMany]), which go back to having none.
     */
    fun revertMany(before: List<Pair<String, Entry>>, reopen: Set<String> = emptySet()) = launch {
        for ((date, e) in before) runCatching {
            val clear = e.end == null && e.id in reopen
            sEdit(date, e.id, Edit(path = e.path, start = e.start, end = e.end, clearEnd = clear, rating = e.rating, clearRating = e.rating == null, note = e.note))
        }
        refreshNow(recents = true)
    }

    /** Removes many entries at once. Returns them, so one Undo puts them all back. */
    suspend fun removeMany(keys: List<Pair<String, String>>): List<Pair<String, Entry>> = work {
        val out = ArrayList<Pair<String, Entry>>()
        for ((date, id) in keys) {
            val e = find(date, id) ?: continue
            runCatching { sRemove(date, id); out += date to e }
        }
        refreshNow()
        out
    }

    fun restoreMany(list: List<Pair<String, Entry>>) = launch {
        for ((date, e) in list) runCatching { sAdd(date, e.copy(device = "", date = "", line = -1), e.id) }
        refreshNow(recents = true)
    }

    /** Sets a path's goal (the Goal column of ObsiTime.md); null takes it away. */
    fun setGoal(path: String, goal: Goal?) = launch {
        editSettings { st -> st.editShared { l -> PathRowEdit.apply(l, path) { it.copy(goal = goal?.let(Goals::format).orEmpty()) } } }
        afterShared()
    }

    /** Sets a path's goal cell, a time goal or a count goal ([GoalCell]); null takes it away. */
    fun setGoalCell(path: String, cell: GoalCell?) = launch {
        editSettings { st -> st.editShared { l -> PathRowEdit.apply(l, path) { it.copy(goal = cell?.cell.orEmpty()) } } }
        afterShared()
    }

    /**
     * This week so far (from the week start set in Settings › Plan) with today's fresh copy in it, from what is in
     * memory: never a read, so the notification and widgets can ask at any time. Null until the week was read
     * (it is read then, for the next time): a week goal says nothing rather than a wrong number.
     */
    fun weekSoFar(): List<Day>? {
        val s = _state.value
        val today = s.today ?: return null
        val dates = GoalNow.weekSoFar(today.date, WeekRules.current.weekStart)
        if (dates.size == 1) return listOf(today)
        val yesterday = TimeDates.addDays(today.date, -1)
        val cached = cachedDays(dates.first(), yesterday)
        // Once the week is read, the notification says the week goal too.
        if (cached == null || cached.size != dates.size - 1) { warm(dates.first(), yesterday) { launch { publish() } }; return null }
        return GoalNow.withToday(cached, today)
    }

    /**
     * A rating from the notification ([fromCard]) offers a note next, on the same card. From the widget or the
     * app the card has done its job and goes.
     */
    suspend fun rateNow(date: String, id: String, rating: Int, fromCard: Boolean = true) = work {
        sEdit(date, id, Edit(rating = rating))
        app.phone.update { p -> p.copy(lastStop = p.lastStop?.takeIf { it.id == id }?.copy(rated = rating) ?: p.lastStop) }
        if (fromCard) {
            val got = store.day(date).entries.firstOrNull { it.id == id }
            val path = got?.shown
            // Details asked at the stop (or a path that always asks): the card with your tags. Never: it just goes.
            when {
                got != null && asksDetails(got) -> askDetailsCard(date, id, got.shown, got.min, rating)
                _state.value.askDetails == Details.Mode.OFF || (got != null && _state.value.offClock(got.shown)) -> TimeNotifications.cancelEntry(app, date, id)
                else -> TimeNotifications.askNote(app, app.targets, date, id, rating, app.phone.value.privateLock, path?.let { nextAfter(it) }.orEmpty(), path)
            }
        } else TimeNotifications.cancelEntry(app, date, id)
        refreshNow()
    }

    /** Takes the "How was it?" card for an entry away: answered or put aside in the app. */
    fun dismissCard(date: String, id: String) = TimeNotifications.cancelEntry(app, date, id)

    fun rate(date: String, id: String, rating: Int?) = launch {
        sEdit(date, id, if (rating == null) Edit(clearRating = true) else Edit(rating = rating))
        // The Tasks widget asks "How was it?" for the last stop: a rating here answers it too, and its card goes.
        if (rating != null) {
            app.phone.update { p -> p.copy(lastStop = p.lastStop?.takeIf { it.id == id }?.copy(rated = rating) ?: p.lastStop) }
            TimeNotifications.cancelEntry(app, date, id)
        }
        refreshNow()
    }

    /**
     * Adds [text] to an entry's note (the running entry when [id] is empty). Returns the note it had, for Undo.
     * Then, in the background, the note may be tidied (when [spoken]) and the entry moved or tagged (§6).
     */
    suspend fun noteNow(date: String, id: String, text: String, spoken: Boolean): Pair<String, String>? = work {
        val (d, i) = if (id.isEmpty()) (_state.value.running?.let { it.date to it.id } ?: return@work null) else date to id
        val e = find(d, i) ?: return@work null
        val before = e.note
        val add = text.trim()
        // Words go after the note's own; a #tag already there is not written twice (a tag choice on the card).
        val note = Details.mergeReply(before, add)
        sEdit(d, i, Edit(note = note))
        refreshNow()
        scope.launch { runCatching { work { afterNote(d, i, add, spoken) } } }
        d to before
    }

    fun note(date: String, id: String, text: String, spoken: Boolean = false) = launch { noteNow(date, id, text, spoken) }

    /** Puts a note back as it was (the Undo on the speaking card). */
    fun setNote(date: String, id: String, note: String) = launch {
        sEdit(date, id, Edit(note = note))
        refreshNow()
    }

    private fun find(date: String, id: String): Entry? {
        val day = store.day(date)
        return day.entries.firstOrNull { it.id == id }?.entry
    }

    /** The background jobs after a note is saved: tidy a spoken note, then path and tags. Undoable. */
    private suspend fun afterNote(date: String, id: String, said: String, spoken: Boolean) {
        Ai.store(app)
        if (spoken) {
            val tidy = NoteTidy.tidy(app, said)
            val e = find(date, id) ?: return
            if (tidy.isNotEmpty() && tidy != said && e.note.endsWith(said)) {
                val next = e.copy(note = e.note.removeSuffix(said) + tidy)
                sEdit(date, id, Edit(note = next.note))
                record(AiChange(date, id, "Tidied your note", e, next))
            }
        }
        val e = find(date, id) ?: return
        val idea = TimeTags.suggest(app, e.note, e.path, store.knownPaths(), store.rowMap(), _state.value.tags, corrections.all())
        var next = e
        val said2 = ArrayList<String>()
        // A note never moves an entry on its own: only with Auto on (Settings › AI service), which the person chose.
        if (AutoTag.isOn(app) && idea != null && idea.apply && idea.path != null) { next = next.copy(path = idea.path!!); said2 += "Moved to ${idea.path}" }
        // Tags are added only with Auto on (AI when set up, else your own tags the note names);
        // otherwise the sheets show them as faint chips.
        if (AutoTag.isOn(app)) {
            val known = (_state.value.recentTags + _state.value.tags).distinctBy { it.lowercase() }
            val ideas = (idea?.tags.orEmpty() + TimeTagIdeas.suggest(app, next.note, known)).distinctBy { it.lowercase() }
            AutoTag.tagged(true, next.note, ideas)?.let { tagged ->
                said2 += "Tagged " + AutoTag.added(next.note, tagged).joinToString(" ") { "#$it" }
                next = next.copy(note = tagged)
            }
        }
        if (next != e) {
            sEdit(date, id, Edit(path = next.path, note = next.note))
            record(AiChange(date, id, said2.joinToString(" · "), e, next))
        }
        if (idea != null && !idea.apply && idea.path != null) _state.update { it.copy(ideas = it.ideas + ("$date|$id" to idea.path!!)) }
        refreshNow()
    }

    private fun record(c: AiChange) = _state.update { s -> s.copy(changes = (s.changes.filterNot { it.date == c.date && it.id == c.id && it.text == c.text } + c).takeLast(20)) }

    /** Undoes a background change and remembers it, so the same move is not made again. */
    fun undo(c: AiChange) = launch {
        sEdit(c.date, c.id, Edit(path = c.before.path, note = c.before.note))
        if (c.before.path != c.after.path) corrections.add(TimeCorrection(c.before.note.take(200), c.after.path, c.before.path, System.currentTimeMillis()))
        _state.update { s -> s.copy(changes = s.changes - c) }
        refreshNow()
    }

    fun dismissChange(c: AiChange) = _state.update { s -> s.copy(changes = s.changes - c) }

    /** Takes the faint path chip: moves the entry. */
    fun takeIdea(date: String, id: String) = launch {
        val p = _state.value.ideas["$date|$id"] ?: return@launch
        val e = find(date, id)
        sEdit(date, id, Edit(path = p))
        _state.update { it.copy(ideas = it.ideas - "$date|$id") }
        if (e != null && e.path != p) corrections.add(TimeCorrection(e.note.take(200), e.path, p, System.currentTimeMillis()))
        refreshNow()
    }

    fun dropIdea(date: String, id: String) = _state.update { it.copy(ideas = it.ideas - "$date|$id") }

    fun edit(date: String, id: String, change: Edit) = launch {
        val before = find(date, id)
        sEdit(date, id, change)
        // A path changed by hand after a suggestion teaches the suggester too.
        if (before != null && change.path != null && TimePaths.keyOf(change.path!!) != TimePaths.keyOf(before.path) && _state.value.changes.any { it.id == id })
            corrections.add(TimeCorrection(before.note.take(200), before.path, change.path!!, System.currentTimeMillis()))
        refreshNow(recents = change.path != null)
    }

    /** Removes an entry. Returns it, so Undo can put it back with the same id. */
    suspend fun removeNow(date: String, id: String): Entry? = work {
        val e = find(date, id) ?: return@work null
        sRemove(date, id)
        // A one- or two-minute entry deleted by hand: evidence for the Shortest entry setup tip.
        e.end?.let { end -> if (end - e.start in 0..MinEntry.SHORT) app.phone.update { it.copy(shortGone = MinEntry.remember(it.shortGone, date)) } }
        refreshNow()
        e
    }

    fun restore(date: String, e: Entry) = launch {
        sAdd(date, e.copy(device = "", date = "", line = -1), e.id)
        refreshNow()
    }

    /** Moves the line between two touching entries: [left] now ends and [right] now starts at [minute]. */
    suspend fun moveBoundary(date: String, left: DayEntry, right: DayEntry, minute: Int) = work {
        if (minute <= left.start) return@work
        if (!right.running && minute >= right.until) return@work
        sEdit(date, left.id, Edit(end = minute))
        sEdit(right.date, right.id, Edit(start = minute))
        refreshNow()
    }

    /** Adds a finished entry and returns its id, so the screen can offer Undo. */
    suspend fun addNow(date: String, path: String, start: Int, end: Int): String = work {
        val e = sAdd(date, Entry("", start, end, TimePaths.cleanPath(path), null, ""))
        refreshNow(recents = true)
        e.id
    }

    /**
     * Adds many finished entries at once (calendar fills), one read at the end. Returns each as (date, id), for one
     * Undo with [removeMany]. A fill with no path is skipped.
     */
    suspend fun addMany(list: List<CalFill>): List<Pair<String, String>> = work {
        val out = ArrayList<Pair<String, String>>()
        for (f in list) {
            val path = f.path?.let { TimePaths.cleanPath(it) }?.takeIf { it.isNotEmpty() } ?: continue
            // The plan may be stale: fit each fill to the day as it is now, never at or after a running start.
            val run = runCatching { store.running() }.getOrNull()?.let { Now(it.date, it.start) }
            val day = runCatching { store.day(f.date) }.getOrNull() ?: continue
            for (piece in CalendarFill.fit(f, day, run)) {
                runCatching { out += f.date to sAdd(f.date, Entry("", piece.start, piece.end, path, null, "")).id }
            }
        }
        refreshNow(recents = true)
        out
    }

    /** The note a day's time is written in (its daily note, or the month or year file), for "Open in Obsidian". */
    fun sourcePathFor(date: String): String? = if (linked) runCatching { store.sourceFor(date).path }.getOrNull() else null

    /** Adds a finished entry: filling a gap. */
    fun add(date: String, path: String, start: Int, end: Int) = launch {
        sAdd(date, Entry("", start, end, path, null, ""))
        refreshNow(recents = true)
    }

    /** Splits an entry in two at [at] (minutes of its day). */
    fun split(date: String, e: DayEntry, at: Int) = launch {
        // An entry with no end of its own (closed by the next start) splits at its counted end.
        val end = e.end ?: e.until.takeIf { !e.running } ?: return@launch
        if (at <= e.start || at >= end) return@launch
        sEdit(date, e.id, Edit(end = at))
        sAdd(date, Entry("", at, end, e.path, e.rating, ""))
        refreshNow()
    }

    /**
     * Resume on Start, soon after a stop: a stop at most [joinMin] minutes ago reopens the same entry (a mis-stop or
     * a short break stays one block), a later one starts the same path again now. Nothing happens while one runs.
     */
    suspend fun resumeNow(e: DayEntry, joinMin: Int = 5) = work {
        if (store.running() != null) return@work
        val now = store.nowPoint()
        val laterToday = store.day(e.date).entries.any { it.id != e.id && it.start >= e.until }
        if (e.date == now.date && !laterToday && now.minute - e.until in 0..joinMin) {
            app.phone.value.lastStop?.let { TimeNotifications.cancelEntry(app, it.date, it.id) }
            TimeNotifications.cancelNudge(app)
            Alarms.cancel(app, TimeActions.ALARM_NUDGE)
            app.phone.update { it.copy(dismissedId = "", gapSince = 0L, nudgeStep = 0, nudgeSnooze = 0L, lastStop = null) }
            sEdit(e.date, e.id, Edit(clearEnd = true))
            doneAsking(e.id)
            Buzzer.play(app, Buzz.Event.START)
            refreshNow()
        } else {
            startNow(e.shown, inApp = true)
        }
    }

    /** What [startWithUndo] changed: the entry it started, and the one that ran before it (null when none did). */
    data class StartUndo(val date: String, val id: String, val beforeDate: String?, val before: Entry?)

    /**
     * Starts [path] from a swipe (ending what runs, like [start]) and returns what Undo needs. Null when nothing
     * new started (that path was already running).
     */
    suspend fun startWithUndo(path: String): StartUndo? = work {
        val run = store.running()
        val was = run?.let { find(it.date, it.id) }
        startNow(path, inApp = true)
        val now = store.running() ?: return@work null
        if (run != null && now.id == run.id && now.date == run.date) return@work null
        // Only a run this start ended (or dropped, under a minute) comes back; another phone's is left alone.
        val left = run?.let { find(it.date, it.id) }
        val ended = run != null && (left == null || left.end != null)
        StartUndo(now.date, now.id, run?.date?.takeIf { ended }, was?.takeIf { ended })
    }

    /** Undo of [startWithUndo]: the new entry goes and the one it ended runs again, as if the swipe never happened. */
    fun undoStart(u: StartUndo) = launch {
        sRemove(u.date, u.id)
        val old = u.before
        val oldDate = u.beforeDate
        if (old != null && oldDate != null) {
            // A run under a minute was dropped by the start: put it back, still running.
            if (find(oldDate, old.id) != null) sEdit(oldDate, old.id, Edit(clearEnd = true))
            else sAdd(oldDate, old.copy(end = null, device = "", date = "", line = -1), old.id)
            doneAsking(old.id)
            app.phone.value.lastStop?.takeIf { it.id == old.id }?.let { l ->
                TimeNotifications.cancelEntry(app, l.date, l.id)
                app.phone.update { it.copy(lastStop = null) }
            }
        }
        // The running notice, widgets and tile follow from the state (publish).
        refreshNow()
    }

    /** What an overlap fix changed: every entry as it was before, and the ids of pieces it added (a cut's tail). */
    /**
     * What Undo of an overlap fix needs: [before] each entry as it was right before it changed, [added] the pieces
     * made. Built as the fix goes, so a fix that fails half way ([failed]) still undoes what did land.
     */
    data class FixUndo(
        val before: List<Pair<String, Entry>>,
        val added: List<Pair<String, String>>,
        val failed: Boolean = false,
        val refused: String? = null,
        /** Ids of entries with no end that the fix itself gave one. Only these go back to having none. */
        val closed: Set<String> = emptySet(),
    ) {
        val landed: Boolean get() = before.isNotEmpty() || added.isNotEmpty()

        /**
         * The edit that puts [e] back as it was. An end is cleared only when the fix wrote it ([closed]), so an
         * entry stopped since the fix is never opened again.
         */
        fun putBack(e: Entry): Edit = Edit(
            path = e.path, start = e.start, end = e.end, clearEnd = e.end == null && e.id in closed,
            rating = e.rating, clearRating = e.rating == null, note = e.note,
        )
    }

    /**
     * Fixes an overlap by keeping [keep] whole: [trims] (from [Overlaps.keep]) end, move, cut or remove the other.
     * Returns what Undo needs. Read again first, so a fix made from an old screen never undoes a newer sync.
     */
    suspend fun keepWhole(trims: List<Trim>): FixUndo = work {
        val before = ArrayList<Pair<String, Entry>>()
        val added = ArrayList<Pair<String, String>>()
        val closed = HashSet<String>()
        val failed = try {
            for (t in trims) {
                val o = t.other
                val was = find(o.date, o.id) ?: continue
                before += o.date to was
                when (t) {
                    is Trim.End -> {
                        if (was.end == null) closed += o.id
                        sEdit(o.date, o.id, Edit(end = t.end))
                    }
                    is Trim.Start -> sEdit(o.date, o.id, Edit(start = t.start))
                    is Trim.Remove -> sRemove(o.date, o.id)
                    is Trim.Cut -> {
                        val tail = o.until
                        if (was.end == null) closed += o.id
                        sEdit(o.date, o.id, Edit(end = t.cutFrom))
                        added += o.date to sAdd(o.date, Entry("", t.cutTo, tail, o.path, o.rating, o.note)).id
                    }
                }
            }
            false
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            true
        }
        runCatching { refreshNow() }
        FixUndo(before, added, failed, closed = closed)
    }

    /**
     * Fixes an overlap of one stretch tracked twice: the two become one (see [Overlaps.join]). The running one
     * stays running. Refused, with nothing changed, when another entry starts inside the stretch
     * ([FixUndo.refused] says so).
     */
    suspend fun joinOverlap(a: DayEntry, b: DayEntry): FixUndo = work {
        val day = store.day(a.date).entries
        val fa = day.firstOrNull { it.id == a.id } ?: return@work FixUndo(emptyList(), emptyList())
        val fb = (if (b.date == a.date) day else store.day(b.date).entries).firstOrNull { it.id == b.id } ?: return@work FixUndo(emptyList(), emptyList())
        val j = Overlaps.join(fa, fb, day)
        Overlaps.refusal(j)?.let { return@work FixUndo(emptyList(), emptyList(), refused = it) }
        val keep = find(j.keep.date, j.keep.id) ?: return@work FixUndo(emptyList(), emptyList())
        val drop = find(j.drop.date, j.drop.id)
        val before = ArrayList<Pair<String, Entry>>()
        val failed = try {
            // The running one keeps running: no end is written on it.
            val edit = if (j.end == null) Edit(start = j.start, note = j.note) else Edit(start = j.start, end = j.end, note = j.note)
            before += j.keep.date to keep
            sEdit(j.keep.date, j.keep.id, if (j.rating != null) edit.copy(rating = j.rating) else edit)
            if (drop != null) {
                before += j.drop.date to drop
                sRemove(j.drop.date, j.drop.id)
            }
            false
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            true
        }
        runCatching { refreshNow() }
        // The kept one had no end and the join wrote one: Undo takes that end away again.
        val closed = if (keep.end == null && j.end != null) setOf(keep.id) else emptySet()
        FixUndo(before, emptyList(), failed, closed = closed)
    }

    /** Undo of [keepWhole] and [joinOverlap]: added pieces go, every entry comes back as it was, with its own id. */
    fun undoFix(u: FixUndo) = launch {
        for ((d, id) in u.added) runCatching { sRemove(d, id) }
        for ((d, e) in u.before) runCatching {
            // An end comes off only where the fix wrote it: an entry stopped since stays stopped.
            if (find(d, e.id) != null) sEdit(d, e.id, u.putBack(e))
            else sAdd(d, e.copy(device = "", date = "", line = -1), e.id)
        }
        refreshNow()
    }

    /** Joins an entry with the next one: this one runs to the next one's end, and the next one goes. */
    fun mergeNext(date: String, e: DayEntry, next: DayEntry) = launch {
        val note = listOf(e.note, next.note).filter { it.isNotBlank() }.joinToString(" ")
        if (next.end == null) sEdit(date, e.id, Edit(clearEnd = true, note = note)) else sEdit(date, e.id, Edit(end = next.end, note = note))
        sRemove(next.date, next.id)
        refreshNow()
    }

    /** "Quiet today" from a card: this phone stops nudging until tomorrow. Goals and Review do not change. */
    fun quietToday() = launch {
        val today = todayDate()
        app.phone.update { it.copy(quietDate = today, gapSince = 0L) }
        TimeNotifications.cancelNudge(app); Alarms.cancel(app, TimeActions.ALARM_NUDGE)
        // The evening notice keeps only tomorrow's alarm.
        EveningCard.redraw(app) { EveningDigest.quiet(it) }
    }

    fun dayOff(date: String = todayDate(), off: Boolean = true) = launch {
        editSettings { it.setDayOff(date, off) }
        if (off) {
            TimeNotifications.cancelNudge(app); Alarms.cancel(app, TimeActions.ALARM_NUDGE)
            EveningCard.redraw(app) { EveningDigest.quiet(it) }
        }
        afterShared()
    }

    /**
     * Days off from [from] to [to], both in, as one range in the shared days off (ranges that touch join it). Turning
     * one day of it back on later ([dayOff] with off = false) splits the range around that day.
     */
    fun dayOffUntil(from: String, to: String) = launch {
        editSettings { st -> st.setSetting("daysOff") { it.copy(daysOff = WeekRules.addRange(it.daysOff, from, to)) } }
        val today = todayDate()
        if (today >= minOf(from, to) && today <= maxOf(from, to)) {
            TimeNotifications.cancelNudge(app); Alarms.cancel(app, TimeActions.ALARM_NUDGE)
            EveningCard.redraw(app) { EveningDigest.quiet(it) }
        }
        afterShared()
    }

    /**
     * Learned setup, Counts for: [path] now fills [block] plan blocks. Returns the row as it was, for Undo
     * ([undoCountsFor]); null when it already did.
     */
    suspend fun countFor(path: String, block: String): PathRow? = work {
        var before: PathRow? = null
        var had = false
        editSettings { st ->
            st.editShared { l ->
                PathRowEdit.apply(l, path) { row ->
                    had = TimeShared.readRows(l).any { TimePaths.keyOf(it.path) == TimePaths.keyOf(path) }
                    CountsFor.toggled(row, block, true).also { if (it != row) before = row }
                }
            }
        }
        afterShared()
        before?.let { if (had) it else it.copy(path = "") }
    }

    /**
     * Undo of [countFor]: the row goes back as it was (a row made only for it goes again). A change undone at once is
     * a strong No, so the offer is declined too and never comes back.
     */
    fun undoCountsFor(path: String, block: String, before: PathRow) = launch {
        editSettings { st ->
            if (before.path.isEmpty()) st.editShared { l -> TimeShared.removeRow(l, path) }
            else st.editShared { l -> PathRowEdit.apply(l, path) { it.copy(countsFor = before.countsFor) } }
        }
        afterShared()
        declineOffer(CountsFor.offerId(path, block))
    }

    /** A learned-setup offer answered No (or Not now): it never shows again, here or in Hours (`declined-offers`). */
    fun declineOffer(id: String) = setShared("declinedOffers") { it.copy(declinedOffers = TimeShared.declineOffer(it.declinedOffers, id)) }

    /**
     * Learned setup: Yes on [o] makes its change ([LearnedSetup]). Returns how to take it back (the row's Undo), or
     * null when nothing changed (it was already so). A setting offer changes only its own field.
     */
    suspend fun acceptOffer(o: SetupOffer): (() -> Unit)? {
        val key = TimePaths.keyOf(o.path)
        when (o.kind) {
            SetupOffer.COUNTS_FOR -> {
                val before = countFor(o.path, o.target) ?: return null
                return { undoCountsFor(o.path, o.target, before) }
            }
            SetupOffer.DAYS_OFF -> {
                val before = _state.value.shared.daysOff
                val from = todayDate()
                dayOffUntil(from, o.target).join()
                return { setShared("daysOff") { it.copy(daysOff = before) } }
            }
            OFF_CLOCK_KIND -> {
                val was = _state.value.clock.set[key]
                setOffClock(o.path, true).join()
                return { setOffClock(o.path, was) }
            }
            ASK_KIND -> {
                if (_state.value.rows[key]?.ask == true) return null
                setAsk(o.path, true).join()
                return { setAsk(o.path, false) }
            }
            GOAL_KIND -> {
                val before = _state.value.rows[key]?.goal.orEmpty()
                setGoal(o.path, Goals.parse(o.value)).join()
                return { setGoalCell(o.path, GoalCell.parse(before)) }
            }
            TEMPLATE_KIND -> {
                val list = runCatching { DayTemplates.parse(app.phone.value.cachedShared) }.getOrDefault(emptyList())
                val day = runCatching { java.time.DayOfWeek.valueOf(o.target) }.getOrNull() ?: return null
                val name = generateSequence(1) { it + 1 }.map { n -> if (n == 1) o.value else "${o.value} $n" }
                    .first { DayTemplates.nameProblem(list, it) == null }
                saveTemplates(DayTemplates.setDays(DayTemplates.save(list, name, o.plan), name, setOf(day)))
                return { launch { saveTemplates(list) } }
            }
            PyramidOffers.DAILY_TASK, PyramidOffers.FLOOR -> {
                if (o.kind == PyramidOffers.FLOOR && _state.value.rows[key]?.goal?.isNotBlank() == true) return null
                acceptPyramidOffer(o)
                return { launch { undoPyramidOffer(o) } }
            }
            Alongside.KIND -> {
                if (_state.value.rows[key]?.alongside == true) return null
                setAlongside(o.path, true).join()
                return { setAlongside(o.path, false) }
            }
        }
        val field = o.accept(_state.value.shared)?.first ?: return null
        val before = _state.value.shared
        setShared(field) { s -> o.accept(s)?.second ?: s }.join()
        return {
            setShared(field) { s ->
                when (field) {
                    "awakeDays" -> s.copy(awakeDays = before.awakeDays)
                    "awake" -> s.copy(awake = before.awake)
                    "dayStarts" -> s.copy(dayStarts = before.dayStarts)
                    "minEntry" -> s.copy(minEntry = before.minEntry)
                    "breakAfter" -> s.copy(breakAfter = before.breakAfter)
                    "learnFrom" -> s.copy(learnFrom = before.learnFrom)
                    "askDetails" -> s.copy(askDetails = before.askDetails)
                    else -> s
                }
            }
        }
    }

    /**
     * A learned-setup offer showed on [date]: the shared `offer-shown` says so, so Hours (and other devices) show
     * none that day. Written once a day.
     */
    fun offerShown(date: java.time.LocalDate) {
        if (_state.value.shared.mayOffer(date)) setShared("offerShown") { it.withOfferShown(date) }
    }

    /** A kind of learned-setup offer that should never come again ("Don't suggest this kind"): declined as a whole. */
    fun declineKind(kind: String) = declineOffer(kind)

    /**
     * Fresh start: usual times, suggestions and learned setup learn only from [from] on (the shared `learn-from`;
     * null = all days again). The time log is never touched. Undo ([undoFreshStart]) works for a day.
     */
    fun freshStart(from: LocalDate?) {
        val before = _state.value.shared.learnFrom?.let { TimeDates.ymd(it) }.orEmpty()
        app.phone.update { it.copy(freshAt = if (from == null) 0L else System.currentTimeMillis(), freshBefore = before) }
        setShared("learnFrom") { it.copy(learnFrom = from) }
    }

    fun undoFreshStart() {
        val before = TimeDates.parseYmd(app.phone.value.freshBefore)
        app.phone.update { it.copy(freshAt = 0L, freshBefore = "") }
        setShared("learnFrom") { it.copy(learnFrom = before) }
    }

    /** [days] from the shared `learn-from` on (Fresh start): what usual times and suggestions learn from. */
    private fun learning(days: List<Day>): List<Day> = FreshStart.since(days, store.shared.learnFrom)

    /** Changes one shared setting (in Obsi/ObsiTime/ObsiTime.md). */
    fun setShared(field: String, change: (TimeSettings) -> TimeSettings) = launch {
        // On the phone the change is made to the settings as chosen, not to the pinned ones the store runs with.
        val chosen = phoneShared
        editSettings { st -> if (linked) st.setSetting(field, change) else st.setSetting(field) { change(chosen) } }
        afterShared()
    }

    fun saveRow(row: PathRow) = launch { editSettings { it.saveRow(row) }; afterShared() }

    /**
     * Changes one column of [path]'s row: [change] gets the row as the file has it at write time, so a quick
     * second change on a path sheet never puts back what the first one changed ([PathRowEdit]).
     */
    fun updateRow(path: String, change: (PathRow) -> PathRow) = launch {
        editSettings { st -> st.editShared { l -> PathRowEdit.apply(l, path, change) } }
        afterShared()
    }

    fun rename(from: String, to: String) = launch {
        // Core's rename carries colours and keywords; the Off the clock switches go across here, by line.
        val a = TimePaths.cleanPath(from)
        val b = TimePaths.cleanPath(to)
        val carry = OffClock.current.set.filterKeys { k -> k == TimePaths.keyOf(a) || TimePaths.isUnder(k, a) }
        editSettings { st ->
            st.rename(from, to)
            if (carry.isNotEmpty() && b.isNotEmpty()) st.editShared { l -> for ((k, v) in carry) TimeOffClock.write(l, b + k.substring(TimePaths.keyOf(a).length), v) }
        }
        runCatching { carryPyramid(a, b) }
        stale = true; deep = true; afterShared(recents = true)
    }

    /**
     * This phone takes a new device name. Its place in the settings file's devices (and the totals writer, when it
     * was this phone) moves to the new name first, so the old name never stays "seen" as the writer. The name
     * changes even when the settings file cannot be written; the error shows.
     */
    fun renameDevice(to: String) = launch {
        val from = app.phone.value.device
        val next = SettingChoices.deviceName(to)
        if (next == from) return@launch
        try {
            store.renameDevice(from, next)
            if (!linked) preparePhone()
        } finally {
            app.phone.update { it.copy(device = next) }
        }
        afterShared(recents = true)
    }

    private suspend fun afterShared(recents: Boolean = false) {
        if (linked) io.readOrNull(TimeShared.SHARED_PATH)?.let { t -> sharedRead(t) }
        refreshNow(recents)
    }

    /** How many entries a move from [from] would carry. */
    suspend fun countIn(from: StorageMode): Int = work { store.countIn(from) }

    /** Moves every entry from the old storage mode to the one set now. */
    suspend fun move(from: StorageMode) = work { store.moveEntries(from).also { stale = true; deep = true; refreshNow(recents = true) } }

    suspend fun conflicts() = work { store.conflictCopies() }

    suspend fun merge(copy: String, original: String) = work { store.mergeCopy(copy, original).also { stale = true; deep = true; refreshNow() } }

    /** Adds the Time section to the daily template. Returns the template's path, or null when there is none. */
    suspend fun addSectionToTemplate(): String? = work { store.addSectionToTemplate() }

    /** The daily notes setup Obsidian has (before ObsiTime's overrides), for the Storage page. */
    fun obsidianDaily(): DailyConfig = daily

    // ------------------------------------------------------------ Alarms

    /** The gap nudge: once per step, 20, 40 and 80 minutes after the stop, never when it should not. */
    suspend fun nudge() = work {
        val p = app.phone.value
        if (p.gapSince == 0L) return@work
        if (p.quietDate == todayDate()) return@work
        // One quick read first: a timer started on the computer (synced into the vault) means no reminder.
        clearCache()
        refreshNow()
        val s = _state.value
        val nowPoint = store.nowPoint()
        // Which day it is as you see it (Day starts at): the evening notice, days off and the plan go by it.
        val lnow = DayStart.point(nowPoint)
        if (s.running != null) { app.phone.update { it.copy(gapSince = 0L) }; return@work }
        // Do Not Disturb holds a nudge back only when the phone would hide it: not when its channel may override
        // DND, nor when DND lets reminders through.
        val dnd = DndPass.hidesNudge(app)
        val mode = if (!p.nudges || s.shared.mode != "every-minute") NotTracking.OFF else NotTracking.clean(p.notTracking)
        val now = System.currentTimeMillis()
        // The wake alarm's night: after the evening notice, before today's alarm, while it rings, an hour after it.
        val sleeping = NotTracking.sleeping(
            now, eveningDone = p.eveningSent == lnow.date,
            alarmTodayAt = p.wakeNext?.takeIf { p.wakeOn && it.date == nowPoint.date && it.date != p.wakeSkip }?.at,
            ringing = WakeRingService.ringing.value != null, wokeAtMs = p.wakeWokeAt,
            blockDue = PlanNotice.holding(s.plan, lnow.minute) != null,
        )
        val block = NotTracking.block(
            mode, running = false, everTracked = s.known.isNotEmpty() || s.recents.isNotEmpty(),
            dayOff = s.shared.isDayOff(lnow.date), awake = s.shared.isAwakeAt(nowPoint.date, nowPoint.minute), dnd = dnd,
            quietToday = false, snoozedUntil = p.nudgeSnooze, nowMs = now, step = p.nudgeStep, sleeping = sleeping,
        )
        // "Not now": its own alarm brings this back when the hour is up; this step is not used up.
        if (block == "not now") return@work
        if (block == null) {
            val minutes = ((now - p.gapSince) / 60_000L).toInt()
            val last = s.today?.entries?.filter { !it.running }?.maxByOrNull { it.start }?.shown
            Notices.nudge(app, minutes, s.next.ifEmpty { TimeActions.nudgePaths(s.recents) }.take(2), s.plan, lnow.minute, last, p.privateLock)
            when (NotTracking.level(mode, p.nudgeStep)) {
                NotTracking.Level.BUZZ -> Buzzer.play(app, Buzz.Event.BLOCK, if (Buzz.clean(p.buzz) == Buzz.OFF) Buzz.LIGHT else p.buzz)
                NotTracking.Level.RAMP -> Ramp.play(app)
                else -> {}
            }
        }
        val step = p.nudgeStep + 1
        app.phone.update { it.copy(nudgeStep = step) }
        NotTracking.at(step, p.notTrackingAfter)?.let { Alarms.set(app, TimeActions.ALARM_NUDGE, p.gapSince + it * 60_000L) }
    }

    /** "Not now" on the reminder: away for an hour, then it comes back where it was. */
    fun notNow() {
        val until = System.currentTimeMillis() + NotTracking.SNOOZE_MS
        TimeNotifications.cancelNudge(app)
        Ramp.stop()
        app.phone.update { it.copy(nudgeSnooze = until) }
        Alarms.set(app, TimeActions.ALARM_NUDGE, until + 5_000L)
    }

    /**
     * The one evening notice ([EveningDigest]), once a day at the evening time: Review the day when there is a
     * day to review, time not tracked (over 15 min), goals still open, and tomorrow's alarm with Skip. Nothing to
     * say, no notice. A day off or Quiet today keeps only the alarm.
     */
    suspend fun evening() {
        Alarms.armDaily(app)
        val card = work {
            clearCache()
            refreshNow()
            val s = _state.value
            val day = s.today ?: return@work null
            val p = app.phone.value
            if (p.eveningSent == day.date) return@work null
            val quiet = p.quietDate == day.date || s.shared.isDayOff(day.date)
            val everTracked = s.known.isNotEmpty() || s.recents.isNotEmpty()
            val minute = DayStart.point(store.nowPoint()).minute
            val score = Plan.score(s.plan, day)
            val review = if (!quiet && p.reviewNudge && linked && s.rating == null && (s.plan.isNotEmpty() || day.total > 0))
                score.percent?.let { "${TimeDates.duration(score.done)} of ${TimeDates.duration(score.planned)} of the plan kept ($it%)" } ?: ""
            else null
            val untrackedDue = !quiet && everTracked && TimeActions.eveningDue(s.shared, day.date, day.untracked, p.evening)
            val untracked = if (untrackedDue) "${TimeDates.duration(day.untracked)} not tracked today" else null
            val goals = if (quiet) null else runCatching { GoalNudge.part(app) }.getOrNull()
            var c = EveningDigest.Card(day.date, review = review, untracked = untracked, goals = goals?.title, goalPath = goals?.startPath.orEmpty())
            // Varied words for the lead when it is the untracked time or goals (Review keeps its plain name).
            when (EveningDigest.lead(c)) {
                EveningDigest.Lead.UNTRACKED -> {
                    val vars = mapOf("untracked" to TimeDates.duration(day.untracked), "part" to NoticeWords.partOf(Math.floorMod(minute, TimeDates.DAY)), "kept" to PlanNotice.keptSoFar(s.plan, day, minute).orEmpty())
                    val w = Notices.say(app, NoticeWords.EVENING, vars, Phrase(untracked!!, "Fill in what you remember"))
                    c = c.copy(leadTitle = w.title, leadText = w.text)
                }
                EveningDigest.Lead.GOALS -> c = c.copy(leadTitle = goals!!.title, leadText = goals.text)
                else -> {}
            }
            c
        } ?: return
        val tomorrow = java.time.LocalDate.parse(card.date).plusDays(1).toString()
        val alarm = runCatching { WakeAlarm.evening(app, tomorrow) }.getOrNull()
        val c = card.copy(alarm = alarm)
        if (c.empty) return
        // Outside this weekday's awake hours (a late evening time on an early night) it comes, but quietly.
        val awake = runCatching { store.shared.isAwake(LocalDateTime.now()) }.getOrDefault(true)
        EveningCard.post(app, c, heard = EveningDigest.heard(c) && awake)
        app.phone.update { it.copy(eveningSent = c.date) }
    }

    /**
     * "Every morning" (Settings › Storage): makes today's daily note from its template when it is missing, even
     * with nothing tracked. Only with a vault linked, in daily-note mode, with making notes on. Entries waiting
     * for today's note move in. True when a note was made. An existing note is never touched.
     */
    suspend fun morningNote(): Boolean {
        if (!linked || !app.phone.value.morningNote) return false
        // Woken by the alarm, the app may not have read Obsidian's daily note settings yet.
        load()
        return work {
            val s = store.shared
            if (s.storage != StorageMode.DailyNote || !s.createDaily) return@work false
            val today = store.nowPoint().date
            if (io.readOrNull(store.dailyPathFor(today)) != null) return@work false
            store.ensureDaily(today) ?: return@work false
            runCatching { store.flushWaiting() }
            refreshNow()
            true
        }
    }

    /** Midnight: a new day for the widgets and tile. */
    suspend fun midnight() = work {
        Alarms.armDaily(app)
        clearCache()
        stale = true
        refreshNow(recents = true)
    }

    // ------------------------------------------------------------ Import

    private val importLog get() = File(app.filesDir, "time-import.txt")

    /**
     * Writes imported entries where the storage mode says (design §11): in daily-note mode into an `import`
     * region of each day's note that exists, and into the Waiting file (one file, read by the app and the plugin) for
     * days with no note, so an import never makes a pile of new notes.
     * Returns how many were written. Every line is listed on the phone, so Undo import removes exactly those.
     */
    suspend fun import(list: List<Imported>): Int = work {
        require(linked) { "Link your vault first, then import." }
        val log = StringBuilder()
        var n = 0
        val byFile = LinkedHashMap<String, Pair<Boolean, MutableList<Imported>>>()
        for (x in list) {
            val (path, dayHeadings) = if (store.shared.storage == StorageMode.DailyNote) {
                val dp = store.dailyPathFor(x.date)
                if (io.readOrNull(dp) != null) dp to false else TimeStore.WAITING_PATH to true
            } else store.sourceFor(x.date).let { it.path to it.dayHeadings }
            byFile.getOrPut(path) { dayHeadings to ArrayList() }.second += x
        }
        for ((path, v) in byFile) {
            val (dayHeadings, items) = v
            if (io.readOrNull(path) == null) io.create(path, "---\ntags: [hours-log]\n---\n")
            io.process(path) { t ->
                val l = Lines(t)
                for (x in items) {
                    val have = TimeDoc.parseDoc(l, if (dayHeadings) "" else x.date).entries.any { it.device == IMPORT && it.id == x.entry.id && it.date == x.date }
                    if (!have) { TimeDoc.putEntry(l, IMPORT, x.date, x.entry, store.place(dayHeadings)); n++; log.append(path).append('\t').append(x.entry.id).append('\n') }
                }
                l.toString()
            }
        }
        runCatching { importLog.appendText(log.toString()) }
        stale = true; deep = true
        refreshNow(recents = true)
        n
    }

    /** True when there is an import to undo. */
    fun canUndoImport(): Boolean = importLog.length() > 0

    /** Removes exactly the lines the imports wrote. */
    suspend fun undoImport(): Int = work {
        val lines = runCatching { importLog.readLines() }.getOrDefault(emptyList()).mapNotNull { l -> l.split('\t').takeIf { it.size == 2 } }
        var n = 0
        for ((path, ids) in lines.groupBy({ it[0] }, { it[1] })) {
            if (io.readOrNull(path) == null) continue
            // Counted inside and added after: a vault write may run the change again on a fresher read.
            var here = 0
            io.process(path) { t ->
                val l = Lines(t)
                here = 0
                for (id in ids) if (TimeDoc.removeEntry(l, id, IMPORT)) here++
                // A line typed into the region by hand keeps the region (and itself).
                DataTools.dropIfEmpty(l, IMPORT)
                l.toString()
            }
            n += here
        }
        importLog.delete()
        stale = true; deep = true
        refreshNow(recents = true)
        n
    }

    companion object {
        /** The region imported lines go in: `%% hours import %%`. */
        const val IMPORT = "import"

        /** Days read at start, before anything shows: Log's first window and a month of Review. */
        const val WARM_DAYS = 62

        /** How far back the background keeps reading, a window of [WARM_STEP] days at a time. */
        const val YEAR_DAYS = 400
        const val WARM_STEP = 30

        /** Days per job when the recent window is read again. */
        const val CHUNK = 16
    }
}

/** A read that says "not there" instead of failing, for config files that may be missing or unreadable. */
fun TimeIo.readOrNull(path: String): String? = runCatching { read(path) }.getOrNull()
