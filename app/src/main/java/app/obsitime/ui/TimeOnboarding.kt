package app.obsitime.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.obsi.core.time.StorageMode
import app.obsi.core.time.TimePaths
import app.obsi.core.ui.ChoiceCards
import app.obsi.core.ui.OnboardingScreen
import app.obsi.core.ui.OnboardingStep
import app.obsi.core.ui.PillButton
import app.obsi.core.ui.Space
import app.obsitime.ObsiTimeApp

/** Starting paths to pick from on the first run. Typed ones work the same; these only save typing. */
val STARTERS = listOf("Work", "School", "Exercise", "Reading", "Eat", "Sleep", "Phone", "Chores", "Friends", "Commute", "Rest", "Hobby")

/**
 * The first run: the vault (core's step), where entries go, a few paths to start with, and notifications.
 * Every step can be changed later in Settings.
 */
@Composable
fun TimeOnboarding(onDone: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as ObsiTimeApp
    val st by app.tracker.state.collectAsState()
    val picked = remember { mutableStateListOf<String>() }
    var tick by remember { mutableIntStateOf(0) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }

    OnboardingScreen(
        pitch = "Track your time with one tap. Rate it, say what you did, and see later what was worth it. It all lives in your vault.",
        steps = listOf(
            OnboardingStep("Where your time goes") {
                // The vault was just picked: read its settings so this writes into the right file.
                LaunchedEffect(Unit) { if (!st.loaded || !st.vault) runCatching { app.tracker.load() } }
                Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
                    ChoiceCards(
                        choices = listOf(StorageMode.DailyNote.id, StorageMode.Month.id, StorageMode.Year.id),
                        picked = st.shared.storage.id,
                        label = { when (it) { "daily-note" -> "In my daily notes"; "month" -> "A file a month"; else -> "A file a year" } },
                        onPick = { id -> StorageMode.of(id)?.let { m -> app.tracker.setShared("storage") { it.copy(storage = m) } } },
                        subtitle = { when (it) { "daily-note" -> "A Time section and totals in the front matter. No new files."; "month" -> "In Obsi/ObsiTime, twelve files a year"; else -> "In Obsi/ObsiTime, one file a year" } },
                    )
                }
            },
            OnboardingStep("A few paths to start") {
                Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
                    Text("Pick some. Make more any time, with levels like School/Math.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                        (STARTERS + st.known.filter { k -> STARTERS.none { TimePaths.keyOf(it) == TimePaths.keyOf(k) } }.take(6)).forEach { p ->
                            val on = p in picked
                            FilterChip(on, onClick = {
                                if (on) picked.remove(p) else picked.add(p)
                                app.phone.update { it.copy(favourites = picked.toList()) }
                            }, label = { Text(p) })
                        }
                    }
                }
            },
            OnboardingStep("Notifications") {
                val allowed = remember(tick) { Build.VERSION.SDK_INT < 33 || ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED }
                Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
                    Text(
                        "The timer sits in your notifications with Stop and Switch. When you stop, tap Bad, OK or Good, and say what you did. Nothing else to open.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!allowed) PillButton("Allow notifications", { if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) })
                    else Text("Notifications are on.", style = MaterialTheme.typography.bodyMedium)
                }
            },
        ),
        onDone = onDone,
    )
}
