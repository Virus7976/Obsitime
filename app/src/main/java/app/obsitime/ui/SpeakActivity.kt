package app.obsitime.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.unit.dp
import app.obsi.core.time.notify.TimeActions
import app.obsi.core.time.notify.TimeNotifications
import app.obsi.core.ui.PillButton
import app.obsi.core.ui.PillTone
import app.obsitime.ObsiTimeApp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * "Speak" (design §2): a small card over the lock screen or the current app, already listening on the phone.
 * It closes itself after you stop talking, shows your words for 2 seconds with Undo, and saves them as the
 * entry's note. When the mic is not allowed or nothing was heard, you can type instead.
 */
class SpeakActivity : ComponentActivity() {
    private var recognizer: SpeechRecognizer? = null

    private enum class Phase { Asking, Listening, Heard, Typing }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true)
        val app = application as ObsiTimeApp
        val date = intent?.getStringExtra(TimeActions.EXTRA_DATE).orEmpty()
        val id = intent?.getStringExtra(TimeActions.EXTRA_ID).orEmpty()
        TimeNotifications.cancelEntry(this, date, id)
        setContent {
            TimeTheme {
                var phase by remember { mutableStateOf(Phase.Asking) }
                var words by remember { mutableStateOf("") }
                var undo by remember { mutableStateOf<String?>(null) }
                var typed by remember { mutableStateOf("") }

                fun save(text: String) {
                    phase = Phase.Heard
                    words = text
                    app.tracker.scope.launch { undo = app.tracker.noteNow(date, id, text, spoken = true)?.second }
                }

                val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
                    phase = if (ok) Phase.Listening else Phase.Typing
                }
                LaunchedEffect(Unit) {
                    phase = if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) Phase.Listening
                    else { ask.launch(Manifest.permission.RECORD_AUDIO); Phase.Asking }
                }
                LaunchedEffect(phase) {
                    if (phase == Phase.Listening) listen(
                        onPartial = { words = it },
                        onDone = { text -> if (text.isBlank()) phase = Phase.Typing else save(text) },
                    )
                    if (phase == Phase.Heard) { delay(2_000); finish() }
                }

                Box(
                    Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) { if (phase != Phase.Heard) finish() },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.padding(12.dp).fillMaxWidth().navigationBarsPadding().imePadding()
                            .clickable(remember { MutableInteractionSource() }, null) {},
                    ) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            AnimatedContent(phase, label = "speak") { p ->
                                when (p) {
                                    Phase.Asking, Phase.Listening -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                        Pulse()
                                        Text(words.ifBlank { "Say what you did" }, style = MaterialTheme.typography.titleMedium)
                                    }
                                    Phase.Heard -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(words, style = MaterialTheme.typography.titleMedium)
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text("Saved", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            TextButton(onClick = {
                                                undo?.let { app.tracker.setNote(date, id, it) }
                                                finish()
                                            }) { Text("Undo") }
                                        }
                                    }
                                    Phase.Typing -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        OutlinedTextField(
                                            typed, { typed = it }, Modifier.fillMaxWidth(),
                                            placeholder = { Text("What did you do?") }, shape = MaterialTheme.shapes.extraLarge,
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            PillButton("Speak", { words = ""; phase = Phase.Listening }, Modifier.weight(1f), tone = PillTone.Quiet)
                                            PillButton("Save", { if (typed.isNotBlank()) { app.tracker.note(date, id, typed.trim()); words = typed.trim(); phase = Phase.Heard } }, Modifier.weight(1f), enabled = typed.isNotBlank())
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /** Listens once, on the phone when it can. [onDone] gets the words ("" when nothing was heard). */
    private fun listen(onPartial: (String) -> Unit, onDone: (String) -> Unit) {
        recognizer?.destroy()
        val onDevice = Build.VERSION.SDK_INT >= 31 && runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(this) }.getOrDefault(false)
        if (!onDevice && !SpeechRecognizer.isRecognitionAvailable(this)) { onDone(""); return }
        val r = if (onDevice && Build.VERSION.SDK_INT >= 31) SpeechRecognizer.createOnDeviceSpeechRecognizer(this) else SpeechRecognizer.createSpeechRecognizer(this)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) = onDone("")
            override fun onResults(results: Bundle?) = onDone(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty())
            override fun onPartialResults(partial: Bundle?) { partial?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(onPartial) }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            // Closes about 1.5 s after you stop talking.
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
        runCatching { r.startListening(i) }.onFailure { onDone("") }
    }

    override fun onDestroy() {
        recognizer?.destroy()
        recognizer = null
        super.onDestroy()
    }
}

/** The listening mark: a mic in a softly pulsing circle (the only motion on the card). */
@Composable
private fun Pulse() {
    val t = rememberInfiniteTransition(label = "pulse")
    val s by t.animateFloat(1f, 1.12f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "s")
    Box(Modifier.size(44.dp).scale(s).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Mic, "Listening", tint = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}
