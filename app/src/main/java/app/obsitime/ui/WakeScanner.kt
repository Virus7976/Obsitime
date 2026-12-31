package app.obsitime.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.nfc.NfcAdapter
import android.os.Bundle
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.obsitime.data.WakeMission
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.BarcodeCallback
import com.journeyapps.barcodescanner.BarcodeResult
import com.journeyapps.barcodescanner.DecoratedBarcodeView

/**
 * The wake alarm's scanner and tag reader, for saving the code in Settings and for stopping the alarm. The scanner is
 * zxing-android-embedded's view (Apache 2.0; works with no Google Play), shown only while scanning, and the camera is
 * asked for then, never before. The NFC reader uses the phone's reader mode on this screen only.
 */

/** "QR code" or "Barcode", the words kept with a saved code. */
fun codeKind(format: BarcodeFormat?): String = if (format == BarcodeFormat.QR_CODE) "QR code" else "Barcode"

fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}

/**
 * The camera view, scanning until [onCode] is called. With no camera permission it asks once, and after a refusal
 * says so with a button to the app's settings.
 */
@Composable
fun CodeScanner(modifier: Modifier = Modifier, onCode: (text: String, kind: String) -> Unit) {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var refused by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> granted = ok; refused = !ok }
    val hasCamera = remember { ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    androidx.compose.runtime.LaunchedEffect(Unit) { if (!granted && hasCamera) ask.launch(Manifest.permission.CAMERA) }
    Box(modifier.clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        when {
            !hasCamera -> Note("This phone has no camera. Pick another way to stop it.")
            !granted -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(20.dp)) {
                Text("Scanning needs the camera. It's used only while this screen is open.", textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = {
                    if (refused) runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    else ask.launch(Manifest.permission.CAMERA)
                }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Allow the camera") }
            }
            else -> Viewfinder(onCode)
        }
    }
}

@Composable
private fun Note(text: String) = Text(text, Modifier.padding(20.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)

@Composable
private fun Viewfinder(onCode: (String, String) -> Unit) {
    val latest by rememberUpdatedState(onCode)
    val owner = LocalLifecycleOwner.current
    var view by remember { mutableStateOf<DecoratedBarcodeView?>(null) }
    AndroidView(
        factory = { c ->
            DecoratedBarcodeView(c).apply {
                setStatusText("")
                decodeContinuous(object : BarcodeCallback {
                    private var last = ""
                    override fun barcodeResult(result: BarcodeResult?) {
                        val text = result?.text?.trim().orEmpty()
                        if (text.isEmpty() || text == last) return
                        last = text
                        latest(text, codeKind(result?.barcodeFormat))
                        // The same wrong code is not judged again and again; another scan of it after a moment is.
                        postDelayed({ last = "" }, 1500)
                    }
                })
                resume()
                view = this
            }
        },
        modifier = Modifier.fillMaxSize(),
    )
    DisposableEffect(owner, view) {
        val v = view
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> runCatching { v?.resume() }
                Lifecycle.Event.ON_PAUSE -> runCatching { v?.pause() }
                else -> {}
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs); runCatching { v?.pause() } }
    }
}

/** NFC state for a screen: missing, off, or ready. */
enum class NfcState { MISSING, OFF, READY }

fun nfcState(context: Context): NfcState {
    val a = runCatching { NfcAdapter.getDefaultAdapter(context) }.getOrNull() ?: return NfcState.MISSING
    return if (runCatching { a.isEnabled }.getOrDefault(false)) NfcState.READY else NfcState.OFF
}

/**
 * Reads NFC tags while this screen is in front: [onTag] gets the tag's id in hex. Reader mode keeps the tag from
 * opening anything else (another app, or an Obsi tag action) meanwhile. [tick] changes when NFC is turned on or off.
 */
@Composable
fun NfcReader(onTag: (String) -> Unit): NfcState {
    val ctx = LocalContext.current
    val latest by rememberUpdatedState(onTag)
    var tick by remember { mutableIntStateOf(0) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }
    val state = remember(tick) { nfcState(ctx) }
    val activity = remember { ctx.findActivity() }
    DisposableEffect(activity, state) {
        val a = runCatching { NfcAdapter.getDefaultAdapter(ctx) }.getOrNull()
        if (activity != null && a != null && state == NfcState.READY) {
            val flags = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or NfcAdapter.FLAG_READER_NFC_F or
                NfcAdapter.FLAG_READER_NFC_V or NfcAdapter.FLAG_READER_NFC_BARCODE or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK
            runCatching {
                a.enableReaderMode(activity, { tag ->
                    val id = tag?.id ?: return@enableReaderMode
                    val hex = WakeMission.hex(id)
                    activity.runOnUiThread { latest(hex) }
                }, flags, Bundle())
            }
        }
        onDispose { if (activity != null && a != null) runCatching { a.disableReaderMode(activity) } }
    }
    return state
}

/** "NFC is off" with a button to the phone's NFC switch, or "no NFC" on a phone without it. */
@Composable
fun NfcProblem(state: NfcState) {
    val ctx = LocalContext.current
    when (state) {
        NfcState.MISSING -> Note("This phone has no NFC. Pick another way to stop it.")
        NfcState.OFF -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Note("NFC is off.")
            TextButton(onClick = { runCatching { ctx.startActivity(Intent(Settings.ACTION_NFC_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Turn on NFC") }
        }
        NfcState.READY -> {}
    }
}
