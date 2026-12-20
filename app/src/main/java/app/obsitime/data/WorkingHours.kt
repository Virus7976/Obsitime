package app.obsitime.data

import app.obsi.core.time.Entry
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimeLine
import app.obsi.core.time.TimePaths
import java.time.LocalDateTime

/**
 * Import from "WorkingHours – Time Tracker" (Timo Partl, package partl.workinghours). Its backup (`.wh`) is a
 * gzipped SQLite database; [app.obsitime.system.WorkingHoursFile] reads it into these rows, and everything here
 * is pure, so the mapping is tested without a phone.
 *
 * WorkingHours has projects and tags, ObsiTime has paths and #tags, so by default:
 * - the project is the path ("School");
 * - a tag used with one project in 80% or more of its uses is a level under it ("School/Math");
 * - a tag whose name says how it went is the rating (Productive ★5, Waste Time ★1);
 * - every other tag is a #tag in the note.
 * All of it can be changed before anything is written ([Plan]).
 */
object WorkingHours {
    data class Project(val id: Long, val name: String, val color: String = "", val sortIndex: Int = 0, val hidden: Boolean = false)
    data class Tag(val id: Long, val name: String, val color: String = "", val sortIndex: Int = 0, val hidden: Boolean = false)

    /** One work unit. Times are .NET ticks (100 ns since 0001-01-01), wall clock on the phone that made them. */
    data class WorkUnit(
        val id: Long,
        val projectId: Long,
        val start: Long,
        val end: Long,
        /** Worked time, without pauses: can be less than end - start. */
        val duration: Long,
        val description: String = "",
        val details: String = "",
        val tagIds: List<Long> = emptyList(),
    )

    data class Db(val projects: List<Project>, val tags: List<Tag>, val units: List<WorkUnit>)

    /** What a tag becomes. */
    enum class Role(val label: String) { Level("Level"), Good("Good"), Bad("Bad"), Tag("Tag") }

    /**
     * The choices made before importing: the path for each project (a new name keeps the old one as an
     * alias), and the role of each tag. A [Role.Level] tag is a level only under its [home] project.
     */
    data class Plan(val paths: Map<Long, String>, val roles: Map<Long, Role>, val home: Map<Long, Long>)

    const val TICKS_PER_SECOND = 10_000_000L
    private val EPOCH: LocalDateTime = LocalDateTime.of(1, 1, 1, 0, 0)
    private val GOOD = listOf("productive", "good", "worth")
    private val BAD = listOf("waste", "bad", "wasted")
    private val NOT_TAG = Regex("""[^\p{L}\p{N}_/-]+""")
    private val BREAKS = Regex("[\r\n]+")

    /** A tick count as the wall-clock time it was. */
    fun time(ticks: Long): LocalDateTime = EPOCH.plusSeconds(ticks / TICKS_PER_SECOND)

    /** The tick count of a wall-clock time (for tests and fixtures). */
    fun ticks(t: LocalDateTime): Long = java.time.Duration.between(EPOCH, t).seconds * TICKS_PER_SECOND

    /** "#AARRGGBB" or "#RRGGBB" as "#RRGGBB"; "" when it is not a colour. */
    fun colour(c: String): String {
        val t = c.trim().removePrefix("#")
        if (t.isEmpty() || !t.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return ""
        return when (t.length) { 8 -> "#" + t.substring(2).uppercase(); 6 -> "#" + t.uppercase(); else -> "" }
    }

    /** A tag as a #tag word: lower case, spaces as "-". */
    fun slug(name: String): String = name.trim().lowercase().replace(Regex("\\s+"), "-").replace(NOT_TAG, "").trim('-')

    /** Good, Bad, or null, from a tag's name. A name that says both says neither. */
    fun ratingOf(name: String): Role? {
        val n = name.lowercase()
        val good = GOOD.any { it in n }
        val bad = BAD.any { it in n }
        return when { good && !bad -> Role.Good; bad && !good -> Role.Bad; else -> null }
    }

    private fun nameOf(p: Project) = TimePaths.cleanPath(p.name.replace("/", "-")).ifEmpty { "Project ${p.id}" }

    /** The default plan: project names as paths, rating words as ratings, tags that live in one project as its levels. */
    fun defaultPlan(db: Db): Plan {
        val paths = db.projects.associate { it.id to nameOf(it) }
        val uses = HashMap<Long, HashMap<Long, Int>>()
        for (u in db.units) for (t in u.tagIds.distinct()) uses.getOrPut(t) { HashMap() }.merge(u.projectId, 1, Int::plus)
        val roles = HashMap<Long, Role>()
        val home = HashMap<Long, Long>()
        for (t in db.tags) {
            val byProject = uses[t.id].orEmpty()
            byProject.maxByOrNull { it.value }?.let { home[t.id] = it.key }
            val r = ratingOf(t.name)
            if (r != null) { roles[t.id] = r; continue }
            // A tag named like the project it lives in ("School" on School) adds nothing: never School/School.
            if (home[t.id]?.let { paths[it] }?.equals(t.name.trim(), ignoreCase = true) == true) { roles[t.id] = Role.Tag; continue }
            val total = byProject.values.sum()
            val top = byProject.values.maxOrNull() ?: 0
            roles[t.id] = if (total > 0 && top * 5 >= total * 4) Role.Level else Role.Tag
        }
        return Plan(paths, roles, home)
    }

    /** How many units each tag is on, for the sheet. */
    fun useCounts(db: Db): Map<Long, Int> {
        val out = HashMap<Long, Int>()
        for (u in db.units) for (t in u.tagIds.distinct()) out.merge(t, 1, Int::plus)
        return out
    }

    /**
     * The entries, with the plan applied. Start is the unit's start; the end is start plus the worked
     * duration, so totals match WorkingHours. Units under a minute, or with no project, are skipped and counted.
     * Ids come from start and path, so a second import adds nothing.
     */
    fun entries(db: Db, plan: Plan): CsvImport.Result {
        val projects = db.projects.associateBy { it.id }
        val tags = db.tags.associateBy { it.id }
        val out = ArrayList<Imported>()
        var skipped = 0
        for (u in db.units.sortedBy { it.start }) {
            val base = plan.paths[u.projectId]?.let { TimePaths.cleanPath(it) }.orEmpty()
            val minutes = Math.round(u.duration.toDouble() / TICKS_PER_SECOND / 60).toInt()
            if (projects[u.projectId] == null || base.isEmpty() || minutes < 1) { skipped++; continue }
            val start = time(u.start)
            val startMin = start.hour * 60 + start.minute
            val unitTags = u.tagIds.distinct().mapNotNull { tags[it] }.filterNot { it.name.trim().equals(base, ignoreCase = true) }
            // The level: a Level tag at home in this project; the lowest SortIndex wins, the rest become #tags.
            val level = unitTags.filter { plan.roles[it.id] == Role.Level && plan.home[it.id] == u.projectId }.minByOrNull { it.sortIndex }
            val good = unitTags.any { plan.roles[it.id] == Role.Good }
            val bad = unitTags.any { plan.roles[it.id] == Role.Bad }
            val rating = when { good && !bad -> 5; bad && !good -> 1; else -> null }
            val words = unitTags.filter { it != level && plan.roles[it.id] != Role.Good && plan.roles[it.id] != Role.Bad }
                .map { slug(it.name) }.filter { it.isNotEmpty() }.distinct()
            val path = TimePaths.cleanPath(if (level != null) base + "/" + level.name.replace("/", "-") else base)
            val text = listOf(u.description, u.details).map { it.replace(BREAKS, " ").trim() }.filter { it.isNotEmpty() }.joinToString(" · ")
            val note = (listOf(text) + words.map { "#$it" }).filter { it.isNotEmpty() }.joinToString(" ")
            out += Imported(TimeDates.ymd(start), Entry(TimeLine.derivedId(startMin, path), startMin, startMin + minutes, path, rating, note, hasId = true))
        }
        return CsvImport.Result(out.distinctBy { it.date + "|" + it.entry.id }, skipped)
    }

    /**
     * The path rows to save: project colours on the top paths, tag colours on their levels, and a renamed
     * project's old name as an alias of its new path.
     */
    fun rows(db: Db, plan: Plan): List<PathRow> {
        val out = LinkedHashMap<String, PathRow>()
        for (p in db.projects) {
            val path = TimePaths.cleanPath(plan.paths[p.id].orEmpty())
            if (path.isEmpty()) continue
            val old = nameOf(p)
            val aliases = if (TimePaths.keyOf(old) != TimePaths.keyOf(path)) listOf(old) else emptyList()
            out[TimePaths.keyOf(path)] = PathRow(path, colour(p.color), aliases = aliases)
        }
        for (t in db.tags) {
            if (plan.roles[t.id] != Role.Level) continue
            val home = plan.home[t.id] ?: continue
            val base = TimePaths.cleanPath(plan.paths[home].orEmpty())
            val c = colour(t.color)
            if (base.isEmpty() || c.isEmpty()) continue
            val path = TimePaths.cleanPath(base + "/" + t.name.replace("/", "-"))
            out[TimePaths.keyOf(path)] = (out[TimePaths.keyOf(path)] ?: PathRow(path)).copy(colour = c)
        }
        return out.values.toList()
    }
}
