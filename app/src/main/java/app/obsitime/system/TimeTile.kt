package app.obsitime.system

import app.obsi.core.time.notify.TimeActions
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsitime.ObsiTimeApp
import app.obsitime.R
import app.obsitime.ui.PickActivity
import kotlinx.coroutines.launch

/**
 * The Quick Settings tile (design §5.1, brief "An extension of the phone"): its label is what runs, the line
 * under it "since 14:10". It is a toggle, like the phone's own tiles:
 * - tap while tracking = Stop (the "How was it?" card follows, as from the notification);
 * - tap while idle = start the last path ("Tile starts the last path" on), else the picker over anything;
 * - long press = the app (MainActivity answers QS_TILE_PREFERENCES).
 * It reads the state only while the shade is open, and works on the lock screen: Stop needs no unlock, and the
 * picker shows over the lock screen.
 */
class TimeTile : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        draw()
    }

    private fun draw() {
        val app = applicationContext as? ObsiTimeApp ?: return
        val tile = qsTile ?: return
        val run = app.tracker.state.value.running
        tile.icon = Icon.createWithResource(this, R.drawable.ic_stat_time)
        // "Hide paths on the lock screen": the tile in the locked shade says only "Tracking".
        val hide = app.phone.value.privateLock && isLocked
        if (run != null) {
            tile.state = Tile.STATE_ACTIVE
            tile.label = if (hide) "Tracking" else TimePaths.leafOf(run.shown).ifEmpty { run.shown }
            if (Build.VERSION.SDK_INT >= 29) tile.subtitle = "since ${TimeActions.phoneClock(this)(run.start)}"
            tile.contentDescription = if (hide) "Tracking. Tap to stop." else "Tracking ${run.shown}. Tap to stop."
        } else {
            val last = if (app.phone.value.tileStartsLast && !hide) lastPath(app) else null
            tile.state = Tile.STATE_INACTIVE
            tile.label = "ObsiTime"
            if (Build.VERSION.SDK_INT >= 29) tile.subtitle = last?.let { "Start " + TimePaths.leafOf(it).ifEmpty { it } } ?: "Start"
            tile.contentDescription = last?.let { "Start $it" } ?: "Start tracking"
        }
        tile.updateTile()
    }

    override fun onClick() {
        super.onClick()
        val app = applicationContext as? ObsiTimeApp ?: return
        val s = app.tracker.state.value
        when (val tap = TileTap.of(s.running != null, app.phone.value.tileStartsLast, lastPath(app))) {
            TileTap.Stop -> app.tracker.scope.launch { app.tracker.stopNow(); draw() }
            is TileTap.StartLast -> {
                app.tracker.scope.launch { app.tracker.startNow(tap.path); draw() }
                Shortcuts.used(this, tap.path)
            }
            TileTap.Pick -> openPicker()
        }
    }

    /** The path that ran last: the last stop, else today's last entry, else the likeliest one. */
    private fun lastPath(app: ObsiTimeApp): String? {
        val s = app.tracker.state.value
        return app.phone.value.lastStop?.path?.takeIf { it.isNotBlank() }
            ?: s.today?.entries?.maxByOrNull { it.start }?.shown
            ?: s.recents.firstOrNull()
    }

    private fun openPicker() {
        val i = Intent(this, PickActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("from", "tile")
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 7300, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(i)
        }
    }

    companion object {
        /** Asks Android to redraw the tile soon (cheap; nothing happens when it is not in the shade). */
        fun ask(context: Context) {
            runCatching { requestListeningState(context, ComponentName(context, TimeTile::class.java)) }
        }
    }
}

/** What a tap on the tile does. Pure, so the rule is tested. */
sealed class TileTap {
    object Stop : TileTap()
    data class StartLast(val path: String) : TileTap()
    object Pick : TileTap()

    companion object {
        fun of(running: Boolean, startsLast: Boolean, last: String?): TileTap = when {
            running -> Stop
            startsLast && !last.isNullOrBlank() -> StartLast(last)
            else -> Pick
        }
    }
}
