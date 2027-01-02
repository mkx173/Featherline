package com.mkx.hrttracker.ui.plan

import com.mkx.hrttracker.data.repository.MedicationGroupMedicationInput
import com.mkx.hrttracker.data.repository.MedicationGroupScheduleInput
import com.mkx.hrttracker.data.repository.MedicationGroupScheduleTimeInput
import com.mkx.hrttracker.data.repository.changedBy
import androidx.lifecycle.viewModelScope
import com.mkx.hrttracker.data.repository.MedicationGroupRepository
import com.mkx.hrttracker.data.repository.MedicationLogEntryInput
import com.mkx.hrttracker.data.repository.MedicationLogRepository
import com.mkx.hrttracker.data.repository.MedicineStockRepository
import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationGroupColorKey
import com.mkx.hrttracker.model.medication.MedicationGroupMedication
import com.mkx.hrttracker.model.medication.MedicationGroupSchedule
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleTime
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleType
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.testInstant
import com.mkx.hrttracker.model.medication.testMedicationGroupMedication
import com.mkx.hrttracker.model.medication.testMedicationLogEntry
import com.mkx.hrttracker.model.medication.testMedicine
import com.mkx.hrttracker.model.settings.SettingsState
import com.mkx.hrttracker.reminder.MedicationReminderScheduler
import com.mkx.hrttracker.reminder.PostLogStockWarning
import com.mkx.hrttracker.util.FakeAppTimeSource
import com.mkx.hrttracker.model.medication.PlanRevision
import com.mkx.hrttracker.util.MedicationDayBoundary
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlanBatchAddViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun selectGroup_resetsRangeToSelectedGroupDefault() = runTest {
        val firstGroup = medicationGroup(
            uuid = UUID.fromString("09b7f93e-0196-47f5-bb55-3581ee5d0ee7"),
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 10),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(9, 0)),
            ),
            medications = listOf(testMedicationGroupMedication(medicine = estradiolMedicine())),
        )
        val secondGroup = medicationGroup(
            uuid = UUID.fromString("99857191-b93d-4920-a06e-9dc44127e93a"),
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 20),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(21, 0)),
            ),
            medications = listOf(testMedicationGroupMedication(medicine = estradiolMedicine())),
        )
        val viewModel = planBatchAddViewModel(groups = listOf(firstGroup, secondGroup))
        advanceUntilIdle()

        viewModel.selectGroup(firstGroup.uuid)
        advanceUntilIdle()
        viewModel.updateStartDate(LocalDate.of(2026, 4, 1))
        viewModel.updateEndDate(LocalDate.of(2026, 4, 2))
        advanceUntilIdle()

        viewModel.selectGroup(secondGroup.uuid)
        advanceUntilIdle()

        assertEquals(secondGroup.uuid, viewModel.uiState.value.selectedGroupUuid)
        assertEquals(secondGroup.schedule.since, viewModel.uiState.value.startDate)
        assertEquals(viewModel.uiState.value.today, viewModel.uiState.value.endDate)
        assertEquals(false, viewModel.uiState.value.selectedGroupStartsInFuture)
    }

    @Test
    fun selectGroup_flagsGroupThatStartsInFuture() = runTest {
        val futureGroup = medicationGroup(
            uuid = UUID.fromString("a1b2c3d4-0000-4000-8000-000000000099"),
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 5, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(9, 0)),
            ),
            medications = listOf(testMedicationGroupMedication(medicine = estradiolMedicine())),
        )
        val viewModel = planBatchAddViewModel(
            groups = listOf(futureGroup),
            now = LocalDateTime.of(2026, 4, 25, 12, 0),
        )
        advanceUntilIdle()

        viewModel.selectGroup(futureGroup.uuid)
        advanceUntilIdle()

        // A not-yet-started plan is flagged so the UI shows the prompt instead of
        // an inverted range, and nothing can be confirmed for it.
        assertEquals(true, viewModel.uiState.value.selectedGroupStartsInFuture)
        assertEquals(0, viewModel.uiState.value.entryCount)
        assertEquals(false, viewModel.uiState.value.canConfirm)
    }

    @Test
    fun futureGroup_resolvesToTodayRangeOnceStartDateArrives() = runTest {
        val futureGroup = medicationGroup(
            uuid = UUID.fromString("a1b2c3d4-0000-4000-8000-000000000099"),
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 5, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(9, 0)),
            ),
            medications = listOf(testMedicationGroupMedication(medicine = estradiolMedicine())),
        )
        val timeSource = FakeAppTimeSource(initialMinute = LocalDateTime.of(2026, 4, 25, 12, 0))
        val viewModel =
            planBatchAddViewModel(groups = listOf(futureGroup), appTimeSource = timeSource)
        advanceUntilIdle()

        viewModel.selectGroup(futureGroup.uuid)
        advanceUntilIdle()

        // The clock rolls forward to the plan's start date while the screen stays open.
        timeSource.setCurrentMinute(LocalDateTime.of(2026, 5, 1, 12, 0))
        advanceUntilIdle()

        // Once the start date arrives the guard clears and the default range
        // resolves to today..today, not the stale `since..(old today)` inverted
        // range frozen when the future group was first selected.
        assertEquals(false, viewModel.uiState.value.selectedGroupStartsInFuture)
        assertEquals(LocalDate.of(2026, 5, 1), viewModel.uiState.value.startDate)
        assertEquals(LocalDate.of(2026, 5, 1), viewModel.uiState.value.endDate)
    }

    @Test
    fun selectedGroup_freezesDefaultEndDateAcrossRollover() = runTest {
        val group = medicationGroup(
            uuid = UUID.fromString("09b7f93e-0196-47f5-bb55-3581ee5d0ee7"),
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 10),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(9, 0)),
            ),
            medications = listOf(testMedicationGroupMedication(medicine = estradiolMedicine())),
        )
        val timeSource = FakeAppTimeSource(initialMinute = LocalDateTime.of(2026, 4, 25, 12, 0))
        val viewModel = planBatchAddViewModel(groups = listOf(group), appTimeSource = timeSource)
        advanceUntilIdle()

        viewModel.selectGroup(group.uuid)
        advanceUntilIdle()

        timeSource.setCurrentMinute(LocalDateTime.of(2026, 4, 26, 12, 0))
        advanceUntilIdle()

        // A selected group's default range is frozen at selection time, so a
        // date rollover advances `today` but must not drag the end date with it.
        assertEquals(LocalDate.of(2026, 4, 26), viewModel.uiState.value.today)
        assertEquals(LocalDate.of(2026, 4, 25), viewModel.uiState.value.endDate)
    }

    @Test
    fun noGroupSelected_tracksLiveDateAcrossRollover() = runTest {
        val group = medicationGroup(
            uuid = UUID.fromString("09b7f93e-0196-47f5-bb55-3581ee5d0ee7"),
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 10),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(9, 0)),
            ),
            medications = listOf(testMedicationGroupMedication(medicine = estradiolMedicine())),
        )
        val timeSource = FakeAppTimeSource(initialMinute = LocalDateTime.of(2026, 4, 25, 12, 0))
        val viewModel = planBatchAddViewModel(groups = listOf(group), appTimeSource = timeSource)
        advanceUntilIdle()

        // Select then deselect so any frozen range is cleared back to "no group".
        viewModel.selectGroup(group.uuid)
        advanceUntilIdle()
        viewModel.selectGroup(group.uuid)
        advanceUntilIdle()

        timeSource.setCurrentMinute(LocalDateTime.of(2026, 4, 26, 12, 0))
        advanceUntilIdle()

        // With no group selected the default range tracks the live date.
        assertNull(viewModel.uiState.value.selectedGroupUuid)
        assertEquals(LocalDate.of(2026, 4, 26), viewModel.uiState.value.endDate)
    }

    @Test
    fun selectedNightOwlPlan_usesItsOwnTodayBeforeFour() = runTest {
        val nightOwl = medicationGroup(
            uuid = UUID.fromString("b7d1f0a2-6c3e-4f59-9a1d-2e8c4b6f0a13"),
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 10, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(1, 0)),
                dayBoundary = MedicationDayBoundary.FourAm,
            ),
            medications = listOf(testMedicationGroupMedication(medicine = estradiolMedicine())),
        )
        val startsTonight = medicationGroup(
            uuid = UUID.fromString("c2e4a6b8-1d3f-4a5c-8e7b-9f0a1b2c3d4e"),
            schedule = nightOwl.schedule.copy(since = LocalDate.of(2026, 10, 29)),
            medications = nightOwl.medications,
        )
        val viewModel = planBatchAddViewModel(
            groups = listOf(nightOwl, startsTonight),
            now = LocalDateTime.of(2026, 10, 29, 1, 30),
        )
        advanceUntilIdle()

        // With no plan selected, today is the calendar date.
        assertEquals(LocalDate.of(2026, 10, 29), viewModel.uiState.value.today)

        viewModel.selectGroup(nightOwl.uuid)
        advanceUntilIdle()

        // Before 04:00 the night-owl plan is still on the evening of Oct 28, and so is
        // its default range; tonight's 01:00 dose is that evening's last.
        assertEquals(LocalDate.of(2026, 10, 28), viewModel.uiState.value.today)
        assertEquals(LocalDate.of(2026, 10, 1), viewModel.uiState.value.startDate)
        assertEquals(LocalDate.of(2026, 10, 28), viewModel.uiState.value.endDate)
        assertEquals(28, viewModel.uiState.value.entryCount)
        assertEquals(
            LocalDateTime.of(2026, 10, 29, 1, 0),
            viewModel.uiState.value.entriesToAdd.last().scheduledFor,
        )

        // A plan starting on the calendar's today hasn't started on its own day yet.
        viewModel.selectGroup(startsTonight.uuid)
        advanceUntilIdle()
        assertEquals(true, viewModel.uiState.value.selectedGroupStartsInFuture)
    }

    /** Night owl turned on at 01:00: the day that ended at midnight has begun, with its 00:30 dose, though the night owl's is still yesterday. */
    @Test
    fun aPlanSwitchedBeforeFourKeepsTheDayItHadBegun() = runTest {
        val today = LocalDate.of(2026, 10, 29)
        fun switched(since: LocalDate) = medicationGroup(
            uuid = UUID.nameUUIDFromBytes("$since".toByteArray()),
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY, interval = 1, since = since, weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(0, 30), LocalTime.of(22, 0)), dayBoundary = MedicationDayBoundary.FourAm,
            ),
            medications = listOf(testMedicationGroupMedication(medicine = estradiolMedicine())),
        ).let { plan ->
            val before = plan.schedule.copy(dayBoundary = MedicationDayBoundary.Midnight)
            plan.copy(earlierRevisions = listOf(PlanRevision(before, plan.medications, until = today.atTime(1, 0))))
        }
        for ((since, doses) in listOf(today to 1, today.minusDays(2) to 5)) for (clock in listOf(LocalTime.of(1, 30), LocalTime.of(5, 0))) {
            val plan = switched(since)
            val viewModel = planBatchAddViewModel(groups = listOf(plan), now = today.atTime(clock))
            advanceUntilIdle()
            viewModel.selectGroup(plan.uuid)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals("$since $clock", false, state.selectedGroupStartsInFuture)
            assertEquals("$since $clock", listOf(today, since, today), listOf(state.today, state.startDate, state.endDate))
            assertEquals("$since $clock", doses, state.entryCount)
            assertEquals("$since $clock", today.atTime(0, 30), state.entriesToAdd.last().scheduledFor)
        }
    }

    /** Switched at 01:00 on its first day, 00:30 logged: that day's 03:00 is of the night before, a day before the plan's start. */
    @Test
    fun aPlanSwitchedOnItsFirstNightOffersThatNightsDose() = runTest {
        val today = LocalDate.of(2026, 10, 29)
        for (times in listOf(listOf(LocalTime.of(0, 30), LocalTime.of(3, 0)), listOf(LocalTime.of(0, 30), LocalTime.of(3, 0), LocalTime.of(22, 0)))) {
            val before = medicationGroup(
                uuid = UUID.fromString("c2e4a6b8-1d3f-4a5c-8e7b-9f0a1b2c3d4f"),
                schedule = MedicationGroupSchedule(
                    type = MedicationGroupScheduleType.DAILY, interval = 1, since = today, weeklyDaysOfWeek = emptySet(), times = times,
                ),
                medications = listOf(testMedicationGroupMedication(medicine = estradiolMedicine())),
            )
            val medication = before.medications.single()
            val plan = before.changedBy(
                MedicationGroupScheduleInput(
                    MedicationGroupScheduleType.DAILY, 1, today, emptySet(), times,
                    before.schedule.timeSlots.map { slot -> MedicationGroupScheduleTimeInput(slot.uuid, slot.time) }, dayBoundary = MedicationDayBoundary.FourAm,
                ),
                listOf(
                    MedicationGroupMedicationInput(
                        medication.uuid, medication.medicineUuid, medication.applicationType, medication.doseInstruction, medication.count,
                    ),
                ),
                listOf(today.atTime(0, 30)), today.atTime(1, 0),
            )
            val logged = testMedicationLogEntry(
                medicine = medication.medicine, applicationType = medication.applicationType, doseInstruction = medication.doseInstruction,
                sourceGroupUuid = plan.uuid, scheduleTimeUuid = before.schedule.timeSlots.first().uuid, scheduledFor = today.atTime(0, 30), appliedAt = testInstant(today.atTime(0, 30)),
            )
            val now = today.atTime(6, 0)
            val viewModel = planBatchAddViewModel(groups = listOf(plan), entries = listOf(logged), now = now)
            advanceUntilIdle()
            viewModel.selectGroup(plan.uuid)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals("$times", listOf(today.minusDays(1), today), listOf(state.startDate, state.endDate))
            assertEquals("$times", listOf(today.atTime(3, 0) to plan.uuid), state.entriesToAdd.map { it.scheduledFor to it.sourceGroupUuid })
            // A range from before the plan had any day has what the same plan would have had then, as ever.
            val earlier = buildPlanBatchAddEntryPlan(plan, listOf(logged), startDate = today.minusDays(2), endDate = today, now = now)
            assertEquals("$times", 2 * times.size + 1, earlier.entries.size)
            assertEquals("$times", 2 * times.size, earlier.entries.count { it.sourceGroupUuid == null })
        }
    }

    @Test
    fun switchingTheSelectedPlanBeforeFour_followsEachPlansOwnToday() = runTest {
        val nightOwl = medicationGroup(
            uuid = UUID.fromString("e1f3a5c7-9b2d-4f6e-8a0c-2b4d6f8a0c1e"),
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 10, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(1, 0), LocalTime.of(22, 0)),
                dayBoundary = MedicationDayBoundary.FourAm,
            ),
            medications = listOf(testMedicationGroupMedication(medicine = estradiolMedicine())),
        )
        val midnight = medicationGroup(
            uuid = UUID.fromString("f2a4b6c8-0d1e-4a3b-9c5d-7e9f1a3b5c7d"),
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 10, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(9, 0)),
            ),
            medications = listOf(testMedicationGroupMedication(medicine = estradiolMedicine())),
        )
        val tonight = LocalDateTime.of(2026, 10, 29, 1, 0)
        val loggedTonight = testMedicationLogEntry(
            medicine = estradiolMedicine(),
            sourceGroupUuid = nightOwl.uuid,
            scheduleTimeUuid = nightOwl.schedule.timeSlots.first { slot -> slot.time == tonight.toLocalTime() }.uuid,
            appliedAt = testInstant(tonight),
            scheduledFor = tonight,
        )
        val timeSource = FakeAppTimeSource(initialMinute = LocalDateTime.of(2026, 10, 29, 1, 30))
        val viewModel = planBatchAddViewModel(
            groups = listOf(nightOwl, midnight),
            appTimeSource = timeSource,
            entries = listOf(loggedTonight),
        )
        advanceUntilIdle()

        // The night-owl plan is still on the evening of Oct 28: its 28 evenings and 28 dawns,
        // less tonight's 01:00, which is already logged.
        viewModel.selectGroup(nightOwl.uuid)
        advanceUntilIdle()
        assertEquals(LocalDate.of(2026, 10, 28), viewModel.uiState.value.today)
        assertEquals(LocalDate.of(2026, 10, 1), viewModel.uiState.value.startDate)
        assertEquals(LocalDate.of(2026, 10, 28), viewModel.uiState.value.endDate)
        assertEquals(55, viewModel.uiState.value.entryCount)
        assertEquals(1, viewModel.uiState.value.skippedEntryCount)

        // The midnight plan is already on Oct 29.
        viewModel.selectGroup(midnight.uuid)
        advanceUntilIdle()
        assertEquals(LocalDate.of(2026, 10, 29), viewModel.uiState.value.today)
        assertEquals(LocalDate.of(2026, 10, 1), viewModel.uiState.value.startDate)
        assertEquals(LocalDate.of(2026, 10, 29), viewModel.uiState.value.endDate)
        assertEquals(28, viewModel.uiState.value.entryCount)

        // A range chosen for one plan doesn't carry over to the other.
        viewModel.updateStartDate(LocalDate.of(2026, 10, 10))
        advanceUntilIdle()
        viewModel.selectGroup(nightOwl.uuid)
        advanceUntilIdle()
        assertEquals(LocalDate.of(2026, 10, 1), viewModel.uiState.value.startDate)
        assertEquals(LocalDate.of(2026, 10, 28), viewModel.uiState.value.endDate)

        // At 04:00 the picker can reach Oct 29, but the chosen range stays.
        timeSource.setCurrentMinute(LocalDateTime.of(2026, 10, 29, 4, 0))
        advanceUntilIdle()
        assertEquals(LocalDate.of(2026, 10, 29), viewModel.uiState.value.today)
        assertEquals(LocalDate.of(2026, 10, 28), viewModel.uiState.value.endDate)
        assertEquals(55, viewModel.uiState.value.entryCount)
    }

    @Test
    fun buildPlanBatchAddEntries_checksThePlanStartWithThePlansOwnEnding() {
        val groupUuid = UUID.fromString("d4f6b8a0-2e4c-4b6d-9f1a-3c5e7a9b1d2f")
        val midnightPlan = medicationGroup(
            uuid = groupUuid,
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 10, 28),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(1, 0)),
            ),
            medications = listOf(testMedicationGroupMedication(medicine = estradiolMedicine())),
        )

        // A midnight plan's 01:00 on its start date is the plan's own dose.
        val midnightEntries = buildPlanBatchAddEntries(
            group = midnightPlan,
            startDate = LocalDate.of(2026, 10, 27),
            endDate = LocalDate.of(2026, 10, 28),
            now = LocalDateTime.of(2026, 10, 30, 12, 0),
            zoneId = ZoneId.of("UTC"),
        )
        assertEquals(listOf(null, groupUuid), midnightEntries.map { entry -> entry.sourceGroupUuid })
        assertEquals(
            listOf(null, LocalDateTime.of(2026, 10, 28, 1, 0)),
            midnightEntries.map { entry -> entry.scheduledFor },
        )

        // On a night-owl plan the same 01:00 belongs to Oct 27, before the start, so it is
        // saved as a record not from a plan, on its calendar day.
        val nightOwlEntries = buildPlanBatchAddEntries(
            group = midnightPlan.copy(
                schedule = midnightPlan.schedule.copy(dayBoundary = MedicationDayBoundary.FourAm),
            ),
            startDate = LocalDate.of(2026, 10, 27),
            endDate = LocalDate.of(2026, 10, 28),
            now = LocalDateTime.of(2026, 10, 30, 12, 0),
            zoneId = ZoneId.of("UTC"),
        )
        assertEquals(listOf(null, groupUuid), nightOwlEntries.map { entry -> entry.sourceGroupUuid })
        assertEquals(
            listOf(Instant.parse("2026-10-28T01:00:00Z"), Instant.parse("2026-10-29T01:00:00Z")),
            nightOwlEntries.map { entry -> entry.appliedAt },
        )
        assertEquals(
            listOf(null, LocalDateTime.of(2026, 10, 29, 1, 0)),
            nightOwlEntries.map { entry -> entry.scheduledFor },
        )
    }

    @Test
    fun buildPlanBatchAddEntries_adds_beforePlanStartAsManual_and_afterPlanStartAsScheduled() {
        val groupUuid = UUID.fromString("3b877888-5d32-4b3a-86ab-422b9d29d5f1")
        val group = medicationGroup(
            uuid = groupUuid,
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 10),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(9, 0)),
            ),
            medications = listOf(
                testMedicationGroupMedication(
                    medicine = estradiolMedicine(),
                    count = 2
                )
            ),
        )

        val entries = buildPlanBatchAddEntries(
            group = group,
            startDate = LocalDate.of(2026, 4, 9),
            endDate = LocalDate.of(2026, 4, 10),
            zoneId = ZoneId.of("UTC"),
        )

        assertEquals(2, entries.size)
        assertNull(entries[0].sourceGroupUuid)
        assertNull(entries[0].scheduledFor)
        assertEquals(2, entries[0].count)
        assertEquals(Instant.parse("2026-04-09T09:00:00Z"), entries[0].appliedAt)
        assertEquals(groupUuid, entries[1].sourceGroupUuid)
        assertEquals(LocalDateTime.of(2026, 4, 10, 9, 0), entries[1].scheduledFor)
    }

    // Off the plan, a patch still comes off by its plan item's wear time.
    @Test
    fun buildPlanBatchAddEntries_beforePlanStart_keepsThePlansWearTime() {
        val putOn = testMedicationGroupMedication(
            medicine = testMedicine(
                key = MedicationKey.ESTRADIOL_PATCH,
                preparation = MedicinePreparation.Patch(
                    MedicinePreparation.PatchSpecification.ReleaseRateMcgPerDay(100.0),
                ),
            ),
            applicationType = MedicationApplicationType.PATCH_ON,
            doseInstruction = DoseInstruction.WholeUnit,
        ).copy(patchWearHours = 24.0)
        val takeOff = testMedicationGroupMedication(
            medicine = null,
            applicationType = MedicationApplicationType.PATCH_OFF,
            doseInstruction = DoseInstruction.Noop,
        )
        fun preStart(group: MedicationGroup) = buildPlanBatchAddEntries(
            group = group,
            startDate = LocalDate.of(2026, 4, 8),
            endDate = LocalDate.of(2026, 4, 8),
            zoneId = ZoneId.of("UTC"),
        )

        val timed = preStart(preStartBatchAddGroup(medications = listOf(putOn))).single()
        assertEquals(24.0, timed.patchWearHours)

        val withRemoval = preStart(preStartBatchAddGroup(medications = listOf(putOn, takeOff)))
        assertEquals(
            listOf(MedicationApplicationType.PATCH_ON to 24.0, MedicationApplicationType.PATCH_OFF to null),
            withRemoval.map { it.applicationType to it.patchWearHours },
        )
    }

    // F9: pre-start occurrences aren't matched against manual rows, so a rerun before the
    // plan's start adds them again: the accepted duplicate.
    @Test
    fun buildPlanBatchAddEntryPlan_rerunBeforePlanStart_addsTheManualRowsAgain() {
        val saved = savedRows(preStartRun())

        val secondRun = preStartRun(existingEntries = saved)

        assertEquals(4, secondRun.entries.size)
        assertEquals(0, secondRun.skippedEntryCount)
    }

    // A plan slot that already has a record is still skipped, so a rerun from the start adds nothing.
    @Test
    fun buildPlanBatchAddEntryPlan_rerunFromPlanStart_addsNothingNew() {
        val group = preStartBatchAddGroup()
        val firstRun = buildPlanBatchAddEntryPlan(
            group = group,
            startDate = LocalDate.of(2026, 4, 10),
            endDate = LocalDate.of(2026, 4, 11),
            now = LocalDateTime.of(2026, 4, 11, 12, 0),
            zoneId = ZoneId.of("UTC"),
        )
        assertEquals(4, firstRun.entries.size)

        val secondRun = buildPlanBatchAddEntryPlan(
            group = group,
            existingEntries = savedRows(firstRun),
            startDate = LocalDate.of(2026, 4, 10),
            endDate = LocalDate.of(2026, 4, 11),
            now = LocalDateTime.of(2026, 4, 11, 12, 0),
            zoneId = ZoneId.of("UTC"),
        )

        assertEquals(0, secondRun.entries.size)
        assertEquals(4, secondRun.skippedEntryCount)
    }

    private fun preStartRun(existingEntries: List<MedicationLogEntry> = emptyList()) =
        buildPlanBatchAddEntryPlan(
            group = preStartBatchAddGroup(),
            existingEntries = existingEntries,
            startDate = LocalDate.of(2026, 4, 8),
            endDate = LocalDate.of(2026, 4, 9),
            zoneId = ZoneId.of("UTC"),
        )

    // What a run saved, as the next run reads it back.
    private fun savedRows(run: PlanBatchAddEntryPlan): List<MedicationLogEntry> {
        val medicinesByUuid = listOf(estradiolMedicine(), spironolactoneMedicine()).associateBy { it.uuid }
        return run.entries.map { input ->
            testMedicationLogEntry(
                medicine = medicinesByUuid.getValue(input.medicineUuid!!),
                applicationType = input.applicationType,
                doseInstruction = input.doseInstruction,
                sourceGroupUuid = input.sourceGroupUuid,
                scheduleTimeUuid = input.scheduleTimeUuid,
                appliedAt = input.appliedAt,
                appliedAtTimeZoneId = input.appliedAtTimeZoneId,
                scheduledFor = input.scheduledFor,
                count = input.count,
            )
        }
    }

    @Test
    fun buildPlanBatchAddEntries_savesASpringForwardGapTimeAtItsShiftedTime() {
        // 02:30 on Mar 8 does not exist in New York: it's saved at 03:30 EDT.
        val entries = buildPlanBatchAddEntries(
            group = preStartBatchAddGroup(since = LocalDate.of(2026, 3, 9), time = LocalTime.of(2, 30)),
            startDate = LocalDate.of(2026, 3, 8),
            endDate = LocalDate.of(2026, 3, 8),
            now = LocalDateTime.of(2026, 3, 9, 12, 0),
            zoneId = ZoneId.of("America/New_York"),
        )

        assertEquals(
            listOf(Instant.parse("2026-03-08T07:30:00Z"), Instant.parse("2026-03-08T07:30:00Z")),
            entries.map(MedicationLogEntryInput::appliedAt),
        )
    }

    @Test
    fun buildPlanBatchAddEntries_addsADoseOnceItsRealTimeHasCome_aroundAClockChange() {
        fun addedOn(day: LocalDate, time: LocalTime, now: LocalTime, clockNow: String) = buildPlanBatchAddEntries(
            group = preStartBatchAddGroup(since = day.minusDays(7), time = time),
            startDate = day,
            endDate = day,
            now = day.atTime(now),
            zoneId = ZoneId.of("America/New_York"),
            clockNow = Instant.parse(clockNow),
        ).isNotEmpty()

        // 02:30 is skipped and comes at 03:30 EDT.
        val spring = LocalDate.of(2027, 3, 14)
        assertFalse(addedOn(spring, LocalTime.of(2, 30), LocalTime.of(3, 10), "2027-03-14T07:10:00Z"))
        assertTrue(addedOn(spring, LocalTime.of(2, 30), LocalTime.of(3, 30), "2027-03-14T07:30:00Z"))
        // 01:30 is on the first pass (EDT): ahead at the first 01:10, past at the second.
        val fall = LocalDate.of(2027, 11, 7)
        assertFalse(addedOn(fall, LocalTime.of(1, 30), LocalTime.of(1, 10), "2027-11-07T05:10:00Z"))
        assertTrue(addedOn(fall, LocalTime.of(1, 30), LocalTime.of(1, 10), "2027-11-07T06:10:00Z"))
    }

    @Test
    fun buildPlanBatchAddEntryPlan_fromPlanStart_aManualRowAtTheSlotDoesNotSkipThePlanRow() {
        val manualRow = testMedicationLogEntry(
            medicine = estradiolMedicine(),
            sourceGroupUuid = null,
            appliedAt = Instant.parse("2026-04-10T09:00:00Z"),
            appliedAtTimeZoneId = "UTC",
        )
        val group = preStartBatchAddGroup()

        val plan = buildPlanBatchAddEntryPlan(
            group = group,
            existingEntries = listOf(manualRow),
            startDate = LocalDate.of(2026, 4, 10),
            endDate = LocalDate.of(2026, 4, 10),
            zoneId = ZoneId.of("UTC"),
        )

        assertEquals(0, plan.skippedEntryCount)
        assertEquals(listOf(group.uuid, group.uuid), plan.entries.map { entry -> entry.sourceGroupUuid })
    }

    @Test
    fun buildPlanBatchAddEntries_iteratesMedicationDaysAtFourAm() {
        val group = medicationGroup(
            uuid = UUID.fromString("8f0d5c3c-8f31-4a0a-9d4b-0d1b8f1c2a11"),
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 10, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(1, 0)),
                dayBoundary = MedicationDayBoundary.FourAm,
            ),
            medications = listOf(testMedicationGroupMedication(medicine = estradiolMedicine())),
        )

        val entries = buildPlanBatchAddEntries(
            group = group,
            startDate = LocalDate.of(2026, 10, 1),
            endDate = LocalDate.of(2026, 10, 31),
            now = LocalDateTime.of(2026, 11, 1, 6, 0),
            zoneId = ZoneId.of("UTC"),
        )

        assertEquals(31, entries.size)
        assertEquals(LocalDateTime.of(2026, 10, 2, 1, 0), entries.first().scheduledFor)
        assertEquals(LocalDateTime.of(2026, 11, 1, 1, 0), entries.last().scheduledFor)
    }

    @Test
    fun buildPlanBatchAddEntries_skipsSlotsBeforeCreationWhenScheduleHistoryDisabled() {
        val groupUuid = UUID.fromString("0f7391f1-3278-4e44-83a9-613de4b49bc3")
        val savedAt = LocalDateTime.of(2026, 4, 10, 10, 0)
        val group = medicationGroup(
            uuid = groupUuid,
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 10),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(9, 0), LocalTime.of(11, 0)),
                timeSlots = listOf(
                    MedicationGroupScheduleTime(
                        uuid = UUID.randomUUID(),
                        time = LocalTime.of(9, 0),
                        effectiveFrom = savedAt,
                    ),
                    MedicationGroupScheduleTime(
                        uuid = UUID.randomUUID(),
                        time = LocalTime.of(11, 0),
                        effectiveFrom = savedAt,
                    ),
                ),
            ),
            medications = listOf(testMedicationGroupMedication(medicine = estradiolMedicine())),
        ).copy(
            createdAt = Instant.parse("2026-04-10T10:00:00Z"),
            updatedAt = Instant.parse("2026-04-10T10:00:00Z"),
            includePastScheduledSlots = false,
        )

        val entries = buildPlanBatchAddEntries(
            group = group,
            startDate = LocalDate.of(2026, 4, 10),
            endDate = LocalDate.of(2026, 4, 10),
            zoneId = ZoneId.of("UTC"),
        )

        assertEquals(1, entries.size)
        assertEquals(groupUuid, entries.single().sourceGroupUuid)
        assertEquals(LocalDateTime.of(2026, 4, 10, 11, 0), entries.single().scheduledFor)
    }

    @Test
    fun buildPlanBatchAddEntries_extendsWeeklyIntervalBackwardForManualBackfill() {
        val groupUuid = UUID.fromString("c1930158-390a-4fa5-8cd7-76d3e5911a68")
        val group = medicationGroup(
            uuid = groupUuid,
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.WEEKLY,
                interval = 2,
                since = LocalDate.of(2026, 4, 15),
                weeklyDaysOfWeek = setOf(DayOfWeek.WEDNESDAY),
                times = listOf(LocalTime.of(10, 30)),
            ),
            medications = listOf(testMedicationGroupMedication(medicine = estradiolMedicine())),
        )

        val entries = buildPlanBatchAddEntries(
            group = group,
            startDate = LocalDate.of(2026, 4, 1),
            endDate = LocalDate.of(2026, 4, 15),
            zoneId = ZoneId.of("UTC"),
        )

        assertEquals(2, entries.size)
        assertNull(entries[0].sourceGroupUuid)
        assertEquals(Instant.parse("2026-04-01T10:30:00Z"), entries[0].appliedAt)
        assertEquals(groupUuid, entries[1].sourceGroupUuid)
        assertEquals(LocalDateTime.of(2026, 4, 15, 10, 30), entries[1].scheduledFor)
    }

    @Test
    fun buildPlanBatchAddEntries_appliesFloorDivisionAcrossBackfillWeekBoundary() {
        // Regression for the truncate-toward-zero bug: with since = Wed Apr 15
        // and selected day = Monday, the Mon two days before since (Apr 13)
        // would mis-match week 0 under integer division (-2 / 7 == 0), and
        // the Mon nine days before (Apr 6) would mis-match week -1
        // (-9 / 7 == -1) and be skipped. Floor division puts Apr 13 in
        // week -1 (skipped for interval=2) and Apr 6 in week -2 (matches),
        // preserving every-other-week parity straddling `since`.
        val groupUuid = UUID.fromString("4fe6dca6-7c4b-4be9-9b3f-83b7f50f0bd1")
        val group = medicationGroup(
            uuid = groupUuid,
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.WEEKLY,
                interval = 2,
                since = LocalDate.of(2026, 4, 15),
                weeklyDaysOfWeek = setOf(DayOfWeek.MONDAY),
                times = listOf(LocalTime.of(10, 30)),
            ),
            medications = listOf(testMedicationGroupMedication(medicine = estradiolMedicine())),
        )

        val entries = buildPlanBatchAddEntries(
            group = group,
            startDate = LocalDate.of(2026, 4, 1),
            endDate = LocalDate.of(2026, 4, 14),
            zoneId = ZoneId.of("UTC"),
        )

        assertEquals(1, entries.size)
        assertEquals(Instant.parse("2026-04-06T10:30:00Z"), entries.single().appliedAt)
    }

    @Test
    fun buildPlanBatchAddEntries_createsOneRecordPerMedicationForEachOccurrence() {
        val group = medicationGroup(
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 10),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(9, 0)),
            ),
            medications = listOf(
                testMedicationGroupMedication(medicine = estradiolMedicine(), count = 3),
                testMedicationGroupMedication(medicine = spironolactoneMedicine(), count = 1),
            ),
        )

        val entries = buildPlanBatchAddEntries(
            group = group,
            startDate = LocalDate.of(2026, 4, 10),
            endDate = LocalDate.of(2026, 4, 10),
            zoneId = ZoneId.of("UTC"),
        )

        assertEquals(2, entries.size)
        assertEquals(listOf(3, 1), entries.map { entry -> entry.count })
    }

    @Test
    fun buildPlanBatchAddEntries_addsOnlyWhatAPartlyLoggedSlotMisses() {
        val groupUuid = UUID.fromString("865b9574-199f-4bbb-a90b-07b2738bd1ee")
        val existingSlot = LocalDateTime.of(2026, 4, 10, 9, 0)
        val remainingSlot = LocalDateTime.of(2026, 4, 10, 21, 0)
        val group = medicationGroup(
            uuid = groupUuid,
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 10),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(existingSlot.toLocalTime(), remainingSlot.toLocalTime()),
            ),
            medications = listOf(
                testMedicationGroupMedication(medicine = estradiolMedicine(), count = 3),
                testMedicationGroupMedication(medicine = spironolactoneMedicine(), count = 1),
            ),
        )
        val existingEntry = testMedicationLogEntry(
            medicine = estradiolMedicine(),
            sourceGroupUuid = groupUuid,
            appliedAt = testInstant(existingSlot),
            scheduledFor = existingSlot,
        )

        val plan = buildPlanBatchAddEntryPlan(
            group = group,
            existingEntries = listOf(existingEntry),
            startDate = LocalDate.of(2026, 4, 10),
            endDate = LocalDate.of(2026, 4, 10),
            zoneId = ZoneId.of("UTC"),
        )

        // 09:00 has 1 of 3 estradiol and no spironolactone: 2 estradiol and 1 spironolactone left.
        assertEquals(
            listOf(existingSlot to 2, existingSlot to 1, remainingSlot to 3, remainingSlot to 1),
            plan.entries.map { entry -> entry.scheduledFor to entry.count },
        )
        assertEquals(0, plan.skippedEntryCount)
    }

    @Test
    fun buildPlanBatchAddEntries_skipsSlotsScheduledAfterNow() {
        val groupUuid = UUID.fromString("ee2bfd17-4873-43fb-92fd-d7f0c9cd25d2")
        val pastSlot = LocalDateTime.of(2026, 4, 10, 0, 15)
        val futureSlot = LocalDateTime.of(2026, 4, 10, 9, 0)
        val group = medicationGroup(
            uuid = groupUuid,
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 10),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(pastSlot.toLocalTime(), futureSlot.toLocalTime()),
            ),
            medications = listOf(testMedicationGroupMedication(medicine = estradiolMedicine())),
        )

        val entries = buildPlanBatchAddEntries(
            group = group,
            startDate = LocalDate.of(2026, 4, 10),
            endDate = LocalDate.of(2026, 4, 10),
            now = LocalDateTime.of(2026, 4, 10, 0, 30),
            zoneId = ZoneId.of("UTC"),
        )

        assertEquals(1, entries.size)
        assertEquals(pastSlot, entries.single().scheduledFor)
        assertEquals(groupUuid, entries.single().sourceGroupUuid)
    }

    @Test
    fun buildPlanBatchAddEntries_includesSlotScheduledExactlyNow() {
        val now = LocalDateTime.of(2026, 4, 10, 9, 0)
        val group = medicationGroup(
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = now.toLocalDate(),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(now.toLocalTime()),
            ),
            medications = listOf(testMedicationGroupMedication(medicine = estradiolMedicine())),
        )

        val entries = buildPlanBatchAddEntries(
            group = group,
            startDate = now.toLocalDate(),
            endDate = now.toLocalDate(),
            now = now,
            zoneId = ZoneId.of("UTC"),
        )

        assertEquals(1, entries.size)
        assertEquals(now, entries.single().scheduledFor)
    }

    @Test
    fun planBatchAddUiState_disablesConfirmWhenNoGroupIsSelected() {
        val group = medicationGroup(
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 10),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(9, 0)),
            ),
            medications = listOf(testMedicationGroupMedication(medicine = estradiolMedicine())),
        )
        val entry = buildPlanBatchAddEntries(
            group = group,
            startDate = LocalDate.of(2026, 4, 10),
            endDate = LocalDate.of(2026, 4, 10),
            zoneId = ZoneId.of("UTC"),
        ).single()

        assertEquals(
            false,
            PlanBatchAddUiState(
                selectedGroupUuid = null,
                entriesToAdd = listOf(entry),
            ).canConfirm
        )
        assertEquals(
            true,
            PlanBatchAddUiState(
                selectedGroupUuid = group.uuid,
                entriesToAdd = listOf(entry),
            ).canConfirm
        )
    }

    @Test
    fun saveSelectedRange_withDeductStockRetainsPostLogStockWarningUntilConsumed() = runTest {
        val medicine = estradiolMedicine().copy(
            stock = com.mkx.hrttracker.model.medication.MedicineStock(
                trackingEnabled = true,
                unitsRemaining = 1.0,
                unitsLastTotal = 1.0,
            )
        )
        val group = medicationGroup(
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 10),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(9, 0)),
            ),
            medications = listOf(testMedicationGroupMedication(medicine = medicine)),
        )
        val medicationGroupRepository = mockk<MedicationGroupRepository>()
        // A cold cache: the ViewModel starts loading, then the flows below fill it.
        every { medicationGroupRepository.getCachedGroups() } returns null
        val medicationLogRepository = mockk<MedicationLogRepository>()
        every { medicationLogRepository.getCachedEntries() } returns null
        val settingsRepository = mockk<SettingsRepository>()
        val medicineStockRepository = mockk<MedicineStockRepository>()

        every { medicationGroupRepository.observeGroups() } returns flowOf(listOf(group))
        every { medicationLogRepository.observeEntries() } returns flowOf(emptyList())
        every { settingsRepository.settingsState } returns MutableStateFlow(
            SettingsState(
                remindersEnabled = true
            )
        )
        every { medicineStockRepository.getCachedProjections() } returns emptyList()
        every { medicineStockRepository.observeProjections() } returns flowOf(emptyList())
        coEvery {
            medicationLogRepository.saveBackfillEntries(
                any(),
                deductStock = true
            )
        } coAnswers { firstArg<Collection<MedicationLogEntryInput>>().toList() }
        coEvery { medicineStockRepository.projectAllOnce(any()) } returnsMany listOf(
            listOf(
                stockProjection(
                    medicine = medicine,
                    state = com.mkx.hrttracker.model.medication.MedicineStockState.HEALTHY,
                )
            ),
            listOf(
                stockProjection(
                    medicine = medicine,
                    state = com.mkx.hrttracker.model.medication.MedicineStockState.OUT,
                )
            ),
        )

        val viewModel = PlanBatchAddViewModel(
            medicationGroupRepository = medicationGroupRepository,
            medicationLogRepository = medicationLogRepository,
            medicationReminderScheduler = mockk<MedicationReminderScheduler>(relaxed = true),
            settingsRepository = settingsRepository,
            medicineStockRepository = medicineStockRepository,
            appTimeSource = FakeAppTimeSource(initialMinute = LocalDateTime.of(2026, 4, 10, 12, 0)),
        )
        advanceUntilIdle()

        viewModel.selectGroup(group.uuid)
        viewModel.setDeductStock(true)
        advanceUntilIdle()

        viewModel.saveSelectedRange()
        advanceUntilIdle()

        assertEquals(
            PostLogStockWarning.Single(
                medicine,
                com.mkx.hrttracker.model.medication.MedicineStockState.OUT
            ),
            viewModel.uiState.value.postLogStockWarning,
        )
        viewModel.consumeSavedState()
        advanceUntilIdle()
        assertEquals(
            PostLogStockWarning.Single(
                medicine,
                com.mkx.hrttracker.model.medication.MedicineStockState.OUT
            ),
            viewModel.uiState.value.postLogStockWarning,
        )
        viewModel.consumePostLogStockWarning()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.postLogStockWarning)
        coVerify(exactly = 1) {
            medicationLogRepository.saveBackfillEntries(any(), deductStock = true)
        }
    }

    @Test
    fun saveSelectedRange_failureRestoresSelectedGroupAndDeductStockChoice() = runTest {
        val medicine = estradiolMedicine().copy(
            stock = com.mkx.hrttracker.model.medication.MedicineStock(
                trackingEnabled = true,
                unitsRemaining = 1.0,
                unitsLastTotal = 1.0,
            )
        )
        val group = medicationGroup(
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 10),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(9, 0)),
            ),
            medications = listOf(testMedicationGroupMedication(medicine = medicine)),
        )
        val medicationGroupRepository = mockk<MedicationGroupRepository>()
        // A cold cache: the ViewModel starts loading, then the flows below fill it.
        every { medicationGroupRepository.getCachedGroups() } returns null
        val medicationLogRepository = mockk<MedicationLogRepository>()
        every { medicationLogRepository.getCachedEntries() } returns null
        val settingsRepository = mockk<SettingsRepository>()
        val medicineStockRepository = mockk<MedicineStockRepository>()

        every { medicationGroupRepository.observeGroups() } returns flowOf(listOf(group))
        every { medicationLogRepository.observeEntries() } returns flowOf(emptyList())
        every { settingsRepository.settingsState } returns MutableStateFlow(
            SettingsState(
                remindersEnabled = true
            )
        )
        every { medicineStockRepository.getCachedProjections() } returns emptyList()
        every { medicineStockRepository.observeProjections() } returns flowOf(emptyList())
        coEvery { medicineStockRepository.projectAllOnce(any()) } returns emptyList()
        coEvery {
            medicationLogRepository.saveBackfillEntries(any(), deductStock = true)
        } throws RuntimeException("save failed")

        val viewModel = PlanBatchAddViewModel(
            medicationGroupRepository = medicationGroupRepository,
            medicationLogRepository = medicationLogRepository,
            medicationReminderScheduler = mockk<MedicationReminderScheduler>(relaxed = true),
            settingsRepository = settingsRepository,
            medicineStockRepository = medicineStockRepository,
            appTimeSource = FakeAppTimeSource(initialMinute = LocalDateTime.of(2026, 4, 10, 12, 0)),
        )
        advanceUntilIdle()

        viewModel.selectGroup(group.uuid)
        viewModel.setDeductStock(true)
        advanceUntilIdle()
        viewModel.saveSelectedRange()
        advanceUntilIdle()

        assertEquals(group.uuid, viewModel.uiState.value.selectedGroupUuid)
        assertEquals(true, viewModel.uiState.value.deductStock)
        assertEquals(PlanBatchAddSaveResult.FAILURE, viewModel.uiState.value.saveResult)
        assertEquals(true, viewModel.uiState.value.canConfirm)
    }

    @Test
    fun saveSelectedRange_withoutDeductStockSavesWithoutStockWarning() = runTest {
        val medicine = estradiolMedicine().copy(
            stock = com.mkx.hrttracker.model.medication.MedicineStock(
                trackingEnabled = true,
                unitsRemaining = 1.0,
                unitsLastTotal = 1.0,
            )
        )
        val group = medicationGroup(
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 10),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(9, 0)),
            ),
            medications = listOf(testMedicationGroupMedication(medicine = medicine)),
        )
        val medicationGroupRepository = mockk<MedicationGroupRepository>()
        // A cold cache: the ViewModel starts loading, then the flows below fill it.
        every { medicationGroupRepository.getCachedGroups() } returns null
        val medicationLogRepository = mockk<MedicationLogRepository>()
        every { medicationLogRepository.getCachedEntries() } returns null
        val settingsRepository = mockk<SettingsRepository>()
        val medicineStockRepository = mockk<MedicineStockRepository>()

        every { medicationGroupRepository.observeGroups() } returns flowOf(listOf(group))
        every { medicationLogRepository.observeEntries() } returns flowOf(emptyList())
        every { settingsRepository.settingsState } returns MutableStateFlow(
            SettingsState(
                remindersEnabled = true
            )
        )
        every { medicineStockRepository.getCachedProjections() } returns emptyList()
        every { medicineStockRepository.observeProjections() } returns flowOf(emptyList())
        coEvery {
            medicationLogRepository.saveBackfillEntries(
                any(),
                deductStock = false
            )
        } coAnswers { firstArg<Collection<MedicationLogEntryInput>>().toList() }

        val viewModel = PlanBatchAddViewModel(
            medicationGroupRepository = medicationGroupRepository,
            medicationLogRepository = medicationLogRepository,
            medicationReminderScheduler = mockk<MedicationReminderScheduler>(relaxed = true),
            settingsRepository = settingsRepository,
            medicineStockRepository = medicineStockRepository,
            appTimeSource = FakeAppTimeSource(initialMinute = LocalDateTime.of(2026, 4, 10, 12, 0)),
        )
        advanceUntilIdle()

        viewModel.selectGroup(group.uuid)
        advanceUntilIdle()

        viewModel.saveSelectedRange()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.postLogStockWarning)
        coVerify(exactly = 1) {
            medicationLogRepository.saveBackfillEntries(any(), deductStock = false)
        }
        coVerify(exactly = 0) {
            medicineStockRepository.projectAllOnce(any())
        }
    }

    @Test
    fun saveSelectedRange_writeCompletes_evenWhenViewModelScopeIsCancelledMidWrite() = runTest {
        // Entry teardown (back press racing the 1-frame nav-lock gap) cancels
        // viewModelScope mid-write; a confirmed batch save must not be torn in
        // half (PR #60 finding 11).
        val medicine = estradiolMedicine()
        val group = medicationGroup(
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 10),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(9, 0)),
            ),
            medications = listOf(testMedicationGroupMedication(medicine = medicine)),
        )
        val medicationGroupRepository = mockk<MedicationGroupRepository>()
        // A cold cache: the ViewModel starts loading, then the flows below fill it.
        every { medicationGroupRepository.getCachedGroups() } returns null
        val medicationLogRepository = mockk<MedicationLogRepository>()
        every { medicationLogRepository.getCachedEntries() } returns null
        val settingsRepository = mockk<SettingsRepository>()
        val medicineStockRepository = mockk<MedicineStockRepository>()

        every { medicationGroupRepository.observeGroups() } returns flowOf(listOf(group))
        every { medicationLogRepository.observeEntries() } returns flowOf(emptyList())
        every { settingsRepository.settingsState } returns MutableStateFlow(
            SettingsState(
                remindersEnabled = true
            )
        )
        every { medicineStockRepository.getCachedProjections() } returns emptyList()
        every { medicineStockRepository.observeProjections() } returns flowOf(emptyList())
        val writeGate = CompletableDeferred<Unit>()
        var writeCompleted = false
        coEvery {
            medicationLogRepository.saveBackfillEntries(any(), deductStock = false)
        } coAnswers {
            writeGate.await()
            writeCompleted = true
            firstArg<Collection<MedicationLogEntryInput>>().toList()
        }

        val viewModel = PlanBatchAddViewModel(
            medicationGroupRepository = medicationGroupRepository,
            medicationLogRepository = medicationLogRepository,
            medicationReminderScheduler = mockk<MedicationReminderScheduler>(relaxed = true),
            settingsRepository = settingsRepository,
            medicineStockRepository = medicineStockRepository,
            appTimeSource = FakeAppTimeSource(initialMinute = LocalDateTime.of(2026, 4, 10, 12, 0)),
        )
        advanceUntilIdle()

        viewModel.selectGroup(group.uuid)
        advanceUntilIdle()

        viewModel.saveSelectedRange()
        runCurrent()

        viewModel.viewModelScope.cancel()
        writeGate.complete(Unit)
        advanceUntilIdle()

        assertTrue(writeCompleted)
    }

    @Test
    fun buildPlanBatchAddStockPreviewItems_excludesUntrackedMedicines() {
        val medicine = estradiolMedicine().copy(
            stock = com.mkx.hrttracker.model.medication.MedicineStock(
                trackingEnabled = false,
                unitsRemaining = null,
            )
        )
        val projection = stockProjection(
            medicine = medicine,
            state = com.mkx.hrttracker.model.medication.MedicineStockState.UNTRACKED,
        )
        val entry = MedicationLogEntryInput(
            medicineUuid = medicine.uuid,
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = DoseInstruction.TabletFraction(1, 1),
            sourceGroupUuid = null,
            appliedAt = Instant.EPOCH,
            count = 1,
        )

        val items = buildPlanBatchAddStockPreviewItems(
            entriesToAdd = listOf(entry),
            stockProjections = listOf(projection),
        )

        assertEquals(emptyList<PlanBatchAddStockPreviewItem>(), items)
    }

    @Test
    fun buildPlanBatchAddStockPreviewItems_appliesDeductionsPerEntryIntoCumulativeAfterStock() {
        val medicine = estradiolMedicine().copy(
            stock = com.mkx.hrttracker.model.medication.MedicineStock(
                trackingEnabled = true,
                unitsRemaining = 2.0,
                unitsLastTotal = 2.0,
                warnAtDaysRemaining = 14,
            )
        )
        val currentProjection = stockProjection(
            medicine = medicine,
            state = com.mkx.hrttracker.model.medication.MedicineStockState.HEALTHY,
        )
        val entries = listOf(
            MedicationLogEntryInput(
                medicineUuid = medicine.uuid,
                applicationType = MedicationApplicationType.ORAL,
                doseInstruction = DoseInstruction.TabletFraction(1, 1),
                sourceGroupUuid = null,
                appliedAt = Instant.EPOCH,
                count = 1,
            ),
            MedicationLogEntryInput(
                medicineUuid = medicine.uuid,
                applicationType = MedicationApplicationType.ORAL,
                doseInstruction = DoseInstruction.TabletFraction(1, 1),
                sourceGroupUuid = null,
                appliedAt = Instant.EPOCH.plusMillis(1),
                count = 1,
            ),
        )

        val items = buildPlanBatchAddStockPreviewItems(
            entriesToAdd = entries,
            stockProjections = listOf(currentProjection),
        )

        assertEquals(1, items.size)
        // before stock is the medicine's current stock; afterStock is cumulative.
        assertEquals(
            2.0,
            items.single().medicine.stock.unitsRemaining ?: error("missing before"),
            0.0
        )
        // Both 1-tablet deductions applied to one medicine: 2 - 1 - 1 = 0.
        assertEquals(0.0, items.single().afterStock.unitsRemaining ?: error("missing after"), 0.0)
    }

    @Test
    fun buildPlanBatchAddStockPreviewItems_collapsesDoseSignaturesIntoOneCardPerMedicine() {
        // A medicine logged with several dose signatures must surface as a single
        // card whose after-stock reflects the cumulative deduction of every entry
        // — not duplicate cards each repeating the medicine's final stock.
        val medicine = estradiolMedicine().copy(
            stock = com.mkx.hrttracker.model.medication.MedicineStock(
                trackingEnabled = true,
                unitsRemaining = 10.0,
                unitsLastTotal = 10.0,
            )
        )
        val currentProjection = stockProjection(
            medicine = medicine,
            state = com.mkx.hrttracker.model.medication.MedicineStockState.HEALTHY,
        )
        val tabletEntry = MedicationLogEntryInput(
            medicineUuid = medicine.uuid,
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = DoseInstruction.TabletFraction(1, 1),
            sourceGroupUuid = null,
            appliedAt = Instant.EPOCH,
            count = 1,
        )
        val sublingualEntry = tabletEntry.copy(
            applicationType = MedicationApplicationType.SUBLINGUAL,
            appliedAt = Instant.EPOCH.plusMillis(1),
        )

        val items = buildPlanBatchAddStockPreviewItems(
            entriesToAdd = listOf(tabletEntry, sublingualEntry),
            stockProjections = listOf(currentProjection),
        )

        assertEquals(1, items.size)
        // First contributing entry is the representative shown on the card.
        assertEquals(MedicationApplicationType.ORAL, items.single().applicationType)
        // Both 1-tablet deductions applied: 10 - 1 - 1 = 8.
        assertEquals(
            8.0,
            items.single().afterStock.unitsRemaining ?: error("missing stock"),
            0.0,
        )
    }

    @Test
    fun selectedGroupHasTrackedMedicine_trueWhenAnyGroupMedicineTracksStock() = runTest {
        // Drives the deduct-stock switch supporting text: when at least one
        // medicine in the group tracks stock, the switch reports the change.
        val tracked = estradiolMedicine().copy(
            stock = com.mkx.hrttracker.model.medication.MedicineStock(
                trackingEnabled = true,
                unitsRemaining = 5.0,
                unitsLastTotal = 5.0,
            )
        )
        val untracked = spironolactoneMedicine().copy(
            stock = com.mkx.hrttracker.model.medication.MedicineStock(trackingEnabled = false),
        )
        val group = trackedMedicineGroup(medicines = listOf(tracked, untracked))
        val viewModel = planBatchAddViewModelWithProjections(
            group = group,
            projections = listOf(
                stockProjection(
                    medicine = tracked,
                    state = com.mkx.hrttracker.model.medication.MedicineStockState.HEALTHY
                ),
                stockProjection(
                    medicine = untracked,
                    state = com.mkx.hrttracker.model.medication.MedicineStockState.UNTRACKED
                ),
            ),
        )
        advanceUntilIdle()

        viewModel.selectGroup(group.uuid)
        advanceUntilIdle()

        assertEquals(true, viewModel.uiState.value.selectedGroupHasTrackedMedicine)
    }

    /** Batch add can log doses from before a change, so a medicine only they had counts. */
    @Test
    fun selectedGroupHasTrackedMedicine_trueWhenOnlyDosesBeforeAChangeHadIt() = runTest {
        val tracked = estradiolMedicine().copy(
            stock = com.mkx.hrttracker.model.medication.MedicineStock(trackingEnabled = true, unitsRemaining = 5.0),
        )
        val before = trackedMedicineGroup(medicines = listOf(tracked))
        val group = trackedMedicineGroup(medicines = listOf(spironolactoneMedicine())).copy(
            earlierRevisions = listOf(
                com.mkx.hrttracker.model.medication.PlanRevision(before.schedule, before.medications, LocalDateTime.of(2026, 4, 24, 12, 0)),
            ),
        )
        val viewModel = planBatchAddViewModelWithProjections(
            group = group,
            projections = listOf(
                stockProjection(medicine = tracked, state = com.mkx.hrttracker.model.medication.MedicineStockState.HEALTHY),
            ),
        )
        advanceUntilIdle()

        viewModel.selectGroup(group.uuid)
        advanceUntilIdle()

        assertEquals(true, viewModel.uiState.value.selectedGroupHasTrackedMedicine)
    }

    @Test
    fun selectedGroupHasTrackedMedicine_falseWhenNoGroupMedicineTracksStock() = runTest {
        val untracked = spironolactoneMedicine().copy(
            stock = com.mkx.hrttracker.model.medication.MedicineStock(trackingEnabled = false),
        )
        val group = trackedMedicineGroup(medicines = listOf(untracked))
        val viewModel = planBatchAddViewModelWithProjections(
            group = group,
            projections = listOf(
                stockProjection(
                    medicine = untracked,
                    state = com.mkx.hrttracker.model.medication.MedicineStockState.UNTRACKED
                ),
            ),
        )
        advanceUntilIdle()

        viewModel.selectGroup(group.uuid)
        advanceUntilIdle()

        assertEquals(false, viewModel.uiState.value.selectedGroupHasTrackedMedicine)
    }

    @Test
    fun deductStockAvailability_reportsAvailableWhenTrackedMedicineWouldChangeStock() = runTest {
        val tracked = estradiolMedicine().copy(
            stock = com.mkx.hrttracker.model.medication.MedicineStock(
                trackingEnabled = true,
                unitsRemaining = 5.0,
                unitsLastTotal = 5.0,
            )
        )
        val group = trackedMedicineGroup(medicines = listOf(tracked))
        val viewModel = planBatchAddViewModelWithProjections(
            group = group,
            projections = listOf(
                stockProjection(
                    medicine = tracked,
                    state = com.mkx.hrttracker.model.medication.MedicineStockState.HEALTHY
                ),
            ),
        )
        advanceUntilIdle()

        viewModel.selectGroup(group.uuid)
        advanceUntilIdle()

        assertEquals(
            DeductStockAvailability.AVAILABLE,
            viewModel.uiState.value.deductStockAvailability
        )
    }

    @Test
    fun deductStockAvailability_distinguishesUnavailableSelectionStates() = runTest {
        val tracked = estradiolMedicine().copy(
            stock = com.mkx.hrttracker.model.medication.MedicineStock(
                trackingEnabled = true,
                unitsRemaining = 5.0,
                unitsLastTotal = 5.0,
            )
        )
        val untracked = spironolactoneMedicine().copy(
            stock = com.mkx.hrttracker.model.medication.MedicineStock(trackingEnabled = false),
        )
        val selectedGroupStartsInFuture = medicationGroup(
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 5, 1),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(9, 0)),
            ),
            medications = listOf(testMedicationGroupMedication(medicine = tracked)),
        )
        val selectedGroupHasNoChangesYet = medicationGroup(
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 10),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(23, 0)),
            ),
            medications = listOf(testMedicationGroupMedication(medicine = tracked)),
        )
        val selectedGroupHasNoTrackedMedicine = trackedMedicineGroup(medicines = listOf(untracked))

        val noGroupViewModel = planBatchAddViewModelWithProjections(
            group = trackedMedicineGroup(medicines = listOf(tracked)),
            projections = listOf(
                stockProjection(
                    medicine = tracked,
                    state = com.mkx.hrttracker.model.medication.MedicineStockState.HEALTHY
                ),
            ),
        )
        val futureViewModel = planBatchAddViewModelWithProjections(
            group = selectedGroupStartsInFuture,
            projections = listOf(
                stockProjection(
                    medicine = tracked,
                    state = com.mkx.hrttracker.model.medication.MedicineStockState.HEALTHY
                ),
            ),
            now = LocalDateTime.of(2026, 4, 10, 12, 0),
        )
        val noChangesViewModel = planBatchAddViewModelWithProjections(
            group = selectedGroupHasNoChangesYet,
            projections = listOf(
                stockProjection(
                    medicine = tracked,
                    state = com.mkx.hrttracker.model.medication.MedicineStockState.HEALTHY
                ),
            ),
            now = LocalDateTime.of(2026, 4, 10, 12, 0),
        )
        val noneTrackedViewModel = planBatchAddViewModelWithProjections(
            group = selectedGroupHasNoTrackedMedicine,
            projections = listOf(
                stockProjection(
                    medicine = untracked,
                    state = com.mkx.hrttracker.model.medication.MedicineStockState.UNTRACKED
                ),
            ),
        )
        advanceUntilIdle()

        futureViewModel.selectGroup(selectedGroupStartsInFuture.uuid)
        noChangesViewModel.selectGroup(selectedGroupHasNoChangesYet.uuid)
        noneTrackedViewModel.selectGroup(selectedGroupHasNoTrackedMedicine.uuid)
        advanceUntilIdle()

        assertEquals(
            DeductStockAvailability.NO_GROUP,
            noGroupViewModel.uiState.value.deductStockAvailability
        )
        assertEquals(
            DeductStockAvailability.NOT_STARTED,
            futureViewModel.uiState.value.deductStockAvailability
        )
        assertEquals(
            DeductStockAvailability.NO_CHANGES,
            noChangesViewModel.uiState.value.deductStockAvailability
        )
        assertEquals(
            DeductStockAvailability.NONE_TRACKED,
            noneTrackedViewModel.uiState.value.deductStockAvailability
        )
    }

    private fun trackedMedicineGroup(
        medicines: List<com.mkx.hrttracker.model.medication.Medicine>,
    ): MedicationGroup {
        return medicationGroup(
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 10),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(9, 0)),
            ),
            medications = medicines.map { medicine -> testMedicationGroupMedication(medicine = medicine) },
        )
    }

    private fun planBatchAddViewModelWithProjections(
        group: MedicationGroup,
        projections: List<com.mkx.hrttracker.model.medication.MedicineStockProjection>,
        now: LocalDateTime = LocalDateTime.of(2026, 4, 10, 12, 0),
    ): PlanBatchAddViewModel {
        val medicationGroupRepository = mockk<MedicationGroupRepository>()
        // A cold cache: the ViewModel starts loading, then the flows below fill it.
        every { medicationGroupRepository.getCachedGroups() } returns null
        val medicationLogRepository = mockk<MedicationLogRepository>(relaxed = true)
        val settingsRepository = mockk<SettingsRepository>()
        val medicineStockRepository = mockk<MedicineStockRepository>(relaxed = true)

        every { medicationGroupRepository.observeGroups() } returns flowOf(listOf(group))
        every { medicationLogRepository.observeEntries() } returns flowOf(emptyList())
        every { settingsRepository.settingsState } returns MutableStateFlow(
            SettingsState(
                remindersEnabled = true
            )
        )
        every { medicineStockRepository.getCachedProjections() } returns projections
        every { medicineStockRepository.observeProjections() } returns flowOf(projections)

        return PlanBatchAddViewModel(
            medicationGroupRepository = medicationGroupRepository,
            medicationLogRepository = medicationLogRepository,
            medicineStockRepository = medicineStockRepository,
            medicationReminderScheduler = mockk(relaxed = true),
            settingsRepository = settingsRepository,
            appTimeSource = FakeAppTimeSource(initialMinute = now),
        )
    }

    @Test
    fun saveSelectedRange_reportsWhatTheWriteWrote() = runTest {
        // Apr 8-10 at 09:00: three doses offered; one logged meanwhile, so the write trims it.
        val group = medicationGroup(
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 8),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(9, 0)),
            ),
            medications = listOf(testMedicationGroupMedication(medicine = estradiolMedicine())),
        )
        val medicationGroupRepository = mockk<MedicationGroupRepository>()
        // A cold cache: the ViewModel starts loading, then the flows below fill it.
        every { medicationGroupRepository.getCachedGroups() } returns null
        val medicationLogRepository = mockk<MedicationLogRepository>()
        every { medicationLogRepository.getCachedEntries() } returns null
        val settingsRepository = mockk<SettingsRepository>()
        val medicineStockRepository = mockk<MedicineStockRepository>()
        every { medicationGroupRepository.observeGroups() } returns flowOf(listOf(group))
        every { medicationLogRepository.observeEntries() } returns flowOf(emptyList())
        every { settingsRepository.settingsState } returns MutableStateFlow(SettingsState(remindersEnabled = true))
        every { medicineStockRepository.getCachedProjections() } returns emptyList()
        every { medicineStockRepository.observeProjections() } returns flowOf(emptyList())
        coEvery {
            medicationLogRepository.saveBackfillEntries(any(), deductStock = false)
        } coAnswers { firstArg<Collection<MedicationLogEntryInput>>().drop(1) }
        val viewModel = PlanBatchAddViewModel(
            medicationGroupRepository = medicationGroupRepository,
            medicationLogRepository = medicationLogRepository,
            medicationReminderScheduler = mockk<MedicationReminderScheduler>(relaxed = true),
            settingsRepository = settingsRepository,
            medicineStockRepository = medicineStockRepository,
            appTimeSource = FakeAppTimeSource(initialMinute = LocalDateTime.of(2026, 4, 10, 12, 0)),
        )
        advanceUntilIdle()
        viewModel.selectGroup(group.uuid)
        advanceUntilIdle()
        assertEquals(3, viewModel.uiState.value.entryCount)

        viewModel.saveSelectedRange()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isSaved)
        assertEquals(2, viewModel.uiState.value.savedEntryCount)
    }

    @Test
    fun buildPlanBatchAddStockPreviewItems_showsThePlansDose_notAPartlyLoggedTimesRest() {
        val medicine = estradiolMedicine().copy(
            stock = com.mkx.hrttracker.model.medication.MedicineStock(
                trackingEnabled = true,
                unitsRemaining = 10.0,
                unitsLastTotal = 10.0,
            )
        )
        val group = medicationGroup(
            schedule = MedicationGroupSchedule(
                type = MedicationGroupScheduleType.DAILY,
                interval = 1,
                since = LocalDate.of(2026, 4, 10),
                weeklyDaysOfWeek = emptySet(),
                times = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)),
            ),
            medications = listOf(testMedicationGroupMedication(medicine = medicine, count = 2)),
        )
        val entry = MedicationLogEntryInput(
            medicineUuid = medicine.uuid,
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = DoseInstruction.TabletFraction(1, 1),
            sourceGroupUuid = group.uuid,
            appliedAt = Instant.EPOCH,
            count = 2,
        )

        // 08:00 has 1 of 2 tablets logged, so its entry comes first with the 1 left.
        val items = buildPlanBatchAddStockPreviewItems(
            entriesToAdd = listOf(entry.copy(count = 1), entry),
            stockProjections = listOf(
                stockProjection(medicine, com.mkx.hrttracker.model.medication.MedicineStockState.HEALTHY),
            ),
            group = group,
        )

        assertEquals(2, items.single().medicationCount)
        assertEquals(7.0, items.single().afterStock.unitsRemaining!!, 0.0)
    }

    @Test
    fun withTheDataAlreadyRead_thePageOpensLoaded() = runTest {
        val group = preStartBatchAddGroup()
        val medicationGroupRepository = mockk<MedicationGroupRepository> {
            every { getCachedGroups() } returns listOf(group)
            every { observeGroups() } returns flowOf(listOf(group))
        }
        val medicationLogRepository = mockk<MedicationLogRepository> {
            every { getCachedEntries() } returns emptyList()
            every { observeEntries() } returns flowOf(emptyList())
        }
        val medicineStockRepository = mockk<MedicineStockRepository> {
            every { getCachedProjections() } returns emptyList()
            every { observeProjections() } returns flowOf(emptyList())
        }

        val viewModel = PlanBatchAddViewModel(
            medicationGroupRepository = medicationGroupRepository,
            medicationLogRepository = medicationLogRepository,
            medicationReminderScheduler = mockk(relaxed = true),
            settingsRepository = mockk { every { settingsState } returns MutableStateFlow(SettingsState()) },
            medicineStockRepository = medicineStockRepository,
            appTimeSource = FakeAppTimeSource(initialMinute = LocalDateTime.of(2026, 4, 10, 12, 0)),
        )

        // Its first value, before anything has run.
        val first = viewModel.uiState.value
        assertEquals(false, first.isLoading)
        assertEquals(listOf(group.uuid), first.groups.map { it.uuid })
    }

    private fun medicationGroup(
        uuid: UUID = UUID.fromString("621f4792-93d2-4d42-aa86-fab9d5c968b1"),
        schedule: MedicationGroupSchedule,
        medications: List<MedicationGroupMedication>,
    ): MedicationGroup {
        return MedicationGroup(
            uuid = uuid,
            name = "Group",
            colorKey = MedicationGroupColorKey.ROSE,
            schedule = schedule,
            medications = medications,
            notificationsEnabled = true,
            createdAt = Instant.parse("2026-04-01T00:00:00Z"),
            updatedAt = Instant.parse("2026-04-01T00:00:00Z"),
        )
    }

    /** A daily 09:00 plan starting on Apr 10, so batch add over Apr 8-9 writes manual rows. */
    private fun preStartBatchAddGroup(
        medications: List<MedicationGroupMedication> = listOf(
            testMedicationGroupMedication(medicine = estradiolMedicine(), count = 2),
            testMedicationGroupMedication(medicine = spironolactoneMedicine()),
        ),
        since: LocalDate = LocalDate.of(2026, 4, 10),
        time: LocalTime = LocalTime.of(9, 0),
    ) = medicationGroup(
        uuid = UUID.fromString("b4b4b4b4-0000-4000-8000-000000000000"),
        schedule = MedicationGroupSchedule(
            type = MedicationGroupScheduleType.DAILY,
            interval = 1,
            since = since,
            weeklyDaysOfWeek = emptySet(),
            times = listOf(time),
        ),
        medications = medications,
    )

    private fun estradiolMedicine() = testMedicine(
        uuid = UUID.fromString("e2e2e2e2-0000-0000-0000-000000000000"),
        key = MedicationKey.ESTRADIOL,
        preparation = MedicinePreparation.Pill(strengthMgPerTablet = 2.0),
    )

    private fun spironolactoneMedicine() = testMedicine(
        uuid = UUID.fromString("5a5a5a5a-0000-0000-0000-000000000000"),
        key = MedicationKey.SPIRONOLACTONE,
        preparation = MedicinePreparation.Pill(strengthMgPerTablet = 100.0),
    )

    private fun stockProjection(
        medicine: com.mkx.hrttracker.model.medication.Medicine,
        state: com.mkx.hrttracker.model.medication.MedicineStockState,
    ): com.mkx.hrttracker.model.medication.MedicineStockProjection {
        return com.mkx.hrttracker.model.medication.MedicineStockProjection(
            medicine = medicine,
            dosesPerDayMagnitude = 1.0,
            totalStockUnits = medicine.stock.unitsRemaining ?: 0.0,
            runway = com.mkx.hrttracker.model.medication.RunwayProjection.Days(
                days = 30,
                lastFulfillable = LocalDate.of(2026, 5, 1),
            ),
            intervalDays = 1,
            maxPerAdministration = 1.0,
            state = state,
        )
    }

    private fun planBatchAddViewModel(
        groups: List<MedicationGroup>,
        now: LocalDateTime = LocalDateTime.of(2026, 4, 25, 12, 0),
        appTimeSource: FakeAppTimeSource = FakeAppTimeSource(initialMinute = now),
        entries: List<MedicationLogEntry> = emptyList(),
    ): PlanBatchAddViewModel {
        val medicationGroupRepository = mockk<MedicationGroupRepository>()
        // A cold cache: the ViewModel starts loading, then the flows below fill it.
        every { medicationGroupRepository.getCachedGroups() } returns null
        val medicationLogRepository = mockk<MedicationLogRepository>()
        every { medicationLogRepository.getCachedEntries() } returns null
        val medicineStockRepository = mockk<MedicineStockRepository>(relaxed = true)
        val settingsRepository = mockk<SettingsRepository>()

        every { medicationGroupRepository.observeGroups() } returns flowOf(groups)
        every { medicationLogRepository.observeEntries() } returns flowOf(entries)
        every { medicineStockRepository.getCachedProjections() } returns emptyList()
        every { medicineStockRepository.observeProjections() } returns flowOf(emptyList())
        every { settingsRepository.settingsState } returns MutableStateFlow(
            SettingsState(remindersEnabled = true)
        )

        return PlanBatchAddViewModel(
            medicationGroupRepository = medicationGroupRepository,
            medicationLogRepository = medicationLogRepository,
            medicineStockRepository = medicineStockRepository,
            medicationReminderScheduler = mockk<MedicationReminderScheduler>(relaxed = true),
            settingsRepository = settingsRepository,
            appTimeSource = appTimeSource,
        )
    }
}
