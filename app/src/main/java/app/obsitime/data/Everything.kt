package app.obsitime.data

import app.obsi.core.time.Entry
import app.obsi.core.time.Aims
import app.obsi.core.time.DailyTask
import app.obsi.core.time.DailyTasks
import app.obsi.core.time.OneThings
import app.obsi.core.time.TaskBlock
import app.obsi.core.time.TaskFormat
import app.obsi.core.time.TaskOp
import app.obsi.core.time.TaskState
import app.obsi.core.time.Lines
import app.obsi.core.time.PathRow
import app.obsi.core.time.StorageMode
import app.obsi.core.time.TimeDoc
import app.obsi.core.time.TimeIo
import app.obsi.core.time.TimePaths
import app.obsi.core.time.TimeSettings
import app.obsi.core.time.TimeShared
import app.obsi.core.time.TimeStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * Export everything (Settings › Export and import): one folder with all of it, for a new phone or another tool.
 *
 *   ObsiTime export.json   what is in the folder (read first on import)
 *   entries.csv            a row per entry, for sheets
 *   entries.json           every entry with the settings and paths (the backup file)
 *   days.json              each day's plan and rating, from the daily notes
 *   goals.json             each path's goal
 *   tasks.json             the daily tasks and aims (the goal pyramid), when there are any
 *   ObsiTime.md            the shared settings note as it is (paths, templates, every shared setting)
 *   Phone settings.json    this phone's own settings ([PhoneBackup])
 *
 * Import reads the same folder into a vault: notes that are missing are made, a day note that is there is never
 * replaced, only merged into (entries not there yet, a plan or rating only when the day has none). Pure apart
 * from the [TimeIo] and [TimeStore] it is given, so the round trip is tested on a folder on disk.
 */
object Everything {
    const val FORMAT = "obsitime-everything"
    const val VERSION = 1
    const val MANIFEST = "ObsiTime export.json"
    const val ENTRIES_CSV = "entries.csv"
    const val ENTRIES_JSON = "entries.json"
    const val DAYS = "days.json"
    const val GOALS = "goals.json"
    const val SHARED = "ObsiTime.md"
    const val PHONE = "Phone settings.json"
    const val TASKS = "tasks.json"

    /** A day's plan (as the note's plan lines) and its rating, when it has either. */
    data class DayExtra(
        val plan: List<Plan.Item> = emptyList(),
        val rating: Int? = null,
        val improve: List<String> = emptyList(),
        val planKept: Int? = null,
        val critical: Int? = null,
        /** The day's daily tasks that were ticked or skipped: name to "done" or "skipped". */
        val tasks: Map<String, String> = emptyMap(),
        /** The day's one thing and how it went ("yes", "partly", "no" or ""). */
        val oneThing: String = "",
        val oneThingDone: String = "",
    ) {
        val isEmpty get() = plan.isEmpty() && rating == null && tasks.isEmpty() && oneThing.isBlank()
    }

    /** What goes in the folder. */
    data class Bundle(
        val entries: List<Entry>,
        val settings: TimeSettings?,
        val rows: List<PathRow>,
        val sharedText: String?,
        val days: Map<String, DayExtra>,
        val phoneText: String?,
        val exported: String,
        val options: ExportOptions,
    )

    private val pretty = Json { prettyPrint = true }

    /** The folder's files, by name, in the order they are written (the manifest last, so a half-written folder reads as none). */
    fun files(b: Bundle): LinkedHashMap<String, String> {
        val out = LinkedHashMap<String, String>()
        out[ENTRIES_CSV] = Export.csv(b.entries, b.options)
        out[ENTRIES_JSON] = Export.json(b.entries, b.settings, b.rows, b.exported, b.options)
        out[DAYS] = daysJson(b.days)
        out[GOALS] = pretty.encodeToString(JsonArray.serializer(), JsonArray(b.rows.filter { it.goal.isNotBlank() }.map { r ->
            buildJsonObject { put("path", r.path); put("goal", r.goal) }
        })) + "\n"
        b.sharedText?.let { out[SHARED] = it }
        b.sharedText?.let { tasksJson(it) }?.let { out[TASKS] = it }
        b.phoneText?.let { out[PHONE] = it }
        val manifest = buildJsonObject {
            put("format", FORMAT)
            put("version", VERSION)
            put("exported", b.exported)
            put("entries", b.entries.size)
            put("days", b.days.size)
            put("files", JsonArray(out.keys.map { JsonPrimitive(it) }))
        }
        out[MANIFEST] = pretty.encodeToString(JsonObject.serializer(), manifest) + "\n"
        return out
    }

    fun daysJson(days: Map<String, DayExtra>): String {
        val arr = buildJsonArray {
            for ((d, x) in days.toSortedMap()) {
                if (x.isEmpty) continue
                add(buildJsonObject {
                    put("date", d)
                    if (x.plan.isNotEmpty()) put("plan", JsonArray(x.plan.map { JsonPrimitive(Plan.formatLine(it)) }))
                    x.rating?.let { put("rating", it) }
                    if (x.improve.isNotEmpty()) put("improve", JsonArray(x.improve.map { JsonPrimitive(it) }))
                    x.planKept?.let { put("planKept", it) }
                    x.critical?.let { put("critical", it) }
                    if (x.tasks.isNotEmpty()) put("tasks", buildJsonObject { x.tasks.toSortedMap().forEach { (n, st) -> put(n, st) } })
                    if (x.oneThing.isNotBlank()) put("oneThing", x.oneThing)
                    if (x.oneThingDone.isNotBlank()) put("oneThingDone", x.oneThingDone)
                })
            }
        }
        return pretty.encodeToString(JsonArray.serializer(), arr) + "\n"
    }

    fun readDays(text: String?): Map<String, DayExtra> {
        if (text.isNullOrBlank()) return emptyMap()
        val arr = runCatching { Json.parseToJsonElement(text) as? JsonArray }.getOrNull() ?: return emptyMap()
        val out = LinkedHashMap<String, DayExtra>()
        for (el in arr) {
            val o = el as? JsonObject ?: continue
            val d = (o["date"] as? JsonPrimitive)?.contentOrNull?.takeIf { app.obsi.core.time.TimeDates.parseYmd(it) != null } ?: continue
            fun str(k: String) = (o[k] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p !is JsonNull }?.contentOrNull }
            fun int(k: String) = (o[k] as? JsonPrimitive)?.intOrNull
            val x = DayExtra(
                plan = str("plan").mapNotNull { Plan.line(it) },
                rating = int("rating")?.takeIf { it in 1..10 },
                improve = str("improve").filter { it.isNotBlank() },
                planKept = int("planKept"),
                critical = int("critical"),
                tasks = (o["tasks"] as? JsonObject).orEmpty().mapNotNull { (n, v) ->
                    (v as? JsonPrimitive)?.contentOrNull?.takeIf { it == "done" || it == "skipped" }?.let { n to it }
                }.toMap(),
                oneThing = (o["oneThing"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                oneThingDone = (o["oneThingDone"] as? JsonPrimitive)?.contentOrNull?.takeIf { app.obsi.core.time.OneThingDone.of(it) != null }.orEmpty(),
            )
            if (!x.isEmpty) out[d] = x
        }
        return out
    }

    // ------------------------------------------------------------ Reading a vault for export

    /** Each daily note's plan and rating, read from the notes in the daily folder. Notes that cannot be read are skipped. */
    fun daysIn(store: TimeStore, io: TimeIo, tasks: List<DailyTask> = emptyList(), fmt: TaskFormat = TaskFormat.EMOJI): Map<String, DayExtra> {
        val out = LinkedHashMap<String, DayExtra>()
        val paths = runCatching { io.list(store.dailyConfig().folder) }.getOrDefault(emptyList())
        for (p in paths) {
            val date = store.dateOf(p) ?: continue
            val text = runCatching { io.read(p) }.getOrNull() ?: continue
            val x = extraOf(text, tasks, fmt)
            if (!x.isEmpty) out[date] = x
        }
        return out
    }

    fun extraOf(text: String, tasks: List<DailyTask> = emptyList(), fmt: TaskFormat = TaskFormat.EMOJI): DayExtra {
        val plan = runCatching { Plan.parse(text) }.getOrDefault(emptyList())
        val r = runCatching { DayNote.rating(text) }.getOrNull()
        val fm = runCatching { app.obsi.core.time.TimeFrontmatter.read(text) }.getOrDefault(emptyMap())
        fun num(k: String) = (fm[k] as? String)?.trim()?.toDoubleOrNull()?.toInt()
        val marks = if (tasks.isEmpty()) emptyMap() else runCatching { TaskBlock.read(text, tasks, fmt) }.getOrDefault(emptyMap())
        val done = marks.values.filter { it.state != TaskState.Open }.associate { it.name to (if (it.state == TaskState.Done) "done" else "skipped") }
        val one = runCatching { OneThings.read(text) }.getOrNull()
        return DayExtra(plan, r?.rating, r?.improve.orEmpty(), num(DayNote.PLAN_KEPT), num(DayNote.CRITICAL), done, one?.text.orEmpty(), one?.done?.id.orEmpty())
    }

    /** The daily tasks and aims of a settings note as JSON, for other tools. Null when it has neither. */
    fun tasksJson(sharedText: String): String? {
        val tasks = runCatching { DailyTasks.parse(sharedText) }.getOrDefault(emptyList())
        val aims = runCatching { Aims.parse(sharedText) }.getOrDefault(emptyList())
        if (tasks.isEmpty() && aims.isEmpty()) return null
        val o = buildJsonObject {
            put("tasks", JsonArray(tasks.map { t ->
                buildJsonObject {
                    put("name", t.name)
                    if (t.path.isNotEmpty()) put("path", t.path)
                    put("repeat", t.repeat.text)
                    if (t.minutes > 0) put("minutes", t.minutes)
                    if (t.paused) put("paused", true)
                    put("line", DailyTasks.formatLine(t))
                }
            }))
            put("aims", JsonArray(aims.map { a ->
                buildJsonObject {
                    put("name", a.name)
                    if (a.by.isNotBlank()) put("by", a.by)
                    if (a.paths.isNotEmpty()) put("paths", JsonArray(a.paths.map { JsonPrimitive(it) }))
                    if (a.becoming.isNotBlank()) put("becoming", a.becoming)
                    if (a.note.isNotBlank()) put("note", a.note)
                    if (a.steps.isNotEmpty()) put("steps", JsonArray(a.steps.map { s -> buildJsonObject { put("text", s.text); put("done", s.done) } }))
                }
            }))
        }
        return pretty.encodeToString(JsonObject.serializer(), o) + "\n"
    }

    // ------------------------------------------------------------ Reading the folder

    class NotOurs(message: String) : IllegalArgumentException(message)

    /** The folder as read. */
    data class Read(
        val exported: String,
        val backup: BackupFile,
        val sharedText: String?,
        val days: Map<String, DayExtra>,
        val phone: PhoneBackup.Read?,
    )

    /** Reads the folder through [file] (a name in it → its text, or null). Throws [NotOurs] with a plain sentence. */
    fun read(file: (String) -> String?): Read {
        val manifest = file(MANIFEST)?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() }
            ?: throw NotOurs("That folder is not an ObsiTime export. Pick the folder Export everything made.")
        if ((manifest["format"] as? JsonPrimitive)?.contentOrNull != FORMAT) throw NotOurs("That folder is not an ObsiTime export.")
        val v = (manifest["version"] as? JsonPrimitive)?.intOrNull ?: 1
        if (v > VERSION) throw NotOurs("That export is from a newer ObsiTime. Update the app, then try again.")
        val backup = file(ENTRIES_JSON)?.let { Backup.read(it) } ?: throw NotOurs("The export has no entries.json.")
        return Read(
            (manifest["exported"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
            backup,
            file(SHARED),
            readDays(file(DAYS)),
            PhoneBackup.read(file(PHONE)),
        )
    }

    // ------------------------------------------------------------ Importing

    /** What an import did, for its one-line summary. */
    data class Done(
        val added: Int = 0,
        val already: Int = 0,
        val notesMade: Int = 0,
        val notesMerged: Int = 0,
        val plans: Int = 0,
        val plansKept: Int = 0,
        val ratings: Int = 0,
        val settingsCopied: Boolean = false,
    )

    /** "Added 1,204 entries. Made 180 notes, merged into 12. 30 plans." Parts with nothing to say are left out. */
    fun summary(d: Done): String {
        val parts = ArrayList<String>()
        parts += if (d.added == 1) "Added 1 entry" else "Added ${"%,d".format(java.util.Locale.US, d.added)} entries"
        val notes = listOfNotNull(
            d.notesMade.takeIf { it > 0 }?.let { if (it == 1) "made 1 note" else "made $it notes" },
            d.notesMerged.takeIf { it > 0 }?.let { "merged into $it that were there" },
        )
        if (notes.isNotEmpty()) parts += notes.joinToString(", ").replaceFirstChar { it.uppercase() }
        if (d.plans > 0) parts += if (d.plans == 1) "1 plan" else "${d.plans} plans"
        if (d.plansKept > 0) parts += "${d.plansKept} days kept their own plan"
        if (d.already > 0) parts += "${"%,d".format(java.util.Locale.US, d.already)} already there"
        return parts.joinToString(". ") + "."
    }

    /**
     * Imports [r] into the vault behind [store] and [io]: the settings note (copied when there is none, else its
     * path rows merged in), then every entry not there yet in its own device's region, then each day's plan and
     * rating where the day has none. A missing daily note is made from your template; an existing one only
     * gains lines. Never deletes or replaces a line.
     */
    fun importInto(store: TimeStore, io: TimeIo, r: Read): Done {
        var copied = false
        // 1. Settings: the note as it was on the other phone, or merged path rows into the one here.
        if (io.read(TimeShared.SHARED_PATH) == null) {
            val text = r.sharedText?.takeIf { it.isNotBlank() } ?: TimeShared.newSharedFile(r.backup.settings ?: TimeShared.DEFAULT)
            io.create(TimeShared.SHARED_PATH, text)
            copied = true
        }
        if (r.backup.rows.isNotEmpty()) io.process(TimeShared.SHARED_PATH) { t ->
            val l = Lines(t)
            val have = TimeShared.readRows(l).associateBy { TimePaths.keyOf(it.path) }
            for (row in r.backup.rows) Backup.mergeRow(have[TimePaths.keyOf(row.path)], row)?.let { TimeShared.setRow(l, it) }
            l.toString()
        }
        store.loadShared()
        store.clearCache()

        // 2. Entries, a file at a time. Daily notes that are missing are made first.
        var added = 0
        var already = 0
        val made = HashSet<String>()
        val merged = HashSet<String>()
        val daily = store.shared.storage == StorageMode.DailyNote
        val byFile = LinkedHashMap<String, Pair<Boolean, MutableList<Entry>>>()
        for (e in r.backup.entries.sortedWith(compareBy({ it.date }, { it.start }))) {
            val (path, headings) = if (daily) store.dailyPathFor(e.date) to false else store.sourceFor(e.date).let { it.path to it.dayHeadings }
            byFile.getOrPut(path) { headings to ArrayList() }.second += e
        }
        for ((path, v) in byFile) {
            val (headings, list) = v
            if (io.read(path) == null) {
                if (daily) store.makeDaily(list.first().date) else io.create(path, newLogFile(store.shared.storage, list.first().date))
                made += path
            }
            val place = store.place(headings)
            var n = 0
            io.process(path) { t ->
                val l = Lines(t)
                val have = TimeDoc.parseDoc(l, if (headings) "" else list.first().date).entries.map { "${it.date}|${it.id}" }.toHashSet()
                n = 0
                for (e in list) {
                    if (!have.add("${e.date}|${e.id}")) continue
                    val dev = TimeDoc.cleanDevice(e.device.ifEmpty { "import" })
                    TimeDoc.putEntry(l, dev, e.date, e.copy(path = TimePaths.cleanPath(e.path), device = "", date = "", line = -1, hasId = true), place)
                    n++
                }
                l.toString()
            }
            added += n
            already += list.size - n
            if (path !in made && n > 0) merged += path
        }

        // 3. Plans and ratings, into each day's note, only where the day has none of its own. Ticked daily tasks and
        // the one thing too, only where the note has none.
        val importTasks = runCatching { DailyTasks.parse(io.read(TimeShared.SHARED_PATH).orEmpty()) }.getOrDefault(emptyList())
        val fmt = runCatching { TaskFormat.fromTasksPlugin(io.read(Pyramid.TASKS_PLUGIN_JSON)) }.getOrDefault(TaskFormat.EMOJI)
        var plans = 0
        var kept = 0
        var ratings = 0
        for ((date, x) in r.days.toSortedMap()) {
            val path = store.dailyPathFor(date)
            if (io.read(path) == null) {
                store.makeDaily(date)
                made += path
            }
            // Set inside the change and counted after it: a vault write may run the change again on a fresher read.
            var plan = 0
            var keep = 0
            var rated = 0
            io.process(path) { t ->
                var out = t
                plan = 0; keep = 0; rated = 0
                out = tasksInto(out, date, x, importTasks, fmt)
                if (x.plan.isNotEmpty()) {
                    if (Plan.parse(out).isEmpty()) { out = Plan.write(out, x.plan); plan = 1 } else keep = 1
                }
                if (x.rating != null && DayNote.rating(out) == null) {
                    out = DayNote.writeRating(out, x.rating, x.improve, x.planKept, x.critical)
                    rated = 1
                }
                out
            }
            plans += plan
            kept += keep
            ratings += rated
        }
        store.clearCache()
        return Done(added, already, made.size, (merged - made).size, plans, kept, ratings, copied)
    }

    /** A day's ticked tasks and one thing from an export, into its note, where the note has none of its own. */
    fun tasksInto(text: String, date: String, x: DayExtra, tasks: List<DailyTask>, fmt: TaskFormat): String {
        var out = text
        val d = app.obsi.core.time.TimeDates.parseYmd(date) ?: return out
        if (x.tasks.isNotEmpty() && tasks.isNotEmpty()) {
            val have = TaskBlock.read(out, tasks, fmt)
            for ((n, st) in x.tasks) {
                val t = DailyTasks.find(tasks, n) ?: continue
                if (have[DailyTasks.key(t.name)] != null) continue
                out = TaskBlock.apply(out, t, if (st == "done") TaskOp.Tick else TaskOp.Skip, d, fmt)
            }
        }
        if (x.oneThing.isNotBlank() && !OneThings.read(out).isSet) {
            out = OneThings.write(out, app.obsi.core.time.OneThing(text = x.oneThing, done = app.obsi.core.time.OneThingDone.of(x.oneThingDone)))
        }
        return out
    }

    private fun newLogFile(mode: StorageMode, date: String): String =
        if (mode == StorageMode.Month) "---\ntags: [hours-log]\nmonth: ${date.take(7)}\n---\n"
        else "---\ntags: [hours-log]\nyear: ${date.take(4)}\n---\n"
}
