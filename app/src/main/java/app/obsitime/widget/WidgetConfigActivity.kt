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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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

/** [list] with the item at [i] moved one place by [by] (-1 up, 1 down). */
internal fun <T> move(list: List<T>, i: Int, by: Int): List<T> {
    val j = i + by
    if (i !in list.indices || j !in list.indices) return list
    return list.toMutableList().also { val t = it[i]; it[i] = it[j]; it[j] = t }
}

/**
 * Sets up a widget when it is added, and again from a long press (Android 12+: "reconfigurable").
 * Tasks: your own list in your order, which part of the tree, recents or not, the order, and which parts show.
 * One task: which path. Settings › Widgets opens it too.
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
                        // "folder": pick "Only under". "pin": add a path to your list.
                        var pick by remember { mutableStateOf<String?>(null) }
                        // Back in a picker returns to this page, with your changes; it never drops them.
                        androidx.activity.compose.BackHandler(enabled = pick != null) { pick = null }
                        when (pick) {
                            "folder" -> PathPicker(
                                known = s.known, recents = emptyList(), rows = s.rows, title = "Only under",
                                onPick = { p, _ -> c = c.copy(folder = TimePaths.cleanPath(p)); pick = null },
                                onBack = { pick = null },
                            )
                            "pin" -> PathPicker(
                                known = s.known, recents = s.recents, rows = s.rows, title = "Add to your list",
                                onPick = { p, _ ->
                                    val path = TimePaths.cleanPath(p)
                                    if (path.isNotBlank() && c.pinned.none { TimePaths.keyOf(it) == TimePaths.keyOf(path) }) c = c.copy(pinned = c.pinned + path)
                                    pick = null
                                },
                                onBack = { pick = null },
                            )
                            else -> Column(Modifier.verticalScroll(rememberScrollState())) {
                                SheetHeader("Tasks widget", onBack = { finish() })
                                Section(
                                    "Your list",
                                    footer = if (c.pinned.isEmpty()) "Add paths to show them first, in your order. Empty: the widget picks for you."
                                    else "These show first, in this order.",
                                ) {
                                    c.pinned.forEachIndexed { i, path ->
                                        ListRow(TimePaths.leafOf(path).ifEmpty { path }, subtitle = TimePaths.parentOf(path).ifEmpty { null }, trailing = {
                                            IconButton(onClick = { c = c.copy(pinned = move(c.pinned, i, -1)) }, enabled = i > 0) {
                                                Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Move up")
                                            }
                                            IconButton(onClick = { c = c.copy(pinned = move(c.pinned, i, 1)) }, enabled = i < c.pinned.lastIndex) {
                                                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Move down")
                                            }
                                            IconButton(onClick = { c = c.copy(pinned = c.pinned.filterIndexed { j, _ -> j != i }) }) {
                                                Icon(Icons.Rounded.Close, contentDescription = "Remove")
                                            }
                                        })
                                    }
                                    ListRow("Add a path", icon = Icons.Rounded.Add, onClick = { pick = "pin" })
                                }
                                Section("Show") {
                                    ListRow("Paths", value = c.folder.ifEmpty { "All" }, onClick = { pick = "folder" })
                                    if (c.folder.isNotEmpty()) ListRow("Show all paths", onClick = { c = c.copy(folder = "") })
                                    SwitchRow(
                                        if (c.pinned.isEmpty()) "Recent paths too" else "More paths after your list",
                                        if (c.pinned.isEmpty()) "Off: only your favourites" else "Off: only your list", c.withRecents,
                                    ) { c = c.copy(withRecents = it) }
                                }
                                Section(if (c.pinned.isEmpty()) "Order" else "Order after your list") {
                                    listOf("favourites" to "Suggestions, then favourites", "last" to "Last used", "recent" to "Most likely now", "name" to "A to Z").forEach { (id, label) ->
                                        ListRow(label, value = if (c.order == id) "✓" else null, onClick = { c = c.copy(order = id) })
                                    }
                                }
                                Section("Parts") {
                                    SwitchRow("Start bar", "Opens search to start any path", c.showStart) { c = c.copy(showStart = it) }
                                    SwitchRow("Today's line", "What you tracked today, in colour", c.showStrip) { c = c.copy(showStrip = it) }
                                    SwitchRow("Updated and Refresh", "The line at the bottom", c.showFooter) { c = c.copy(showFooter = it) }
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
}
