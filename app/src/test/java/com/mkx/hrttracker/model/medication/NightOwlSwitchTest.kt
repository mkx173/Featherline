package com.mkx.hrttracker.model.medication

import com.mkx.hrttracker.data.repository.MedicationGroupMedicationInput
import com.mkx.hrttracker.data.repository.MedicationGroupScheduleInput
import com.mkx.hrttracker.data.repository.MedicationGroupScheduleTimeInput
import com.mkx.hrttracker.data.repository.changedBy
import com.mkx.hrttracker.model.settings.ReminderRepeats
import com.mkx.hrttracker.reminder.nextReminderAlert
import com.mkx.hrttracker.ui.main.buildMainUpcomingSection
import com.mkx.hrttracker.ui.plan.buildPlanCalendarDayUiState
import com.mkx.hrttracker.util.MedicationDayBoundary
import com.mkx.hrttracker.util.MedicationDayBoundary.FourAm
import com.mkx.hrttracker.util.MedicationDayBoundary.Midnight
import com.mkx.hrttracker.util.medicationDay
import com.mkx.hrttracker.util.medicationDayStart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

/**
 * Night owl turned on or off on a plan with records does what archiving the plan and making a copy
 * with the other setting did, in one plan.
 */
class NightOwlSwitchTest {
    private val zone = ZoneId.systemDefault()
    private val monday = LocalDate.of(2026, 11, 2)
    private val tablet = testMedicationGroupMedication(uuid = UUID(2, 1), medicine = testMedicine(), count = 1)

    /** Every dose, each day's list, the calendar, Home's three sections and its next list, at every hour around the switch. */
    @Test
    fun aSwitchedPlanReadsAsTheArchivedOneAndItsCopy() {
        var cases = 0
        for (before in MedicationDayBoundary.entries) for (times in TIMES) for (weekdays in listOf(emptySet(), setOf(DayOfWeek.WEDNESDAY), setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY)))
            for (clock in listOf("00:00", "00:30", "01:00", "03:59", "04:00", "12:00", "22:00", "23:30")) {
                val now = monday.plusDays(9).atTime(LocalTime.parse(clock))
                val plan = plan(before, times, weekdays)
                val switched = plan.switchedAt(now)
                val archived = plan.copy(archivedAt = testInstant(now), archivedAtLocal = now)
                val copy = plan.copy(
                    uuid = UUID(7, 7),
                    schedule = plan.schedule.copy(
                        since = medicationDay(now, before.other), dayBoundary = before.other,
                        timeSlots = plan.schedule.timeSlots.map { slot -> MedicationGroupScheduleTime(UUID(7, slot.uuid.leastSignificantBits), slot.time, effectiveFrom = now) },
                    ),
                )
                val case = "$before $times $weekdays at $now"
                cases++

                val until = now.plusDays(16)
                fun MedicationGroup.doses() = timeline.dosesBetween(monday.atStartOfDay(), until).toList()
                val doses = switched.doses()
                assertEquals(case, (archived.doses() + copy.doses()).map { it.scheduledFor to it.medicationDay }, doses.map { it.scheduledFor to it.medicationDay })

                // A record of every second dose, each of it alone.
                val taken = doses.filterIndexed { index, _ -> index % 2 == 0 }
                val records = taken.map { dose -> record(switched.uuid, dose.scheduleTimeUuid, dose.scheduledFor) }
                records.zip(taken).forEach { (record, dose) ->
                    assertEquals(case, listOf(dose), doses.filter { switched.timeline.isFor(record, it) })
                    assertEquals(case, dose.medicationDay, switched.timeline.doseOf(record)?.medicationDay)
                }
                val splitRecords = records.map { record ->
                    if (record.scheduledFor!!.isBefore(now)) record else record.copy(
                        sourceGroupUuid = copy.uuid, scheduleTimeUuid = UUID(7, record.scheduleTimeUuid!!.leastSignificantBits),
                    )
                }

                val one = listOf(switched)
                val two = listOf(archived, copy)
                fun calendar(plans: List<MedicationGroup>, records: List<MedicationLogEntry>) = buildPlanCalendarDayUiState(
                    groups = plans, entries = records, startDate = monday, endDate = until.toLocalDate().minusDays(2), now = now, zoneId = zone,
                    groupsByUuid = plans.associateBy { it.uuid },
                )
                assertEquals(case, calendar(two, splitRecords), calendar(one, records))

                fun PlanDaySchedule?.rows() = this?.let { day ->
                    day.scheduledEntries.map { row -> listOf(row.scheduledFor, row.dayBoundary, row.isFulfilled, row.isPastDue, row.fulfillingEntryUuids) } to day.unplannedEntries.size
                }?.takeIf { it != (emptyList<Any>() to 0) }
                for (hoursLater in listOf(0L, 1, 3, 5, 9, 13, 16, 20, 24, 28, 40)) {
                    val later = now.plusHours(hoursLater)
                    fun home(plans: List<MedicationGroup>, records: List<MedicationLogEntry>) =
                        buildMedicationDaySections(MedicationDaySectionSource(plans, records), later, zone, clockNow = testInstant(later))
                            .let { home -> listOf(home.today, home.lastNight.rows(), home.todaySchedule.rows(), home.comingUp.rows(), home.comingUp.rows()?.let { _ -> home.comingUpDayBoundary }) }
                    assertEquals("$case, Home at $later", home(two, splitRecords), home(one, records))
                    fun next(plans: List<MedicationGroup>, records: List<MedicationLogEntry>) =
                        buildMainUpcomingSection(plans, records, later, zone).let { next -> Triple(next.title, next.anchorDate, next.rows.map { it.scheduledAt to it.dayBoundary }) }
                    assertEquals("$case, next at $later", next(listOf(copy), splitRecords), next(one, records))
                }
            }
        assertEquals(2 * TIMES.size * 3 * 8, cases)
    }

    /** 00:30 every day: taken or not, no night is skipped or doubled, and the next reminder is tonight's. */
    @Test
    fun aDoseEveryNightComesAtItsTimeThroughTheSwitch() {
        for (before in MedicationDayBoundary.entries) {
            val now = monday.plusDays(9).atTime(12, 0)
            val plan = plan(before, listOf("00:30")).switchedAt(now)
            assertEquals(
                List(14) { day -> monday.plusDays(4L + day).atTime(0, 30) },
                plan.timeline.dosesBetween(monday.plusDays(4).atStartOfDay(), monday.plusDays(18).atStartOfDay()).map { it.scheduledFor }.toList(),
            )
            val lastNights = record(plan.uuid, plan.schedule.timeSlots.single().uuid, now.toLocalDate().atTime(0, 30))
            val alert = plan.nextReminderAlert(testInstant(now), listOf(lastNights), ReminderRepeats(count = 0), null, zone)
            assertEquals(now.toLocalDate().plusDays(1).atTime(0, 30), alert?.doseAt)
            // Its window is the one it has in any week, on both sides of the switch.
            for (day in listOf(0L, 1L)) {
                val doseAt = now.toLocalDate().plusDays(day).atTime(0, 30)
                assertEquals(doseAt.minusDays(1) to doseAt.plusDays(1), plan.timeline.previousDoseAt(doseAt, zone) to plan.timeline.nextDoseAt(doseAt))
            }
        }
    }

    /** A copy starts where the user says; a switched plan's start is locked, so its rhythm must go on by itself. */
    @Test
    fun aRhythmOfSmallHoursGoesOnAtTheSameTimes() {
        for (before in MedicationDayBoundary.entries) for (interval in 2..5) for (day in 9L..14L) {
            val now = monday.plusDays(day).atTime(12, 0)
            val plan = plan(before, listOf("00:30", "03:00"), interval = interval)
            fun MedicationGroup.times() = timeline.dosesBetween(monday.atStartOfDay(), monday.plusDays(40).atStartOfDay()).map { it.scheduledFor }.toList()
            val switched = plan.switchedAt(now)
            assertEquals("$before $interval $day", plan.times(), switched.times())
            assertEquals(plan.schedule.startDate to plan.schedule.pickedStartAt, switched.firstSchedule.startDate to switched.firstSchedule.pickedStartAt)
            // And back, it is the plan it was.
            val back = switched.switchedAt(now.plusHours(2))
            assertEquals(plan.schedule, back.schedule)
            assertEquals(plan.times(), back.times())
        }
    }

    /** With an evening dose too, the evenings keep their days and the small hours are of those nights. */
    @Test
    fun aRhythmWithAnEveningKeepsItsDays() {
        val now = monday.plusDays(8).atTime(12, 0)
        val plan = plan(Midnight, listOf("00:30", "22:00"), interval = 2).switchedAt(now)
        assertEquals(monday, plan.schedule.since)
        assertEquals(
            listOf(8L to "22:00", 9L to "00:30", 10L to "22:00", 11L to "00:30"),
            plan.timeline.dosesFrom(now).take(4).map { it.scheduledFor.let { at -> at.toLocalDate().toEpochDay() - monday.toEpochDay() to at.toLocalTime().toString() } }.toList(),
        )
    }

    /** Every 2 weeks on Monday at 00:30: with the weekday moved to the night it is, Sunday's, the doses stay where they were. */
    @Test
    fun aWeeklyPlansWeeksGoAlongWithItsWeekdays() {
        val now = monday.plusDays(1).atTime(12, 0)
        fun times(plan: MedicationGroup) = plan.timeline.dosesFrom(now).take(3).map { it.scheduledFor }.toList()
        val plan = plan(Midnight, listOf("00:30"), setOf(DayOfWeek.MONDAY), interval = 2)
        val fortnights = listOf(14L, 28L, 42L).map { monday.plusDays(it).atTime(0, 30) }
        assertEquals(fortnights, times(plan))
        assertEquals(fortnights, times(plan.switchedAt(now, weekdays = setOf(DayOfWeek.SUNDAY))))
        // Left on Monday it means Monday's night.
        assertEquals(fortnights.map { it.plusDays(1) }, times(plan.switchedAt(now)))
        // And the other way.
        val nights = plan(FourAm, listOf("00:30"), setOf(DayOfWeek.MONDAY), interval = 2)
        assertEquals(times(nights), times(nights.switchedAt(now, weekdays = setOf(DayOfWeek.TUESDAY))))
    }

    /** Turned on by mistake and off again before a dose: one change, which changes nothing. */
    @Test
    fun turnedOnAndOffAgainThePlanIsAsItWas() {
        val now = monday.plusDays(9).atTime(12, 0)
        val plan = plan(Midnight, listOf("00:30", "22:00"))
        val back = plan.switchedAt(now).switchedAt(now.plusMinutes(5))
        assertEquals(1, back.earlierRevisions.size)
        assertEquals(plan.schedule, back.schedule)
        fun MedicationGroup.doses() = timeline.dosesBetween(monday.atStartOfDay(), now.plusDays(9)).toList()
        assertEquals(plan.doses(), back.doses())
        // Once 22:00 has come, the change stays.
        assertEquals(2, plan.switchedAt(now).switchedAt(now.withHour(23)).earlierRevisions.size)
    }

    /** Tonight's dose moved to this morning is overdue today. Past midnight that day is over, also if night owl, then turned on, would go on with it. */
    @Test
    fun turnedOnPastMidnightItTakesNoDoseFromTheDayThatEnded() {
        val afternoon = monday.plusDays(9).atTime(16, 0)
        val plan = plan(Midnight, listOf("20:00"))
        val moved = plan.copy(
            schedule = plan.schedule.copy(times = listOf(LocalTime.of(3, 0)), timeSlots = plan.schedule.timeSlots.map { it.copy(time = LocalTime.of(3, 0)) }),
            earlierRevisions = listOf(PlanRevision(plan.schedule, plan.medications, until = afternoon)),
        )
        fun today(plan: MedicationGroup) = plan.timeline.dosesBetween(afternoon.toLocalDate().atStartOfDay(), afternoon).map { it.scheduledFor.toLocalTime() }.toList()
        assertEquals(listOf(LocalTime.of(3, 0)), today(moved))
        assertEquals(listOf(LocalTime.of(3, 0)), today(moved.switchedAt(afternoon.toLocalDate().plusDays(1).atTime(0, 30))))
        // The same day, it corrects the move, and none was due this morning.
        assertEquals(emptyList<LocalTime>(), today(moved.switchedAt(afternoon.plusHours(2))))
    }

    /** A day before the switch ends as it did then, for an archive through it. */
    @Test
    fun aDayEndsAsItDidThen() {
        fun end(before: MedicationDayBoundary, switchedAt: String, day: Long) =
            plan(before, listOf("00:30")).switchedAt(monday.plusDays(9).atTime(LocalTime.parse(switchedAt))).timeline.endOf(monday.plusDays(day))
        for (before in MedicationDayBoundary.entries) {
            assertEquals(medicationDayStart(monday.plusDays(7), before), end(before, "12:00", 6))
            assertEquals(medicationDayStart(monday.plusDays(9), before), end(before, "12:00", 8))
            assertEquals(medicationDayStart(monday.plusDays(10), before.other), end(before, "12:00", 9))
        }
        // Switched in the small hours: never before a dose of that day.
        assertEquals(monday.plusDays(9).atTime(4, 0), end(Midnight, "00:10", 8))
        assertEquals(monday.plusDays(9).atTime(2, 0), end(FourAm, "02:00", 8))
        for (before in MedicationDayBoundary.entries) for (clock in listOf("00:10", "01:00", "04:00", "12:00", "22:00")) {
            val plan = plan(before, listOf("00:30", "22:00")).switchedAt(monday.plusDays(9).atTime(LocalTime.parse(clock)))
            plan.timeline.dosesBetween(monday.atStartOfDay(), monday.plusDays(14).atStartOfDay()).forEach { dose ->
                assertTrue("$before $clock $dose", dose.scheduledFor.isBefore(plan.timeline.endOf(dose.medicationDay)))
            }
        }
    }

    private val MedicationDayBoundary.other get() = if (this == FourAm) Midnight else FourAm

    private fun plan(
        boundary: MedicationDayBoundary,
        times: List<String>,
        weekdays: Set<DayOfWeek> = emptySet(),
        interval: Int = 1,
    ) = MedicationGroup(
        uuid = UUID(1, 1), name = "Plan", medications = listOf(tablet), notificationsEnabled = true,
        createdAt = Instant.EPOCH, updatedAt = Instant.EPOCH,
        schedule = MedicationGroupSchedule(
            type = if (weekdays.isEmpty()) MedicationGroupScheduleType.DAILY else MedicationGroupScheduleType.WEEKLY,
            interval = interval, since = monday, weeklyDaysOfWeek = weekdays, times = times.map(LocalTime::parse), dayBoundary = boundary,
            timeSlots = times.mapIndexed { index, time ->
                MedicationGroupScheduleTime(UUID(3, index.toLong()), LocalTime.parse(time), medicationDayStart(monday, boundary))
            },
        ),
    )

    /** As the editor saves it with night owl turned the other way and nothing else, [weekdays] aside. */
    private fun MedicationGroup.switchedAt(now: LocalDateTime, weekdays: Set<DayOfWeek> = schedule.weeklyDaysOfWeek): MedicationGroup = changedBy(
        schedule = MedicationGroupScheduleInput(
            type = schedule.type, interval = schedule.interval, since = firstSchedule.since, weeklyDaysOfWeek = weekdays, times = schedule.times,
            timeSlots = schedule.timeSlots.map { slot -> MedicationGroupScheduleTimeInput(slot.uuid, slot.time) },
            dayBoundary = schedule.dayBoundary.other,
        ),
        medications = listOf(
            MedicationGroupMedicationInput(tablet.uuid, tablet.medicineUuid, tablet.applicationType, tablet.doseInstruction, tablet.count),
        ),
        loggedDoseTimes = emptyList(),
        now = now,
    )

    private fun record(plan: UUID, slot: UUID?, at: LocalDateTime) = testMedicationLogEntry(
        uuid = UUID(4, at.atZone(zone).toEpochSecond()), medicine = tablet.medicine, doseInstruction = tablet.doseInstruction, count = tablet.count,
        sourceGroupUuid = plan, scheduleTimeUuid = slot, scheduledFor = at, appliedAt = testInstant(at),
    )

    private companion object {
        val TIMES = listOf(
            listOf("00:30"), listOf("22:00"), listOf("03:59"), listOf("04:00"), listOf("00:30", "22:00"), listOf("08:00", "20:00"), listOf("00:00", "12:00", "23:30"),
        )
    }
}
