package com.mkx.hrttracker.model.medication

import com.mkx.hrttracker.data.repository.MedicationGroupMedicationInput
import com.mkx.hrttracker.data.repository.MedicationGroupScheduleInput
import com.mkx.hrttracker.data.repository.MedicationGroupScheduleTimeInput
import com.mkx.hrttracker.data.repository.MedicationLogEntryInput
import com.mkx.hrttracker.data.repository.changedBy
import com.mkx.hrttracker.data.repository.saveRefusal
import com.mkx.hrttracker.model.settings.ReminderRepeats
import com.mkx.hrttracker.reminder.MedicationReminderSlot
import com.mkx.hrttracker.reminder.buildMissingScheduledLogEntries
import com.mkx.hrttracker.reminder.nextReminderAlert
import com.mkx.hrttracker.ui.main.buildMainAntiandrogenCards
import com.mkx.hrttracker.ui.main.buildMainUpcomingSection
import com.mkx.hrttracker.ui.plan.buildPlanCalendarDayUiState
import com.mkx.hrttracker.util.MedicationDayBoundary
import com.mkx.hrttracker.util.medicationDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import kotlin.random.Random

/**
 * What must hold whatever is edited and logged in whatever order: a few days of random edits to a
 * plan and random records of its doses, in full or in part, early and late, checked after each.
 * The examples in the tests beside this one are ones somebody thought of.
 */
class PlanEditsAndRecordsTest {
    /** A search for a dose that never comes fails here instead of hanging. */
    @get:Rule
    val timeout: Timeout = Timeout.seconds(120)

    private val zone = ZoneId.systemDefault()

    // No clock change near it.
    private val start = LocalDate.of(2026, 7, 6)
    private val doseTypes = listOf(DoseInstruction.TabletFraction(1, 1), DoseInstruction.TabletFraction(1, 2), DoseInstruction.TabletFraction(1, 4))
    private val spiro = testMedicine(key = MedicationKey.SPIRONOLACTONE, preparation = MedicinePreparation.Pill(strengthMgPerTablet = 50.0))
    private val cyproterone = testMedicine(key = MedicationKey.CYPROTERONE_ACETATE, preparation = MedicinePreparation.Pill(strengthMgPerTablet = 50.0))
    private val slotIds = List(4) { index -> UUID(1, index.toLong()) }

    /** As saving allows. */
    @Test
    fun everyEditTheRuleAllows() = run(seed = 1, refusesWhileLoggedAhead = true)

    /** Edits it refuses, too: a backup or a clock set back can bring about what an edit can't. */
    @Test
    fun anyEditAtAll() = run(seed = 2, refusesWhileLoggedAhead = false)

    private fun run(seed: Int, refusesWhileLoggedAhead: Boolean) {
        val seen = mutableMapOf<String, Int>()
        fun saw(what: String, happened: Boolean) = seen.merge(what, if (happened) 1 else 0, Int::plus)
        repeat(700) { case ->
            val random = Random(seed * 100_000 + case)
            var plan = newPlan(random)
            val records = mutableListOf<MedicationLogEntry>()
            val history = mutableListOf("case $case: ${plan.schedule.dayBoundary} ${describe(plan)}")
            var now = start.atTime(random.nextInt(24), 0)
            repeat(10) {
                now = now.plusMinutes(when (random.nextInt(8)) { 0, 1 -> 4_500; 2, 3 -> random.nextLong(1, 60); else -> random.nextLong(10, 600) })
                val doses = plan.timeline.dosesBetween(now.minusHours(20), now.plusHours(14)).toList()
                if (random.nextInt(5) < 2) {
                    val (schedule, medications) = draft(plan, random)
                    val doseTimes = records.map { it.scheduledFor!! }
                    val refusal = saveRefusal(true, plan, schedule, medications.map(::input), hasRecords = true, doseTimes, now)
                    if (refusal == null || !refusesWhileLoggedAhead) {
                        val before = plan
                        plan = plan.changedBy(schedule, medications.map(::input), doseTimes, now)
                            .let { changed -> if (changed === plan) plan else changed.copy(medications = medications) }
                        checkThePastIsKept(before, plan, doseTimes, now, "${history.joinToString("\n")}\n$now edit ${describe(plan)}", ::saw)
                        history += "$now edit ${describe(plan)}"
                        saw("edits", true)
                        saw("night owl turned on or off", before.schedule.dayBoundary != plan.schedule.dayBoundary)
                        saw("edits twice in a day", plan.earlierRevisions.map { it.until.toLocalDate() }.let { it.size > it.distinct().size })
                    }
                } else {
                    doses.randomOrNull(random)?.let { dose ->
                        missingAt(plan, dose, records, now).filter { random.nextInt(4) > 0 }.forEach { input ->
                            val count = random.nextInt(1, input.count + 1)
                            records += record(input, count, now)
                            history += "$now log ${dose.scheduledFor} ${input.doseInstruction} x$count"
                            saw("in part", count < input.count)
                            saw("ahead", dose.scheduledFor.isAfter(now))
                        }
                    }
                }
                check(plan, records.shuffled(random), now, history.joinToString("\n"), refusesWhileLoggedAhead, ::saw)
            }
        }
        seen.forEach { (what, times) -> assertTrue("$what: $times", times > 100) }
    }

    /**
     * An edit at [now] leaves every dose until then as it was, on its day. Only today's can differ: one
     * still to come moved to before now, which turning night owl on or off never does, and, of an edit
     * that replaces the one before it, that one's moved ones.
     */
    private fun checkThePastIsKept(
        before: MedicationGroup,
        after: MedicationGroup,
        logged: List<LocalDateTime>,
        now: LocalDateTime,
        history: String,
        saw: (String, Boolean) -> Unit,
    ) {
        fun past(plan: MedicationGroup) = plan.timeline.dosesBetween(start.minusDays(4).atStartOfDay(), now).toSet()
        val replaces = after !== before && after.earlierRevisions.size == before.earlierRevisions.size
        // The plan this is a change of, and when it was made.
        val (changed, changedAt) = if (replaces) {
            val last = before.earlierRevisions.last()
            before.copy(schedule = last.schedule, medications = last.medications, earlierRevisions = before.earlierRevisions.dropLast(1)) to last.until
        } else {
            before to now
        }
        val toCome = if (changed.schedule.dayBoundary != after.schedule.dayBoundary) emptyList() else {
            changed.timeline.dosesOn(medicationDay(now, after.schedule.dayBoundary)).filter { it.scheduledFor >= changedAt }.map { it.scheduleTimeUuid }
        }
        (past(after) - past(before)).forEach { dose ->
            assertTrue("$dose is new in the past\n$history", dose.medicationDay == medicationDay(now, after.schedule.dayBoundary) && dose.scheduleTimeUuid in toCome)
            saw("doses moved to before now", true)
        }
        (past(before) - past(after)).forEach { dose ->
            assertTrue("$dose is gone from the past\n$history", replaces && dose.medicationDay == medicationDay(now, before.schedule.dayBoundary) && dose.scheduledFor < changedAt && dose.scheduledFor !in logged)
        }
        saw("edits that replace the one before", replaces)
    }

    private fun check(
        plan: MedicationGroup,
        records: List<MedicationLogEntry>,
        now: LocalDateTime,
        history: String,
        refusesWhileLoggedAhead: Boolean,
        saw: (String, Boolean) -> Unit,
    ) {
        val plans = mapOf(plan.uuid to plan)
        // The days around now, and those of the records.
        val days = ((-2L..3L).map(now.toLocalDate()::plusDays) + records.flatMap { it.scheduledFor!!.toLocalDate().let { date -> listOf(date.minusDays(1), date) } })
            .distinct().sorted()
        val lists = days.associateWith { day ->
            buildPlanDaySchedule(day, listOf(plan), records, now, zone, groupsByUuid = plans, clockNow = testInstant(now))
        }

        // Every record is in one place, on one day.
        assertEquals(
            history,
            records.map { it.uuid }.sorted(),
            lists.values.flatMap { day ->
                day.scheduledEntries.flatMap { it.fulfillingEntryUuids + it.outsideScheduleWindowEntryUuids } + day.unplannedEntries.map { it.uuid }
            }.sorted(),
        )

        // No dose is listed twice, and the calendar counts those of the list.
        val calendar = buildPlanCalendarDayUiState(listOf(plan), records, days.first(), days.last(), now, zone, groupsByUuid = plans)
        lists.forEach { (day, list) ->
            val rows = list.scheduledEntries.map { Triple(it.scheduleTimeUuid, it.scheduledFor, MedicationSignature.fromGroupMedication(it.medication)) }
            assertEquals("$day\n$history", rows.distinct(), rows)
            val doses = list.scheduledEntries.groupBy { it.scheduleTimeUuid to it.scheduledFor }
            assertEquals("$day\n$history", doses.size, calendar.getValue(day).expectedOccurrenceCount)
            assertEquals("$day\n$history", doses.values.count { rowsOfDose -> rowsOfDose.all { it.isFulfilled } }, calendar.getValue(day).matchedOccurrenceCount)
            assertEquals("$day\n$history", list.unplannedEntries.isNotEmpty(), calendar.getValue(day).hasOffPlanRecord)
            // The plan's own doses are all there. Each slot counts once a day, before and after night
            // owl was turned on or off on it each, and each time once.
            val planned = plan.timeline.dosesOn(day).map { it.scheduleTimeUuid to it.scheduledFor }
            assertTrue("$day\n$history", doses.keys.containsAll(planned))
            val perEnding = planned.map { (slot, at) -> slot to plan.switchesBefore(at) }
            assertEquals("$day\n$history", perEnding.distinct(), perEnding)
            saw("a slot twice on the day of a switch", planned.map { it.first }.let { it.size > it.distinct().size })
            assertEquals("$day\n$history", planned.map { it.second }.distinct(), planned.map { it.second })
            if (refusesWhileLoggedAhead) assertEquals("$day\n$history", planned.toSet(), doses.keys)
            saw("lists with a dose the plan no longer has", doses.size > planned.size || refusesWhileLoggedAhead)
        }

        // Log now writes what the dose misses, from the records it loads, and then it misses nothing.
        val planned = plan.timeline.dosesBetween(now.minusDays(2), days.last().atStartOfDay()).toList()
        planned.forEach { dose ->
            val missing = plan.timeline.statusOf(dose, records, zone).missing
            val written = missingAt(plan, dose, records, now)
            assertEquals("$dose\n$history", missing, written.associate { MedicationSignature.fromValues(it.medicineUuid, it.applicationType, it.doseInstruction) to it.count })
            val after = records + written.map { record(it, it.count, now) }
            assertEquals("$dose\n$history", emptyMap<Any, Int>(), plan.timeline.statusOf(dose, after, zone).missing)
            assertEquals("$dose\n$history", missing, plan.timeline.statusOf(dose, DoseRecordIndex(records).near(dose), zone).missing)
        }

        // The next reminder is for the first dose ahead that misses something.
        assertEquals(
            history,
            planned.firstOrNull { it.scheduledFor.isAfter(now) && plan.timeline.statusOf(it, records, zone).missing.isNotEmpty() }?.scheduledFor,
            plan.nextReminderAlert(testInstant(now), records, ReminderRepeats(count = 0), null, zone)?.doseAt?.takeIf { it < days.last().atStartOfDay() },
        )

        // Home's next list, also with the clock set back to before a change, has doses ahead that miss something.
        for (at in listOf(now, now.minusDays(1), now.minusDays(2), now.minusDays(3))) {
            val next = buildMainUpcomingSection(listOf(plan), records, at, zone).rows
            assertTrue("$at\n$history", next.isNotEmpty() && next.all { it.scheduledAt.isAfter(at) })
            next.forEach { row ->
                // By name: one logged ahead in part is listed though an edit took it away.
                val missing = plan.timeline.statusOf(plan.timeline.doseNamed(row.scheduleTimeUuid, row.scheduledAt), records, zone).missing
                assertTrue("$at $row\n$history", MedicationSignature.fromGroupMedication(row.medication) in missing)
            }
        }

        // Each of Home's cards is for a dose type its dose asks for and misses, and no two for the same.
        val cards = buildMainAntiandrogenCards(listOf(plan), records, now, zone)
        assertEquals(history, cards.map { it.id }.distinct(), cards.map { it.id })
        val due = cards.mapNotNull { card -> card.nextDoseAt?.let { at -> at to MedicationSignature.fromGroupMedication(card.medication) } }
        assertEquals(history, due.distinct(), due)
        due.forEach { (at, signature) ->
            assertTrue("$at\n$history", signature in plan.timeline.statusOf(plan.timeline.dosesAt(at).single(), records, zone).missing)
        }
        // And every dose type of a dose overdue for less than an hour has one.
        planned.filter { it.scheduledFor in now.minusMinutes(59)..now }.forEach { dose ->
            plan.timeline.statusOf(dose, records, zone).missing.keys.forEach { signature ->
                // Or is behind an earlier one in its row, which can be of the type this one replaced.
                val earlier = due.any { (at, _) -> at < dose.scheduledFor }
                assertTrue("$dose $signature\n$history", earlier || dose.scheduledFor to signature in due)
                saw("a dose just due", true)
            }
        }
        saw("several cards due", due.size > 1)
        // While the plan has one dose type of a medication, the last dose taken of it is on its
        // card, however long ago it was and whatever it has been changed from since.
        plan.medications.groupBy { it.medicineUuid }.forEach { (medicine, doseTypesNow) ->
            val doseType = doseTypesNow.singleOrNull() ?: return@forEach
            val last = records.filter { it.medicineUuid == medicine }.maxByOrNull { it.appliedAt }
            assertEquals(history, last?.appliedAt, cards.filter { it.medication.medicineUuid == medicine }.mapNotNull { it.lastDoseAt }.maxOrNull())
            saw(
                "a last dose from days before, of a type changed since",
                last != null && last.appliedAt < testInstant(now.minusDays(3)) && last.doseInstruction != doseType.doseInstruction,
            )
        }
    }

    /** How often night owl had been turned on or off by [at]. */
    private fun MedicationGroup.switchesBefore(at: LocalDateTime): Int =
        (earlierRevisions.map { it.schedule } + schedule).zipWithNext().zip(earlierRevisions)
            .count { (schedules, earlier) -> schedules.first.dayBoundary != schedules.second.dayBoundary && earlier.until <= at }

    /** What Log now would write for [dose], from the records the app loads for it. */
    private fun missingAt(plan: MedicationGroup, dose: PlannedDose, records: List<MedicationLogEntry>, now: LocalDateTime) =
        buildMissingScheduledLogEntries(
            group = plan,
            slot = MedicationReminderSlot(plan.uuid, dose.scheduledFor, dose.scheduleTimeUuid),
            entries = records.filter { record -> record.scheduledFor!! >= recordsFrom(dose.scheduledFor) },
            appliedAt = testInstant(now),
            zoneId = zone,
        )

    private fun newPlan(random: Random) = MedicationGroup(
        uuid = UUID(1, 99),
        name = "Plan",
        schedule = schedule(random, MedicationDayBoundary.entries.random(random)),
        medications = medications(random),
        notificationsEnabled = true,
        createdAt = Instant.EPOCH,
        updatedAt = Instant.EPOCH,
    )

    /** What the editor is saved with: other days or times, other medications, or both, or neither. */
    private fun draft(plan: MedicationGroup, random: Random): Pair<MedicationGroupScheduleInput, List<MedicationGroupMedication>> {
        val boundary = MedicationDayBoundary.fromSwitch(plan.schedule.dayBoundary.endsAtFourAm != (random.nextInt(4) == 0))
        val schedule = if (random.nextInt(3) > 0) schedule(random, boundary) else plan.schedule.copy(dayBoundary = boundary)
        return MedicationGroupScheduleInput(
            type = schedule.type,
            interval = schedule.interval,
            since = plan.firstSchedule.since,
            weeklyDaysOfWeek = schedule.weeklyDaysOfWeek,
            times = schedule.times,
            timeSlots = schedule.timeSlots.map { slot -> MedicationGroupScheduleTimeInput(slot.uuid, slot.time) },
            dayBoundary = schedule.dayBoundary,
        ) to if (random.nextInt(3) > 0) medications(random) else plan.medications
    }

    private fun input(medication: MedicationGroupMedication) = MedicationGroupMedicationInput(
        uuid = medication.uuid, medicineUuid = medication.medicineUuid, applicationType = medication.applicationType,
        doseInstruction = medication.doseInstruction, count = medication.count,
    )

    private fun schedule(random: Random, boundary: MedicationDayBoundary): MedicationGroupSchedule {
        val slots = slotIds.shuffled(random).take(random.nextInt(1, 4))
        // A few hours only, so that slots often take each other's times.
        val times = listOf(1, 3, 8, 12, 20, 22).shuffled(random).take(slots.size).map { hour -> LocalTime.of(hour, 0) }
        val since = start.minusDays(4)
        return MedicationGroupSchedule(
            type = MedicationGroupScheduleType.DAILY,
            interval = if (random.nextInt(5) == 0) 2 else 1,
            since = since,
            weeklyDaysOfWeek = emptySet(),
            times = times,
            dayBoundary = boundary,
            timeSlots = slots.zip(times) { slot, time -> MedicationGroupScheduleTime(slot, time, since.atStartOfDay()) },
        )
    }

    // An item keeps its ID when its dose is changed, as in the editor.
    private fun medications(random: Random) = doseTypes.shuffled(random).take(random.nextInt(1, 3)).mapIndexed { index, dose ->
        testMedicationGroupMedication(uuid = UUID(2, index.toLong()), medicine = spiro, doseInstruction = dose, count = random.nextInt(1, 4))
    } + List(random.nextInt(2)) {
        testMedicationGroupMedication(uuid = UUID(2, 9), medicine = cyproterone, doseInstruction = doseTypes.take(2).random(random))
    }

    private fun record(input: MedicationLogEntryInput, count: Int, now: LocalDateTime) = testMedicationLogEntry(
        medicine = if (input.medicineUuid == spiro.uuid) spiro else cyproterone, doseInstruction = input.doseInstruction, count = count, sourceGroupUuid = input.sourceGroupUuid,
        scheduleTimeUuid = input.scheduleTimeUuid, scheduledFor = input.scheduledFor, appliedAt = testInstant(now),
    )

    private fun describe(plan: MedicationGroup) = plan.schedule.timeSlots.joinToString { "${it.uuid.leastSignificantBits}@${it.time}" } +
            " every ${plan.schedule.interval}: " + plan.medications.joinToString { "${it.count}x${it.doseInstruction}" }
}
