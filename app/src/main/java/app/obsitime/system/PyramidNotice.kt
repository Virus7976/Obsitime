package app.obsitime.system

import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import app.obsi.core.notify.NoticeKit
import app.obsi.core.time.OneThing
import app.obsi.core.time.TaskOp
import app.obsi.core.time.notify.TimeActions
import app.obsitime.ObsiTimeApp

/**
 * The pyramid's buttons on the notices: "Done: Read" on the running card (ticks the running path's daily task),
 * "+1 Dials" for a path that counts steps, and the evening card's "One thing for tomorrow" reply. All go to
 * [TimeReceiver], which hands them here.
 */
object PyramidNotice {
    const val TASK_DONE = "app.obsitime.pyramid.TASK_DONE"
    const val STEP_ADD = "app.obsitime.pyramid.STEP_ADD"
    const val ONE_THING = "app.obsitime.pyramid.ONE_THING"
    const val EXTRA_NAME = "name"
    const val EXTRA_STEP = "step"
    const val KEY_TEXT = "one_thing_text"

    val ACTIONS = setOf(TASK_DONE, STEP_ADD, ONE_THING)

    /** "Done: Read". */
    fun doneLabel(task: String) = "Done: $task"

    fun taskDone(context: Context, receiver: Class<out android.content.BroadcastReceiver>, name: String): PendingIntent =
        NoticeKit.broadcast(context, receiver, 9110, TASK_DONE) { putString(EXTRA_NAME, name) }

    fun stepAdd(context: Context, receiver: Class<out android.content.BroadcastReceiver>, path: String, step: String, i: Int): PendingIntent =
        NoticeKit.broadcast(context, receiver, 9111 + i, STEP_ADD) {
            putString(TimeActions.EXTRA_PATH, path)
            putString(EXTRA_STEP, step)
        }

    /** The evening card's reply: the words typed become tomorrow's one thing. */
    fun oneThingReply(context: Context, receiver: Class<out android.content.BroadcastReceiver>, date: String): Pair<PendingIntent, RemoteInput> =
        NoticeKit.broadcast(context, receiver, 9310, ONE_THING, mutable = true) { putString(TimeActions.EXTRA_DATE, date) } to
            RemoteInput.Builder(KEY_TEXT).setLabel("What would make it a good day?").build()

    /** Runs one of [ACTIONS]. Called from the receiver while it holds the broadcast open. */
    suspend fun handle(app: ObsiTimeApp, intent: Intent) {
        val t = app.tracker
        t.ensureLoaded()
        when (intent.action) {
            TASK_DONE -> intent.getStringExtra(EXTRA_NAME)?.let { n -> runCatching { t.tickTask(n, TaskOp.Tick) } }
            STEP_ADD -> {
                val path = intent.getStringExtra(TimeActions.EXTRA_PATH) ?: return
                val step = intent.getStringExtra(EXTRA_STEP) ?: return
                runCatching { t.addStep(path, step, 1) }
            }
            ONE_THING -> {
                val date = intent.getStringExtra(TimeActions.EXTRA_DATE) ?: return
                val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_TEXT)?.toString()?.trim().orEmpty()
                if (text.isEmpty()) return
                runCatching {
                    val had = t.readOneThing(date)
                    t.setOneThing(date, OneThing(text = text.take(120), path = had.path.takeIf { had.text == text }.orEmpty()))
                }
                EveningCard.oneThingSet(app)
            }
        }
    }
}
