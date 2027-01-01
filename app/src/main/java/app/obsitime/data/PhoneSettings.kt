package app.obsitime.data

import android.content.Context
import app.obsi.core.data.StoreFiles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** How one Tasks widget is set up. */
@Serializable
data class TasksConfig(
    /** Only paths under this one ("" = all). */
    val folder: String = "",
    /** Favourites only, or favourites then recents. */
    val withRecents: Boolean = true,
    /** "favourites" (favourites, then recents) · "recent" (most likely first) · "last" (last used first) · "name" (A to Z). */
    val order: String = "favourites",
    /** Your own list, in your order. When it has paths, the widget shows them first, as they are here. */
    val pinned: List<String> = emptyList(),
    /** The "Start…" bar at the top, which opens the path search. */
    val showStart: Boolean = true,
    /** Today's line under it. */
    val showStrip: Boolean = true,
    /** "Updated" and Refresh at the bottom. */
    val showFooter: Boolean = true,
)

/** What the last stop left to do: the widget's rating row, and the reflection to answer. */
@Serializable
data class LastStop(val date: String, val id: String, val path: String, val minutes: Int, val at: Long, val rated: Int? = null)

/**
 * Settings that belong to this phone only, never the vault (design §13): the device name, which reminders are
 * on, the lock-screen choice, widgets, favourites. Shared settings (storage, keys, when to ask) are in
 * `Obsi/ObsiTime/ObsiTime.md` instead, so the desktop plugin sees the same.
 */
@Serializable
data class PhoneSettings(
    /** This phone's region name in the notes: `%% hours phone %%`. */
    val device: String = "phone",
    val nudges: Boolean = true,
    val evening: Boolean = true,
    /** "21:00". */
    val eveningAt: String = "21:00",
    /** Make today's daily note every morning at [morningNoteAt], even when nothing is tracked (Settings › Storage). */
    val morningNote: Boolean = false,
    /** "06:00". */
    val morningNoteAt: String = "06:00",
    /** Hide the path on the lock screen. */
    val privateLock: Boolean = false,
    /** Ask Android 16 to show the timer as a Live Update: always open at the top of the shade and the lock screen. */
    val liveUpdate: Boolean = false,
    /** The tile starts the last path when nothing ran today, instead of opening the picker. */
    val tileStartsLast: Boolean = false,
    val favourites: List<String> = emptyList(),
    /** Settings › Widgets › Widget suggestions: [WidgetPicks.LEARN], [WidgetPicks.PINNED] or [WidgetPicks.RECENT]. */
    val widgetPicks: String = WidgetPicks.LEARN,
    /** Tasks widgets by widget id. */
    val tasks: Map<Int, TasksConfig> = emptyMap(),
    /** 1×1 widgets by widget id: the path each one starts. */
    val oneTask: Map<Int, String> = emptyMap(),
    /** The running notification was swiped away; not posted again until the next start (a Live Update rule). */
    val dismissedId: String = "",
    val lastStop: LastStop? = null,
    /** The nudge step for the current gap: 0, 1, 2, then 3 = quiet. */
    val nudgeStep: Int = 0,
    /** When the current gap began (the last stop), ms. 0 = no gap is being watched. */
    val gapSince: Long = 0L,
    /** "Quiet today" on a nudge or the evening card: no more of them on this phone that day. Not a day off. */
    val quietDate: String = "",
    /** "Start for 25 min": the run it is for and how long, so Stop can show a ring filling toward the ping. */
    val focusId: String = "",
    val focusMinutes: Int = 0,
    /** The day the evening check went out, so it goes once. */
    val eveningSent: String = "",
    /** ObsiTime's own first-run steps (storage, starting paths) are done. */
    val onboarded: Boolean = false,
    /** The last shared settings and path rows read, so the first screen and the widgets need no file read. */
    val cachedShared: String = "",
    /** "Usually Reading now": offer the usual task at its usual time (learned from your days, no AI). */
    val usual: Boolean = true,
    /** Paths never offered at their usual time ("Stop asking" on the notification), as written. */
    val usualOff: List<String> = emptyList(),
    /** Usual times already offered today, as "date|key@slot", so each is offered once. */
    val usualAsked: List<String> = emptyList(),
    /** The path each calendar event title fills a gap with, by [app.obsitime.data.CalendarFill.titleKey]. */
    val calendarPaths: Map<String, String> = emptyMap(),
    /** The calendars left out of gap filling, by calendar id. */
    val calendarsOff: List<Long> = emptyList(),
    /** Offer "Use your calendar" when filling a gap. Off once calendar access was refused. */
    val calendarOffer: Boolean = true,
    /** The running card is folded to one slim line (swipe it down, its handle, or Ctrl + H), so the whole day shows. */
    val cardFolded: Boolean = false,
    /** Settings › Plan: the view the Plan page opens in, [PlanGrid.DAY_VIEW], [PlanGrid.THREE_DAYS] or [PlanGrid.WEEK]. */
    val planView: String = PlanGrid.DAY_VIEW,
    /** How many days ahead the Plan page goes; 0 = any day. */
    val planAhead: Int = 0,
    /** The hours the grid shows (it still stretches to fit a block or now). */
    val planDayStart: Int = 7,
    val planDayEnd: Int = 24,
    /** The grid's slot in minutes (15, 30 or 60): taps, drags and resizes snap to it. */
    val planSlot: Int = 30,
    /** How long a new block is when you tap instead of drag. */
    val planLength: Int = 30,
    /**
     * Old: the week view started on Monday (else Sunday), on this phone only. Weeks now start where the shared
     * `week-start` says; a phone that had Sunday writes `week-start: sun` once ([weekStartMoved]). Kept so old
     * settings files still read.
     */
    val planWeekMonday: Boolean = true,
    /** Each block shows how much of it you tracked, as a thin bar. */
    val planTracked: Boolean = true,
    /** The line at the time it is now. */
    val planNowLine: Boolean = true,
    /** The Plan grid's zoom, from a pinch or a double tap on the hours ([GridZoom]): 0.5 to 8, 1 as it came. */
    val planZoom: Float = 1f,
    /** A buzz when a task starts, switches or stops, from anywhere: [Buzz.OFF], [Buzz.LIGHT] or [Buzz.STRONG]. */
    val buzz: String = Buzz.LIGHT,
    /** A buzz when a block on today's plan starts or ends. */
    val planBuzz: Boolean = false,
    /** The lock screen shows the whole card, not just the task and the time ([LockScreen]). */
    val lockFull: Boolean = false,
    /** Turn Do Not Disturb on while a critical block runs (needs Do Not Disturb access). */
    val criticalDnd: Boolean = false,
    /** ObsiTime turned Do Not Disturb on for a critical block, so it may turn it off at the end. */
    val dndByUs: Boolean = false,
    /** Settings › Wallpaper: [WallLayout.RING], [WallLayout.BAR] or [WallLayout.PLAIN]. */
    val wallStyle: String = WallLayout.RING,
    /** The running task and its time on the wallpaper. */
    val wallRunning: Boolean = true,
    /** Today's plan as faint shapes under what you tracked. */
    val wallPlan: Boolean = true,
    /** On the lock screen: shapes at half strength, no plan, no running task. */
    val wallDimLock: Boolean = false,
    /** The background, "#AARRGGBB", or "" to follow the phone's light or dark look. */
    val wallBg: String = "",
    /** Settings › Goals: an evening reminder when a daily goal is still open. Off until turned on. */
    val goalNudge: Boolean = false,
    /** "20:00". */
    val goalNudgeAt: String = "20:00",
    /** The day the goal reminder went out, so it goes once. */
    val goalNudgeSent: String = "",
    /** Settings › Wallpaper › Size: [WallLayout.SMALL], [WallLayout.MEDIUM] or [WallLayout.LARGE]. */
    val wallSize: String = WallLayout.SIZE_DEFAULT,
    /** Settings › Wallpaper › Position: [WallLayout.TOP], [WallLayout.MIDDLE] or [WallLayout.BOTTOM]. */
    val wallPos: String = WallLayout.POS_DEFAULT,
    /** Settings › Notifications › Review the day: the evening reminder to review the day. */
    val reviewNudge: Boolean = true,
    /** Settings › Notifications › Review from: "HH:MM", or "" to follow Hours' shared `rate-at`. */
    val reviewAt: String = "",
    /** Settings › Notifications › Wording: "varied" (fresh words each time) or "plain" (the same words every time). */
    val wording: String = "varied",
    /** A card when a planned block ends while its task still runs, with what comes next. */
    val planEnds: Boolean = true,
    /** When nothing is tracked: [NotTracking.NOTICE], BUZZ, RAMP or OFF ([nudges] off also means off). */
    val notTracking: String = NotTracking.NOTICE,
    /** Minutes with nothing running before the first reminder; then twice and four times that. */
    val notTrackingAfter: Int = 20,
    /** "Not now" on the reminder holds it back until this time, ms. */
    val nudgeSnooze: Long = 0L,
    /** Settings › Plan › Fill empty days by themselves: an empty day takes its weekday's template without a tap. */
    val planFillEmpty: Boolean = false,
    /** The days filled by themselves, from yesterday on (a day filled once, then emptied by hand, is never filled again). */
    val planFilled: List<String> = emptyList(),
    /** Settings › Alarm: wake up for the plan. Off until turned on. */
    val wakeOn: Boolean = false,
    /** Minutes before the first block it rings, 0 to [WakePlan.LEAD_MAX]. */
    val wakeLead: Int = 30,
    /** The weekdays it rings on, ISO numbers (1 = Monday). */
    val wakeDays: List<Int> = listOf(1, 2, 3, 4, 5, 6, 7),
    /** Ring at [wakeFallbackAt] on a day with no plan. */
    val wakeFallback: Boolean = false,
    val wakeFallbackAt: String = "07:00",
    /** The date whose alarm "Skip" turned off. */
    val wakeSkip: String = "",
    /** The ringtone's address, "" = the phone's alarm sound, [WAKE_SILENT] = buzz only. */
    val wakeSound: String = "",
    val wakeVibrate: Boolean = true,
    /** Gentle start: seconds it buzzes and then grows from quiet to full. 0 = full at once. */
    val wakeRamp: Int = 60,
    /** [WakeMission.BUTTON], [WakeMission.CODE] or [WakeMission.NFC]. */
    val wakeMission: String = WakeMission.BUTTON,
    /** The saved code's or tag's hash ([WakeMission.hash]), and what it is ("QR code", "Barcode", "NFC tag"). */
    val wakeCode: String = "",
    val wakeCodeKind: String = "",
    val wakeSnooze: Boolean = false,
    val wakeSnoozeMin: Int = 9,
    val wakeSnoozeMax: Int = 2,
    /** Minutes it rings before it stops on its own and says so. */
    val wakeLimit: Int = 30,
    /** Stopping it starts the first block. */
    val wakeStartBlock: Boolean = true,
    /** Stay quiet when something is already being tracked at ring time. */
    val wakeQuietIfTracking: Boolean = true,
    /** Only ring at home: the home Wi-Fi networks by router ([WakeHome.idOf]). */
    val wakeHome: Boolean = false,
    val wakeHomes: List<String> = emptyList(),
    /** The evening notice ("Alarm at 6:30 for Gym") and when it comes. */
    val wakeNotice: Boolean = true,
    val wakeNoticeAt: String = "21:00",
    /** The alarm set now, so screens show it without reading the plan. */
    val wakeNext: WakeNext? = null,
    /** The date the evening check found you away for ("You're away"), and the date "Turn it on" kept anyway. */
    val wakeAway: String = "",
    val wakeAwayOk: String = "",
    /** Snoozes used for the ringing alarm's date, as "date|count". */
    val wakeSnoozed: String = "",
    /** The evening notice as last shown, so its buttons can redraw it ([EveningDigest]). */
    val eveningCard: EveningDigest.Card? = null,
    /** When the wake alarm was last stopped by hand, ms: reminders wait an hour after it ([NotTracking.sleeping]). */
    val wakeWokeAt: Long = 0L,
    /** Notifications were asked for again in context (the first Start, or turning a reminder on), so not again. */
    val notifyAsked: Boolean = false,
    /** The date the wake alarm last rang (not a snooze or a test), so it rings once a day. */
    val wakeRang: String = "",
    /** "Your alarm is off: allow alarms" was said, so it is said once until alarms are allowed again. */
    val wakeExactSaid: Boolean = false,
    /** "Your alarm can't cover the lock screen" was said, so it is said once until the ring screen can open again. */
    val wakeFullSaid: Boolean = false,
    /** The day "Alarm volume is low" (or Do Not Disturb's Total silence) was last said, so once a day; "" when fine. */
    val wakeVolSaid: String = "",
    /** Settings › Alarm › Lowest ring volume, percent of full ([WakeVolume.LIFTS]); 0 lifts only a muted volume, to half. */
    val wakeVolumeMin: Int = 0,
    /** Settings › Screens › Lock screen › Off: the running card never shows on the lock screen ([LockScreen.OFF]). */
    val lockHidden: Boolean = false,
    /** Settings › Screens › Screen saver: on, so picking ObsiTime in the phone's screen saver settings just works. */
    val saverOn: Boolean = true,
    /** What the screen saver shows: [Saver.RING] or [Saver.CLOCK]. */
    val saverShow: String = Saver.RING,
    /** Settings › Screens › Wallpaper › Kind: [WallPick.LIVE] or [WallPick.PICTURE] (a still image, set again on change). */
    val wallKind: String = WallPick.LIVE,
    /** Settings › Screens › Wallpaper › Show on: [WallPick.HOME], [WallPick.LOCK] or [WallPick.BOTH]. */
    val wallWhere: String = WallPick.BOTH,
    /** The ids the phone gave the pictures we set (0 = none there), so a wallpaper picked since stops the refresh. */
    val wallPicHome: Int = 0,
    val wallPicLock: Int = 0,
    /** What the last picture on each screen drew ([WallPick.key]), so the same one is never set twice. */
    val wallPicKeyHome: Long = 0L,
    val wallPicKeyLock: Long = 0L,
    /** You set the wallpaper and have not removed it: when it is not on the phone, something else replaced it. */
    val wallWanted: Boolean = false,
    /** Entries already asked for details at their stop, as "date|id" (today's and yesterday's only), so never twice. */
    val detailsAsked: List<String> = emptyList(),
    /** Entries skipped in the evening review's Add details, as "date|id", so the review does not offer them again. */
    val detailsSkipped: List<String> = emptyList(),
    /** [planWeekMonday] has been carried to the shared `week-start` (once; a Sunday phone wrote `week-start: sun`). */
    val weekStartMoved: Boolean = false,
    /** Before learned setup ([learned]): the day an offer last showed and which one. Read by nothing now; kept so old files read. */
    val offerDate: String = "",
    val offerId: String = "",
    val offerShows: Int = 0,
    /** Break reminders ([BreakNudge]): the stretch (its start, ms) the "2h without a break" line was shown for. */
    val breakShownFor: Long = 0L,
    /** Snooze 15 on the break line: quiet until then, ms. */
    val breakSnooze: Long = 0L,
    /** The break line is on the running card now. */
    val breakShowing: Boolean = false,
    /** The words of that line, picked when it came, so it reads the same each time the card redraws. */
    val breakText: String = "",
    /** Dates of very short entries you deleted or did not keep (last 60), for the "Shortest entry" setup tip ([MinEntry]). */
    val shortGone: List<String> = emptyList(),
    /** Alongside paths running now ([Alongside.Run], encoded): the time log holds one running entry, so these wait here. */
    val alongRuns: List<String> = emptyList(),
    /** Finished alongside runs waiting for the log's running entry to end before they are written ([Alongside.Done]). */
    val alongDone: List<String> = emptyList(),
    /** Learned setup ([LearnedSetup]): the offers shown and how each was answered. Travels to a new phone. */
    val learned: LearnedMemory = LearnedMemory(),
    /** Settings › Paths › Setup tips: learned-setup offers on (true) or never (false). */
    val setupTips: Boolean = true,
    /** Fresh start: when it was set (ms, for its one-day Undo) and the `learn-from` it replaced ("" = all days). */
    val freshAt: Long = 0L,
    val freshBefore: String = "",
    /** The day whose one thing was set (from the evening card or Review), so the card stops offering the reply. */
    val oneThingFor: String = "",
    /** Settings › Screens: the day's one thing shows on the wallpaper, the screen saver and the alarm screen. */
    val screensOneThing: Boolean = true,
    /** Daily tasks done by tracked time that must not be ticked again today, as "date|key" ([Pyramid.held]). */
    val autoHeld: List<String> = emptyList(),
)

/** The wake alarm that is set: the day it is for, when it rings (ms), and the block it wakes you for. */
@Serializable
data class WakeNext(val date: String, val at: Long, val path: String = "", val blockStart: Int = -1, val exact: Boolean = true)

const val WAKE_SILENT = "silent"

/** [PhoneSettings] in `filesDir/time-phone.json`, written atomically. */
class PhoneStore(context: Context) {
    private val file = File(context.filesDir, "time-phone.json")
    private val backup = File(context.filesDir, "time-phone.json.bak")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _state = MutableStateFlow(
        StoreFiles.read(file, backup) { json.decodeFromString(PhoneSettings.serializer(), it) } ?: PhoneSettings(),
    )
    val state: StateFlow<PhoneSettings> = _state.asStateFlow()
    val value: PhoneSettings get() = _state.value

    @Synchronized
    fun update(fn: (PhoneSettings) -> PhoneSettings) {
        val next = fn(_state.value)
        if (next == _state.value) return
        _state.value = next
        runCatching { StoreFiles.write(file, backup, json.encodeToString(PhoneSettings.serializer(), next)) }
    }
}
