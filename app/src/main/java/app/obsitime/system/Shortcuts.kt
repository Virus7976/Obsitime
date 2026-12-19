package app.obsitime.system

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimePaths
import app.obsitime.R
import app.obsitime.ui.StartActivity

/**
 * The launcher shortcuts: the top 4 paths on a long press of the icon, and any path pinned to the home screen.
 * A shortcut starts its path and shows nothing (design §2).
 */
object Shortcuts {
    @Volatile private var last: List<String> = emptyList()

    fun idOf(path: String) = "path:" + TimePaths.keyOf(path)

    fun info(context: Context, path: String, rank: Int = 0): ShortcutInfoCompat {
        val i = Intent(context, StartActivity::class.java).setAction(StartActivity.ACTION_START).putExtra(StartActivity.EXTRA_PATH, path)
        return ShortcutInfoCompat.Builder(context, idOf(path))
            .setShortLabel(TimePaths.leafOf(path).ifEmpty { path }.take(25))
            .setLongLabel("Start $path".take(45))
            .setIcon(IconCompat.createWithResource(context, R.drawable.ic_shortcut_path))
            .setIntent(i)
            .setRank(rank)
            .build()
    }

    /** Sets the top 4 recent paths as the icon's shortcuts. Does nothing when they did not change. */
    fun update(context: Context, recents: List<String>, rows: Map<String, PathRow>) {
        val top = recents.filter { rows[TimePaths.keyOf(it)]?.archived != true }.take(4)
        if (top == last) return
        last = top
        runCatching {
            ShortcutManagerCompat.setDynamicShortcuts(context, top.mapIndexed { i, p -> info(context, p, i) })
        }
    }

    /** True when the launcher can pin a shortcut to the home screen. */
    fun canPin(context: Context) = ShortcutManagerCompat.isRequestPinShortcutSupported(context)

    /** Asks the launcher to pin [path] to the home screen. */
    fun pin(context: Context, path: String) {
        runCatching { ShortcutManagerCompat.requestPinShortcut(context, info(context, path), null) }
    }

    /** Tells the launcher a path was used, so it ranks it (and may suggest it). */
    fun used(context: Context, path: String) {
        runCatching { ShortcutManagerCompat.reportShortcutUsed(context, idOf(path)) }
    }
}
