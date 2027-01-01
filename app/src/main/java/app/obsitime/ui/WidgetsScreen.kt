package app.obsitime.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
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
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.Section
import app.obsitime.ObsiTimeApp
import app.obsitime.data.TasksConfig
import app.obsitime.data.WidgetPicks
import app.obsitime.widget.Widgets
import kotlinx.coroutines.launch
import app.obsitime.widget.TasksWidget
import app.obsitime.widget.WidgetConfigActivity

/**
 * Settings › Widgets: every ObsiTime widget on the home screen, each one tap from its setup page (the same page a
 * long press on the widget opens), and a button to add a new Tasks widget.
 */
@Composable
fun WidgetsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as ObsiTimeApp
    val phone by app.phone.state.collectAsState()
    // Read again when you come back from the setup page or the home screen.
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose {} }
    val m = remember { AppWidgetManager.getInstance(ctx) }
    val tasks = remember(tick) { ids(ctx, m, TasksWidget::class.java) }
    val canPin = remember { Build.VERSION.SDK_INT >= 26 && m.isRequestPinAppWidgetSupported }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
        DataPageTop("Widgets", onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 40.dp)) {
            // What the Now widget's buttons and the top of each Tasks list offer. Learned on this phone, no AI.
            Section("Suggestions", footer = WidgetPicks.words(phone.widgetPicks)) {
                ChoiceRow("Widget suggestions", WidgetPicks.CHOICES, WidgetPicks.of(phone.widgetPicks)) { v ->
                    app.phone.update { it.copy(widgetPicks = v) }
                    app.tracker.scope.launch { Widgets.refreshAll(app) }
                }
            }
            Section(
                "Tasks widgets",
                footer = if (tasks.isEmpty()) "None on your home screen yet."
                else "Tap one to choose its paths, their order and which parts show. A long press on the widget opens the same page.",
            ) {
                tasks.forEachIndexed { i, wid ->
                    val c = phone.tasks[wid] ?: TasksConfig()
                    ListRow(
                        if (tasks.size > 1) "Tasks widget ${i + 1}" else "Tasks widget",
                        subtitle = summary(c), icon = Icons.Rounded.Widgets,
                        onClick = { open(ctx, wid) },
                    )
                }
                if (canPin) ListRow("Add a Tasks widget", icon = Icons.Rounded.Add, onClick = {
                    runCatching { m.requestPinAppWidget(ComponentName(ctx, TasksWidget::class.java), null, null) }
                })
            }
        }
    }
}

private fun ids(ctx: Context, m: AppWidgetManager, cls: Class<*>): List<Int> =
    runCatching { m.getAppWidgetIds(ComponentName(ctx, cls)).toList() }.getOrDefault(emptyList())

private fun open(ctx: Context, wid: Int) {
    runCatching {
        ctx.startActivity(Intent(ctx, WidgetConfigActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, wid))
    }
}

/** One line on what a Tasks widget shows: "Your list of 4 · Last used · No Start bar". */
internal fun summary(c: TasksConfig): String = listOfNotNull(
    if (c.pinned.isNotEmpty()) "Your list of ${c.pinned.size}" else null,
    c.folder.ifEmpty { null }?.let { "Under $it" },
    when (c.order) { "last" -> "Last used"; "recent" -> "Most likely now"; "name" -> "A to Z"; else -> "Suggestions, then favourites" },
    if (!c.showStart) "No Start bar" else null,
    if (!c.showStrip) "No line" else null,
    if (!c.showFooter) "No Refresh" else null,
).joinToString(" · ")
