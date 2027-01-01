package app.obsitime.ui

import app.obsitime.data.Pyramid
import app.obsitime.data.Hm
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.obsi.core.time.TimeDates
import app.obsitime.ObsiTimeApp
import app.obsitime.data.WakeMission
import app.obsitime.system.WakeAlarm
import app.obsitime.system.WakeRingService
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalTime

/**
 * The ringing alarm, over the lock screen. It shows the time, the block it woke you for, and the one way to stop it:
 * scan the saved code, tap the saved tag, or the button. Back and the volume keys do nothing here, as in alarm apps.
 * Two ways out that are never one tap: "Lost the code?" (hold, then type the number it shows), and the limit set in
 * Settings, after which it stops on its own. Emergency calls stay one tap away. The lock stays on.
 */
class WakeRingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()
        // Opened with the ring it starts at the same moment: that ring may not be in yet, so it waits a little.
        if (WakeRingService.ringing.value == null && System.currentTimeMillis() - WakeRingService.startAsked > GRACE_MS) { finish(); return }
        setContent { TimeTheme { RingScreen(onGone = { finish() }) } }
    }

    companion object { const val GRACE_MS = 5_000L }

    // The volume keys would quiet the alarm without waking you: they do nothing while it rings.
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean =
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_MUTE) true
        else super.onKeyDown(keyCode, event)
}

@Composable
private fun RingScreen(onGone: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val app = ctx.applicationContext as ObsiTimeApp
    val ring by WakeRingService.ringing.collectAsState()
    val phone by app.phone.state.collectAsState()
    var seen by remember { mutableStateOf(false) }
    LaunchedEffect(ring) {
        if (ring != null) seen = true
        else if (seen) onGone()
        else { delay(WakeRingActivity.GRACE_MS); if (WakeRingService.ringing.value == null) onGone() }
    }
    val r = ring ?: return
    BackHandler { }
    var now by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) { while (true) { now = LocalTime.now(); delay(1_000) } }
    var wrong by remember { mutableLongStateOf(0L) }
    val mission = WakeMission.effective(phone.wakeMission, phone.wakeCode)
    // Stopped: the lock asks for the unlock, so you land in the phone (it never opens on its own at the ring).
    fun stop() {
        if (Build.VERSION.SDK_INT >= 27) (ctx as? android.app.Activity)?.let { a ->
            runCatching { a.getSystemService(android.app.KeyguardManager::class.java)?.requestDismissKeyguard(a, null) }
        }
        WakeRingService.done(ctx)
    }
    fun tryCode(kind: String, raw: String) {
        if (WakeMission.matches(phone.wakeCode, kind, raw)) stop() else wrong = System.currentTimeMillis()
    }
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().background(scheme.surface).statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        Text(
            Hm.of(now.hour * 60 + now.minute), style = MaterialTheme.typography.displayLarge.copy(fontSize = 72.sp, fontWeight = FontWeight.Light),
            modifier = Modifier.semantics { contentDescription = "It's ${Hm.of(now.hour * 60 + now.minute)}" },
        )
        val block = WakeAlarm.leaf(r.path)
        Text(
            if (block != null && r.blockStart >= 0) "$block at ${Hm.of(r.blockStart)}" else "Time to get up",
            style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center,
        )
        // The one thing set last night, so the day starts with it.
        val track by app.tracker.state.collectAsState()
        Pyramid.screenLine(track.oneThing, track.oneThingAuto, phone.screensOneThing)?.let { t ->
            Text(t, style = MaterialTheme.typography.titleMedium, color = scheme.primary, textAlign = TextAlign.Center)
        }
        if (r.test) Text("Test ring. It stops on its own in a minute.", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        val wrongShown = wrong > 0
        LaunchedEffect(wrong) { if (wrong > 0) { delay(2_500); wrong = 0L } }
        when (mission) {
            WakeMission.CODE -> {
                Text(if (wrongShown) "That's not your code" else "Scan your ${phone.wakeCodeKind.ifEmpty { "code" }.lowercase()} to stop it", color = if (wrongShown) scheme.error else scheme.onSurface, style = MaterialTheme.typography.titleMedium)
                CodeScanner(Modifier.fillMaxWidth().widthIn(max = 420.dp).aspectRatio(1f)) { text, _ -> tryCode(WakeMission.CODE, text) }
            }
            WakeMission.NFC -> {
                val state = NfcReader { hex -> tryCode(WakeMission.NFC, hex) }
                Icon(Icons.Rounded.Nfc, null, Modifier.height(72.dp).aspectRatio(1f), tint = scheme.primary)
                Text(if (wrongShown) "That's not your tag" else "Tap your NFC tag to stop it", color = if (wrongShown) scheme.error else scheme.onSurface, style = MaterialTheme.typography.titleMedium)
                NfcProblem(state)
            }
            else -> Button(onClick = { stop() }, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)) {
                Text(if (block != null && phone.wakeStartBlock && !r.test) "Stop and start $block" else "Stop", style = MaterialTheme.typography.titleMedium)
            }
        }
        val used = phone.wakeSnoozed.takeIf { it.startsWith("${r.date}|") }?.substringAfter('|')?.toIntOrNull() ?: 0
        if (WakeMission.canSnooze(phone.wakeSnooze, used, phone.wakeSnoozeMax)) {
            val left = phone.wakeSnoozeMax - used
            OutlinedButton(onClick = { WakeRingService.snooze(ctx) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Text("Snooze ${phone.wakeSnoozeMin} min" + if (left == 1) " (last one)" else "")
            }
        }
        if (mission != WakeMission.BUTTON) LostCode(onStop = { stop() })
        Spacer(Modifier.height(24.dp))
        TextButton(onClick = { emergency(ctx) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Emergency call") }
    }
}

/** "Lost the code?": hold it for 3 seconds, then type the 6-digit number it shows. Deliberate, never one tap. */
@Composable
private fun LostCode(onStop: () -> Unit) {
    var code by remember { mutableStateOf<String?>(null) }
    var typed by remember { mutableStateOf("") }
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val c = code
    if (c == null) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 12.dp)
                    .semantics { contentDescription = "Lost the code? Hold for 3 seconds"; onLongClick("Show the number to type") { code = WakeMission.escapeCode(); true } }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown()
                            val job = scope.launch {
                                progress.snapTo(0f)
                                progress.animateTo(1f, tween(3_000, easing = LinearEasing))
                                code = WakeMission.escapeCode()
                            }
                            waitForUpOrCancellation()
                            if (code == null) { job.cancel(); scope.launch { progress.snapTo(0f) } }
                        }
                    },
            ) { Text("Lost the code? Hold here", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (progress.value > 0f) LinearProgressIndicator(progress = { progress.value }, modifier = Modifier.widthIn(max = 200.dp).fillMaxWidth())
        }
    } else {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Type $c to stop it", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                typed, { v -> typed = v.filter { it.isDigit() }.take(6); if (WakeMission.escapeOk(c, typed)) onStop() },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                label = { Text("The number") }, modifier = Modifier.widthIn(max = 240.dp),
            )
        }
    }
}

private fun emergency(ctx: android.content.Context) {
    // The lock screen's own emergency dialer (works while locked); the plain dialer where a phone has none.
    runCatching { ctx.startActivity(Intent("com.android.phone.EmergencyDialer.DIAL").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
}
