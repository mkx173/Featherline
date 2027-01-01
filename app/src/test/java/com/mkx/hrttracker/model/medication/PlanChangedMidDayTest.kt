package com.mkx.hrttracker.model.medication

import com.mkx.hrttracker.data.repository.plannedSourcesOf
import com.mkx.hrttracker.model.settings.ReminderRepeats
import com.mkx.hrttracker.reminder.MedicationReminderSlot
import com.mkx.hrttracker.reminder.buildMissingScheduledLogEntries
import com.mkx.hrttracker.reminder.doseLifetimeEnded
import com.mkx.hrttracker.reminder.nextReminderAlert
import com.mkx.hrttracker.ui.main.buildMainAntiandrogenCards
import com.mkx.hrttracker.ui.main.buildMainUpcomingSection
import com.mkx.hrttracker.util.MedicationDayBoundary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

/**
 * What an edit at noon does to the day it is made on, for a plan at 08:00 and 20:00: it takes
 * effect at once, what was due before it stays as it was, and a slot counts once a day.
 */
class PlanChangedMidDayTest {
    /** A search for a dose that never comes fails here instead of hanging. */
    @get:Rule
    val timeout: Timeout = Timeout.seconds(20)

    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.of(2026, 11, 10)
    private val noon = today.atTime(12, 0)
    private val morning = UUID(1, 8)
    private val evening = UUID(1, 20)
    private val spiro = testMedicine(
        key = MedicationKey.SPIRONOLACTONE,
        preparation = MedicinePreparation.Pill(strengthMgPerTablet = 50.0),
    )

    // Each row of the agreed rule.

    @Test
    fun aNewAmountAppliesFromTonight() =
        assertToday(edit(morning to "08:00", evening to "20:00"), "08:00" to OLD, "20:00" to NEW)

    @Test
    fun tonightsDoseMovedLaterMoves() =
        assertToday(edit(morning to "08:00", evening to "22:00"), "08:00" to OLD, "22:00" to NEW)

    @Test
    fun thisMorningsDoseMovedToTheAfternoonStartsTomorrow() {
        val plan = edit(morning to "13:00", evening to "20:00")
        assertToday(plan, "08:00" to OLD, "20:00" to NEW)
        assertEquals(listOf("13:00" to NEW, "20:00" to NEW), plan.dosesOn(today.plusDays(1)))
    }

    @Test
    fun anAddedTimeThatHasPassedStartsTomorrow() {
        val plan = edit(UUID(1, 7) to "07:00", morning to "08:00", evening to "20:00", UUID(1, 15) to "15:00")
        assertToday(plan, "08:00" to OLD, "15:00" to NEW, "20:00" to NEW)
        assertEquals("07:00" to NEW, plan.dosesOn(today.plusDays(1)).first())
    }

    /** It is overdue, not gone, and has the new amount, the 11:00 before the edit its old one. */
    @Test
    fun tonightsDoseMovedToThisMorningIsOverdue() {
        val late = UUID(1, 11)
        val plan = edit(morning to "08:00", late to "11:00", evening to "10:00", before = listOf(morning to "08:00", late to "11:00", evening to "20:00"))
        assertToday(plan, "08:00" to OLD, "10:00" to NEW, "11:00" to OLD)
        assertEquals(today.atTime(10, 0) to NEW, plan.timeline.doseNamed(evening, today.atTime(10, 0)).let { it.scheduledFor to it.medications.single().count })
    }

    @Test
    fun aTimeTakenOffIsGoneFromTonight_andWhatHasPassedStays() {
        assertToday(edit(morning to "08:00"), "08:00" to OLD)
        assertToday(edit(evening to "20:00"), "08:00" to OLD, "20:00" to NEW)
    }

    /** Tonight's dose moved onto this morning's time: that time has had its dose. */
    @Test
    fun aDoseMovedOntoAPassedDosesTimeStartsTomorrow() {
        val plan = edit(evening to "08:00")
        assertToday(plan, "08:00" to OLD)
        assertEquals(listOf("08:00" to NEW), plan.dosesOn(today.plusDays(1)))
    }

    /** In the small hours it was last night's dose, so moved to later in the day, tonight has one too. */
    @Test
    fun lastNightsDoseMovedToTonightIsDueTonight() {
        fun moved(to: String) = edit(evening to to, before = listOf(evening to "00:15"))
        assertToday(moved("23:30"), "00:15" to OLD, "23:30" to NEW)
        assertToday(moved("13:00"), "00:15" to OLD, "13:00" to NEW)
        // Within the small hours, or to a time that has passed, the next is tomorrow's.
        for (time in listOf("00:45", "10:00")) {
            assertToday(moved(time), "00:15" to OLD)
            assertEquals(listOf(time to NEW), moved(time).dosesOn(today.plusDays(1)))
        }
        // The other way, tonight's dose moves to this morning.
        assertToday(edit(evening to "00:15", before = listOf(evening to "23:30")), "00:15" to NEW)

        // Two doses of one slot on one date: each record is its own dose's, whichever is logged.
        val plan = moved("23:30")
        val (lastNight, tonight) = today.atTime(0, 15) to today.atTime(23, 30)
        fun missing(at: LocalDateTime, records: List<MedicationLogEntry>) = testDoseStatus(plan, at, records, evening).missing.values.toList()
        val first = record(lastNight, evening, tablets(OLD))
        val second = record(tonight, evening, tablets(NEW))
        assertEquals(emptyList<Int>() to listOf(NEW), missing(lastNight, listOf(first)) to missing(tonight, listOf(first)))
        assertEquals(listOf(OLD) to emptyList<Int>(), missing(lastNight, listOf(second)) to missing(tonight, listOf(second)))
        assertEquals(tonight, plan.nextReminderAlert(testInstant(noon), listOf(first), ReminderRepeats(count = 0), null, zone)?.doseAt)
        // Last night's, missed, is reminded of until tonight's comes.
        val reminder = MedicationReminderSlot(plan.uuid, lastNight, evening)
        assertEquals(listOf(false, true), listOf(tonight.minusMinutes(1), tonight).map { now -> plan.doseLifetimeEnded(reminder, now) })

        // Moved again at 15:00: tonight's dose only.
        val again = plan.copy(
            schedule = schedule(listOf(evening to "22:00")), earlierRevisions = plan.earlierRevisions + PlanRevision(plan.schedule, plan.medications, today.atTime(15, 0)),
        )
        assertToday(again, "00:15" to OLD, "22:00" to NEW)
    }

    /** Only of a plan that doses every day: any other's 00:15 was that day's own dose, and a second would be one too many. */
    @Test
    fun anotherRhythmsDoseAfterMidnightMovedToTonightWaitsForItsNextDay() {
        val weekday = today.dayOfWeek
        fun MedicationGroupSchedule.weekly(vararg days: DayOfWeek) = copy(type = MedicationGroupScheduleType.WEEKLY, weeklyDaysOfWeek = days.toSet())
        val daily = { schedule: MedicationGroupSchedule -> schedule }
        val weekly = { schedule: MedicationGroupSchedule -> schedule.weekly(weekday) }
        val everySevenDays = { schedule: MedicationGroupSchedule -> schedule.copy(interval = 7, since = today.minusDays(7)) }
        val everyOtherDay = { schedule: MedicationGroupSchedule -> schedule.copy(interval = 2, since = today.minusDays(8)) }
        val weekdays = { schedule: MedicationGroupSchedule -> schedule.weekly(*DayOfWeek.entries.take(5).toTypedArray()) }
        val allWeek = { schedule: MedicationGroupSchedule -> schedule.weekly(*DayOfWeek.entries.toTypedArray()) }
        fun moved(before: (MedicationGroupSchedule) -> MedicationGroupSchedule, after: (MedicationGroupSchedule) -> MedicationGroupSchedule) =
            edit(evening to "20:00", before = listOf(evening to "00:15")).let { plan ->
                val earlier = plan.earlierRevisions.single()
                plan.copy(schedule = after(plan.schedule), earlierRevisions = listOf(earlier.copy(schedule = before(earlier.schedule))))
            }
        for ((rhythm, nextIn) in listOf(weekly to 7L, everySevenDays to 7L, everyOtherDay to 2L, weekdays to 1L)) {
            val plan = moved(rhythm, rhythm)
            assertEquals(listOf("00:15" to OLD), plan.dosesOn(today))
            val next = today.plusDays(nextIn).atTime(20, 0)
            val taken = record(today.atTime(0, 15), evening, tablets(OLD))
            assertEquals(next, plan.nextReminderAlert(testInstant(noon), listOf(taken), ReminderRepeats(count = 0), null, zone)?.doseAt)
        }
        // From or to another rhythm, as well.
        assertEquals(listOf("00:15" to OLD), moved(weekly, daily).dosesOn(today))
        assertEquals(listOf("00:15" to OLD), moved(daily, weekly).dosesOn(today))
        // Every weekday is every day.
        assertEquals(listOf("00:15" to OLD, "20:00" to NEW), moved(allWeek, daily).dosesOn(today))
    }

    @Test
    fun aDayThePlanDidntDoseOnStartsAfterTheEdit() {
        val everyOther = schedule(listOf(morning to "08:00", evening to "20:00")).copy(interval = 2, since = today.minusDays(1))
        val plan = edit(morning to "08:00", evening to "20:00").let { plan ->
            plan.copy(earlierRevisions = listOf(plan.earlierRevisions.single().copy(schedule = everyOther)))
        }
        assertToday(plan, "20:00" to NEW)
    }

    /** At noon to 22:00, then at 15:00 to 21:00: each edit goes by the one before it. */
    @Test
    fun twoEditsInADay() {
        val first = edit(morning to "13:00", evening to "22:00")
        val plan = first.copy(
            schedule = schedule(listOf(morning to "14:00", evening to "21:00")),
            medications = listOf(tablets(3)),
            earlierRevisions = first.earlierRevisions + PlanRevision(first.schedule, first.medications, today.atTime(15, 0)),
        )
        assertToday(plan, "08:00" to OLD, "21:00" to 3)
        assertEquals(listOf("14:00" to 3, "21:00" to 3), plan.dosesOn(today.plusDays(1)))
    }

    /** Edited at 21:00, then, west of there, at what reads as noon: no dose is listed twice. */
    @Test
    fun anEditThatReadsEarlierThanTheOneBeforeIt_takesOverFromThere() {
        val first = edit(morning to "08:00", evening to "20:00", at = today.atTime(21, 0))
        val plan = first.copy(
            medications = listOf(tablets(3)),
            earlierRevisions = first.earlierRevisions + PlanRevision(first.schedule, first.medications, noon),
        )
        assertToday(plan, "08:00" to OLD, "20:00" to OLD)
        assertEquals(listOf("08:00" to 3, "20:00" to 3), plan.dosesOn(today.plusDays(1)))
    }

    // What goes by the day of a change.

    /**
     * The day ends at 04:00. Friday 01:00, Thursday's night, is taken; at noon the slot moves to
     * 23:00. Friday has that dose to come, though the record is of its slot and on its date.
     */
    @Test
    fun aNightDoseMovedToBeforeMidnightIsStillDueThatNight() {
        val taken = today.atTime(1, 0)
        val plan = edit(evening to "23:00", before = listOf(evening to "01:00"), boundary = MedicationDayBoundary.FourAm)
        val record = record(taken, evening, tablets(OLD))
        val tonight = today.atTime(23, 0)

        assertTrue(testDoseStatus(plan, taken, listOf(record), evening).isFulfilled)
        assertEquals(listOf(NEW), testDoseStatus(plan, tonight, listOf(record), evening).missing.values.toList())
        assertEquals(tonight, plan.nextReminderAlert(testInstant(noon), listOf(record), ReminderRepeats(count = 0), null, zone)?.doseAt)
        assertEquals(
            listOf(NEW),
            buildMissingScheduledLogEntries(plan, MedicationReminderSlot(plan.uuid, tonight, evening), listOf(record), testInstant(tonight), zone).map { it.count },
        )
    }

    /** Mondays at 20:00, missed, then daily at 20:00: Monday's reminder goes when Tuesday's dose comes. */
    @Test
    fun aMissedDosesReminderGoesWhenItsSlotComesSooner() {
        val monday = today.minusDays(1)
        val weekly = schedule(listOf(evening to "20:00")).copy(
            type = MedicationGroupScheduleType.WEEKLY, weeklyDaysOfWeek = setOf(DayOfWeek.MONDAY),
        )
        val daily = edit(evening to "20:00").let { plan ->
            plan.copy(earlierRevisions = listOf(plan.earlierRevisions.single().copy(schedule = weekly)))
        }
        val missed = MedicationReminderSlot(daily.uuid, monday.atTime(20, 0), evening)
        assertEquals(listOf(false, true), listOf(today.atTime(19, 59), today.atTime(20, 0)).map { daily.doseLifetimeEnded(missed, it) })
    }

    // Home's card, whose rows are dose types of one medication.

    /**
     * From two dose types to one and back, a row searches only where its type is asked for, also
     * when the change is still ahead, as after flying west.
     */
    @Test
    fun homesCardHasARowForEachDoseType_andEndsItsSearch() {
        fun rows(before: List<DoseInstruction>, after: List<DoseInstruction>, now: LocalDateTime, taken: List<DoseInstruction> = emptyList()) =
            buildMainAntiandrogenCards(
                groups = listOf(
                    edit(evening to "20:00", before = listOf(morning to "08:00")).let { plan ->
                        plan.copy(
                            medications = after.map(::tablet),
                            earlierRevisions = listOf(plan.earlierRevisions.single().copy(medications = before.map(::tablet))),
                        )
                    },
                ),
                entries = (1L..9L).flatMap { day -> listOf(today.minusDays(day)) }
                    .flatMap { day -> before.map { record(day.atTime(8, 0), morning, tablet(it)) } } +
                        taken.map { record(today.atTime(8, 0), morning, tablet(it)) },
                now = now,
                zoneId = zone,
            ).map { Triple(it.medication.doseInstruction, it.nextDoseAt?.toLocalTime(), it.isNextDosePastDue) }

        val due = LocalTime.of(8, 0)
        val tonight = LocalTime.of(20, 0)
        // The half tablet missed this morning and dropped at noon is still overdue, then gone.
        assertEquals(
            listOf(Triple(WHOLE, due, true), Triple(HALF, due, true)),
            rows(listOf(WHOLE, HALF), listOf(WHOLE), now = today.atTime(12, 30)),
        )
        assertEquals(
            listOf(Triple(WHOLE, tonight, false)),
            rows(listOf(WHOLE, HALF), listOf(WHOLE), now = today.atTime(12, 30), taken = listOf(WHOLE, HALF)),
        )
        // The change still ahead: the dropped type has no next dose, the added ones have theirs.
        assertEquals(
            listOf(Triple(WHOLE, tonight, false), Triple(HALF, null, false)),
            rows(listOf(WHOLE, HALF), listOf(WHOLE), now = today.atTime(9, 0), taken = listOf(WHOLE, HALF)),
        )
        assertEquals(
            listOf(Triple(WHOLE, null, false), Triple(HALF, tonight, false), Triple(QUARTER, tonight, false)),
            rows(listOf(WHOLE), listOf(HALF, QUARTER), now = today.atTime(9, 0), taken = listOf(WHOLE)),
        )
        // One dose type for another stays one row.
        assertEquals(listOf(Triple(HALF, tonight, false)), rows(listOf(WHOLE), listOf(HALF), now = today.atTime(9, 0), taken = listOf(WHOLE)))
    }

    // Other readers that no test caught going by the plan's latest medications.

    @Test
    fun homesUpcomingListHasTomorrowsDosesOfTheChangeAhead() {
        val ahead = edit(morning to "08:00", evening to "20:00", at = today.plusDays(1).atTime(12, 0)).let { plan ->
            plan.copy(
                medications = listOf(tablet(WHOLE)),
                earlierRevisions = listOf(plan.earlierRevisions.single().copy(medications = listOf(tablet(HALF)))),
            )
        }
        assertEquals(
            listOf("08:00" to HALF, "20:00" to WHOLE),
            buildMainUpcomingSection(listOf(ahead), emptyList(), today.atTime(21, 0), zone).rows
                .map { it.scheduledAt.toLocalTime().toString() to it.medication.doseInstruction },
        )
    }

    @Test
    fun aPlanStaysACurveSourceForTheDosesBeforeAChangeDroppedTheHormone() {
        val estradiol = testMedicationGroupMedication(medicine = testMedicine(key = MedicationKey.ESTRADIOL))
        val plan = edit(evening to "20:00").let { plan ->
            plan.copy(earlierRevisions = listOf(plan.earlierRevisions.single().copy(medications = listOf(estradiol))))
        }
        assertEquals(listOf(plan), listOf(plan).plannedSourcesOf(MedicationCategory.ESTRADIOL))
        assertEquals(emptyList<MedicationGroup>(), listOf(plan).plannedSourcesOf(MedicationCategory.TESTOSTERONE))
    }

    private fun MedicationGroup.dosesOn(day: LocalDate) =
        timeline.dosesOn(day).map { dose -> dose.scheduledFor.toLocalTime().toString() to dose.medications.single().count }

    private fun assertToday(plan: MedicationGroup, vararg doses: Pair<String, Int>) {
        assertEquals(doses.toList(), plan.dosesOn(today))
        assertTrue("yesterday is as it was", plan.dosesOn(today.minusDays(1)).let { it.isNotEmpty() && it.all { (_, count) -> count == OLD } })
    }

    /** One tablet at [before]'s slots, and from [at] two at [slots]. */
    private fun edit(
        vararg slots: Pair<UUID, String>,
        before: List<Pair<UUID, String>> = listOf(morning to "08:00", evening to "20:00"),
        at: LocalDateTime = noon,
        boundary: MedicationDayBoundary = MedicationDayBoundary.Midnight,
    ) = MedicationGroup(
        uuid = UUID(1, 1),
        name = "Plan",
        schedule = schedule(slots.toList(), boundary),
        medications = listOf(tablets(NEW)),
        notificationsEnabled = true,
        createdAt = Instant.EPOCH,
        updatedAt = Instant.EPOCH,
        earlierRevisions = listOf(PlanRevision(schedule(before, boundary), listOf(tablets(OLD)), at)),
    )

    private fun schedule(slots: List<Pair<UUID, String>>, boundary: MedicationDayBoundary = MedicationDayBoundary.Midnight): MedicationGroupSchedule {
        val since = LocalDate.of(2026, 11, 1)
        return MedicationGroupSchedule(
            type = MedicationGroupScheduleType.DAILY,
            interval = 1,
            since = since,
            weeklyDaysOfWeek = emptySet(),
            times = slots.map { (_, time) -> LocalTime.parse(time) },
            dayBoundary = boundary,
            timeSlots = slots.map { (uuid, time) -> MedicationGroupScheduleTime(uuid, LocalTime.parse(time), since.atStartOfDay()) },
        )
    }

    private fun tablets(count: Int) = testMedicationGroupMedication(uuid = UUID(2, 1), medicine = spiro, doseInstruction = WHOLE, count = count)

    private fun tablet(dose: DoseInstruction) = testMedicationGroupMedication(medicine = spiro, doseInstruction = dose)

    private fun record(at: LocalDateTime, slot: UUID, medication: MedicationGroupMedication) = testMedicationLogEntry(
        medicine = medication.medicine, doseInstruction = medication.doseInstruction, count = medication.count,
        sourceGroupUuid = UUID(1, 1), scheduleTimeUuid = slot, scheduledFor = at, appliedAt = testInstant(at),
    )

    private companion object {
        const val OLD = 1
        const val NEW = 2
        val WHOLE = DoseInstruction.TabletFraction(1, 1)
        val HALF = DoseInstruction.TabletFraction(1, 2)
        val QUARTER = DoseInstruction.TabletFraction(1, 4)
    }
}
