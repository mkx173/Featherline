package com.mkx.hrttracker.model.medication

import com.mkx.hrttracker.data.repository.ScheduledRunwayCalculator
import com.mkx.hrttracker.model.pk.buildEstradiolPkSimulationEntries
import com.mkx.hrttracker.model.settings.ReminderRepeats
import com.mkx.hrttracker.reminder.MedicationReminderSlot
import com.mkx.hrttracker.reminder.buildMedicationReminderBundle
import com.mkx.hrttracker.reminder.buildMissingScheduledLogEntries
import com.mkx.hrttracker.reminder.doseLifetimeEnded
import com.mkx.hrttracker.reminder.nextReminderAlert
import com.mkx.hrttracker.reminder.reminderAlerts
import com.mkx.hrttracker.ui.main.buildMainAntiandrogenCards
import com.mkx.hrttracker.ui.plan.PlanCalendarDayStatus
import com.mkx.hrttracker.ui.plan.buildNextOccurrencesByGroup
import com.mkx.hrttracker.ui.plan.buildPlanBatchAddEntryPlan
import com.mkx.hrttracker.ui.plan.buildPlanBatchAddStockPreviewItems
import com.mkx.hrttracker.ui.plan.buildPlanCalendarDayUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

/**
 * Each reader of doses, on a plan whose doses before a change differ from what it asks for now in
 * every way: their times, their medications and their counts. In a plan that never changed, a
 * reader that goes by the plan's latest medications or schedule gets the same answer as one that
 * goes by the dose's own, so no test on one can tell them apart.
 */
class ChangedPlanReadersTest {
    /** A search for a dose that never comes fails here instead of hanging. */
    @get:Rule
    val timeout: Timeout = Timeout.seconds(20)

    private val zone = ZoneId.systemDefault()
    private val changeDay = LocalDate.of(2026, 11, 10)
    private val dayBefore = changeDay.minusDays(1)
    private val stock = MedicineStock(trackingEnabled = true, unitsRemaining = 100.0)
    private val spiro = testMedicine(
        key = MedicationKey.SPIRONOLACTONE,
        preparation = MedicinePreparation.Pill(strengthMgPerTablet = 50.0),
        stock = stock,
    )
    private val estradiol = testMedicine(key = MedicationKey.ESTRADIOL, stock = stock)
    private val half = DoseInstruction.TabletFraction(1, 2)
    private val whole = DoseInstruction.TabletFraction(1, 1)

    /** Two half tablets of spironolactone at 08:00 and 20:00; from the 10th one whole, with estradiol, at 22:00. */
    private val plan = MedicationGroup(
        uuid = UUID(1, 1),
        name = "Plan",
        schedule = daily(LocalTime.of(22, 0)),
        medications = listOf(
            testMedicationGroupMedication(uuid = UUID(2, 2), medicine = spiro, doseInstruction = whole),
            testMedicationGroupMedication(uuid = UUID(2, 3), medicine = estradiol, doseInstruction = whole),
        ),
        notificationsEnabled = true,
        createdAt = Instant.EPOCH,
        updatedAt = Instant.EPOCH,
        earlierRevisions = listOf(
            PlanRevision(
                schedule = daily(LocalTime.of(8, 0), LocalTime.of(20, 0)),
                medications = listOf(
                    testMedicationGroupMedication(uuid = UUID(2, 1), medicine = spiro, doseInstruction = half, count = 2),
                ),
                until = changeDay.atStartOfDay(),
            ),
        ),
    )
    private val halves = plan.earlierRevisions.single().medications.single()

    @Test
    fun theCalendarAndTheDayListJudgeAnEarlierDayByItsOwnDoses() {
        val entries = listOf(
            halvesAt(dayBefore.minusDays(1).atTime(8, 0)),
            halvesAt(dayBefore.minusDays(1).atTime(20, 0)),
            halvesAt(dayBefore.atTime(8, 0), count = 1),
        )
        val now = changeDay.atTime(12, 0)
        val days = buildPlanCalendarDayUiState(
            groups = listOf(plan), entries = entries, startDate = dayBefore.minusDays(1), endDate = changeDay,
            now = now, zoneId = zone, groupsByUuid = mapOf(plan.uuid to plan),
        )
        assertEquals(PlanCalendarDayStatus.FULFILLED, days.getValue(dayBefore.minusDays(1)).status)
        assertEquals(2, days.getValue(dayBefore).expectedOccurrenceCount)
        assertEquals(0, days.getValue(dayBefore).matchedOccurrenceCount)
        assertFalse(days.values.any { it.hasOffPlanRecord })
        assertEquals(1, days.getValue(changeDay).expectedOccurrenceCount)

        val rows = buildPlanDaySchedule(
            date = dayBefore, groups = listOf(plan), entries = entries, now = now, zoneId = zone,
            groupsByUuid = mapOf(plan.uuid to plan), clockNow = testInstant(now),
        ).scheduledEntries
        assertEquals(
            listOf(Triple(LocalTime.of(8, 0), halves, 1), Triple(LocalTime.of(20, 0), halves, 0)),
            rows.map { Triple(it.scheduledTime, it.medication, it.loggedCount) },
        )
    }

    @Test
    fun aReminderAndLogNowGoByTheDosesOwnMedications() {
        val evening = dayBefore.atTime(20, 0)
        val bundle = checkNotNull(buildMedicationReminderBundle(evening, plan, emptyList()))
        assertEquals(listOf(halves), bundle.items.single().medications)

        val logged = buildMissingScheduledLogEntries(
            group = plan, slot = bundle.slots.single(), entries = emptyList(), appliedAt = testInstant(evening), zoneId = zone,
        )
        assertEquals(listOf(Triple(spiro.uuid, half, 2)), logged.map { Triple(it.medicineUuid, it.doseInstruction, it.count) })
        assertEquals(null, plan.matchingMedicationFor(spiro.uuid, MedicationApplicationType.ORAL, whole, evening))
        assertEquals(halves, plan.matchingMedicationFor(spiro.uuid, MedicationApplicationType.ORAL, half, evening))
    }

    @Test
    fun upcomingDosesAndAlertsGoOnAcrossTheChange() {
        val after = dayBefore.atTime(12, 0)
        assertEquals(
            listOf(dayBefore.atTime(20, 0), changeDay.atTime(22, 0), changeDay.plusDays(1).atTime(22, 0)),
            buildNextOccurrencesByGroup(listOf(plan), emptyList(), start = after, limit = 3, zoneId = zone).getValue(plan.uuid),
        )
        val once = ReminderRepeats(count = 0)
        assertEquals(dayBefore.atTime(20, 0), plan.nextReminderAlert(testInstant(after), emptyList(), once, null, zone)?.doseAt)
        assertEquals(changeDay.atTime(22, 0), plan.nextReminderAlert(testInstant(dayBefore.atTime(21, 0)), emptyList(), once, null, zone)?.doseAt)
    }

    @Test
    fun batchAddFillsInAndCountsEachDoseAsItWas() {
        val entries = listOf(halvesAt(dayBefore.minusDays(1).atTime(8, 0)), halvesAt(dayBefore.minusDays(1).atTime(20, 0), count = 1))
        val batch = buildPlanBatchAddEntryPlan(plan, entries, dayBefore.minusDays(1), changeDay, changeDay.atTime(23, 0), zone)

        assertEquals(
            listOf(half to 1, half to 2, half to 2, whole to 1, whole to 1),
            batch.entries.map { it.doseInstruction to it.count },
        )
        assertEquals("the 08:00 two days before", 1, batch.skippedEntryCount)
        // The card shows the dose the first record is of, though that record holds only what it missed.
        val preview = buildPlanBatchAddStockPreviewItems(batch.entries, listOf(projection(spiro)), plan).single()
        assertEquals(half to 2, preview.doseInstruction to preview.medicationCount)
    }

    @Test
    fun stockAndThePlannedCurveChangeWithThePlan() {
        val now = dayBefore.atTime(12, 0)
        fun demand(medicine: Medicine) = ScheduledRunwayCalculator.enumerateUnfulfilledOccurrencesForMedicine(
            medicine, listOf(plan), emptyList(), now, changeDay, zone,
        ).map { it.scheduledFor to it.perDose }
        assertEquals(
            listOf(dayBefore.atTime(8, 0) to 1.0, dayBefore.atTime(20, 0) to 1.0, changeDay.atTime(22, 0) to 1.0),
            demand(spiro),
        )
        assertEquals("only from the change", listOf(changeDay.atTime(22, 0) to 1.0), demand(estradiol))

        val curve = buildEstradiolPkSimulationEntries(
            realEntries = emptyList(), activeGroups = listOf(plan), now = now, horizon = changeDay.plusDays(2).atStartOfDay(), zoneId = zone,
        )
        assertEquals(listOf(changeDay.atTime(22, 0), changeDay.plusDays(1).atTime(22, 0)), curve.planned.map { it.scheduledFor })
        assertTrue(plan.timeline.asksForAny { it.category == MedicationCategory.ESTRADIOL })
    }

    /** Dropped by the change, a hormone is still asked for by the doses before it. */
    @Test
    fun aHormoneTheChangeDropsIsStillAskedForUntilThen() {
        val dropped = plan.copy(
            medications = plan.medications.take(1),
            earlierRevisions = listOf(plan.earlierRevisions.single().copy(medications = plan.medications)),
        )
        assertTrue(dropped.timeline.asksForAny { it.category == MedicationCategory.ESTRADIOL })
        assertEquals(
            listOf(dayBefore.atTime(20, 0)),
            buildEstradiolPkSimulationEntries(
                realEntries = emptyList(), activeGroups = listOf(dropped), now = dayBefore.atTime(12, 0),
                horizon = changeDay.plusDays(3).atStartOfDay(), zoneId = zone,
            ).planned.map { it.scheduledFor },
        )
    }

    @Test
    fun homesCardKeepsTheLastAndTheOverdueDoseOfBeforeTheChange() {
        val taken = halvesAt(dayBefore.atTime(8, 0))
        fun card(now: LocalDateTime, entries: List<MedicationLogEntry>) =
            buildMainAntiandrogenCards(listOf(plan), entries, now, zone).single()

        val overdue = card(changeDay.atTime(1, 0), listOf(taken))
        assertEquals(taken.appliedAt, overdue.lastDoseAt)
        assertEquals(dayBefore.atTime(20, 0) to true, overdue.nextDoseAt to overdue.isNextDosePastDue)

        val next = card(changeDay.atTime(1, 0), listOf(taken, halvesAt(dayBefore.atTime(20, 0))))
        assertEquals(changeDay.atTime(22, 0) to false, next.nextDoseAt to next.isNextDosePastDue)
    }

    /**
     * A 22:00 dose taken at 23:45, then the next day's moves to 01:00. The dose was on time and
     * stays so, as its window is the one it had. Its reminders do stop at the 01:00 dose.
     */
    @Test
    fun aChangeKeepsAnEarlierDosesWindow_andEndsItsReminders() {
        val at = dayBefore.atTime(22, 0)
        val before = plan.copy(schedule = daily(LocalTime.of(22, 0)), earlierRevisions = emptyList())
        val moved = before.copy(
            schedule = daily(LocalTime.of(1, 0)),
            earlierRevisions = listOf(PlanRevision(before.schedule, before.medications, changeDay.atStartOfDay())),
        )
        val records = before.medications.map { medication ->
            testMedicationLogEntry(
                medicine = medication.medicine, doseInstruction = medication.doseInstruction, sourceGroupUuid = plan.uuid,
                scheduledFor = at, appliedAt = testInstant(at.plusMinutes(105)),
            )
        }
        for (each in listOf(before, moved)) assertTrue(testDoseStatus(each, at, records).isFulfilled)
        assertEquals(changeDay.atTime(22, 0), moved.timeline.nextDoseAt(at))

        val hourly = ReminderRepeats(count = 5, intervalMinutes = 60)
        fun rings(group: MedicationGroup) = group.reminderAlerts(at, emptyList(), hourly, null, zone).takeWhile { it.doseAt == at }.count()
        assertEquals(6, rings(before))
        assertEquals("22:00, 23:00 and 00:00", 3, rings(moved))
    }

    /** Archived before a pending change, or back to before it: nothing is due from the cutoff on. */
    @Test
    fun archivingEndsEveryRevision() {
        fun dosesFromTheDayBefore(cutoff: LocalDateTime) = plan.copy(archivedAt = testInstant(cutoff), archivedAtLocal = cutoff)
            .timeline.dosesFrom(dayBefore.atStartOfDay()).map { it.scheduledFor }.toList()

        assertEquals(listOf(dayBefore.atTime(8, 0)), dosesFromTheDayBefore(dayBefore.atTime(12, 0)))
        assertEquals(emptyList<LocalDateTime>(), dosesFromTheDayBefore(dayBefore.atStartOfDay()))
        assertEquals(
            "after the change",
            listOf(dayBefore.atTime(8, 0), dayBefore.atTime(20, 0), changeDay.atTime(22, 0)),
            dosesFromTheDayBefore(changeDay.plusDays(1).atStartOfDay()),
        )
    }

    /** The 20:00 slot is gone after the change. Its missed dose's reminder goes when 20:00 would have come again. */
    @Test
    fun aRetiredSlotsReminderGoesWithItsDay() {
        val evening = dayBefore.atTime(20, 0)
        val slot = checkNotNull(buildMedicationReminderBundle(evening, plan, emptyList())).slots.single()
        val missedIt = listOf(changeDay.atTime(19, 59), changeDay.atTime(20, 0), changeDay.plusDays(7).atTime(12, 0))
            .map { now -> plan.doseLifetimeEnded(slot, now) }
        assertEquals(listOf(false, true, true), missedIt)
    }

    /** Three tablets tonight, one from tomorrow: until tonight's is taken, Home and stock are about three. */
    @Test
    fun aPendingChangeIsntWhatTonightsDoseAsksFor() {
        val now = dayBefore.atTime(12, 0)
        val tonight = pending(tonight = listOf(tablets(3)), tomorrow = listOf(tablets(1)))
        fun card(entries: List<MedicationLogEntry>) = buildMainAntiandrogenCards(listOf(tonight), entries, now, zone).single()

        card(emptyList()).let { card -> assertEquals(dayBefore.atTime(20, 0) to 3, card.nextDoseAt to card.medication.count) }
        val taken = testMedicationLogEntry(
            medicine = spiro, doseInstruction = whole, sourceGroupUuid = plan.uuid, scheduledFor = dayBefore.atTime(20, 0),
            appliedAt = testInstant(now), count = 3,
        )
        card(listOf(taken)).let { card -> assertEquals(changeDay.atTime(20, 0) to 1, card.nextDoseAt to card.medication.count) }

        fun largest(at: LocalDateTime) = ScheduledRunwayCalculator.enumerateUnfulfilledOccurrencesForMedicine(
            medicine = spiro, activeGroups = listOf(tonight), logEntries = emptyList(), nowLocal = at, horizonEnd = at.toLocalDate().plusDays(30),
        ).maxOf { it.perDose }
        assertEquals(listOf(3.0, 1.0), listOf(largest(now), largest(changeDay.atTime(12, 0))))
    }

    /** Two taken last night, then the plan goes to one: the card's amount is tonight's, and its last dose stays last night's. */
    @Test
    fun homesCardShowsWhatTheNextDoseAsksFor() {
        val evening = daily(LocalTime.of(20, 0))
        val now = changeDay.atTime(12, 0)
        val reduced = plan.copy(
            schedule = evening, medications = listOf(tablets(1)), earlierRevisions = listOf(PlanRevision(evening, listOf(tablets(2)), now)),
        )
        val taken = testMedicationLogEntry(
            medicine = spiro, doseInstruction = whole, sourceGroupUuid = plan.uuid, scheduledFor = dayBefore.atTime(20, 0),
            appliedAt = testInstant(dayBefore.atTime(20, 0)), count = 2,
        )
        val card = buildMainAntiandrogenCards(listOf(reduced), listOf(taken), now, zone).single()
        assertEquals(1 to changeDay.atTime(20, 0), card.shownDose.count to card.nextDoseAt)
        assertEquals(2 to taken.appliedAt, card.lastDose?.count to card.lastDoseAt)
        // A dose logged by hand, with none ahead of it, is described itself.
        val byHand = taken.copy(uuid = UUID(8, 8), sourceGroupUuid = null, scheduledFor = null, appliedAt = testInstant(now.minusHours(1)), count = 3)
        val manual = buildMainAntiandrogenCards(listOf(reduced), listOf(taken, byHand), now, zone).single { it.isManualRow }
        assertEquals(3, manual.shownDose.count)
    }

    /** Dropped from tomorrow: its row stays for tonight's dose, and while that is overdue, then goes. */
    @Test
    fun homesCardOfADroppedMedicationGoesWithItsLastDose() {
        val dropped = pending(tonight = listOf(tablets(1)), tomorrow = listOf(plan.medications.last()))
        fun dueAt(now: LocalDateTime) = buildMainAntiandrogenCards(listOf(dropped), emptyList(), now, zone).map { it.nextDoseAt }

        assertEquals(listOf(dayBefore.atTime(20, 0)), dueAt(dayBefore.atTime(12, 0)))
        assertEquals("overdue", listOf(dayBefore.atTime(20, 0)), dueAt(changeDay.atTime(1, 0)))
        assertEquals("missed", emptyList<LocalDateTime>(), dueAt(changeDay.atTime(12, 0)))

        // Taken already, its row still shows that, until the change.
        val taken = testMedicationLogEntry(
            medicine = spiro, doseInstruction = whole, sourceGroupUuid = plan.uuid, scheduledFor = dayBefore.atTime(20, 0),
            appliedAt = testInstant(dayBefore.atTime(20, 0)),
        )
        fun rowsAt(now: LocalDateTime) =
            buildMainAntiandrogenCards(listOf(dropped), listOf(taken), now, zone).map { it.lastDoseAt to it.nextDoseAt }
        assertEquals(listOf(taken.appliedAt to null), rowsAt(dayBefore.atTime(21, 0)))
        assertEquals(emptyList<Any>(), rowsAt(changeDay.atTime(1, 0)))
    }

    /** A weekly tablet, halved after Monday's: the card still has Monday's on Thursday, and after a month without one. */
    @Test
    fun homesCardKeepsALastDoseFromLongBeforeTheChange() {
        val monday = LocalDate.of(2026, 11, 9)
        val weekly = daily(LocalTime.of(20, 0)).copy(
            type = MedicationGroupScheduleType.WEEKLY, weeklyDaysOfWeek = setOf(java.time.DayOfWeek.MONDAY),
        )
        val halved = plan.copy(
            schedule = weekly,
            medications = listOf(tablets(1).copy(doseInstruction = half)),
            earlierRevisions = listOf(PlanRevision(weekly, listOf(tablets(1)), monday.atTime(21, 0))),
        )
        val taken = testMedicationLogEntry(
            medicine = spiro, doseInstruction = whole, sourceGroupUuid = plan.uuid, scheduledFor = monday.atTime(20, 0),
            appliedAt = testInstant(monday.atTime(20, 0)),
        )
        for (days in listOf(2L, 3L, 30L)) {
            val cards = buildMainAntiandrogenCards(listOf(halved), listOf(taken), monday.plusDays(days).atStartOfDay(), zone)
            assertEquals("$days days on", listOf(taken.appliedAt), cards.map { it.lastDoseAt })
        }
    }

    /** Added from tomorrow: its row is there with the dose it starts with. */
    @Test
    fun homesCardShowsAMedicationAPendingChangeAdds() {
        val added = pending(tonight = listOf(plan.medications.last()), tomorrow = listOf(tablets(1)))
        val card = buildMainAntiandrogenCards(listOf(added), emptyList(), dayBefore.atTime(12, 0), zone).single()
        assertEquals(changeDay.atTime(20, 0) to null, card.nextDoseAt to card.lastDoseAt)
    }

    private fun tablets(count: Int) = testMedicationGroupMedication(medicine = spiro, doseInstruction = whole, count = count)

    /** At 20:00, [tonight] the day before the change and [tomorrow] from then on. */
    private fun pending(tonight: List<MedicationGroupMedication>, tomorrow: List<MedicationGroupMedication>) = plan.copy(
        schedule = daily(LocalTime.of(20, 0)),
        medications = tomorrow,
        earlierRevisions = listOf(PlanRevision(daily(LocalTime.of(20, 0)), tonight, changeDay.atStartOfDay())),
    )

    private fun daily(vararg times: LocalTime) = MedicationGroupSchedule(
        type = MedicationGroupScheduleType.DAILY,
        interval = 1,
        since = LocalDate.of(2026, 11, 1),
        weeklyDaysOfWeek = emptySet(),
        times = times.toList(),
    )

    private fun halvesAt(at: LocalDateTime, count: Int = 2) = testMedicationLogEntry(
        medicine = spiro, doseInstruction = half, sourceGroupUuid = plan.uuid, scheduledFor = at, appliedAt = testInstant(at),
        count = count,
        scheduleTimeUuid = plan.earlierRevisions.single().schedule.timeSlots.single { it.time == at.toLocalTime() }.uuid,
    )

    private fun projection(medicine: Medicine) = MedicineStockProjection(
        medicine = medicine,
        state = MedicineStockState.HEALTHY,
        runway = RunwayProjection.BeyondHorizon,
        dosesPerDayMagnitude = 1.0,
        totalStockUnits = 100.0,
        intervalDays = 1,
        maxPerAdministration = 1.0,
    )
}
