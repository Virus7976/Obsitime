package app.obsitime.debug

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import app.obsi.core.time.BuildInput
import app.obsi.core.time.DayBuild
import app.obsi.core.time.Entry
import app.obsitime.data.Plan
import app.obsitime.ui.PlanGridPreview
import app.obsitime.ui.TimeTheme

/**
 * Debug builds only. The Plan day grid on made-up data: a 60-minute block at 10:00 with 12 switches of 1 to 8
 * minutes in the tracked lane, two entries that share minutes, and a long one. Reads and writes no note.
 * adb shell am start -n app.obsitime/.debug.TimelinePreview (extra float "zoom", 0.5 to 8; extra int "slot", 15/30/60)
 */
class TimelinePreview : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val zoom = intent.getFloatExtra("zoom", 1f)
        val slot = intent.getIntExtra("slot", 30).takeIf { it in listOf(15, 30, 60) } ?: 30
        val date = "2026-12-31"
        val paths = listOf("School/Math", "Chores/Email", "Business/Outreach", "School/Reading")
        val lens = listOf(2, 8, 1, 5, 3, 1, 7, 4, 1, 6, 2, 20)
        var t = 10 * 60
        val entries = mutableListOf(Entry("p0", 9 * 60, 9 * 60 + 55, "School/Reading", null, "Chapter 4 #notes", date = date))
        lens.forEachIndexed { i, l -> entries += Entry("p${i + 1}", t, t + l, paths[i % paths.size], null, if (i == 1) "Replies to the list" else "", date = date); t += l }
        // Two phones at once: minutes shared, side by side.
        entries += Entry("q1", 11 * 60 + 30, 12 * 60 + 15, "Business/Outreach", null, "", date = date)
        entries += Entry("q2", 11 * 60 + 45, 12 * 60, "Chores/Email", null, "", device = "tablet", date = date)
        val day = DayBuild.buildDays(listOf(date), BuildInput(entries)).first()
        val plan = listOf(
            Plan.Item(9 * 60, 10 * 60, "School/Reading", false, true),
            Plan.Item(10 * 60, 11 * 60, "School/Math", true, false),
            Plan.Item(11 * 60 + 30, 12 * 60 + 30, "Business/Outreach", false, false),
        )
        setContent {
            TimeTheme {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
                    PlanGridPreview(date, plan, day, emptyMap(), slot, zoom)
                }
            }
        }
    }
}
