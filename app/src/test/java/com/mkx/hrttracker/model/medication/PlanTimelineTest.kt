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
     * start and before the archive cutoff. Both day endings, intervals up to 100, slots that
     * start later, archived plans.
     */
    @Test
    fun everyLookupMatchesADayByDayCount() {
        val random = Random(20270102)
        val base = LocalDate.of(2026, 3, 8)
        var compared = 0
        repeat(3_000) {
            val plan = generatedPlan(random, base)
            val schedule = plan.schedule
            fun isDosingDay(day: LocalDate): Boolean {
                val days = day.toEpochDay() - schedule.since.toEpochDay()
                return when (schedule.type) {
                    MedicationGroupScheduleType.DAILY -> days.mod(schedule.interval.toLong()) == 0L
                    MedicationGroupScheduleType.WEEKLY -> day.dayOfWeek in schedule.weeklyDaysOfWeek &&
                            days.mod(7L * schedule.interval) < 7
                }
            }
            fun count(from: LocalDate, through: LocalDate, pastStart: Boolean): List<PlannedDose> =
                generateSequence(from) { date -> date.plusDays(1) }.takeWhile { date -> date <= through }
                    .flatMap { date -> schedule.timeSlots.map { slot -> slot to date.atTime(slot.time) } }
                    .map { (slot, at) -> slot to PlannedDose(plan.uuid, slot.uuid, at, medicationDay(at, schedule.dayBoundary), plan.medications) }
                    .filter { (slot, dose) ->
                        isDosingDay(dose.medicationDay) && if (pastStart) {
                            dose.medicationDay >= schedule.since && dose.scheduledFor >= slot.effectiveFrom &&
                                    plan.archivedAtLocal?.let { end -> dose.scheduledFor < end } != false
                        } else {
                            dose.medicationDay < schedule.since
                        }
                    }
                    .map { (_, dose) -> dose }.sortedBy(PlannedDose::scheduledFor).toList()

            val from = base.plusDays(random.nextLong(-30, 30))
            val through = from.plusDays(random.nextLong(0, 120))
            val timeline = plan.timeline
            val planned = count(from, through, pastStart = true)
            compared += planned.size
            assertEquals("$plan", planned, timeline.dosesBetween(from.atStartOfDay(), through.plusDays(1).atStartOfDay()).toList())
            assertEquals("$plan", planned.filter { it.medicationDay in from..from.plusDays(9) }, timeline.dosesOn(from, from.plusDays(9)).filter { it.scheduledFor.toLocalDate() <= through })
            planned.randomOrNull(random)?.let { dose ->
                assertEquals(planned.filter { it.scheduledFor == dose.scheduledFor }, timeline.dosesAt(dose.scheduledFor).toList())
                // The neighbors of a moment that needn't be a dose's.
                val at = dose.scheduledFor.plusMinutes(random.nextLong(-90, 90))
                val around = count(at.toLocalDate().minusDays(90), at.toLocalDate().plusDays(90), pastStart = true).map(PlannedDose::scheduledFor)
                assertEquals("$plan $at", around.lastOrNull { it < at }, timeline.previousDoseAt(at, ZoneOffset.UTC))
                assertEquals("$plan $at", around.firstOrNull { it > at }, timeline.nextDoseAt(at))
            }
            assertEquals(
                "$plan",
                count(from, through.plusDays(1), pastStart = false).filter { it.medicationDay in from..through },
                timeline.dosesBeforeStart(from, through),
            )
            assertEquals(from >= schedule.since && isDosingDay(from), schedule.isDosingDay(from))
        }
        assertTrue("compared $compared", compared > 50_000)
    }

    private fun generatedPlan(random: Random, base: LocalDate): MedicationGroup {
        val schedule = MedicationGroupSchedule(
            type = MedicationGroupScheduleType.entries.random(random),
            interval = listOf(1, 1, 2, 3, 5, 13, 14, 91, 100).random(random),
            since = base.plusDays(random.nextLong(-400, 60)),
            weeklyDaysOfWeek = DayOfWeek.entries.filter { random.nextInt(3) == 0 }.toSet(),
            times = List(random.nextInt(0, 5)) { LocalTime.of(random.nextInt(24), listOf(0, 10, 30, 59).random(random)) }.distinct(),
            dayBoundary = MedicationDayBoundary.entries.random(random),
        )
        return medicationGroup(
            schedule.copy(
                timeSlots = schedule.timeSlots.map { slot ->
                    if (random.nextInt(3) > 0) slot
                    else slot.copy(effectiveFrom = base.plusDays(random.nextLong(-60, 40)).atTime(random.nextInt(24), 0))
                },
            ),
        ).copy(
            archivedAtLocal = base.plusDays(random.nextLong(-30, 40)).atTime(random.nextInt(24), 0).takeIf { random.nextInt(4) == 0 },
        )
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
