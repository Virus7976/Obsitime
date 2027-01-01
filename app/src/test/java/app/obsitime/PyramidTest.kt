package app.obsitime

import app.obsi.core.time.Aim
import app.obsi.core.time.AimStep
import app.obsi.core.time.Aims
import app.obsi.core.time.DailyTask
import app.obsi.core.time.DailyTasks
import app.obsi.core.time.OneThing
import app.obsi.core.time.OneThingDone
import app.obsi.core.time.Repeat
import app.obsi.core.time.TaskBlock
import app.obsi.core.time.TaskFormat
import app.obsi.core.time.TaskOp
import app.obsi.core.time.TaskState
import app.obsitime.TimeFixtures.day
import app.obsitime.TimeFixtures.e
import app.obsitime.TimeFixtures.hm
import app.obsitime.data.Everything
import app.obsitime.data.Plan
import app.obsitime.data.Pyramid
import app.obsitime.data.PyramidOffers
import app.obsi.core.time.Day
import app.obsi.core.time.PathRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class PyramidTest {
    // A settings note with the formats people really write in Obsidian: Tasks emoji, tags, a block id, a repeat.
    private val shared = """
        |---
        |tags: [obsitime]
        |---
        |## Daily tasks
        |- Make bed
        |- Read **School/Reading** ⏱ 20m
        |- Gym **Body/Gym** 🔁 every week on Monday, Wednesday, Friday
        |- Stretch #health ⏫ ^stretch1
        |- Journal ⏸
        |
        |## Aims
        |
        |### Engineering
        |By: 2027-09-01
        |Becoming: Someone who finishes what they start
        |Paths: School/Physics, School/Reading
        |Steps:
        |- [x] Pick schools ✅ 2026-11-02
        |- [ ] Apply to the U of A
        |- [ ] Visit
        |""".trimMargin()

    private val tasks = DailyTasks.parse(shared)
    private val aims = Aims.parse(shared)
    private val wed = LocalDate.of(2026, 12, 30) // a Wednesday
    private val thu = LocalDate.of(2026, 12, 31)

    @Test fun realTaskLinesParseThroughCore() {
        assertEquals(5, tasks.size)
        assertEquals(listOf("Make bed", "Read", "Gym"), tasks.take(3).map { it.name })
        assertTrue(tasks[3].name.startsWith("Stretch"))
        assertEquals("School/Reading", tasks[1].path)
        assertEquals(20, tasks[1].minutes)
        assertTrue(tasks[4].paused)
        assertEquals("Engineering", aims.single().name)
    }

    @Test fun todayUsesTheLogicalDateRepeatsAndDaysOff() {
        val wedList = Pyramid.today(tasks, wed, { false }, emptyMap(), { 0 })
        assertTrue(wedList.any { it.task.name == "Gym" })
        assertFalse("paused tasks are never due", wedList.any { it.task.name == "Journal" })
        val thuList = Pyramid.today(tasks, thu, { false }, emptyMap(), { 0 })
        assertFalse(thuList.any { it.task.name == "Gym" })
        // A day off: nothing is due, so nothing is asked.
        assertTrue(Pyramid.today(tasks, wed, { it == wed }, emptyMap(), { 0 }).isEmpty())
    }

    @Test fun timedTaskTicksItselfUnlessUntickedByHand() {
        val read = Pyramid.today(tasks, thu, { false }, emptyMap(), { p -> if (p == "School/Reading") 25 else 0 }).first { it.task.name == "Read" }
        assertTrue(read.done)
        assertTrue(read.auto)
        val unticked = Pyramid.today(tasks, thu, { false }, emptyMap(), { 25 }, setOf(DailyTasks.key("Read"))).first { it.task.name == "Read" }
        assertTrue(unticked.open)
    }

    @Test fun orderPutsRunningThenBlockThenRestAndFolds() {
        val list = Pyramid.today(tasks, wed, { false }, emptyMap(), { 0 })
        val ordered = Pyramid.order(list, running = "Body/Gym", blockNow = "School")
        assertEquals("Gym", ordered[0].task.name)
        assertEquals("Read", ordered[1].task.name)
        val marked = list.map { if (it.task.name == "Make bed") it.copy(state = TaskState.Done) else if (it.task.name == "Gym") it.copy(state = TaskState.Skipped) else it }
        assertEquals("1 done, 1 not today", Pyramid.foldWords(marked))
        assertNull(Pyramid.foldWords(list))
        assertEquals("Make bed", Pyramid.order(marked, null, null).dropWhile { it.open }.first().task.name)
    }

    @Test fun forRunningAndBlockProgress() {
        val list = Pyramid.today(tasks, wed, { false }, emptyMap(), { 0 })
        assertEquals("Read", Pyramid.forRunning(list, "School/Reading/Novel")?.task?.name)
        assertNull(Pyramid.forRunning(list, "Work"))
        val ticked = list.map { if (it.task.name == "Read") it.copy(state = TaskState.Done) else it }
        assertEquals(1 to 1, Pyramid.blockProgress(ticked, "School"))
        assertNull(Pyramid.blockProgress(ticked, "Work"))
    }

    @Test fun writeAlongAddsTheBlockAndTicksTimedTasksOnly() {
        val note = "---\nday-rating: 4\n---\n# Wednesday\n\nMy own words.\n"
        val list = Pyramid.today(tasks, thu, { false }, emptyMap(), { p -> if (p == "School/Reading") 30 else 0 })
        val out = Pyramid.writeAlong(note, list, thu, TaskFormat.EMOJI)
        assertTrue(out.contains(TaskBlock.OPEN))
        assertTrue(out.contains("My own words."))
        assertTrue(TaskBlock.onlyTaskLinesChanged(note, out))
        val marks = TaskBlock.read(out, tasks, TaskFormat.EMOJI)
        assertEquals(TaskState.Done, marks[DailyTasks.key("Read")]?.state)
        assertEquals(TaskState.Open, marks[DailyTasks.key("Make bed")]?.state)
        // Nothing due: the note is left exactly as it was.
        assertEquals(note, Pyramid.writeAlong(note, emptyList(), thu, TaskFormat.EMOJI))
    }

    @Test fun aTaskUntickedAfterTrackedTimeTickedItIsNeverTickedAgain() {
        // Tracked time ticks Read once (writeAlong). You untick it (here or in Obsidian). The next write, even after a
        // restart, must leave it open: the phone keeps the held keys.
        val read = DailyTasks.key("Read")
        val date = "2026-12-31"
        val note = "# Day\n"
        val first = Pyramid.today(tasks, thu, { false }, emptyMap(), { 30 })
        val ticked = Pyramid.writeAlong(note, first, thu, TaskFormat.EMOJI)
        val held = Pyramid.hold(emptyList(), date, first.filter { it.auto }.map { it.key })
        val unticked = TaskBlock.apply(ticked, tasks.first { it.name == "Read" }, TaskOp.Untick, thu, TaskFormat.EMOJI)
        assertEquals(TaskState.Open, TaskBlock.read(unticked, tasks, TaskFormat.EMOJI)[read]?.state)
        val again = Pyramid.today(tasks, thu, { false }, TaskBlock.read(unticked, tasks, TaskFormat.EMOJI), { 30 }, Pyramid.held(held, date))
        val out = Pyramid.writeAlong(unticked, again, thu, TaskFormat.EMOJI)
        assertEquals(TaskState.Open, TaskBlock.read(out, tasks, TaskFormat.EMOJI)[read]?.state)
        // Held keys are per day: tomorrow it may tick again, and old days never pile up.
        assertTrue(Pyramid.held(held, "2027-01-01").isEmpty())
        assertEquals(listOf("2027-01-01|x"), Pyramid.hold(held, "2027-01-01", listOf("x")))
    }

    @Test fun theUsersOwnTasksLineIsTickedInPlace() {
        // A line written by hand in Obsidian, outside the block, with its own date, priority, tag and block id.
        val note = "# Day\n\n- [ ] Stretch #health ⏫ 📅 2026-12-31 ^stretch1\n"
        val stretch = tasks.first { it.name.startsWith("Stretch") }
        val out = TaskBlock.apply(note, stretch, TaskOp.Tick, thu, TaskFormat.EMOJI, listOf(stretch))
        assertFalse("no second line is added", out.contains(TaskBlock.OPEN))
        assertTrue(out.contains("- [x] Stretch #health ⏫ 📅 2026-12-31"))
        assertTrue(out.contains("^stretch1"))
        assertTrue(out.contains("✅ 2026-12-31"))
    }

    @Test fun dataviewAndGlobalFilterFormatsFromTheTasksPlugin() {
        val fmt = TaskFormat.fromTasksPlugin("""{"taskFormat":"dataview","globalFilter":"#task"}""")
        assertTrue(fmt.dataview)
        assertEquals("#task", fmt.globalFilter)
        val list = Pyramid.today(tasks.take(1), thu, { false }, emptyMap(), { 0 })
        val out = Pyramid.writeAlong("# Day\n", list, thu, fmt)
        val ticked = TaskBlock.apply(out, tasks[0], TaskOp.Tick, thu, fmt, list.map { it.task })
        assertTrue(ticked.contains("#task"))
        assertTrue(ticked.contains("[completion:: 2026-12-31]"))
        assertEquals(TaskState.Done, TaskBlock.read(ticked, tasks, fmt)[DailyTasks.key("Make bed")]?.state)
        // A missing or broken data.json means the emoji format.
        assertEquals(TaskFormat.EMOJI, TaskFormat.fromTasksPlugin("{not json"))
    }

    @Test fun treePutsPathsUnderAimsAndLooseTasksLast() {
        val all = listOf("Body", "Body/Gym", "School", "School/Physics", "School/Reading", "Work")
        val t = Pyramid.tree(aims, all, tasks)
        assertEquals(listOf("School/Physics", "School/Reading"), t.aims.single().paths)
        assertEquals(listOf("Body", "Body/Gym", "School", "Work"), t.other)
        assertEquals(listOf("Read"), t.tasksByPath["school/reading"]?.map { it.name })
        assertTrue(t.loose.any { it.name == "Make bed" })
        assertEquals(0, Pyramid.depthUnder(aims[0], "School/Physics"))
        assertEquals(1, Pyramid.depthUnder(aims[0], "School/Physics/Lab"))
    }

    @Test fun movePathLeavesEveryOtherAim() {
        val two = aims + Aim("Fitness", paths = listOf("Body"))
        val moved = Pyramid.movePath(two, "School/Reading", "Fitness")
        assertEquals(listOf("School/Physics"), moved[0].paths)
        assertEquals(listOf("Body", "School/Reading"), moved[1].paths)
        assertEquals(2, Pyramid.changed(two, moved).size)
        val none = Pyramid.movePath(two, "Body", null)
        assertEquals(emptyList<String>(), none[1].paths)
    }

    @Test fun searchIsFuzzyAtEveryLevel() {
        assertTrue(Pyramid.matches("eng", "Engineering"))
        assertTrue(Pyramid.matches("mk bd", "Make bed"))
        assertFalse(Pyramid.matches("zzz", "Make bed"))
        assertEquals("Engineering", Pyramid.rank(listOf("Fitness", "Engineering"), "eng").first())
    }

    @Test fun strengthIsSteadyAndIgnoresDaysOff() {
        val a = aims[0]
        val every = (0 until 28).associate { i ->
            val d = thu.minusDays(i.toLong()).toString()
            d to day(d, listOf(e(d, "r$i", hm(9), hm(10), "School/Physics")))
        }
        assertEquals(1.0, Pyramid.strength(a, every, thu, { false }), 0.001)
        assertEquals(0.0, Pyramid.strength(a, emptyMap(), thu, { false }), 0.001)
        // Every other day kept: about half, recent days weigh most.
        val half = every.filterKeys { LocalDate.parse(it).toEpochDay() % 2 == 0L }
        val s = Pyramid.strength(a, half, thu, { false })
        assertTrue(s in 0.35..0.65)
        // Days off are left out: the missing days being days off keeps it full.
        assertEquals(1.0, Pyramid.strength(a, half, thu, { it.toEpochDay() % 2 != 0L }), 0.001)
    }

    @Test fun timeLeftAndSteps() {
        assertEquals("8 months left", Pyramid.timeLeft(LocalDate.of(2027, 9, 1), thu))
        assertEquals("Today", Pyramid.timeLeft(thu, thu))
        assertEquals("2 days over", Pyramid.timeLeft(thu.minusDays(2), thu))
        assertEquals("3 weeks left", Pyramid.timeLeft(thu.plusDays(21), thu))
        assertNull(Pyramid.timeLeft(null, thu))
        assertEquals("Step 2 of 3: Apply to the U of A", Pyramid.stepLine(aims[0]))
        assertNull(Pyramid.stepLine(Aim("Done", steps = listOf(AimStep("A", true)))))
    }

    @Test fun oneThingLinesAndAsking() {
        val o = OneThing("Finish the lab", "School/Physics")
        assertEquals("\u2605 Finish the lab", Pyramid.screenLine(o, null, true))
        assertNull(Pyramid.screenLine(o, null, false))
        assertNull(Pyramid.screenLine(o, OneThingDone.Yes, true))
        assertNull(Pyramid.screenLine(OneThing(), null, true))
        // Asked only in the morning, and only of someone who uses aims or tasks.
        assertTrue(Pyramid.asksOneThing(hm(8), 1, 0, false, false))
        assertFalse(Pyramid.asksOneThing(hm(13), 1, 0, false, false))
        assertFalse(Pyramid.asksOneThing(hm(8), 0, 0, false, false))
        assertFalse(Pyramid.asksOneThing(hm(8), 1, 0, false, true))
    }

    @Test fun oneThingDoneByItsTask() {
        val list = Pyramid.today(tasks, thu, { false }, emptyMap(), { 0 }).map { if (it.task.name == "Make bed") it.copy(state = TaskState.Done) else it }
        assertEquals(OneThingDone.Yes, Pyramid.autoDone(OneThing("Make bed"), list, emptyList(), null, emptyList()))
        assertNull(Pyramid.autoDone(OneThing("Read"), list, emptyList(), null, emptyList()))
        assertEquals("School/Reading", Pyramid.oneThingPath(OneThing("Read"), list))
    }

    @Test fun suggestionsAreAtMostThreeWithoutRepeats() {
        val plan = listOf(Plan.Item(hm(9), hm(10), "School/Physics", true, false))
        val out = Pyramid.suggestions(plan, OneThing("Physics"), aims, mapOf("school/physics" to 60), thu)
        assertEquals("Physics", out[0].text)
        assertTrue(out.size <= 3)
        assertEquals(out.size, out.map { DailyTasks.key(it.text) }.toSet().size)
        assertEquals("Reading", out.last().text)
    }

    @Test fun tryNextIsYesterdaysFirstImproveLine() {
        val note = app.obsitime.data.DayNote.writeRating("# Day\n", 3, listOf("Phone in the other room", "Bed by 10"), null, null)
        assertEquals("Phone in the other room", Pyramid.tryNext(note))
        assertEquals("", Pyramid.tryNext(null))
    }

    @Test fun guardsOnlyPassTheirOwnSection() {
        val next = DailyTasks.setTask(shared, DailyTask("Floss"))
        assertTrue(Pyramid.onlyTasksChanged(shared, next))
        assertFalse(Pyramid.onlyAimsChanged(shared, next))
        val aimEdit = Aims.setAim(shared, aims[0].copy(becoming = "Calm"))
        assertTrue(Pyramid.onlyAimsChanged(shared, aimEdit))
        assertFalse(Pyramid.onlyTasksChanged(shared, aimEdit))
        assertFalse(Pyramid.onlyTasksChanged(shared, shared.replace("tags: [obsitime]", "tags: []")))
    }

    // ------------------------------------------------------------ Offers

    private fun morning(date: String, path: String, start: Int = hm(7)) = day(date, listOf(e(date, "m$date", start, start + 30, path)))

    @Test fun dailyTaskOfferAfterFourOfSevenMornings() {
        val today = "2026-12-31"
        val days = (1..4).map { morning(LocalDate.parse(today).minusDays(it.toLong()).toString(), "Reading") }
        val o = PyramidOffers.dailyTask(days, today, emptyList(), { false }, { false })
        assertNotNull(o)
        assertEquals("daily-task:Reading", o!!.id)
        assertEquals("Reading on 4 of 7 mornings. Make it a daily task?", o.text)
        assertEquals("Reading", PyramidOffers.taskFor(o).name)
        // Three days is not a habit yet; declined never shows again; an existing task stops it.
        assertNull(PyramidOffers.dailyTask(days.take(3), today, emptyList(), { false }, { false }))
        assertNull(PyramidOffers.dailyTask(days, today, emptyList(), { false }, { it == "daily-task:Reading" }))
        assertNull(PyramidOffers.dailyTask(days, today, listOf(DailyTask("Read", "Reading")), { false }, { false }))
        assertNull(PyramidOffers.dailyTask(days, today, emptyList(), { true }, { false }))
        // Today itself never counts: it is not over.
        assertNull(PyramidOffers.dailyTask(days.take(3) + morning(today, "Reading"), today, emptyList(), { false }, { false }))
    }

    @Test fun floorOfferFromFourWholeWeeks() {
        val today = LocalDate.of(2026, 12, 31) // Thursday; the week starts Monday the 28th
        val byDate = HashMap<String, Day>()
        val perWeek = listOf(180, 240, 300, 200)
        perWeek.forEachIndexed { w, min ->
            val d = LocalDate.of(2026, 12, 21).minusWeeks(w.toLong()).toString()
            byDate[d] = day(d, listOf(e(d, "f$w", hm(8), hm(8) + min, "Piano")))
        }
        val spread = PyramidOffers.weekSpread("Piano", today, DayOfWeek.MONDAY) { byDate[it] }
        assertNotNull(spread)
        assertEquals(180, spread!!.floor)
        assertEquals(300, spread.best)
        assertEquals("Floor 3h · average 3h 50m · best 5h", PyramidOffers.spreadWords(spread))
        val o = PyramidOffers.floor("Piano", spread, null, false) { false }
        assertEquals("floor:Piano", o!!.id)
        assertEquals("Your lowest week was 3h. Make 3h your minimum?", o.text)
        assertNull(PyramidOffers.floor("Piano", spread, PathRow("Piano", goal = "4h a week"), false) { false })
        assertNull(PyramidOffers.floor("Piano", spread, null, false) { it == "floor:Piano" })
        // Three weeks kept is not enough to call a floor.
        byDate.remove(LocalDate.of(2026, 12, 21).minusWeeks(3).toString())
        assertNull(PyramidOffers.floor("Piano", PyramidOffers.weekSpread("Piano", today, DayOfWeek.MONDAY) { byDate[it] }, null, false) { false })
    }

    // ------------------------------------------------------------ Export

    @Test fun tasksJsonAndDayExtraRoundTrip() {
        val json = Everything.tasksJson(shared)!!
        assertTrue(Regex("\"name\"\\s*:\\s*\"Read\"").containsMatchIn(json))
        assertTrue(json.contains("Engineering"))
        assertNull(Everything.tasksJson("# nothing\n"))
        val note = TaskBlock.apply(
            Pyramid.writeAlong("# Day\n", Pyramid.today(tasks, thu, { false }, emptyMap(), { 0 }), thu, TaskFormat.EMOJI),
            tasks[0], TaskOp.Tick, thu, TaskFormat.EMOJI, DailyTasks.dueOn(tasks, thu),
        ).let { app.obsi.core.time.OneThings.write(it, OneThing("Make bed", done = OneThingDone.Yes)) }
        val x = Everything.extraOf(note, tasks, TaskFormat.EMOJI)
        assertEquals("done", x.tasks["Make bed"])
        assertEquals("Make bed", x.oneThing)
        assertEquals("yes", x.oneThingDone)
        val back = Everything.readDays(Everything.daysJson(mapOf("2026-12-31" to x)))["2026-12-31"]!!
        assertEquals(x.tasks, back.tasks)
        assertEquals(x.oneThing, back.oneThing)
        // Into a fresh note: the tick and the one thing come back.
        val fresh = Everything.tasksInto("# Day\n", "2026-12-31", back, tasks, TaskFormat.EMOJI)
        assertEquals(TaskState.Done, TaskBlock.read(fresh, tasks, TaskFormat.EMOJI)[DailyTasks.key("Make bed")]?.state)
        assertEquals("Make bed", app.obsi.core.time.OneThings.read(fresh).text)
    }

    @Test fun repeatWordsForTheSheet() {
        assertEquals("Every day", app.obsitime.ui.repeatWords(Repeat.EVERY_DAY))
        assertEquals("Weekdays", app.obsitime.ui.repeatWords(Repeat.Weekdays(Repeat.WEEKDAYS)))
        assertEquals("Every 3 days", app.obsitime.ui.repeatWords(Repeat.Days(3)))
    }

    @Test fun runningNoticeLeadsWithTheOneThing() {
        assertEquals("The one thing · 40m in", app.obsitime.system.RunningNotice.oneThingLine(40))
        assertEquals("The one thing", app.obsitime.system.RunningNotice.oneThingLine(0))
        val run = app.obsi.core.time.DayEntry(e("2026-12-31", "r1", hm(9), null, "School/Physics"), "School/Physics", hm(10), true, 60)
        assertTrue(app.obsitime.system.RunningNotice.text(run, 0, oneThing = "The one thing").startsWith("The one thing"))
        assertFalse(app.obsitime.system.RunningNotice.text(run, 0).contains("one thing"))
    }
}
