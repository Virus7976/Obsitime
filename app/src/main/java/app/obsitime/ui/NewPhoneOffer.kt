package app.obsitime.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.obsi.core.ui.GroupCard
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.RowAction
import app.obsi.core.ui.Space
import app.obsitime.ObsiTimeApp
import app.obsitime.data.PhoneBackup
import app.obsitime.system.PhoneBackupSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * On a new phone that opened a vault with another phone's settings in it: one line on Today, "Use the settings
 * from your other phone?", Yes or Not now. Shows once; Not now is remembered on every device. Draws nothing
 * when there is nothing to ask.
 */
@Composable
fun NewPhoneOffer(say: Say) {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    var gone by remember { mutableStateOf(false) }
    val offer by produceState<PhoneBackup.Read?>(null) {
        value = withContext(Dispatchers.IO) { runCatching { PhoneBackupSync.offer(app) }.getOrNull() }
    }
    val r = offer ?: return
    if (gone) return
    GroupCard(Modifier.padding(bottom = Space.s)) {
        ListRow("Use the settings from your other phone?", trailing = {
            RowAction("Yes", {
                gone = true
                val before = PhoneBackupSync.accept(app, r)
                say.show("Done", "Undo") { PhoneBackupSync.undo(app, before) }
            })
            RowAction("Not now", {
                gone = true
                PhoneBackupSync.decline(app, r)
            })
        })
    }
}
