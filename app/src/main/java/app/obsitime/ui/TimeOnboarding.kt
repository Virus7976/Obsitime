package app.obsitime.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import app.obsi.core.Brand
import app.obsi.core.share.SharedSettings
import app.obsi.core.share.SharedStyle
import app.obsi.core.time.StorageMode
import app.obsi.core.ui.ChoiceCards
import app.obsi.core.ui.GroupCard
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.Onboarding
import app.obsi.core.ui.PillButton
import app.obsi.core.ui.PillTone
import app.obsi.core.ui.RowAction
import app.obsi.core.ui.Space
import app.obsitime.ObsiTimeApp

/** Common paths shown as one-tap chips in Today until you have tracked something. */
val STARTERS = listOf("Work", "School", "Exercise", "Reading", "Eat", "Sleep", "Phone", "Chores", "Friends", "Commute", "Rest", "Hobby")

/**
 * The first run, three pages: welcome and the vault (one tap when another Obsi app has it, or skip), where time
 * goes, and notifications. ObsiTime's own, not core's shared walk-through: that one has seven pages here and
 * words for the reading and video apps. Skip anywhere and Today works at once; time is kept on the phone until a
 * vault is linked. Paths are made in the picker by typing, so there is no paths page.
 */
@Composable
fun TimeOnboarding(onDone: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as ObsiTimeApp
    val scheme = MaterialTheme.colorScheme
    val settings by app.settings.state.collectAsState()
    val st by app.tracker.state.collectAsState()
    val link = rememberVaultLink()
    var page by remember { mutableIntStateOf(0) }
    val last = 2
    LaunchedEffect(Unit) {
        // The look you already chose in another Obsi app, before the first page.
        runCatching { SharedSettings.pull(ctx, app.settings) }
        runCatching { SharedStyle.pull(ctx, app.settings) }
    }
    fun finish() { app.settings.update { it.copy(onboarded = true) }; onDone() }
    BackHandler(enabled = page > 0) { page-- }

    Column(Modifier.fillMaxSize().background(scheme.surface).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (0..last).forEach { i ->
                    Box(Modifier.size(width = if (i == page) 22.dp else 8.dp, height = 8.dp).clip(CircleShape)
                        .background(if (i <= page) scheme.primary else scheme.outlineVariant))
                }
            }
            if (page < last) RowAction("Skip", { finish() })
        }
        AnimatedContent(targetState = page, modifier = Modifier.weight(1f), label = "onboarding") { p ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(Space.l),
            ) {
                Spacer(Modifier.height(12.dp))
                when (p) {
                    0 -> WelcomePage(Onboarding.folderName(settings).ifBlank { Onboarding.linkedVault(settings) }, link)
                    1 -> WherePage(st.shared.storage, st.vault) { m -> app.tracker.setShared("storage") { it.copy(storage = m) } }
                    else -> NotifyPage()
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (page > 0) PillButton("Back", { page-- }, Modifier.weight(1f), tone = PillTone.Quiet)
            else Spacer(Modifier.weight(1f))
            PillButton(if (page == last) "Done" else "Next", { if (page == last) finish() else page++ }, Modifier.weight(1f))
        }
    }
}

@Composable
private fun WelcomePage(linked: String, link: VaultLink) {
    val ctx = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val icon = remember { runCatching { ctx.packageManager.getApplicationIcon(ctx.packageName).toBitmap(192, 192).asImageBitmap() }.getOrNull() }
    icon?.let { Image(it, null, Modifier.size(88.dp).clip(RoundedCornerShape(22.dp))) }
    Text("Welcome to ${Brand.name}", style = MaterialTheme.typography.headlineMedium)
    Text(
        "Start a timer with one tap. When you stop, say how it went. Later, read back what you did.",
        style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(Space.s))
    if (linked.isNotBlank()) {
        GroupCard {
            ListRow("Saving to $linked", icon = Icons.Rounded.CheckCircle)
            ListRow(Icons.Rounded.Folder, "Pick a different folder") { link.launch(false) }
        }
        return
    }
    val other = link.other
    if (other != null) {
        PillButton("Use “${other.vault.ifBlank { "your vault" }}”, like ${other.app.title}", { link.launch(true) }, Modifier.fillMaxWidth())
        Text("Android opens the folder picker there. Tap Use this folder.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
    }
    PillButton(
        if (other == null) "Pick your vault folder" else "Pick another folder",
        { link.launch(false) }, Modifier.fillMaxWidth(),
        tone = if (other == null) PillTone.Main else PillTone.Quiet,
    )
    Text(
        "No vault? Skip this. Your time stays on this phone and goes into Obsidian when you link one.",
        style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
    )
}

@Composable
private fun WherePage(storage: StorageMode, vault: Boolean, onPick: (StorageMode) -> Unit) {
    Text("Where time goes", style = MaterialTheme.typography.headlineMedium)
    ChoiceCards(
        choices = listOf(StorageMode.DailyNote.id, StorageMode.Month.id, StorageMode.Year.id),
        picked = storage.id,
        label = { when (it) { "daily-note" -> "In my daily notes"; "month" -> "A file a month"; else -> "A file a year" } },
        onPick = { id -> StorageMode.of(id)?.let(onPick) },
        subtitle = { when (it) { "daily-note" -> "A short Time section in each daily note. No new files."; "month" -> "One file a month in Obsi/ObsiTime"; else -> "One file a year in Obsi/ObsiTime" } },
    )
    if (!vault) Text(
        "Kept on this phone until you link a vault.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun NotifyPage() {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val allowed = remember(tick) { Build.VERSION.SDK_INT < 33 || ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED }
    Text("Notifications", style = MaterialTheme.typography.headlineMedium)
    Text(
        "The timer shows in your notifications with Stop and Switch. When you stop, tap Bad, OK or Good. Nothing to open.",
        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (!allowed) PillButton("Allow notifications", { if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) }, Modifier.fillMaxWidth())
    else GroupCard { ListRow("Notifications are on", icon = Icons.Rounded.CheckCircle) }
}
