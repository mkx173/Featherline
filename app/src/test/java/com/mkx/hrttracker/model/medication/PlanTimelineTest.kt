package com.mkx.hrttracker.model.medication

import com.mkx.hrttracker.util.MedicationDayBoundary
import com.mkx.hrttracker.util.medicationDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.UUID
import kotlin.random.Random

class PlanTimelineTest {
    @Test
    fun isDosingDay_returns_true_for_each_selected_weekday() {
        val schedule = MedicationGroupSchedule(
            type = MedicationGroupScheduleType.WEEKLY,
            interval = 1,
            since = LocalDate.of(2026, 4, 14),
            weeklyDaysOfWeek = setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY),
            times = listOf(LocalTime.of(9, 0))
        )

        assertTrue(schedule.isDosingDay(LocalDate.of(2026, 4, 16)))
        assertTrue(schedule.isDosingDay(LocalDate.of(2026, 4, 20)))
        assertFalse(schedule.isDosingDay(LocalDate.of(2026, 4, 21)))
    }

    @Test
    fun isDosingDay_groups_selected_days_within_same_since_anchored_week() {
        // since = Tue 2026-04-14, interval = 2 weeks, days = {Mon, Thu}.
        // Cadence is anchored on `since`, so week 0 spans Apr 14..Apr 20.
        // Both Thu Apr 16 (3 days after since) and Mon Apr 20 (6 days after)
        // belong to week 0 and fire; week 1 (Apr 21..Apr 27) is off; week 2
        // (Apr 28..May 4) fires again. With the old Monday-bucket anchor,
        // Mon Apr 20 would have fallen into a different week than its
        // preceding Thu — that coupling is gone now.
        val schedule = MedicationGroupSchedule(
            type = MedicationGroupScheduleType.WEEKLY,
            interval = 2,
            since = LocalDate.of(2026, 4, 14),
            weeklyDaysOfWeek = setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY),
            times = listOf(LocalTime.of(9, 0))
        )

        assertFalse(schedule.isDosingDay(LocalDate.of(2026, 4, 13)))
        assertTrue(schedule.isDosingDay(LocalDate.of(2026, 4, 16)))
        assertTrue(schedule.isDosingDay(LocalDate.of(2026, 4, 20)))

        assertFalse(schedule.isDosingDay(LocalDate.of(2026, 4, 23)))
        assertFalse(schedule.isDosingDay(LocalDate.of(2026, 4, 27)))

        assertTrue(schedule.isDosingDay(LocalDate.of(2026, 4, 30)))
        assertTrue(schedule.isDosingDay(LocalDate.of(2026, 5, 4)))

        assertFalse(schedule.isDosingDay(LocalDate.of(2026, 5, 7)))
    }

    @Test
    fun dosesOn_returns_all_selected_weekdays_at_shared_time() {
        val schedule = MedicationGroupSchedule(
            type = MedicationGroupScheduleType.WEEKLY,
            interval = 1,
            since = LocalDate.of(2026, 4, 14),
            weeklyDaysOfWeek = setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY),
            times = listOf(LocalTime.of(9, 0))
        )

        val doses = schedule.draftTimeline().dosesOn(LocalDate.of(2026, 4, 16), LocalDate.of(2026, 4, 23))
            .map(PlannedDose::scheduledFor)

        assertEquals(
            listOf(
                LocalDateTime.of(2026, 4, 16, 9, 0),
                LocalDateTime.of(2026, 4, 20, 9, 0),
                LocalDateTime.of(2026, 4, 23, 9, 0),
            ),
            doses
        )
    }

    @Test
    fun dosesOn_excludes_archived_slots_at_or_after_archive_time() {
        val group = medicationGroup(
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(9, 0), LocalTime.of(10, 0), LocalTime.of(11, 0)),
            ),
        ).copy(
            archivedAtLocal = LocalDateTime.of(2026, 4, 18, 10, 0),
        )

        val doses = group.timeline.dosesOn(LocalDate.of(2026, 4, 18), LocalDate.of(2026, 4, 18))

        assertEquals(
            listOf(LocalDateTime.of(2026, 4, 18, 9, 0)),
            doses.map(PlannedDose::scheduledFor),
        )
    }

    @Test
    fun dosesOn_excludes_successor_slots_before_effectiveFrom() {
        val scheduleTimeUuid = UUID.fromString("08b67f8d-3534-4c95-aa12-1691132e508f")
        val group = medicationGroup(
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(9, 0)),
                timeSlots = listOf(
                    MedicationGroupScheduleTime(
                        uuid = scheduleTimeUuid,
                        time = LocalTime.of(9, 0),
                        effectiveFrom = LocalDateTime.of(2026, 4, 18, 10, 0),
                    )
                ),
            ),
        )

        val doses = group.timeline.dosesOn(LocalDate.of(2026, 4, 17), LocalDate.of(2026, 4, 19))

        assertEquals(
            listOf(LocalDateTime.of(2026, 4, 19, 9, 0)),
            doses.map(PlannedDose::scheduledFor),
        )
        assertEquals(
            listOf(scheduleTimeUuid),
            doses.map(PlannedDose::scheduleTimeUuid)
        )
    }

    @Test
    fun dosesOn_excludes_added_past_same_day_time_until_next_day() {
        val addedSlotUuid = UUID.fromString("c032724d-ce9c-4564-a5ca-49807a308aef")
        val existingSlotUuid = UUID.fromString("fe13529d-0e06-4d3c-9424-49a14935350e")
        val group = medicationGroup(
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(8, 0), LocalTime.of(11, 0)),
                timeSlots = listOf(
                    MedicationGroupScheduleTime(
                        uuid = addedSlotUuid,
                        time = LocalTime.of(8, 0),
                        effectiveFrom = LocalDateTime.of(2026, 4, 18, 10, 0),
                    ),
                    MedicationGroupScheduleTime(
                        uuid = existingSlotUuid,
                        time = LocalTime.of(11, 0),
                        effectiveFrom = LocalDate.of(2026, 4, 1).atStartOfDay(),
                    )
                ),
            ),
        )

        val doses = group.timeline.dosesOn(LocalDate.of(2026, 4, 18), LocalDate.of(2026, 4, 19))

        assertEquals(
            listOf(
                LocalDateTime.of(2026, 4, 18, 11, 0),
                LocalDateTime.of(2026, 4, 19, 8, 0),
                LocalDateTime.of(2026, 4, 19, 11, 0),
            ),
            doses.map(PlannedDose::scheduledFor),
        )
    }

    @Test
    fun dosesOn_applies_midnight_cutover_against_save_time() {
        val lateSaveGroup = medicationGroup(
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.MIDNIGHT),
                timeSlots = listOf(
                    MedicationGroupScheduleTime(
                        uuid = UUID.fromString("2ed090f4-6580-48fb-bf07-7e3febcff861"),
                        time = LocalTime.MIDNIGHT,
                        effectiveFrom = LocalDateTime.of(2026, 4, 19, 0, 1),
                    )
                ),
            ),
        )
        val earlySaveGroup = lateSaveGroup.copy(
            schedule = lateSaveGroup.schedule.copy(
                timeSlots = listOf(
                    lateSaveGroup.schedule.timeSlots.single().copy(
                        effectiveFrom = LocalDateTime.of(2026, 4, 18, 23, 59),
                    )
                )
            )
        )

        assertEquals(
            emptyList<LocalDateTime>(),
            lateSaveGroup.timeline.dosesOn(LocalDate.of(2026, 4, 19), LocalDate.of(2026, 4, 19)).map(PlannedDose::scheduledFor),
        )
        assertEquals(
            listOf(LocalDateTime.of(2026, 4, 19, 0, 0)),
            earlySaveGroup.timeline.dosesOn(LocalDate.of(2026, 4, 19), LocalDate.of(2026, 4, 19)).map(PlannedDose::scheduledFor),
        )
    }

    /**
     * Every lookup against a plain count over generated plans: each calendar day, whether its
     * medication day is a multiple of the interval from the start, then each slot from its own
     * start, one dose per time, while its schedule is in force. Both day endings, intervals up to
     * 100, slots that start later, two slots at one time, plans changed at any hour and twice in a
     * day, whose slots keep their IDs, archived plans.
     */
    @Test
    fun everyLookupMatchesADayByDayCount() {
        val random = Random(20270102)
        val base = LocalDate.of(2026, 3, 8)
        var compared = 0
        var acrossChanges = 0
        var longLookbacks = 0
        repeat(3_000) {
            val plan = generatedPlan(random, base)
            val revisions = plan.earlierRevisions + PlanRevision(plan.schedule, plan.medications, LocalDateTime.MAX)
            val end = plan.archivedAtLocal ?: LocalDateTime.MAX

            /** What [revision] has on the dates [from] through [through], in force or not. */
            fun count(revision: PlanRevision, from: LocalDate, through: LocalDate, beforeStart: Boolean = false): List<PlannedDose> {
                val schedule = revision.schedule
                fun isDosingDay(day: LocalDate): Boolean {
                    val days = day.toEpochDay() - schedule.since.toEpochDay()
                    return when (schedule.type) {
                        MedicationGroupScheduleType.DAILY -> days.mod(schedule.interval.toLong()) == 0L
                        MedicationGroupScheduleType.WEEKLY -> day.dayOfWeek in schedule.weeklyDaysOfWeek &&
                                days.mod(7L * schedule.interval) < 7
                    }
                }
                return generateSequence(from) { date -> date.plusDays(1) }.takeWhile { date -> date <= through }
                    .flatMap { date -> schedule.timeSlots.map { slot -> slot to date.atTime(slot.time) } }
                    .filter { (slot, at) ->
                        val day = medicationDay(at, schedule.dayBoundary)
                        isDosingDay(day) && if (beforeStart) day < schedule.since else day >= schedule.since && at >= slot.effectiveFrom
                    }
                    .map { (slot, at) -> PlannedDose(plan.uuid, slot.uuid, at, medicationDay(at, schedule.dayBoundary), revision.medications) }
                    .distinctBy(PlannedDose::scheduledFor).sortedBy(PlannedDose::scheduledFor).toList()
            }
            val boundary = plan.schedule.dayBoundary
            val changes = plan.earlierRevisions.map { revision -> revision.until }
            /**
             * Medication day [day], a slot at a time: it has the dose of the schedule the day began
             * with, or after each change that one's, until a change finds its dose passed, which
             * settles it. A slot with nothing to come starts only with a time after the change. A dose
             * before 04:00 was last night's: it settles that, and the slot goes on for the day's own,
             * as long as the plan doses every day.
             */
            fun plannedOn(day: LocalDate): List<PlannedDose> {
                fun on(index: Int) = count(revisions[index], day, day.plusDays(1)).filter { it.medicationDay == day }.associateBy(PlannedDose::scheduleTimeUuid)
                val began = changes.count { changedAt -> medicationDay(changedAt, boundary) < day }
                val today = changes.withIndex().filter { (_, changedAt) -> medicationDay(changedAt, boundary) == day }
                val slots = revisions.flatMap { revision -> revision.schedule.timeSlots.map(MedicationGroupScheduleTime::uuid) }.distinct()
                return slots.flatMap { slot ->
                    fun dosesDaily(index: Int) = revisions[index].schedule.let { it.interval == 1 && (it.type == MedicationGroupScheduleType.DAILY || it.weeklyDaysOfWeek.size == 7) }
                    var lastNights: PlannedDose? = null
                    var wasDaily = false
                    var dose = on(began)[slot]
                    for ((index, changedAt) in today) {
                        if (dose != null && dose.scheduledFor < changedAt) {
                            if (lastNights != null || dose.scheduledFor.hour >= 4) break
                            lastNights = dose
                            wasDaily = dosesDaily(index)
                            dose = null
                        }
                        val next = on(index + 1)[slot]?.takeIf { lastNights == null || it.scheduledFor.hour >= 4 && wasDaily && dosesDaily(index + 1) }
                        dose = next.takeIf { dose != null || next != null && next.scheduledFor >= changedAt }
                    }
                    listOfNotNull(lastNights, dose)
                }
            }
            fun planned(from: LocalDate, through: LocalDate) =
                generateSequence(from.minusDays(1)) { day -> day.plusDays(1) }.takeWhile { day -> day <= through }
                    .flatMap(::plannedOn)
                    .filter { dose -> dose.scheduledFor.toLocalDate() in from..through && dose.scheduledFor < end }
                    .sortedBy(PlannedDose::scheduledFor).toList()

            val from = base.plusDays(random.nextLong(-30, 30))
            val through = from.plusDays(random.nextLong(0, 120))
            val timeline = plan.timeline
            val planned = planned(from, through)
            compared += planned.size
            if (planned.distinctBy(PlannedDose::medications).size > 1) acrossChanges++
            assertEquals("$plan", planned, timeline.dosesBetween(from.atStartOfDay(), through.plusDays(1).atStartOfDay()).toList())
            assertEquals("$plan", planned(from, from.plusDays(10)).filter { it.medicationDay in from..from.plusDays(9) }, timeline.dosesOn(from, from.plusDays(9)))
            planned.randomOrNull(random)?.let { dose ->
                assertEquals(listOf(dose), timeline.dosesAt(dose.scheduledFor).toList())
                assertEquals(dose, timeline.doseNamed(dose.scheduleTimeUuid, dose.scheduledFor))
                // The neighbors of a moment that needn't be a dose's, as its own schedule has them.
                val at = dose.scheduledFor.plusMinutes(random.nextLong(-90, 90))
                if (at !in planned.map(PlannedDose::scheduledFor)) {
                    assertEquals(revisions.first { revision -> at < revision.until }.medications, timeline.doseNamed(null, at).medications)
                }
                val inForce = revisions.single { revision -> revision.medications == timeline.doseNamed(null, at).medications }
                val around = count(inForce, maxOf(at.toLocalDate().minusDays(1_500), inForce.schedule.since), at.toLocalDate().plusDays(800))
                    .map(PlannedDose::scheduledFor)
                    .filter { doseAt -> doseAt < end }
                val previous = around.lastOrNull { doseAt -> doseAt < at }
                if (previous != null && previous < at.minusDays(90)) longLookbacks++
                assertEquals("$plan $at", previous, timeline.previousDoseAt(at, ZoneOffset.UTC))
                assertEquals("$plan $at", around.firstOrNull { doseAt -> doseAt > at }, timeline.nextDoseAt(at))
            }
            val first = revisions.first().schedule
            assertEquals(
                "$plan",
                // The dates a slot starts on don't matter before the plan does.
                count(
                    revisions.first().copy(schedule = first.copy(timeSlots = first.timeSlots.map { it.copy(effectiveFrom = LocalDateTime.MIN) })),
                    from, through.plusDays(1), beforeStart = true,
                ).filter { it.medicationDay in from..through },
                timeline.dosesBeforeStart(from, through),
            )
        }
        assertTrue("compared $compared", compared > 50_000)
        assertTrue("across changes $acrossChanges", acrossChanges > 200)
        assertTrue("long lookbacks $longLookbacks", longLookbacks > 20)
    }

    /** Mondays and Tuesdays every 14 weeks: the dose before a Monday's is 97 days back, not missing. */
    @Test
    fun aLongRhythmsPreviousDoseIsFound_soAnEarlyRecordIsOnTime() {
        val plan = medicationGroup(
            MedicationGroupSchedule(
                type = MedicationGroupScheduleType.WEEKLY,
                interval = 14,
                since = LocalDate.of(2026, 1, 5),
                weeklyDaysOfWeek = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY),
                times = listOf(LocalTime.of(8, 0)),
            ),
        )
        val monday = LocalDateTime.of(2026, 4, 13, 8, 0)
        assertEquals(LocalDateTime.of(2026, 1, 6, 8, 0), plan.timeline.previousDoseAt(monday))

        val thirteenHoursEarly = testMedicationLogEntry(
            medicine = plan.medications.single().medicine,
            sourceGroupUuid = plan.uuid,
            scheduledFor = monday,
            appliedAt = testInstant(monday.minusHours(13)),
        )
        assertTrue(plan.timeline.isOnTime(thirteenHoursEarly))
    }

    private fun generatedPlan(random: Random, base: LocalDate): MedicationGroup {
        val boundary = MedicationDayBoundary.entries.random(random)
        val since = base.plusDays(random.nextLong(-400, 60))
        val changes = List(listOf(0, 0, 1, 2, 3).random(random)) {
            base.plusDays(random.nextLong(-20, 40) / 4 * 4).atTime(random.nextInt(24), 0)
        }.sorted()
        // No two slots share a time across changes: which of them has it then is a test of its own.
        val minutes = (0..59).shuffled(random).toMutableList()
        fun schedule() = MedicationGroupSchedule(
            type = MedicationGroupScheduleType.entries.random(random),
            interval = listOf(1, 1, 2, 3, 5, 13, 14, 91, 100).random(random),
            since = since,
            weeklyDaysOfWeek = DayOfWeek.entries.filter { random.nextInt(3) == 0 }.toSet(),
            // Now and then two slots at one time, as a hand-edited backup can hold.
            times = List(random.nextInt(0, 5)) { LocalTime.of(random.nextInt(24), minutes.removeFirst()) }
                .distinct().let { times -> if (changes.isEmpty() && random.nextInt(4) == 0) times + times.take(1) else times },
            dayBoundary = boundary,
        ).let { schedule ->
            schedule.copy(
                timeSlots = schedule.timeSlots.mapIndexed { index, timed ->
                    val slot = timed.copy(uuid = UUID(5, index.toLong()))
                    if (random.nextInt(3) > 0) slot
                    else slot.copy(effectiveFrom = base.plusDays(random.nextLong(-60, 40)).atTime(random.nextInt(24), 0))
                },
            )
        }
        return medicationGroup(schedule()).let { plan ->
            plan.copy(
                earlierRevisions = changes.mapIndexed { index, until ->
                    PlanRevision(schedule(), plan.medications.map { it.copy(count = index + 2) }, until)
                },
                // Before, between or after the changes.
                archivedAtLocal = base.plusDays(random.nextLong(-30, 90)).atTime(random.nextInt(24), 0).takeIf { random.nextInt(3) == 0 },
            )
        }
    }

    private fun medicationGroup(schedule: MedicationGroupSchedule): MedicationGroup {
        return MedicationGroup(
            uuid = UUID.fromString("435c592a-cc90-4f70-9266-b0960a42f46d"),
            name = "Group",
            schedule = schedule,
            medications = listOf(
                MedicationGroupMedication(
                    uuid = UUID.fromString("b163399f-2eb2-4d5f-b1ad-b516de344c4e"),
                    medicine = testMedicine(key = MedicationKey.ESTRADIOL),
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = DoseInstruction.TabletFraction(1, 1),
                )
            ),
            createdAt = Instant.parse("2026-04-01T00:00:00Z"),
            updatedAt = Instant.parse("2026-04-01T00:00:00Z"),
        )
    }
}
