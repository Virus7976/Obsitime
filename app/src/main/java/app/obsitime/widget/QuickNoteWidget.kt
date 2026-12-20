package app.obsitime.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import app.obsi.core.quick.QuickNote
import app.obsi.core.quick.QuickNoteActivity
import app.obsitime.R

/**
 * Quick note, one row: a box that says "Quick note" and a mic. Tap the box and core's Quick note sheet opens over
 * the home screen with the keyboard up; tap the mic and speech input starts at once. Save adds the line to today's
 * daily note (core QuickNote). Nothing on it changes, so it draws straight away with no vault read.
 */
class QuickNoteWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { runCatching { manager.updateAppWidget(it, views(context, it)) } }
    }

    companion object {
        fun views(context: Context, wid: Int): RemoteViews {
            val v = RemoteViews(context.packageName, R.layout.ot_widget_quick)
            val type = open(context, wid * 4 + 1, speak = false)
            v.setOnClickPendingIntent(android.R.id.background, type)
            v.setOnClickPendingIntent(R.id.ot_quick_field, type)
            v.setOnClickPendingIntent(R.id.ot_quick_mic, open(context, wid * 4 + 2, speak = true))
            return v
        }

        private fun open(context: Context, code: Int, speak: Boolean): PendingIntent =
            PendingIntent.getActivity(
                context, code,
                Intent(context, QuickNoteActivity::class.java).setAction(if (speak) "app.obsitime.QUICK_SPEAK" else "app.obsitime.QUICK_TYPE")
                    .putExtra(QuickNote.EXTRA_SPEAK, speak)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
    }
}
