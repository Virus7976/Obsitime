package app.obsitime.system

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import app.obsitime.data.CalEvent

/**
 * The phone's calendars, read only, for filling gaps ([app.obsitime.data.CalendarFill]). Nothing is ever
 * written to a calendar, and nothing read leaves the phone. Asked for only when you tap "Use your calendar".
 */
object CalendarRead {
    fun granted(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** The visible calendars as (id, name). */
    fun calendars(context: Context): List<Pair<Long, String>> {
        if (!granted(context)) return emptyList()
        val out = ArrayList<Pair<Long, String>>()
        runCatching {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME),
                "${CalendarContract.Calendars.VISIBLE} = 1", null, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            )?.use { c -> while (c.moveToNext()) out += c.getLong(0) to (c.getString(1) ?: "Calendar") }
        }
        return out
    }

    /**
     * The events between two moments, cancelled ones and ones you declined left out, without the calendars in
     * [off]. Empty without permission or when the calendar cannot be read.
     */
    fun events(context: Context, fromMs: Long, toMs: Long, off: Set<Long> = emptySet()): List<CalEvent> {
        if (!granted(context) || toMs <= fromMs) return emptyList()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, fromMs)
            ContentUris.appendId(it, toMs)
        }.build()
        val cols = arrayOf(
            CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.CALENDAR_ID,
        )
        val where = "(${CalendarContract.Instances.STATUS} IS NULL OR ${CalendarContract.Instances.STATUS} != ${CalendarContract.Events.STATUS_CANCELED})" +
            " AND (${CalendarContract.Instances.SELF_ATTENDEE_STATUS} IS NULL OR ${CalendarContract.Instances.SELF_ATTENDEE_STATUS} != ${CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED})" +
            " AND ${CalendarContract.Instances.VISIBLE} = 1"
        val out = ArrayList<CalEvent>()
        runCatching {
            context.contentResolver.query(uri, cols, where, null, "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
                while (c.moveToNext()) {
                    val cal = c.getLong(5)
                    if (cal in off) continue
                    out += CalEvent(c.getLong(0), c.getString(1).orEmpty(), c.getLong(2), c.getLong(3), c.getInt(4) == 1, cal)
                }
            }
        }
        return out
    }
}
