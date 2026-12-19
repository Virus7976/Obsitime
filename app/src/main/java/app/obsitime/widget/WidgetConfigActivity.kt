package app.obsitime.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.obsi.core.time.TimePaths
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.PathPicker
import app.obsi.core.ui.PillButton
import app.obsi.core.ui.Section
import app.obsi.core.ui.SheetHeader
import app.obsi.core.ui.Space
import app.obsitime.ObsiTimeApp
import app.obsitime.data.TasksConfig
import app.obsitime.ui.SwitchRow
import app.obsitime.ui.TimeTheme

/**
 * Sets up a widget when it is added, and again from a long press (Android 12+: "reconfigurable").
 * Tasks: which part of the tree, favourites only or with recents, the order. One task: which path.
 */
class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val wid = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (wid == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }
        // Backing out leaves the widget not added (Android's rule), unless it is set up already.
        setResult(Activity.RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, wid))
        val app = application as ObsiTimeApp
        val m = AppWidgetManager.getInstance(this)
        val provider = m.getAppWidgetInfo(wid)?.provider?.className.orEmpty()
        fun done() {
            when {
                provider.endsWith("OneTaskWidget") -> Widgets.drawOne(app, m, wid)
                else -> Widgets.drawTasks(app, m, wid)
            }
            setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, wid))
            finish()
        }
        setContent {
            TimeTheme {
                val s by app.tracker.state.collectAsState()
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding().navigationBarsPadding()) {
                    if (provider.endsWith("OneTaskWidget")) {
                        PathPicker(
                            known = s.known, recents = s.recents, rows = s.rows,
                            title = "Pick a path",
                            onPick = { p, _ -> app.phone.update { it.copy(oneTask = it.oneTask + (wid to p)) }; done() },
                            onBack = { finish() },
                        )
                    } else {
                        var c by remember { mutableStateOf(app.phone.value.tasks[wid] ?: TasksConfig()) }
                        var pickFolder by remember { mutableStateOf(false) }
                        if (pickFolder) {
                            PathPicker(
                                known = s.known, recents = emptyList(), rows = s.rows, title = "Only under",
                                onPick = { p, _ -> c = c.copy(folder = TimePaths.cleanPath(p)); pickFolder = false },
                                onBack = { pickFolder = false },
                            )
                        } else Column(Modifier.verticalScroll(rememberScrollState())) {
                            SheetHeader("Tasks widget", onBack = { finish() })
                            Section("Show") {
                                ListRow("Paths", value = c.folder.ifEmpty { "All" }, onClick = { pickFolder = true })
                                if (c.folder.isNotEmpty()) ListRow("Show all paths", onClick = { c = c.copy(folder = "") })
                                SwitchRow("Recent paths too", "Off: only your favourites", c.withRecents) { c = c.copy(withRecents = it) }
                            }
                            Section("Order") {
                                listOf("favourites" to "Favourites first", "recent" to "Most likely now", "name" to "A to Z").forEach { (id, label) ->
                                    ListRow(label, value = if (c.order == id) "✓" else null, onClick = { c = c.copy(order = id) })
                                }
                            }
                            PillButton("Done", {
                                app.phone.update { it.copy(tasks = it.tasks + (wid to c)) }
                                done()
                            }, Modifier.padding(Space.l))
                        }
                    }
                }
            }
        }
    }
}
