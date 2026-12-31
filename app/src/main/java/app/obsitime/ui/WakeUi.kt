package app.obsitime.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.obsitime.ObsiTimeApp
import app.obsitime.system.WakeAlarm

/** The wake alarm on the app's own screens: a small mark on the block it wakes you for, never a pill of its own. */
object WakeUi {
    /** "6:30" when the wake alarm is set for the block at [start] on [date], else null. */
    @Composable
    fun alarmFor(date: String, start: Int): String? {
        val app = LocalContext.current.applicationContext as? ObsiTimeApp ?: return null
        val p by app.phone.state.collectAsState()
        val n = p.wakeNext ?: return null
        if (!p.wakeOn || n.date != date || n.blockStart != start || n.date == p.wakeSkip) return null
        return WakeAlarm.clock(n.at)
    }
}

/** The alarm clock mark, in the block's quiet text colour. */
@Composable
fun AlarmMark(size: Dp) = Icon(Icons.Rounded.Alarm, null, Modifier.padding(end = 3.dp).size(size), tint = MaterialTheme.colorScheme.onSurfaceVariant)
