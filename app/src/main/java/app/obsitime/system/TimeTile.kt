package app.obsitime.system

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
 * The Quick Settings tile (design §5.1): its label is what runs, the line under it "since 14:10". A tap opens
 * the picker over whatever is on screen. It reads the state only while the shade is open.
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
        if (run != null) {
            tile.state = Tile.STATE_ACTIVE
            tile.label = TimePaths.leafOf(run.shown).ifEmpty { run.shown }
            if (Build.VERSION.SDK_INT >= 29) tile.subtitle = "since ${TimeDates.hhmm(run.start)}"
            tile.contentDescription = "Tracking ${run.shown}"
        } else {
            tile.state = Tile.STATE_INACTIVE
            tile.label = "ObsiTime"
            if (Build.VERSION.SDK_INT >= 29) tile.subtitle = "Start"
            tile.contentDescription = "Start tracking"
        }
        tile.updateTile()
    }

    override fun onClick() {
        super.onClick()
        val app = applicationContext as? ObsiTimeApp ?: return
        val s = app.tracker.state.value
        // Nothing ran today and the setting says so: start the last path in one tap.
        if (app.phone.value.tileStartsLast && s.running == null && s.today?.entries.isNullOrEmpty()) {
            s.recents.firstOrNull()?.let { p -> app.tracker.scope.launch { app.tracker.startNow(p); draw() }; return }
        }
        val i = Intent(this, PickActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("from", "tile")
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 7300, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION")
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
