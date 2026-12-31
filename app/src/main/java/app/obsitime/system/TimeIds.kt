package app.obsitime.system

import app.obsi.core.notify.NoticeIds
import app.obsi.core.time.notify.TimeNotifications

/**
 * Every notification id ObsiTime posts with, in one place, so two never share a slot (the wake alarm's ring once
 * shared 7301 with "Left running" and each took the other down). Core gives ObsiTime 7500 to 7599 ([NoticeIds]);
 * the running, nudge and evening cards are core's 0x7100 to 0x7102. A unit test checks they are all different.
 */
object TimeIds {
    const val LEFT = 7501
    const val FOCUS = 7502
    const val GOAL = 7503
    const val BLOCK_END = 7504
    const val USUAL = 7510
    const val USUAL_DONE = 7511
    const val WAKE_RING = 7520
    const val WAKE_MISSED = 7521
    const val SUMMARY = 7599

    /** Ids older versions used, cleared once after an update so nothing is left showing under an old id. */
    val OLD = listOf(7301, 7302, 7303, 7304, 7311, 9400, 9401, 9500, 7399)

    /** Every id this app posts with: its own, core's time cards, and the core ids the app also uses. */
    val ALL: List<Int> = listOf(
        LEFT, FOCUS, GOAL, BLOCK_END, USUAL, USUAL_DONE, WAKE_RING, WAKE_MISSED, SUMMARY,
        TimeNotifications.RUNNING_ID, TimeNotifications.NUDGE_ID, TimeNotifications.EVENING_ID,
        NoticeIds.WORK, NoticeIds.SYNC, NoticeIds.EXPORT, NoticeIds.SYNC_KEEP,
    )
}
