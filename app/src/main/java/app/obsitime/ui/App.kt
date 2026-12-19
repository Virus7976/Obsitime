package app.obsitime.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ListAlt
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.ImportExport
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.obsi.core.time.notify.TimeLinks
import app.obsi.core.ui.FloatingTabs
import app.obsi.core.ui.Onboarding
import app.obsi.core.ui.ScreenTitle
import app.obsi.core.ui.SettingsEntry
import app.obsi.core.ui.SettingsScreen
import app.obsi.core.ui.Space
import app.obsi.core.ui.TabItem
import app.obsitime.ObsiTimeApp
import kotlinx.coroutines.launch

/** The pages behind the tabs. */
enum class Page { Settings, Storage, Reminders, Import, Paths, Data }

/** Shows a message with an action (Undo) at the bottom, from any screen. */
class Say(val host: SnackbarHostState, private val scope: kotlinx.coroutines.CoroutineScope) {
    fun show(text: String, action: String? = null, onAction: () -> Unit = {}) {
        scope.launch {
            host.currentSnackbarData?.dismiss()
            val r = host.showSnackbar(text, actionLabel = action, withDismissAction = action == null)
            if (r == androidx.compose.material3.SnackbarResult.ActionPerformed) onAction()
        }
    }
}

@Composable
fun TimeApp() {
    val app = LocalContext.current.applicationContext as ObsiTimeApp
    val settings by app.settings.state.collectAsState()
    val phone by app.phone.state.collectAsState()
    val state by app.tracker.state.collectAsState()
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    val say = remember { Say(snack, scope) }

    if (Onboarding.needed(settings) || !phone.onboarded) {
        TimeOnboarding(onDone = {
            app.phone.update { it.copy(onboarded = true) }
            scope.launch { runCatching { app.tracker.load() } }
        })
        return
    }

    var tab by rememberSaveable { mutableStateOf("today") }
    val stack = remember { mutableStateListOf<Page>() }
    var focusEntry by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showGaps by remember { mutableStateOf(false) }
    val link by MainActivity.link.collectAsState()
    LaunchedEffect(link) {
        val l = link ?: return@LaunchedEffect
        stack.clear()
        tab = "today"
        when (l.open) {
            TimeLinks.OPEN_ENTRY -> focusEntry = l.date to l.entry
            TimeLinks.OPEN_GAPS -> showGaps = true
        }
        MainActivity.link.value = null
    }
    LaunchedEffect(state.error) { state.error?.let { say.show(it); app.tracker.clearError() } }
    BackHandler(enabled = stack.isNotEmpty()) { stack.removeAt(stack.lastIndex) }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        AnimatedContent(stack.lastOrNull(), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "page") { page ->
            when (page) {
                null -> Column(Modifier.fillMaxSize().statusBarsPadding()) {
                    Row(Modifier.fillMaxWidth().padding(start = Space.gutter, end = Space.xs, top = Space.s), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { ScreenTitle(when (tab) { "log" -> "Log"; "review" -> "Review"; else -> "Today" }) }
                        if (tab == "today") {
                            val today = state.today?.date.orEmpty()
                            val off = today in state.shared.daysOff
                            MoreMenu(listOf((if (off) "Not a day off" else "Day off") to {
                                app.tracker.dayOff(off = !off)
                                say.show(if (off) "Reminders are back on" else "Day off. No reminders until tomorrow.")
                            }))
                        }
                        IconButton(onClick = { stack.add(Page.Paths) }) { Icon(Icons.Rounded.AccountTree, "Paths") }
                        IconButton(onClick = { stack.add(Page.Settings) }) { Icon(Icons.Rounded.Settings, "Settings") }
                    }
                    Box(Modifier.weight(1f)) {
                        when (tab) {
                            "log" -> LogScreen(say)
                            "review" -> ReviewScreen()
                            else -> TodayScreen(
                                say = say,
                                focus = focusEntry, onFocused = { focusEntry = null },
                                showGaps = showGaps, onGapsShown = { showGaps = false },
                                openSettings = { stack.add(Page.Settings) },
                            )
                        }
                    }
                }
                Page.Settings -> SettingsScreen(
                    onBack = { stack.removeAt(stack.lastIndex) },
                    onEditTemplate = {},
                    appPages = listOf(
                        SettingsEntry("storage", "Storage", "Daily notes, month or year files, totals", Icons.Rounded.Storage),
                        SettingsEntry("reminders", "Notifications", "How was it, nudges, evening check", Icons.Rounded.Notifications),
                        SettingsEntry("paths", "Paths", "Colours, names, favourites", Icons.Rounded.AccountTree),
                        SettingsEntry("data", "Your data", "Export, import, backup, automation", Icons.Rounded.ImportExport),
                    ),
                    onAppPage = { id -> stack.add(when (id) { "storage" -> Page.Storage; "reminders" -> Page.Reminders; "data" -> Page.Data; "import" -> Page.Import; else -> Page.Paths }) },
                )
                Page.Storage -> StorageScreen(say, onBack = { stack.removeAt(stack.lastIndex) })
                Page.Reminders -> RemindersScreen(onBack = { stack.removeAt(stack.lastIndex) })
                Page.Import -> ImportScreen(say, onBack = { stack.removeAt(stack.lastIndex) })
                Page.Data -> DataScreen(say, onBack = { stack.removeAt(stack.lastIndex) }, openImport = { stack.add(Page.Import) })
                Page.Paths -> PathsScreen(say, onBack = { stack.removeAt(stack.lastIndex) })
            }
        }
        if (stack.isEmpty()) FloatingTabs(
            tabs = listOf(
                TabItem("today", "Today", Icons.Rounded.Today),
                TabItem("log", "Log", Icons.AutoMirrored.Rounded.ListAlt),
                TabItem("review", "Review", Icons.Rounded.Insights),
            ),
            selected = tab,
            onSelect = { tab = it },
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 48.dp, vertical = Space.s),
        )
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 76.dp))
    }
}
