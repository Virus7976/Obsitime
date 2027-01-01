package app.obsitime

import app.obsi.core.time.TimeOffClock
import app.obsi.core.time.Day
import app.obsi.core.time.Entry
import app.obsi.core.time.PathRow
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.time.TimeSettings
import app.obsi.core.time.TimeShared
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsi.core.time.DailyTask
import app.obsitime.data.Alongside
import app.obsitime.data.AwakeDays
import app.obsitime.data.DayTemplates
import app.obsitime.data.PyramidOffers
import app.obsitime.data.LearnedMemory
import app.obsitime.data.LearnedSetup
import app.obsitime.data.OffClock
import app.obsitime.data.SetupOffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale
import kotlin.random.Random

/**
 * The learned-setup eval: synthetic years for five kinds of people, replayed day by day through the real engine
 * ([LearnedSetup.candidates] + [LearnedSetup.pick]), with a person who opens Review the day on some evenings and
 * answers. Every number of the research rules is asserted: nothing in the quiet days, the caps, no repeats (by
 * core offerId, so a reworded offer is still a repeat), every offer's number true of the data (recounted here from
 * the raw entries, not through the engine), saying No to everything goes silent, precision against what each
 * persona was planted with, a chaotic tracker hears almost nothing, and the pause after a life change.
 * The per-persona numbers print (see the test report's standard output).
 */
class LearnedSetupSimTest {
    private val start: LocalDate = LocalDate.of(2027, 1, 4)
    private val year = 365

    // ------------------------------------------------------------ Personas

    private class Persona(
        val name: String,
        /** Entries of one day (raw, as written), from the day's index, date and a seeded random. */
        val dayOf: (Int, LocalDate, Random) -> List<Entry>,
        /** True when the offer is one this persona was planted with (a Yes is right). */
        val truth: (SetupOffer) -> Boolean,
        /** Chance of opening Review the day on an evening. */
        val opens: Double = 0.7,
        /** Day index a life change was planted at, or -1. */
        val lifeChange: Int = -1,
        /** Takes an accepted goal back by hand this many days later (set then removed), or -1. */
        val removesGoalAfter: Int = -1,
    )

    private fun id(d: LocalDate, n: Int) = "${d}x$n"

    private val student = Persona(
        "student",
        dayOf = { i, d, r ->
            val ds = d.toString()
            val out = ArrayList<Entry>()
            var n = 0
            fun add(a: Int, b: Int, p: String, note: String = "") { out += e(ds, id(d, n++), a, b, p, note = note) }
            val summer = i in 170..250
            val weekday = d.dayOfWeek.value <= 5
            if (weekday && !summer) {
                if (r.nextDouble() < 0.92) add(hm(8, 30), hm(10), "School/Math")
                if (r.nextDouble() < 0.9) add(hm(10, 15), hm(12), "School/English")
                add(hm(12), hm(12, 40), "Lunch")
                if (r.nextDouble() < 0.85) add(hm(16), hm(17, 30), "Homework")
            } else if (weekday) {
                add(hm(9), hm(13), "Job")
                add(hm(13, 30), hm(17), "Job")
                if (r.nextDouble() < 0.6) add(hm(18), hm(20), "Beach")
            } else {
                if (r.nextDouble() < 0.6) add(hm(10), hm(11, 30), "Sports")
                add(hm(13) + r.nextInt(120), hm(16) + r.nextInt(60), "Games")
            }
            if (r.nextDouble() < (if (weekday) 0.75 else 0.5)) add(hm(21), hm(21, 40), "Reading", if (r.nextDouble() < 0.85) "ch ${i % 30} #book" else "")
            if (r.nextDouble() < 0.95) add(hm(23), hm(31), "Bed")
            out
        },
        truth = { o ->
            o.id.startsWith("off-the-clock:bed") || o.id == "ask:reading" || o.kind == "template" && o.target in WEEKDAYS ||
                o.kind in PATH_KINDS && listOf("school", "homework", "reading", "sports", "job").any { TimePaths.isUnder(o.path, it) } ||
                o.kind == SetupOffer.FRESH_START
        },
        lifeChange = 170,
    )

    private val shiftWorker = Persona(
        "shift worker",
        dayOf = { i, d, r ->
            val ds = d.toString()
            val out = ArrayList<Entry>()
            var n = 0
            fun add(a: Int, b: Int, p: String, note: String = "") { out += e(ds, id(d, n++), a, b, p, note = note) }
            val shift = i % 8 < 4
            if (shift) {
                add(hm(8), hm(15), "Sleep")
                if (r.nextDouble() < 0.9) add(hm(16, 30), hm(17, 30), "Gym")
                add(hm(19), hm(31), "Work")
            } else {
                add(hm(0), hm(8), "Sleep")
                if (r.nextDouble() < 0.8) add(hm(10), hm(11), "Gym")
                add(hm(12) + r.nextInt(90), hm(15) + r.nextInt(60), listOf("Errands", "Family", "Chores")[r.nextInt(3)])
            }
            out
        },
        // A weekly goal on Work is fair for a shift worker; Off the clock on Work, or a weekday rule (hours, templates) on a rotation, is not.
        truth = { o -> o.id == "goal:gym" || o.id == "goal:work" || o.kind == "break-after" || o.id == "daily-task:Gym" || o.kind == "floor" && o.path in setOf("Gym", "Work") },
        opens = 0.55,
    )

    private val nightOwl = Persona(
        "night owl",
        dayOf = { i, d, r ->
            val ds = d.toString()
            val out = ArrayList<Entry>()
            var n = 0
            fun add(a: Int, b: Int, p: String, note: String = "") { out += e(ds, id(d, n++), a, b, p, note = note) }
            add(hm(3), hm(11), "Sleep")
            if (d.dayOfWeek.value <= 5) add(hm(12), hm(18), "Work")
            if (r.nextDouble() < 0.85) add(hm(20), hm(25, 45), "Coding")
            if (r.nextDouble() < 0.8) add(hm(25, 50), hm(26, 10), "Journal", if (r.nextDouble() < 0.9) "felt ok #mood" else "")
            out
        },
        truth = { o ->
            o.kind == "awake-day" || o.kind == "day-starts" || o.id == "ask:journal" || o.kind == "break-after" ||
                o.kind in PATH_KINDS && o.path in setOf("Coding", "Journal", "Work")
        },
    )

    private val parent = Persona(
        "parent",
        dayOf = { i, d, r ->
            val ds = d.toString()
            val out = ArrayList<Entry>()
            var n = 0
            fun add(a: Int, b: Int, p: String, note: String = "") { out += e(ds, id(d, n++), a, b, p, note = note) }
            add(hm(7), hm(8, 30), "Kids")
            if (d.dayOfWeek.value <= 5) {
                add(hm(9), hm(12), "Work")
                add(hm(13), hm(17), "Work")
            } else add(hm(10), hm(12) + r.nextInt(60), listOf("Park", "Shopping", "Visit")[r.nextInt(3)])
            if (r.nextDouble() < 0.85) {
                add(hm(17, 15), hm(18), "Cooking")
                // A podcast on while cooking, some days: the same minutes on two paths.
                if (r.nextDouble() < 0.5) add(hm(17, 20), hm(17, 50), "Podcast")
            }
            add(hm(18), hm(20, 30), "Kids")
            if (r.nextDouble() < 0.3) add(hm(21), hm(22), "TV")
            out
        },
        truth = { o ->
            o.kind == "break-after" || o.kind == "template" && o.target in WEEKDAYS || o.id == "alongside:podcast" ||
                o.kind in PATH_KINDS && o.path in setOf("Cooking", "Work", "Kids")
        },
        opens = 0.5,
        removesGoalAfter = 20,
    )

    private val chaotic = Persona(
        "chaotic",
        dayOf = { _, d, r ->
            val ds = d.toString()
            val out = ArrayList<Entry>()
            if (r.nextDouble() < 0.75) {
                var t = hm(7) + r.nextInt(240)
                repeat(3 + r.nextInt(5)) { n ->
                    val len = 15 + r.nextInt(90)
                    if (t + len < hm(24, 30)) out += e(ds, id(d, n), t, t + len, "P${1 + r.nextInt(25)}", note = if (r.nextDouble() < 0.3) "x" else "")
                    t += len + r.nextInt(150)
                }
            }
            out
        },
        truth = { false },
        opens = 0.6,
    )

    private val personas = listOf(student, shiftWorker, nightOwl, parent, chaotic)

    // ------------------------------------------------------------ The replay

    private enum class Policy { TRUTH, NO_TO_ALL }

    private class Shown(val day: Int, val offer: SetupOffer, val comeback: Boolean, val priorEvidence: Int)

    private class Run(val shown: List<Shown>, val quietUntil: Int, val lifeSeen: Int, val raw: Map<String, List<Entry>>, val removedIds: List<String>)

    private fun replay(p: Persona, policy: Policy, seed: Int = 7): Run {
        val r = Random(seed)
        val dates = (0 until year).map { start.plusDays(it.toLong()) }
        val raw = LinkedHashMap<String, List<Entry>>()
        dates.forEachIndexed { i, d -> raw[d.toString()] = p.dayOf(i, d, r) }
        val all = TimeFixtures.days(dates.map { it.toString() }, raw.values.flatten()).associateBy { it.date }

        var s = TimeSettings()
        var rows = mapOf<String, PathRow>()
        var clock = TimeOffClock.Clock()
        var templates = listOf<DayTemplates.Template>()
        var tasks = listOf<DailyTask>()
        var mem = LearnedMemory()
        val shown = ArrayList<Shown>()
        val removeAt = HashMap<Int, String>()
        val removed = ArrayList<String>()
        var quietUntil = -1
        var lifeSeen = -1
        val answer = Random(seed + 1)

        for ((i, today) in dates.withIndex()) {
            removeAt[i]?.let { path -> rows = rows + (TimePaths.keyOf(path) to rows.getValue(TimePaths.keyOf(path)).copy(goal = "")); removed += "goal:" + TimePaths.keyOf(path) }
            if (r.nextDouble() >= p.opens) continue
            val history = (0..LearnedSetup.READ_DAYS).mapNotNull { all[today.minusDays(it.toLong()).toString()] }.reversed()
            val off: (String) -> Boolean = { clock.isOff(it) }
            val tracked = LearnedSetup.trackedDays(history, s, today, off)
            if (quietUntil < 0 && tracked >= LearnedSetup.QUIET_TRACKED_DAYS && i >= LearnedSetup.QUIET_DAYS) quietUntil = i
            val cands = LearnedSetup.candidates(
                LearnedSetup.Sources(today, history, s, rows, clock, templates = templates, locale = Locale.US, tasks = tasks),
            )
            val t = LearnedSetup.Today(
                today.toString(), tracked, firstUse = start.toString(), learnFrom = s.learnFrom?.toString().orEmpty(),
                lowDay = answer.nextDouble() < 0.08, shift = LearnedSetup.shift(history, s, today, off),
            )
            val before = mem
            val pick = LearnedSetup.pick(mem, cands, t, { s.hasDeclined(it) }, Locale.US)
            mem = pick.memory
            if (lifeSeen < 0 && mem.lifeSeen.isNotEmpty()) lifeSeen = TimeDates.daysBetween(start.toString(), mem.lifeSeen)
            for (d in pick.decline) s = s.copy(declinedOffers = TimeShared.declineOffer(s.declinedOffers, d))
            val o = pick.offer ?: continue
            val log = mem.log.last { TimeShared.offerId(it.id) == TimeShared.offerId(o.id) }
            if (log.first == today.toString() && log.shows == 1 && before.log.none { it === log }) {
                val prior = before.log.filter { TimeShared.offerId(it.id) == TimeShared.offerId(o.id) }
                shown += Shown(i, o, prior.isNotEmpty(), prior.lastOrNull()?.evidence ?: 0)
            }
            // The person: sometimes lets it sit, else answers.
            if (answer.nextDouble() < 0.25) continue
            val yes = policy == Policy.TRUTH && p.truth(o)
            if (yes) {
                mem = LearnedSetup.answer(mem, o.id, LearnedSetup.YES, today.toString())
                when (o.kind) {
                    "off-the-clock" -> clock = clock.copy(set = clock.set + (TimePaths.keyOf(o.path) to true))
                    "ask" -> rows = rows + (TimePaths.keyOf(o.path) to (rows[TimePaths.keyOf(o.path)] ?: PathRow(o.path)).copy(ask = true))
                    "goal" -> {
                        rows = rows + (TimePaths.keyOf(o.path) to (rows[TimePaths.keyOf(o.path)] ?: PathRow(o.path)).copy(goal = o.value))
                        if (p.removesGoalAfter > 0) removeAt[i + p.removesGoalAfter] = o.path
                    }
                    "template" -> templates = templates + DayTemplates.Template(o.value, o.plan, setOf(DayOfWeek.valueOf(o.target)))
                    PyramidOffers.DAILY_TASK -> tasks = tasks + PyramidOffers.taskFor(o)
                    PyramidOffers.FLOOR -> rows = rows + (TimePaths.keyOf(o.path) to (rows[TimePaths.keyOf(o.path)] ?: PathRow(o.path)).copy(goal = o.target))
                    Alongside.KIND -> rows = rows + (TimePaths.keyOf(o.path) to (rows[TimePaths.keyOf(o.path)] ?: PathRow(o.path)).copy(alongside = true))
                    else -> o.accept(s)?.let { s = it.second }
                }
            } else {
                mem = LearnedSetup.answer(mem, o.id, LearnedSetup.NO, today.toString())
                s = s.copy(declinedOffers = TimeShared.declineOffer(s.declinedOffers, o.id))
            }
        }
        return Run(shown, quietUntil, lifeSeen, raw, removed)
    }

    // ------------------------------------------------------------ Recounting the evidence from raw entries

    private fun entriesIn(raw: Map<String, List<Entry>>, today: LocalDate, back: IntRange) =
        back.flatMap { b -> raw[today.minusDays(b.toLong()).toString()].orEmpty() }

    private fun number(text: String): Int = Regex("""\d+""").find(text)!!.value.toInt()

    /** "Your lowest week was 3h 15m." as minutes (the first duration in [text]). */
    private fun minutesOf(text: String): Int {
        val m = Regex("""(?:(\d+)h)?\s*(?:(\d+)m)?""").findAll(text).first { it.value.isNotBlank() && (it.groupValues[1].isNotEmpty() || it.groupValues[2].isNotEmpty()) }
        return (m.groupValues[1].toIntOrNull() ?: 0) * 60 + (m.groupValues[2].toIntOrNull() ?: 0)
    }

    /** The offer's number, recounted from what was written; true when the offer never overstates it. */
    private fun evidenceTrue(o: SetupOffer, raw: Map<String, List<Entry>>, today: LocalDate): Boolean {
        val n = number(o.text)
        val key = TimePaths.keyOf(o.path)
        return when (o.kind) {
            "off-the-clock" -> {
                val nights = HashSet<String>()
                for (b in 1..20) {
                    val d = today.minusDays(b.toLong())
                    for (x in raw[d.toString()].orEmpty()) if (TimePaths.keyOf(x.path) == key) {
                        val end = x.end ?: continue
                        val m = if (x.start < hm(5)) minOf(end, hm(5)) - x.start else minOf(end, hm(29)) - maxOf(x.start, hm(21))
                        if (m >= 180) nights += if (x.start < hm(5)) d.minusDays(1).toString() else d.toString()
                    }
                }
                n >= 5 && n <= nights.size
            }
            "ask" -> {
                val list = entriesIn(raw, today, 1..20).filter { TimePaths.keyOf(it.path) == key && (it.end ?: 0) - it.start >= 5 }
                val all = Regex("""of (\d+)""").find(o.text)!!.groupValues[1].toInt()
                n <= list.count { it.note.isNotBlank() } && all == list.size && n >= 0.6 * all
            }
            "goal" -> {
                fun done(b: Int) = raw[today.minusDays(b.toLong()).toString()].orEmpty()
                    .filter { TimePaths.isUnder(it.path, key) }.sumOf { (it.end ?: it.start) - it.start } >= 10
                val w1 = (1..7).count(::done)
                val w2 = (8..14).count(::done)
                n == w1 + w2 && w1 >= 4 && w2 >= 4
            }
            "template" -> {
                val dow = DayOfWeek.valueOf(o.target)
                val last = (1..42).map { today.minusDays(it.toLong()) }.filter { it.dayOfWeek == dow }
                n in 5..6 && last.count { raw[it.toString()].orEmpty().isNotEmpty() } >= n
            }
            "awake-day" -> {
                fun lateNight(d: LocalDate): Boolean {
                    val own = raw[d.toString()].orEmpty().filter { !TimePaths.leafOf(it.path).equals("sleep", true) }.maxOfOrNull { it.end ?: 0 } ?: 0
                    val next = raw[d.plusDays(1).toString()].orEmpty().filter { it.start < hm(4) && !TimePaths.leafOf(it.path).equals("sleep", true) }
                        .maxOfOrNull { 1440 + (it.end ?: 0) } ?: 0
                    return maxOf(own, next) >= hm(23)
                }
                // The "every day" offer: its late nights, over every weekday of the window.
                if (o.key == "awake") return o.days >= AwakeDays.EVERY_DAY_MIN * AwakeDays.MIN_DAYS && o.days <= (1..42).count { lateNight(today.minusDays(it.toLong())) }
                val dow = DayOfWeek.entries.first { o.text.contains(it.getDisplayName(java.time.format.TextStyle.FULL, Locale.US) + "s") }
                val late = (1..42).map { today.minusDays(it.toLong()) }.filter { it.dayOfWeek == dow }.count { d ->
                    val own = raw[d.toString()].orEmpty().filter { !TimePaths.leafOf(it.path).equals("sleep", true) }.maxOfOrNull { it.end ?: 0 } ?: 0
                    val next = raw[d.plusDays(1).toString()].orEmpty().filter { it.start < hm(4) && !TimePaths.leafOf(it.path).equals("sleep", true) }
                        .maxOfOrNull { 1440 + (it.end ?: 0) } ?: 0
                    maxOf(own, next) >= hm(23)
                }
                n >= 3 && n <= late
            }
            "break-after" -> {
                val long = (1..20).count { b ->
                    val list = raw[today.minusDays(b.toLong()).toString()].orEmpty()
                        .filter { !TimePaths.leafOf(it.path).equals("sleep", true) }.sortedBy { it.start }
                    var best = 0
                    var from = -1
                    var to = -1
                    for (x in list) {
                        val end = x.end ?: continue
                        if (from < 0 || x.start > to + 5) from = x.start
                        to = maxOf(to, end)
                        best = maxOf(best, to - from)
                    }
                    best >= 120
                }
                n >= 5 && n <= long
            }
            PyramidOffers.DAILY_TASK -> {
                val part = PyramidOffers.Part.entries.first { o.text.contains(" ${it.word}.") }
                val hits = (1..PyramidOffers.HABIT_WINDOW).count { b ->
                    val list = raw[today.minusDays(b.toLong()).toString()].orEmpty().filter { TimePaths.keyOf(it.path) == key }
                    list.sumOf { (it.end ?: it.start) - it.start } >= PyramidOffers.HABIT_MIN && PyramidOffers.partOf(list.minOf { it.start }) == part
                }
                n >= PyramidOffers.HABIT_DAYS && n <= hits
            }
            PyramidOffers.FLOOR -> {
                val claimed = minutesOf(o.text)
                val weekFrom = PyramidOffers.weekStartOf(today, DayOfWeek.MONDAY)
                val weeks = (1..PyramidOffers.FLOOR_WEEKS).mapNotNull { w ->
                    val days = (0 until 7).map { weekFrom.minusDays((7 * w - it).toLong()).toString() }
                    val all = days.flatMap { raw[it].orEmpty() }
                    if (all.isEmpty()) null else all.filter { TimePaths.isUnder(it.path, key) }.sumOf { x -> (x.end ?: x.start) - x.start }
                }
                weeks.size == PyramidOffers.FLOOR_WEEKS && claimed >= PyramidOffers.FLOOR_MIN && claimed <= weeks.min()
            }
            "day-starts" -> {
                // Nights something that counts ran past 01:00 and was over by 04:00.
                val nights = (1..14).count { b ->
                    raw[today.minusDays(b.toLong()).toString()].orEmpty().any { x ->
                        val end = x.end ?: return@any false
                        !TimePaths.leafOf(x.path).equals("sleep", true) && x.start >= hm(12) && end - 1440 > 60 && end - 1440 <= 240
                    }
                }
                o.days >= 3 && o.days <= nights
            }
            Alongside.KIND -> {
                val other = TimePaths.keyOf(o.target)
                var times = 0
                for (b in 0..20) {
                    val list = raw[today.minusDays(b.toLong()).toString()].orEmpty()
                    for (x in list.filter { TimePaths.keyOf(it.path) == key }) for (y in list.filter { TimePaths.keyOf(it.path) == other }) {
                        if (x.start < (y.end ?: 0) && y.start < (x.end ?: 0)) times++
                    }
                }
                n >= 3 && n <= times
            }
            SetupOffer.FRESH_START -> true
            else -> true
        }
    }

    // ------------------------------------------------------------ The asserts, per persona

    private fun windowMax(days: List<Int>, width: Int): Int = days.maxOfOrNull { d -> days.count { it in d until d + width } } ?: 0

    @Test fun everyPersonaKeepsEveryRule() {
        val report = StringBuilder("\nLearned setup eval (one synthetic year each)\n")
        report.append("persona        | offers/yr | max 7d | max 30d | first (quiet until) | repeats | false | precision | no-to-all after 60d\n")
        for (p in personas) {
            val run = replay(p, Policy.TRUTH)
            val days = run.shown.map { it.day }
            val first = days.minOrNull() ?: -1
            // Quiet: nothing before 7 days of use and 10 tracked days.
            if (first >= 0) assertTrue("${p.name}: offer on day $first before quiet ended at ${run.quietUntil}", first >= run.quietUntil && run.quietUntil >= 0)
            // Caps.
            val max7 = windowMax(days, 7)
            val max30 = windowMax(days, 30)
            assertTrue("${p.name}: $max7 offers in 7 days", max7 <= LearnedSetup.PER_7)
            assertTrue("${p.name}: $max30 offers in 30 days", max30 <= LearnedSetup.PER_30)
            assertTrue("${p.name}: ${days.size} offers in a year", days.size <= LearnedSetup.PER_YEAR)
            assertTrue("${p.name}: two new offers on one day", days.toSet().size == days.size)
            // Repeats: an id never shows again after an answer; a comeback only with 50% more evidence, once.
            val repeats = run.shown.filter { sh ->
                sh.comeback && (sh.offer.days < Math.ceil(sh.priorEvidence * LearnedSetup.REOFFER_GROWTH) ||
                    run.shown.count { TimeShared.offerId(it.offer.id) == TimeShared.offerId(sh.offer.id) } > 1 + LearnedSetup.MAX_COMEBACKS)
            }.size + run.removedIds.count { id -> run.shown.any { TimeShared.offerId(it.offer.id) == TimeShared.offerId(id) && it.day > 0 && it.comeback } }
            assertEquals("${p.name}: repeated offers", 0, repeats)
            // Every number is true of the data.
            val falseOnes = run.shown.filterNot { evidenceTrue(it.offer, run.raw, start.plusDays(it.day.toLong())) }
            assertEquals("${p.name}: offers overstating their evidence: ${falseOnes.map { it.offer.text }}", 0, falseOnes.size)
            // Precision against what was planted.
            val right = run.shown.count { p.truth(it.offer) }
            val precision = if (run.shown.isEmpty()) 1.0 else right.toDouble() / run.shown.size
            if (p !== chaotic) assertTrue("${p.name}: precision $precision: ${run.shown.map { it.offer.id }}", precision >= 0.7)
            else assertTrue("chaotic heard ${run.shown.size}: ${run.shown.map { it.offer.text }}", run.shown.size <= 1)
            // Saying No to everything: silent within 60 days of the first offer.
            val no = replay(p, Policy.NO_TO_ALL)
            val noFirst = no.shown.minOfOrNull { it.day } ?: 0
            val noLate = no.shown.count { it.day >= noFirst + 60 }
            assertEquals("${p.name}: still offered after 60 days of No: ${no.shown.map { it.day to it.offer.id }}", 0, noLate)
            report.append(
                "%-14s | %9d | %6d | %7d | %8d (%d)%s | %7d | %5d | %8.0f%% | %d (of %d)\n".format(
                    p.name, days.size, max7, max30, first, run.quietUntil, " ".repeat(6), repeats, falseOnes.size, precision * 100, noLate, no.shown.size,
                ),
            )
            report.append("    offers: " + run.shown.joinToString("; ") { "d${it.day} ${it.offer.text}" } + "\n")
        }
        println(report)
    }

    @Test fun aLifeChangePausesThenOffersFreshStartFirst() {
        val run = replay(student, Policy.TRUTH)
        assertTrue("no life change seen (planted at day ${student.lifeChange})", run.lifeSeen in student.lifeChange..student.lifeChange + 14)
        val during = run.shown.filter { it.day in run.lifeSeen until run.lifeSeen + LearnedSetup.LIFE_PAUSE_DAYS }
        assertEquals("offers during the pause: ${during.map { it.offer.text }}", 0, during.size)
        val next = run.shown.firstOrNull { it.day >= run.lifeSeen + LearnedSetup.LIFE_PAUSE_DAYS }
        assertTrue("first offer after the pause: ${next?.offer?.text}", next == null || next.offer.kind == SetupOffer.FRESH_START)
        println("student life change: seen day ${run.lifeSeen}, next offer day ${next?.day}: ${next?.offer?.text}")
    }

    @Test fun setupTipsOffMeansNothingEver() {
        val r = Random(3)
        val dates = (0 until 90).map { start.plusDays(it.toLong()) }
        val raw = dates.mapIndexed { i, d -> student.dayOf(i, d, r) }.flatten()
        val all = TimeFixtures.days(dates.map { it.toString() }, raw)
        var mem = LearnedMemory()
        for ((i, d) in dates.withIndex()) {
            val h = all.take(i + 1).takeLast(LearnedSetup.READ_DAYS)
            val c = LearnedSetup.candidates(LearnedSetup.Sources(d, h, TimeSettings(), locale = Locale.US))
            val p = LearnedSetup.pick(mem, c, LearnedSetup.Today(d.toString(), 30, start.toString(), tipsOn = false), { false })
            assertEquals(null, p.offer)
            mem = p.memory
        }
        assertTrue(mem.log.isEmpty())
    }

    private companion object {
        val WEEKDAYS = setOf("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY")
        /** Kinds about one path that set something on it: a goal, a daily task, a floor. */
        val PATH_KINDS = setOf("goal", PyramidOffers.DAILY_TASK, PyramidOffers.FLOOR)
    }
}
