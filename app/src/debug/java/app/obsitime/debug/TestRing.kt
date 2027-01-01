package app.obsitime.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import app.obsitime.system.WakeAlarm

/**
 * Debug builds only. A test wake ring in N seconds (default 20) through the real setAlarmClock path, so the ring
 * screen can be checked with the app swiped away and the phone locked. A test ring writes nothing to the vault.
 * adb shell am broadcast -n app.obsitime/.debug.TestRing --ei in 20
 * Extra "notice" true posts instead what the phone says when the ring screen can't open on its own, if it can't.
 * Extra "now" true rings at once the way Settings › Alarm › Test does (the app must be on screen).
 */
class TestRing : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.getBooleanExtra("notice", false)) {
            WakeAlarm.ringScreenBlock(context)?.let { WakeAlarm.postNoRingScreen(context, it) }
            return
        }
        if (intent.getBooleanExtra("now", false)) { WakeAlarm.test(context); return }
        val s = intent.getIntExtra("in", 20)
        Log.i("ObsiTimeWake", "test ring in ${s}s set=${WakeAlarm.testIn(context, s)}")
    }
}
