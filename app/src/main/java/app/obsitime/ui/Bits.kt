package app.obsitime.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.obsi.core.time.notify.TimeActions
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.MarginaliaTheme
import app.obsitime.ObsiTimeApp

/** The app in core's theme (look, colours and motion from Settings › Look, shared with the other Obsi apps). */
@Composable
fun TimeTheme(content: @Composable () -> Unit) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val s by app.settings.state.collectAsState()
    MarginaliaTheme(s, content)
}

/** A row with a switch. The whole row toggles it. */
@Composable
fun SwitchRow(title: String, subtitle: String? = null, on: Boolean, onChange: (Boolean) -> Unit) {
    ListRow(title = title, subtitle = subtitle, onClick = { onChange(!on) }, trailing = { Switch(checked = on, onCheckedChange = onChange) })
}

/** "Bad · OK · Good" as three soft pills; the picked one is filled. */
@Composable
fun RatingPills(rating: Int?, onRate: (Int?) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Bad" to TimeActions.BAD, "OK" to TimeActions.OK, "Good" to TimeActions.GOOD).forEach { (label, r) ->
            val picked = rating != null && faceOf(rating) == r
            val bg by animateColorAsState(if (picked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest, label = "rate")
            Surface(
                onClick = { onRate(if (picked) null else r) },
                shape = CircleShape, color = bg,
                contentColor = if (picked) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.heightIn(min = 40.dp).semantics { contentDescription = if (picked) "$label, picked" else label },
            ) { Box(Modifier.padding(horizontal = 18.dp, vertical = 10.dp), contentAlignment = Alignment.Center) { Text(label, style = MaterialTheme.typography.labelLarge) } }
        }
    }
}

/** A 1–5 rating as one of the three faces (1–2 Bad, 3 OK, 4–5 Good). */
fun faceOf(r: Int): Int = when { r <= 2 -> TimeActions.BAD; r == 3 -> TimeActions.OK; else -> TimeActions.GOOD }

/** "Bad", "OK", "Good" for a rating. */
fun faceName(r: Int?): String? = r?.let { when (faceOf(it)) { TimeActions.BAD -> "Bad"; TimeActions.OK -> "OK"; else -> "Good" } }

/** A small round tinted label, like a rating or "Moved". */
@Composable
fun Tag(text: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Box(
        modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) { Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
}
