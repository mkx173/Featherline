package com.mkx.hrttracker.ui.log

import com.mkx.hrttracker.data.repository.MedicationGroupRepository
import com.mkx.hrttracker.data.repository.MedicationLogRepository
import com.mkx.hrttracker.data.repository.MedicineStockRepository
import com.mkx.hrttracker.data.repository.ScheduledDoseAlreadyLoggedException
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationGroupColorKey
import com.mkx.hrttracker.model.medication.MedicationGroupMedication
import com.mkx.hrttracker.model.medication.MedicationGroupSchedule
import com.mkx.hrttracker.model.medication.MedicationGroupScheduleType
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.Medicine
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.MedicinePreparationType
import com.mkx.hrttracker.model.medication.MedicineStockProjection
import com.mkx.hrttracker.model.medication.MedicineStockState
import com.mkx.hrttracker.model.medication.PatchStatus
import com.mkx.hrttracker.model.medication.RunwayProjection
import com.mkx.hrttracker.model.medication.scheduleFulfillmentAllowedOffset
import com.mkx.hrttracker.model.medication.testInstant
import com.mkx.hrttracker.model.medication.testMedicationLogEntry
import com.mkx.hrttracker.model.medication.testMedicine
import com.mkx.hrttracker.reminder.MedicationReminderScheduler
import com.mkx.hrttracker.reminder.PostLogStockWarning
import com.mkx.hrttracker.ui.medication.MedicationLogRecordIndicator
import com.mkx.hrttracker.util.appLanguageLocale
import io.mockk.MockKMatcherScope
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.TextStyle
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlin.math.abs
import com.mkx.hrttracker.R
import com.mkx.hrttracker.data.repository.PatchWriteRefusal
import com.mkx.hrttracker.data.repository.PatchWriteRefusedException
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.model.medication.PatchFacts
import com.mkx.hrttracker.model.medication.PatchWearDraft
import io.mockk.slot
import java.time.Clock
import java.time.Instant
import java.time.ZonedDateTime

@OptIn(ExperimentalCoroutinesApi::class)
class MedicationLogEntryViewModelTest {
    private val medicationLogRepository: MedicationLogRepository = mockk {
        every { getCachedEntries() } returns null
    }
    private val medicationGroupRepository: MedicationGroupRepository = mockk()
    private val medicineStockRepository: MedicineStockRepository = mockk()
    private val medicationReminderScheduler: MedicationReminderScheduler = mockk()
    private val dispatcher = StandardTestDispatcher()

    // Shared estradiol medicine with a fixed UUID so logged entries and the
    // group medications they fulfil resolve to the same MedicationSignature.
    private val estradiolMedicine = testMedicine(
        uuid = UUID.fromString("aaaa0000-0000-0000-0000-000000000001"),
        key = MedicationKey.ESTRADIOL,
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        every { medicineStockRepository.observeProjections() } returns flowOf(emptyList())
        every { medicineStockRepository.getCachedProjections() } returns null
        coEvery { medicineStockRepository.projectAllOnce(any()) } returns emptyList()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun normalizeEditingEntryIds_filters_invalid_values_and_duplicates() {
        val entryId = UUID.fromString("3f77d0e1-76f2-4ba1-bbdf-61d3a0c2ed04")

        val normalizedIds = normalizeEditingEntryIds(
            listOf(
                entryId.toString(),
                "not-a-uuid",
                entryId.toString(),
                "4B2D6FD5-75EE-48FF-BFB4-0880B9894C03"
            )
        )

        assertEquals(
            listOf(
                entryId.toString(),
                UUID.fromString("4b2d6fd5-75ee-48ff-bfb4-0880b9894c03").toString()
            ),
            normalizedIds
        )
    }

    @Test
    fun buildEditingUiState_keeps_all_collapsed_duplicate_ids_and_schedule_metadata() {
        val appliedAt = LocalDateTime.of(2026, 4, 22, 21, 15)
        val scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0)
        val firstId = UUID.fromString("59969483-c584-48ba-972a-8291e2ec4d55")
        val secondId = UUID.fromString("3b4dd714-6d0e-4293-b955-b89ab0b76386")
        val entries = listOf(
            testMedicationLogEntry(
                uuid = firstId,
                medicine = estradiolMedicine,
                applicationType = MedicationApplicationType.ORAL,
                equivalentE2Mg = 2.0,
                sourceGroupUuid = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6"),
                appliedAt = testInstant(appliedAt),
                scheduledFor = scheduledFor
            ),
            testMedicationLogEntry(
                uuid = secondId,
                medicine = estradiolMedicine,
                applicationType = MedicationApplicationType.ORAL,
                equivalentE2Mg = 2.0,
                sourceGroupUuid = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6"),
                appliedAt = testInstant(appliedAt),
                scheduledFor = scheduledFor
            )
        )

        val uiState = buildEditingUiState(entries,
        )

        requireNotNull(uiState)
        assertEquals(listOf(firstId.toString(), secondId.toString()), uiState.editingEntryIds)
        assertEquals(scheduledFor, uiState.scheduledFor)
        assertEquals(LocalDate.of(2026, 4, 22), uiState.appliedDate)
        assertEquals(LocalTime.of(21, 15), uiState.appliedTime)
        assertEquals(1, uiState.count)
        assertTrue(uiState.isBulkEditing)
    }

    @Test
    fun buildEditingUiState_singleAdjustedInjectionLog_exposesReadOnlyDelta() {
        val medicine = testMedicine(
            preparation = MedicinePreparation.InjectionMultiUseVial(
                concentrationMgPerMl = 40.0,
                vialVolumeMl = 5.0,
            ),
        )
        val entry = testMedicationLogEntry(
            medicine = medicine,
            applicationType = MedicationApplicationType.INJECTION,
            doseInstruction = DoseInstruction.VolumeMl(0.25),
            sourceGroupUuid = null,
            appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 21, 15)),
        ).copy(doseAmountDelta = 0.1)

        val uiState = requireNotNull(buildEditingUiState(listOf(entry),
        ))

        // Editing surfaces the frozen delta read-only; the interactive stepper
        // stays off (deltas are not re-editable after logging).
        assertEquals(0.1, uiState.doseAmountDelta!!, 1e-9)
        assertTrue(uiState.showActualDoseDeltaReadOnly)
        assertFalse(uiState.allowsActualDoseDelta)
        assertEquals(0.25, uiState.scheduledNativeAmount!!, 1e-9)
        assertEquals(0.35, uiState.effectiveActualAmount!!, 1e-9)
    }

    @Test
    fun buildEditingUiState_bulkEdit_dropsDeltaAndHidesReadOnlyLine() {
        val medicine = testMedicine(
            preparation = MedicinePreparation.InjectionMultiUseVial(
                concentrationMgPerMl = 40.0,
                vialVolumeMl = 5.0,
            ),
        )
        val groupUuid = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6")
        val scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0)
        val appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 21, 15))
        val entries = listOf(
            testMedicationLogEntry(
                uuid = UUID.fromString("59969483-c584-48ba-972a-8291e2ec4d55"),
                medicine = medicine,
                applicationType = MedicationApplicationType.INJECTION,
                doseInstruction = DoseInstruction.VolumeMl(0.25),
                sourceGroupUuid = groupUuid,
                appliedAt = appliedAt,
                scheduledFor = scheduledFor,
            ).copy(doseAmountDelta = 0.1),
            testMedicationLogEntry(
                uuid = UUID.fromString("3b4dd714-6d0e-4293-b955-b89ab0b76386"),
                medicine = medicine,
                applicationType = MedicationApplicationType.INJECTION,
                doseInstruction = DoseInstruction.VolumeMl(0.25),
                sourceGroupUuid = groupUuid,
                appliedAt = appliedAt,
                scheduledFor = scheduledFor,
            ).copy(doseAmountDelta = 0.2),
        )

        val uiState = requireNotNull(buildEditingUiState(entries,
        ))

        // Bulk edits may span differing deltas, so neither the value nor the
        // read-only line is shown.
        assertTrue(uiState.isBulkEditing)
        assertNull(uiState.doseAmountDelta)
        assertFalse(uiState.showActualDoseDeltaReadOnly)
    }

    @Test
    fun buildEditingUiState_keeps_source_group_metadata_for_group_linked_entries() {
        val groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6")
        val entry = testMedicationLogEntry(
            medicine = estradiolMedicine,
            applicationType = MedicationApplicationType.ORAL,
            equivalentE2Mg = 2.0,
            sourceGroupUuid = groupId,
            appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 21, 15)),
            scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0)
        )
        val sourceGroup = testMedicationGroup(
            groupId = groupId,
            name = "Nightly estradiol",
            colorKey = MedicationGroupColorKey.INDIGO
        )

        val uiState = buildEditingUiState(
            entries = listOf(entry),
            sourceGroup = sourceGroup,
        )

        requireNotNull(uiState)
        assertEquals("Nightly estradiol", uiState.sourceGroupName)
        assertEquals(MedicationGroupColorKey.INDIGO, uiState.sourceGroupColorKey)
        assertFalse(uiState.sourceGroupIsArchived)
    }

    @Test
    fun buildEditingUiState_flagsManualRecordIndicator_forUserRecordedLog() {
        // A log with no source group and no import provenance is a hand-entered
        // record; the editor surfaces the manual badge so its origin is visible.
        val entry = testMedicationLogEntry(
            medicine = estradiolMedicine,
            applicationType = MedicationApplicationType.ORAL,
            sourceGroupUuid = null,
            appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 21, 15)),
        )

        val uiState = requireNotNull(buildEditingUiState(listOf(entry),
        ))

        assertEquals(MedicationLogRecordIndicator.MANUAL, uiState.recordIndicator)
    }

    @Test
    fun buildEditingUiState_flagsImportedRecordIndicator_forExternalLog() {
        // An externally-imported log carries import provenance and reads as
        // IMPORTED regardless of source group, distinguishing it from manual logs.
        val entry = testMedicationLogEntry(
            medicine = estradiolMedicine,
            applicationType = MedicationApplicationType.ORAL,
            sourceGroupUuid = null,
            appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 21, 15)),
        ).copy(importSourceApp = "ExternalTracker", importExternalId = "abc-123")

        val uiState = requireNotNull(buildEditingUiState(listOf(entry),
        ))

        assertEquals(MedicationLogRecordIndicator.IMPORTED, uiState.recordIndicator)
    }

    @Test
    fun buildEditingUiState_omitsRecordIndicator_forScheduledGroupLog() {
        // Scheduled group entries are the default origin and carry no provenance
        // badge, so the summary card stays uncluttered for fulfilled slots.
        val groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6")
        val entry = testMedicationLogEntry(
            medicine = estradiolMedicine,
            applicationType = MedicationApplicationType.ORAL,
            sourceGroupUuid = groupId,
            appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 21, 15)),
            scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0),
        )

        val uiState = requireNotNull(buildEditingUiState(listOf(entry),
        ))

        assertNull(uiState.recordIndicator)
    }

    @Test
    fun buildEditingUiState_marks_sourceGroup_archived_from_live_group() {
        val groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6")
        val scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0)
        val entry = testMedicationLogEntry(
            medicine = estradiolMedicine,
            applicationType = MedicationApplicationType.ORAL,
            equivalentE2Mg = 2.0,
            sourceGroupUuid = groupId,
            appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 21, 15)),
            scheduledFor = scheduledFor
        )
        val archivedGroup = testMedicationGroup(
            groupId = groupId,
            name = "Nightly estradiol",
            colorKey = MedicationGroupColorKey.INDIGO,
            archived = true,
        )

        val uiState = buildEditingUiState(
            entries = listOf(entry),
            sourceGroup = archivedGroup,
        )

        requireNotNull(uiState)
        assertTrue(uiState.sourceGroupIsArchived)
    }

    @Test
    fun buildEditingUiState_uses_snapshot_group_metadata_when_sourceGroupIsUnavailable() {
        val groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6")
        val scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0)
        val entry = testMedicationLogEntry(
            medicine = estradiolMedicine,
            applicationType = MedicationApplicationType.ORAL,
            equivalentE2Mg = 2.0,
            sourceGroupUuid = groupId,
            appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 21, 15)),
            scheduledFor = scheduledFor
        )

        val uiState = buildEditingUiState(
            entries = listOf(entry),
            sourceGroupName = "Snapshot estradiol",
            sourceGroupColorKey = MedicationGroupColorKey.PLUM,
            // The archived indicator must survive a cache miss / failed group
            // lookup, where only the row's snapshot metadata is available.
            sourceGroupIsArchived = true,
            sourceGroupPreviousScheduledFor = scheduledFor.minusDays(1),
            sourceGroupNextScheduledFor = scheduledFor.plusDays(1),
        )

        requireNotNull(uiState)
        assertEquals(groupId, uiState.sourceGroupUuid)
        assertEquals("Snapshot estradiol", uiState.sourceGroupName)
        assertEquals(MedicationGroupColorKey.PLUM, uiState.sourceGroupColorKey)
        assertTrue(uiState.sourceGroupIsArchived)
        assertEquals(scheduledFor.minusDays(1), uiState.sourceGroupPreviousScheduledFor)
        assertEquals(scheduledFor.plusDays(1), uiState.sourceGroupNextScheduledFor)
    }

    @Test
    fun buildEditingUiState_falls_back_to_single_entry_when_rows_do_not_match_exactly() {
        val firstId = UUID.fromString("58810b58-3176-428d-b361-e93e7e492a97")
        val secondId = UUID.fromString("693ecdb0-7414-41f2-b775-a79e7b1f2abf")
        val entries = listOf(
            testMedicationLogEntry(
                uuid = firstId,
                medicine = estradiolMedicine,
                applicationType = MedicationApplicationType.ORAL,
                equivalentE2Mg = 2.0,
                sourceGroupUuid = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6"),
                appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 21, 15)),
                scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0)
            ),
            testMedicationLogEntry(
                uuid = secondId,
                medicine = estradiolMedicine,
                applicationType = MedicationApplicationType.ORAL,
                equivalentE2Mg = 2.0,
                sourceGroupUuid = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6"),
                appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 22, 0)),
                scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0)
            )
        )

        val uiState = buildEditingUiState(entries,
        )

        requireNotNull(uiState)
        assertEquals(listOf(firstId.toString()), uiState.editingEntryIds)
        assertFalse(uiState.isBulkEditing)
    }

    @Test
    fun buildEditingUiState_preserves_existing_count_for_single_counted_entry() {
        val entry = testMedicationLogEntry(
            uuid = UUID.fromString("3ed5b4b7-fca2-4dff-ae06-e74cb15508a9"),
            medicine = estradiolMedicine,
            applicationType = MedicationApplicationType.ORAL,
            equivalentE2Mg = 2.0,
            sourceGroupUuid = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6"),
            appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 21, 15)),
            scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0),
            count = 2
        )

        val uiState = buildEditingUiState(listOf(entry),
        )

        requireNotNull(uiState)
        assertEquals(listOf(entry.uuid.toString()), uiState.editingEntryIds)
        assertEquals(2, uiState.count)
        assertFalse(uiState.isBulkEditing)
    }

    @Test
    fun buildEditingUiState_locks_count_editing_for_group_linked_entries() {
        val entry = testMedicationLogEntry(
            uuid = UUID.fromString("8b41b3a6-0d87-4f4f-94e2-d3f4a5b6c7d8"),
            medicine = estradiolMedicine,
            applicationType = MedicationApplicationType.ORAL,
            equivalentE2Mg = 2.0,
            sourceGroupUuid = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6"),
            appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 21, 15)),
            count = 2
        )

        val uiState = buildEditingUiState(listOf(entry),
        )

        requireNotNull(uiState)
        assertEquals(2, uiState.count)
    }

    @Test
    fun buildEditingUiState_coerces_unsupported_routes_to_count_one() {
        // GEL_CONTAINER is "one bottle dispenses N grams per dose" — count is
        // not a per-occurrence axis. (GEL_SACHET is the sibling preparation
        // where N sachets at once IS a real choice, so it now keeps the count.)
        val entry = testMedicationLogEntry(
            uuid = UUID.fromString("62f549eb-3870-4ce8-b476-6dd44759d78d"),
            medicine = testMedicine(
                key = MedicationKey.ESTRADIOL_GEL,
                preparation = MedicinePreparation.GelContainer(
                    concentrationPercent = 0.06,
                    containerWeightGrams = 80.0,
                ),
            ),
            applicationType = MedicationApplicationType.GEL,
            doseInstruction = DoseInstruction.WeightGrams(1.25),
            equivalentE2Mg = 5.0,
            sourceGroupUuid = null,
            appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 21, 15)),
            count = 3
        )

        val uiState = buildEditingUiState(listOf(entry),
        )

        requireNotNull(uiState)
        assertEquals(1, uiState.count)
    }

    @Test
    fun buildEditingUiState_preserves_count_for_gel_sachet() {
        // Per-occurrence "N sachets at once" is a real choice; the calculator
        // already multiplies the WholeUnit dose by count, so the editor
        // surfaces the saved value instead of coercing it to 1.
        val entry = testMedicationLogEntry(
            uuid = UUID.fromString("9c5a4e6d-8aaf-4f5c-9b41-f0a55b85d4fa"),
            medicine = testMedicine(
                key = MedicationKey.ESTRADIOL_GEL,
                preparation = MedicinePreparation.GelSachet(
                    concentrationPercent = 0.06,
                    sachetWeightGrams = 1.0,
                ),
            ),
            applicationType = MedicationApplicationType.GEL,
            doseInstruction = DoseInstruction.WholeUnit,
            equivalentE2Mg = 5.0,
            sourceGroupUuid = null,
            appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 21, 15)),
            count = 3
        )

        val uiState = buildEditingUiState(listOf(entry),
        )

        requireNotNull(uiState)
        assertEquals(3, uiState.count)
    }

    @Test
    fun medicationLogEntryUiState_allows_delete_only_while_editing() {
        assertFalse(MedicationLogEntryUiState().canDelete)
        assertTrue(
            MedicationLogEntryUiState(
                editingEntryIds = listOf(
                    UUID.fromString("3885b7c7-45db-44ae-b512-429145f3bc6f").toString()
                )
            ).canDelete
        )
    }

    @Test
    fun buildQuickLogUiState_uses_planned_dose_metadata() {
        val groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6")
        val group = testMedicationGroup(
            groupId = groupId,
            name = "Nightly estradiol",
            colorKey = MedicationGroupColorKey.INDIGO
        )
        val medicine = estradiolMedicine
        val doseInstruction = DoseInstruction.TabletFraction(1, 1)
        val scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0)
        val appliedAt = LocalDateTime.of(2026, 4, 22, 21, 15, 30).atZone(ZoneOffset.UTC)

        val uiState = buildQuickLogUiState(
            groupId = groupId,
            group = group,
            scheduledFor = scheduledFor,
            medicine = medicine,
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = doseInstruction,
            medicationCount = 2,
            appliedAt = appliedAt,
        )

        assertEquals(groupId, uiState.sourceGroupUuid)
        assertEquals("Nightly estradiol", uiState.sourceGroupName)
        assertEquals(MedicationGroupColorKey.INDIGO, uiState.sourceGroupColorKey)
        assertEquals(scheduledFor, uiState.scheduledFor)
        assertEquals(LocalDateTime.of(2026, 4, 21, 21, 0), uiState.sourceGroupPreviousScheduledFor)
        assertEquals(LocalDateTime.of(2026, 4, 23, 21, 0), uiState.sourceGroupNextScheduledFor)
        assertEquals(2, uiState.count)
        assertEquals(LocalDate.of(2026, 4, 22), uiState.appliedDate)
        assertEquals(LocalTime.of(21, 15), uiState.appliedTime)
        assertFalse(uiState.canDelete)
    }

    @Test
    fun buildQuickLogUiState_usesPatchOffPreparationForNullMedicinePatchOff() {
        val uiState = buildQuickLogUiState(
            groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6"),
            group = null,
            scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0),
            medicine = null,
            applicationType = MedicationApplicationType.PATCH_OFF,
            doseInstruction = DoseInstruction.Noop,
            medicationCount = 1,
            appliedAt = LocalDateTime.of(2026, 4, 22, 21, 15).atZone(ZoneOffset.UTC),
        )

        assertEquals(
            MedicinePreparationType.PATCH_OFF,
            uiState.doseInstructionDraft.preparationType
        )
    }

    @Test
    fun allowsActualDoseDelta_trueForMultiUseVialNewLog() {
        val uiState = buildQuickLogUiState(
            groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6"),
            group = null,
            scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0),
            medicine = testMedicine(
                preparation = MedicinePreparation.InjectionMultiUseVial(
                    concentrationMgPerMl = 40.0,
                    vialVolumeMl = 5.0,
                ),
            ),
            applicationType = MedicationApplicationType.INJECTION,
            doseInstruction = DoseInstruction.VolumeMl(0.2),
            medicationCount = 1,
            appliedAt = LocalDateTime.of(2026, 4, 22, 21, 15).atZone(ZoneOffset.UTC),
        )

        assertTrue(uiState.allowsActualDoseDelta)
        assertEquals(
            0.2,
            uiState.effectiveActualAmount ?: error("Missing effective actual amount"),
            0.0
        )
    }

    @Test
    fun allowsActualDoseDelta_falseWhenEditing() {
        val entry = testMedicationLogEntry(
            medicine = testMedicine(
                preparation = MedicinePreparation.GelContainer(
                    concentrationPercent = 0.06,
                    containerWeightGrams = 80.0,
                ),
            ),
            applicationType = MedicationApplicationType.GEL,
            doseInstruction = DoseInstruction.WeightGrams(1.0),
            equivalentE2Mg = 0.6,
            sourceGroupUuid = null,
            appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 21, 15)),
        )

        val uiState = buildEditingUiState(listOf(entry),
        )

        requireNotNull(uiState)
        assertFalse(uiState.allowsActualDoseDelta)
        assertEquals(
            1.0,
            uiState.effectiveActualAmount ?: error("Missing effective actual amount"),
            0.0
        )
    }

    @Test
    fun setDoseAmountDelta_clampsActualAboveZero() = runTest {
        val groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6")
        every { medicationGroupRepository.getCachedGroup(groupId) } returns testMedicationGroup(
            groupId = groupId,
            name = "Nightly estradiol",
            colorKey = MedicationGroupColorKey.INDIGO,
        )
        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicineStockRepository = medicineStockRepository,
        )
        viewModel.initializeQuickLog(
            groupId = groupId,
            scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0),
            medicine = testMedicine(
                preparation = MedicinePreparation.InjectionMultiUseVial(
                    concentrationMgPerMl = 40.0,
                    vialVolumeMl = 5.0,
                ),
            ),
            applicationType = MedicationApplicationType.INJECTION,
            doseInstruction = DoseInstruction.VolumeMl(0.2),
            medicationCount = 1,
        )

        viewModel.setDoseAmountDelta(-999.0)

        val uiState = viewModel.uiState.value
        assertEquals(
            0.1,
            uiState.effectiveActualAmount ?: error("Missing effective actual amount"),
            1e-12,
        )
        assertEquals(
            -0.1,
            uiState.doseAmountDelta ?: error("Missing dose amount delta"),
            0.0,
        )
    }

    @Test
    fun setDoseAmountDelta_storesSanitizedDeltaForMeasuredForm() = runTest {
        val groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6")
        val scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0)
        val medicine = testMedicine(
            preparation = MedicinePreparation.InjectionMultiUseVial(
                concentrationMgPerMl = 40.0,
                vialVolumeMl = 5.0,
            ),
        )
        every { medicationGroupRepository.getCachedGroup(groupId) } returns testMedicationGroup(
            groupId = groupId,
            name = "Nightly estradiol",
            colorKey = MedicationGroupColorKey.INDIGO,
        )
        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicineStockRepository = medicineStockRepository,
        )
        viewModel.initializeQuickLog(
            groupId = groupId,
            scheduleTimeUuid = null,
            scheduledFor = scheduledFor,
            medicine = medicine,
            applicationType = MedicationApplicationType.INJECTION,
            doseInstruction = DoseInstruction.VolumeMl(0.5),
            medicationCount = 1,
        )
        advanceUntilIdle()

        viewModel.setDoseAmountDelta(0.05)
        assertEquals(0.05, viewModel.uiState.value.doseAmountDelta!!, 1e-9)

        viewModel.setDoseAmountDelta(0.0)
        assertNull(viewModel.uiState.value.doseAmountDelta)
    }

    @Test
    fun saveEntry_forMultiUseVialQuickLog_afterDoseDeltaPassesDelta() = runTest {
        val groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6")
        val scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0)
        val medicine = testMedicine(
            preparation = MedicinePreparation.InjectionMultiUseVial(
                concentrationMgPerMl = 40.0,
                vialVolumeMl = 5.0,
            ),
        )
        val doseInstruction = DoseInstruction.VolumeMl(0.2)
        every { medicationGroupRepository.getCachedGroup(groupId) } returns testMedicationGroup(
            groupId = groupId,
            name = "Nightly estradiol",
            colorKey = MedicationGroupColorKey.INDIGO,
        )
        coEvery {
            medicationLogRepository.saveEntry(
                uuid = null,
                medicineUuid = medicine.uuid,
                applicationType = MedicationApplicationType.INJECTION,
                doseInstruction = doseInstruction,
                sourceGroupUuid = groupId,
                scheduleTimeUuid = null,
                appliedAt = any(),
                scheduledFor = scheduledFor,
                count = 1,
                appliedAtTimeZoneId = any(),
                doseAmountDelta = match { abs(it - 0.1) < 1e-12 },
            )
        } returns Unit
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit
        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicineStockRepository = medicineStockRepository,
        )
        viewModel.initializeQuickLog(
            groupId = groupId,
            scheduledFor = scheduledFor,
            medicine = medicine,
            applicationType = MedicationApplicationType.INJECTION,
            doseInstruction = doseInstruction,
            medicationCount = 1,
        )
        advanceUntilIdle()
        viewModel.updateAppliedDate(scheduledFor.toLocalDate())
        viewModel.updateAppliedTime(scheduledFor.toLocalTime().plusMinutes(15))

        viewModel.setDoseAmountDelta(0.1)
        viewModel.saveEntry()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isSaved)
        coVerify(exactly = 1) {
            medicationLogRepository.saveEntry(
                uuid = null,
                medicineUuid = medicine.uuid,
                applicationType = MedicationApplicationType.INJECTION,
                doseInstruction = doseInstruction,
                sourceGroupUuid = groupId,
                scheduleTimeUuid = null,
                appliedAt = any(),
                scheduledFor = scheduledFor,
                count = 1,
                appliedAtTimeZoneId = any(),
                doseAmountDelta = match { abs(it - 0.1) < 1e-12 },
            )
        }
    }

    @Test
    fun selectedStockProjection_staysFrozenDuringInFlightSave() = runTest {
        val entryId = UUID.fromString("fe0f5e91-9ad9-484d-9a21-46a74167e2f8")
        val entry = testMedicationLogEntry(
            uuid = entryId,
            medicine = estradiolMedicine,
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = DoseInstruction.TabletFraction(1, 1),
            equivalentE2Mg = 2.0,
            sourceGroupUuid = null,
            appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 21, 15)),
        )
        val beforeSaveProjection = stockProjection(
            medicine = estradiolMedicine,
            unitsRemaining = 4.0,
        )
        val afterSaveProjection = stockProjection(
            medicine = estradiolMedicine.copy(
                stock = estradiolMedicine.stock.copy(unitsRemaining = 3.0),
            ),
            unitsRemaining = 3.0,
        )
        val stockProjections = MutableStateFlow(listOf(beforeSaveProjection))
        val saveStarted = CompletableDeferred<Unit>()
        val finishSave = CompletableDeferred<Unit>()
        every { medicineStockRepository.getCachedProjections() } returns listOf(beforeSaveProjection)
        every { medicineStockRepository.observeProjections() } returns stockProjections
        coEvery { medicationLogRepository.getEntries(listOf(entryId)) } returns listOf(entry)
        coEvery {
            medicationLogRepository.saveEntry(
                uuid = entryId,
                medicineUuid = estradiolMedicine.uuid,
                applicationType = MedicationApplicationType.ORAL,
                doseInstruction = DoseInstruction.TabletFraction(1, 1),
                sourceGroupUuid = null,
                scheduleTimeUuid = null,
                appliedAt = any(),
                scheduledFor = null,
                count = 1,
                appliedAtTimeZoneId = any(),
            )
        } coAnswers {
            saveStarted.complete(Unit)
            finishSave.await()
        }
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit

        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicineStockRepository = medicineStockRepository,
        )
        viewModel.initialize(entryIds = listOf(entryId.toString()))
        advanceUntilIdle()
        assertEquals(beforeSaveProjection, viewModel.uiState.value.selectedStockProjection)

        viewModel.saveEntry()
        advanceUntilIdle()
        saveStarted.await()
        assertTrue(viewModel.uiState.value.isSaving)

        stockProjections.value = listOf(afterSaveProjection)
        advanceUntilIdle()

        assertEquals(beforeSaveProjection, viewModel.uiState.value.selectedStockProjection)

        finishSave.complete(Unit)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isSaved)
        assertEquals(beforeSaveProjection, viewModel.uiState.value.selectedStockProjection)
    }

    @Test
    fun selectedStockProjection_staysFrozenDuringInFlightGroupLinkedSave() = runTest {
        val groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6")
        val scheduledFor = LocalDateTime.now().withSecond(0).withNano(0)
        val beforeSaveProjection = stockProjection(
            medicine = estradiolMedicine,
            unitsRemaining = 4.0,
        )
        val afterSaveProjection = stockProjection(
            medicine = estradiolMedicine.copy(
                stock = estradiolMedicine.stock.copy(unitsRemaining = 3.0),
            ),
            unitsRemaining = 3.0,
        )
        val stockProjections = MutableStateFlow(listOf(beforeSaveProjection))
        val saveStarted = CompletableDeferred<Unit>()
        val finishSave = CompletableDeferred<Unit>()
        every { medicineStockRepository.observeProjections() } returns stockProjections
        every { medicationGroupRepository.getCachedGroup(groupId) } returns testMedicationGroup(
            groupId = groupId,
            name = "Evening",
            colorKey = MedicationGroupColorKey.INDIGO,
        )
        coEvery {
            medicationLogRepository.saveEntry(
                uuid = null,
                medicineUuid = estradiolMedicine.uuid,
                applicationType = MedicationApplicationType.ORAL,
                doseInstruction = DoseInstruction.TabletFraction(1, 1),
                sourceGroupUuid = groupId,
                scheduleTimeUuid = null,
                appliedAt = any(),
                scheduledFor = scheduledFor,
                count = 1,
                appliedAtTimeZoneId = any(),
            )
        } coAnswers {
            saveStarted.complete(Unit)
            finishSave.await()
        }

        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicineStockRepository = medicineStockRepository,
        )
        viewModel.initializeQuickLog(
            groupId = groupId,
            scheduledFor = scheduledFor,
            medicine = estradiolMedicine,
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = DoseInstruction.TabletFraction(1, 1),
            medicationCount = 1,
        )
        advanceUntilIdle()

        assertEquals(beforeSaveProjection, viewModel.uiState.value.selectedStockProjection)

        viewModel.saveEntry()
        advanceUntilIdle()
        saveStarted.await()
        assertTrue(viewModel.uiState.value.isSaving)

        stockProjections.value = listOf(afterSaveProjection)
        advanceUntilIdle()

        assertEquals(beforeSaveProjection, viewModel.uiState.value.selectedStockProjection)

        finishSave.complete(Unit)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isSaved)
        assertEquals(beforeSaveProjection, viewModel.uiState.value.selectedStockProjection)
    }

    @Test
    fun scheduleFulfillmentWindow_excludes_exact_previous_and_next_dose_offsets() {
        val scheduledFor = LocalDateTime.of(2026, 4, 22, 9, 0)
        val previousScheduledFor = LocalDateTime.of(2026, 4, 22, 7, 0)
        val nextScheduledFor = LocalDateTime.of(2026, 4, 22, 13, 0)

        assertEquals(
            Duration.ofHours(2),
            scheduleFulfillmentAllowedOffset(
                scheduledFor = scheduledFor,
                adjacentScheduledFor = nextScheduledFor,
                zoneId = ZoneOffset.UTC,
            )
        )
        assertEquals(
            Duration.ofHours(1),
            scheduleFulfillmentAllowedOffset(
                scheduledFor = scheduledFor,
                adjacentScheduledFor = previousScheduledFor,
                zoneId = ZoneOffset.UTC,
            )
        )
        assertTrue(
            shouldWarnScheduleWillNotBeFulfilled(
                sourceGroupUuid = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6"),
                scheduledFor = scheduledFor,
                sourceGroupPreviousScheduledFor = previousScheduledFor,
                sourceGroupNextScheduledFor = nextScheduledFor,
                appliedAt = LocalDateTime.of(2026, 4, 22, 8, 0).atZone(ZoneOffset.UTC)
            )
        )
        assertFalse(
            shouldWarnScheduleWillNotBeFulfilled(
                sourceGroupUuid = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6"),
                scheduledFor = scheduledFor,
                sourceGroupPreviousScheduledFor = previousScheduledFor,
                sourceGroupNextScheduledFor = nextScheduledFor,
                appliedAt = LocalDateTime.of(2026, 4, 22, 8, 0, 1).atZone(ZoneOffset.UTC)
            )
        )
        assertTrue(
            shouldWarnScheduleWillNotBeFulfilled(
                sourceGroupUuid = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6"),
                scheduledFor = scheduledFor,
                sourceGroupPreviousScheduledFor = previousScheduledFor,
                sourceGroupNextScheduledFor = nextScheduledFor,
                appliedAt = LocalDateTime.of(2026, 4, 22, 7, 59).atZone(ZoneOffset.UTC)
            )
        )
        assertTrue(
            shouldWarnScheduleWillNotBeFulfilled(
                sourceGroupUuid = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6"),
                scheduledFor = scheduledFor,
                sourceGroupPreviousScheduledFor = previousScheduledFor,
                sourceGroupNextScheduledFor = nextScheduledFor,
                appliedAt = LocalDateTime.of(2026, 4, 22, 11, 0).atZone(ZoneOffset.UTC)
            )
        )
        assertFalse(
            shouldWarnScheduleWillNotBeFulfilled(
                sourceGroupUuid = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6"),
                scheduledFor = scheduledFor,
                sourceGroupPreviousScheduledFor = previousScheduledFor,
                sourceGroupNextScheduledFor = nextScheduledFor,
                appliedAt = LocalDateTime.of(2026, 4, 22, 10, 59, 59).atZone(ZoneOffset.UTC)
            )
        )
        assertTrue(
            shouldWarnScheduleWillNotBeFulfilled(
                sourceGroupUuid = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6"),
                scheduledFor = scheduledFor,
                sourceGroupPreviousScheduledFor = previousScheduledFor,
                sourceGroupNextScheduledFor = nextScheduledFor,
                appliedAt = LocalDateTime.of(2026, 4, 22, 11, 1).atZone(ZoneOffset.UTC)
            )
        )
    }

    @Test
    fun scheduleFulfillmentWindow_falls_back_to_next_dose_when_previous_is_missing() {
        val groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6")
        val scheduledFor = LocalDateTime.of(2026, 4, 22, 9, 0)
        val nextScheduledFor = LocalDateTime.of(2026, 4, 22, 13, 0)

        assertTrue(
            shouldWarnScheduleWillNotBeFulfilled(
                sourceGroupUuid = groupId,
                scheduledFor = scheduledFor,
                sourceGroupPreviousScheduledFor = null,
                sourceGroupNextScheduledFor = nextScheduledFor,
                appliedAt = LocalDateTime.of(2026, 4, 22, 7, 0).atZone(ZoneOffset.UTC)
            )
        )
        assertFalse(
            shouldWarnScheduleWillNotBeFulfilled(
                sourceGroupUuid = groupId,
                scheduledFor = scheduledFor,
                sourceGroupPreviousScheduledFor = null,
                sourceGroupNextScheduledFor = nextScheduledFor,
                appliedAt = LocalDateTime.of(2026, 4, 22, 7, 0, 1).atZone(ZoneOffset.UTC)
            )
        )
        assertTrue(
            shouldWarnScheduleWillNotBeFulfilled(
                sourceGroupUuid = groupId,
                scheduledFor = scheduledFor,
                sourceGroupPreviousScheduledFor = null,
                sourceGroupNextScheduledFor = nextScheduledFor,
                appliedAt = LocalDateTime.of(2026, 4, 22, 6, 59).atZone(ZoneOffset.UTC)
            )
        )
    }

    @Test
    fun scheduleFulfillmentAllowedOffset_caps_at_twenty_four_hours() {
        val scheduledFor = LocalDateTime.of(2026, 4, 22, 9, 0)

        assertEquals(
            Duration.ofHours(24),
            scheduleFulfillmentAllowedOffset(
                scheduledFor = scheduledFor,
                adjacentScheduledFor = LocalDateTime.of(2026, 4, 25, 9, 0),
                zoneId = ZoneOffset.UTC,
            )
        )
    }

    @Test
    fun initializeQuickLog_uses_cached_group_metadata_immediately() = runTest {
        val groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6")
        val group = testMedicationGroup(
            groupId = groupId,
            name = "Nightly estradiol",
            colorKey = MedicationGroupColorKey.INDIGO
        )
        val medicine = estradiolMedicine
        val doseInstruction = DoseInstruction.TabletFraction(1, 1)
        every { medicationGroupRepository.getCachedGroup(groupId) } returns group

        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicineStockRepository = medicineStockRepository,
        )
        viewModel.initializeQuickLog(
            groupId = groupId,
            scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0),
            medicine = medicine,
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = doseInstruction,
            medicationCount = 2
        )

        val uiState = viewModel.uiState.value
        assertFalse(uiState.isLoading)
        assertEquals(groupId, uiState.sourceGroupUuid)
        assertEquals("Nightly estradiol", uiState.sourceGroupName)
        assertEquals(2, uiState.count)
    }

    @Test
    fun initialize_uses_editSnapshotBeforeRoomEntryLoads() = runTest {
        val groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6")
        val entryId = UUID.fromString("59c02f09-381d-47df-8512-cf3af70d4eaf")
        val scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0)
        val entry = testMedicationLogEntry(
            uuid = entryId,
            medicine = estradiolMedicine,
            applicationType = MedicationApplicationType.ORAL,
            equivalentE2Mg = 2.0,
            sourceGroupUuid = groupId,
            appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 21, 15)),
            scheduledFor = scheduledFor,
        )
        coEvery { medicationLogRepository.getEntries(listOf(entryId)) } returns emptyList()

        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicineStockRepository = medicineStockRepository,
        )
        viewModel.initialize(
            entryIds = listOf(entryId.toString()),
            editSnapshot = MedicationLogEntryEditSnapshot(
                entries = listOf(entry),
                sourceGroupName = "Snapshot estradiol",
                sourceGroupColorKey = MedicationGroupColorKey.PLUM,
                sourceGroupPreviousScheduledFor = scheduledFor.minusDays(1),
                sourceGroupNextScheduledFor = scheduledFor.plusDays(1),
            ),
        )

        val initialState = viewModel.uiState.value
        assertTrue(initialState.isLoading)
        assertEquals(listOf(entryId.toString()), initialState.editingEntryIds)
        assertEquals(groupId, initialState.sourceGroupUuid)
        assertEquals("Snapshot estradiol", initialState.sourceGroupName)
        assertEquals(MedicationGroupColorKey.PLUM, initialState.sourceGroupColorKey)

        advanceUntilIdle()

        val fallbackState = viewModel.uiState.value
        assertFalse(fallbackState.isLoading)
        assertEquals("Snapshot estradiol", fallbackState.sourceGroupName)
        assertEquals(groupId, fallbackState.sourceGroupUuid)
    }

    // Home opens the editor from a snapshot: what is changed before Room answers is the one saved.
    @Test
    fun initialize_keepsEditsMadeBeforeTheRecordLoads() = runTest {
        val entryId = UUID.fromString("0d4f6a43-37c1-4d55-9d8c-53a8b1d3f0e1")
        val patch = testMedicine(
            key = MedicationKey.ESTRADIOL_PATCH,
            preparation = MedicinePreparation.Patch(MedicinePreparation.PatchSpecification.TotalMg(valueMg = 4.0)),
        )
        val entry = testMedicationLogEntry(
            uuid = entryId,
            medicine = patch,
            applicationType = MedicationApplicationType.PATCH_ON,
            doseInstruction = DoseInstruction.WholeUnit,
            sourceGroupUuid = null,
            appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 21, 0)),
        ).copy(patchWearHours = 84.0)
        coEvery { medicationLogRepository.getEntries(listOf(entryId)) } returns listOf(entry)

        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicineStockRepository = medicineStockRepository,
        )
        viewModel.initialize(
            entryIds = listOf(entryId.toString()),
            editSnapshot = MedicationLogEntryEditSnapshot(entries = listOf(entry)),
        )
        assertEquals(84.0, viewModel.uiState.value.patchWear.hours)
        viewModel.setPatchWear(viewModel.uiState.value.patchWear.picked(168.0))
        viewModel.updateAppliedTime(LocalTime.of(20, 30))
        val removedAt = testInstant(LocalDateTime.of(2026, 4, 23, 8, 0))
        viewModel.setPatchRemovedAt(removedAt)

        advanceUntilIdle()

        val loaded = viewModel.uiState.value
        assertFalse(loaded.isLoading)
        assertEquals(168.0, loaded.patchWear.hours)
        assertEquals(LocalTime.of(20, 30), loaded.appliedTime)
        assertEquals(LocalDate.of(2026, 4, 22), loaded.appliedDate)
        assertEquals(removedAt, loaded.patchRemovedAtDraft)
    }

    @Test
    fun initializeQuickLog_uses_snapshot_group_metadata_beforeRepositoryGroupLoads() = runTest {
        val groupId = UUID.fromString("b6a391e2-c448-4d08-95a1-3451c7bf4060")
        val scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0)
        val previousScheduledFor = LocalDateTime.of(2026, 4, 21, 21, 0)
        val nextScheduledFor = LocalDateTime.of(2026, 4, 23, 21, 0)
        val medicine = estradiolMedicine
        val doseInstruction = DoseInstruction.TabletFraction(1, 1)
        every { medicationGroupRepository.getCachedGroup(groupId) } returns null
        coEvery { medicationGroupRepository.getGroup(groupId) } returns null

        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicineStockRepository = medicineStockRepository,
        )
        viewModel.initializeQuickLog(
            groupId = groupId,
            scheduledFor = scheduledFor,
            medicine = medicine,
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = doseInstruction,
            medicationCount = 2,
            sourceGroupName = "Snapshot estradiol",
            sourceGroupColorKey = MedicationGroupColorKey.PLUM,
            sourceGroupPreviousScheduledFor = previousScheduledFor,
            sourceGroupNextScheduledFor = nextScheduledFor,
        )

        val initialState = viewModel.uiState.value
        assertFalse(initialState.isLoading)
        assertEquals(groupId, initialState.sourceGroupUuid)
        assertEquals("Snapshot estradiol", initialState.sourceGroupName)
        assertEquals(MedicationGroupColorKey.PLUM, initialState.sourceGroupColorKey)
        assertEquals(previousScheduledFor, initialState.sourceGroupPreviousScheduledFor)
        assertEquals(nextScheduledFor, initialState.sourceGroupNextScheduledFor)
        assertEquals(2, initialState.count)

        advanceUntilIdle()

        val resolvedState = viewModel.uiState.value
        assertFalse(resolvedState.isLoading)
        assertFalse(resolvedState.isSaved)
        assertEquals("Snapshot estradiol", resolvedState.sourceGroupName)
        assertEquals(MedicationGroupColorKey.PLUM, resolvedState.sourceGroupColorKey)
    }

    @Test
    fun saveEntry_whileLoading_defersWriteUntilRoomReturns() = runTest {
        val groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6")
        val entryId = UUID.fromString("59c02f09-381d-47df-8512-cf3af70d4eaf")
        val scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0)
        val medicine = estradiolMedicine
        val doseInstruction = DoseInstruction.TabletFraction(1, 1)
        val entry = testMedicationLogEntry(
            uuid = entryId,
            medicine = medicine,
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = doseInstruction,
            equivalentE2Mg = 2.0,
            sourceGroupUuid = groupId,
            appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 21, 15)),
            scheduledFor = scheduledFor,
        )
        coEvery { medicationLogRepository.getEntries(listOf(entryId)) } returns listOf(entry)
        coEvery { medicationGroupRepository.getGroup(groupId) } returns null
        coEvery {
            medicationLogRepository.saveEntry(
                uuid = entryId,
                medicineUuid = medicine.uuid,
                applicationType = MedicationApplicationType.ORAL,
                doseInstruction = doseInstruction,
                sourceGroupUuid = groupId,
                appliedAt = any(),
                scheduledFor = scheduledFor,
                count = 1,
            )
        } returns Unit
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit

        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicineStockRepository = medicineStockRepository,
        )
        viewModel.initialize(
            entryIds = listOf(entryId.toString()),
            editSnapshot = MedicationLogEntryEditSnapshot(
                entries = listOf(entry),
                sourceGroupName = "Snapshot estradiol",
                sourceGroupColorKey = MedicationGroupColorKey.PLUM,
            ),
        )
        viewModel.saveEntry()

        val queuedState = viewModel.uiState.value
        assertTrue(queuedState.isLoading)
        assertTrue(queuedState.isSaving)
        assertFalse(queuedState.isSaved)
        coVerify(exactly = 0) {
            medicationLogRepository.saveEntry(
                uuid = any(),
                medicineUuid = any(),
                applicationType = any(),
                doseInstruction = any(),
                sourceGroupUuid = any(),
                appliedAt = any(),
                scheduledFor = any(),
                count = any(),
            )
        }

        advanceUntilIdle()

        val finalState = viewModel.uiState.value
        assertFalse(finalState.isLoading)
        assertFalse(finalState.isSaving)
        assertTrue(finalState.isSaved)
        assertNull(finalState.saveEntryResult)
        coVerify(exactly = 1) {
            medicationLogRepository.saveEntry(
                uuid = entryId,
                medicineUuid = medicine.uuid,
                applicationType = MedicationApplicationType.ORAL,
                doseInstruction = doseInstruction,
                sourceGroupUuid = groupId,
                appliedAt = any(),
                scheduledFor = scheduledFor,
                count = 1,
            )
        }
    }

    @Test
    fun saveEntry_whileLoading_abortsWithFailureWhenEntryGoneFromRoom() = runTest {
        val groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6")
        val entryId = UUID.fromString("59c02f09-381d-47df-8512-cf3af70d4eaf")
        val scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0)
        val medicine = estradiolMedicine
        val doseInstruction = DoseInstruction.TabletFraction(1, 1)
        val entry = testMedicationLogEntry(
            uuid = entryId,
            medicine = medicine,
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = doseInstruction,
            equivalentE2Mg = 2.0,
            sourceGroupUuid = groupId,
            appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 21, 15)),
            scheduledFor = scheduledFor,
        )
        coEvery { medicationLogRepository.getEntries(listOf(entryId)) } returns emptyList()

        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicineStockRepository = medicineStockRepository,
        )
        viewModel.initialize(
            entryIds = listOf(entryId.toString()),
            editSnapshot = MedicationLogEntryEditSnapshot(
                entries = listOf(entry),
                sourceGroupName = "Snapshot estradiol",
                sourceGroupColorKey = MedicationGroupColorKey.PLUM,
            ),
        )
        viewModel.saveEntry()
        advanceUntilIdle()

        val finalState = viewModel.uiState.value
        assertFalse(finalState.isLoading)
        assertFalse(finalState.isSaving)
        assertFalse(finalState.isSaved)
        assertEquals(SaveEntryResult.FAILURE, finalState.saveEntryResult)
        coVerify(exactly = 0) {
            medicationLogRepository.saveEntry(
                uuid = any(),
                medicineUuid = any(),
                applicationType = any(),
                doseInstruction = any(),
                sourceGroupUuid = any(),
                appliedAt = any(),
                scheduledFor = any(),
                count = any(),
            )
        }
    }

    @Test
    fun saveEntry_forQuickLog_whileLoading_defersWriteUntilGroupResolves() = runTest {
        val groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6")
        val scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0)
        val group = testMedicationGroup(
            groupId = groupId,
            name = "Nightly estradiol",
            colorKey = MedicationGroupColorKey.INDIGO,
        )
        val medicine = estradiolMedicine
        val doseInstruction = DoseInstruction.TabletFraction(1, 1)
        every { medicationGroupRepository.getCachedGroup(groupId) } returns null
        coEvery { medicationGroupRepository.getGroup(groupId) } returns group
        coEvery {
            medicationLogRepository.saveEntry(
                uuid = null,
                medicineUuid = medicine.uuid,
                applicationType = MedicationApplicationType.ORAL,
                doseInstruction = doseInstruction,
                sourceGroupUuid = groupId,
                appliedAt = any(),
                scheduledFor = scheduledFor,
                count = 2,
            )
        } returns Unit
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit

        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicineStockRepository = medicineStockRepository,
        )
        viewModel.initializeQuickLog(
            groupId = groupId,
            scheduledFor = scheduledFor,
            medicine = medicine,
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = doseInstruction,
            medicationCount = 2,
        )
        viewModel.updateAppliedDate(scheduledFor.toLocalDate())
        viewModel.updateAppliedTime(scheduledFor.toLocalTime().plusMinutes(15))
        viewModel.saveEntry()

        val queuedState = viewModel.uiState.value
        assertTrue(queuedState.isLoading)
        assertTrue(queuedState.isSaving)
        assertFalse(queuedState.isSaved)
        coVerify(exactly = 0) {
            medicationLogRepository.saveEntry(
                uuid = any(),
                medicineUuid = any(),
                applicationType = any(),
                doseInstruction = any(),
                sourceGroupUuid = any(),
                appliedAt = any(),
                scheduledFor = any(),
                count = any(),
            )
        }

        advanceUntilIdle()

        val finalState = viewModel.uiState.value
        assertFalse(finalState.isLoading)
        assertFalse(finalState.isSaving)
        assertTrue(finalState.isSaved)
        coVerify(exactly = 1) {
            medicationLogRepository.saveEntry(
                uuid = null,
                medicineUuid = medicine.uuid,
                applicationType = MedicationApplicationType.ORAL,
                doseInstruction = doseInstruction,
                sourceGroupUuid = groupId,
                appliedAt = any(),
                scheduledFor = scheduledFor,
                count = 2,
            )
        }
    }

    @Test
    fun saveEntry_forQuickLog_createsScheduledGroupEntry() = runTest {
        val groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6")
        val scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0)
        val group = testMedicationGroup(
            groupId = groupId,
            name = "Nightly estradiol",
            colorKey = MedicationGroupColorKey.INDIGO
        )
        val medicine = estradiolMedicine
        val doseInstruction = DoseInstruction.TabletFraction(1, 1)
        every { medicationGroupRepository.getCachedGroup(groupId) } returns group
        coEvery {
            medicationLogRepository.saveEntry(
                uuid = null,
                medicineUuid = medicine.uuid,
                applicationType = MedicationApplicationType.ORAL,
                doseInstruction = doseInstruction,
                sourceGroupUuid = groupId,
                appliedAt = any(),
                scheduledFor = scheduledFor,
                count = 2,
            )
        } returns Unit
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit

        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicineStockRepository = medicineStockRepository,
        )
        viewModel.initializeQuickLog(
            groupId = groupId,
            scheduledFor = scheduledFor,
            medicine = medicine,
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = doseInstruction,
            medicationCount = 2
        )
        advanceUntilIdle()
        viewModel.updateAppliedDate(scheduledFor.toLocalDate())
        viewModel.updateAppliedTime(scheduledFor.toLocalTime().plusMinutes(15))

        viewModel.saveEntry()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isSaved)
        coVerify(exactly = 1) {
            medicationLogRepository.saveEntry(
                uuid = null,
                medicineUuid = medicine.uuid,
                applicationType = MedicationApplicationType.ORAL,
                doseInstruction = doseInstruction,
                sourceGroupUuid = groupId,
                appliedAt = any(),
                scheduledFor = scheduledFor,
                count = 2,
            )
        }
        coVerify(exactly = 1) { medicationReminderScheduler.rescheduleAll(any()) }
    }

    @Test
    fun saveEntry_afterSuccessfulSaveSetsPostLogStockWarningWhenLoggedMedicineBecomesUserLow() =
        runTest {
            val groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6")
            val scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0)
            val group = testMedicationGroup(
                groupId = groupId,
                name = "Nightly estradiol",
                colorKey = MedicationGroupColorKey.INDIGO
            )
            val medicine = estradiolMedicine
            val doseInstruction = DoseInstruction.TabletFraction(1, 1)
            every { medicationGroupRepository.getCachedGroup(groupId) } returns group
            coEvery {
                medicationLogRepository.saveEntry(
                    uuid = null,
                    medicineUuid = medicine.uuid,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = doseInstruction,
                    sourceGroupUuid = groupId,
                    appliedAt = any(),
                    scheduledFor = scheduledFor,
                    count = 1,
                )
            } returns Unit
            // Was healthy before this log (empty baseline); the post-log drop to
            // USER_LOW is what should surface the warning.
            coEvery { medicineStockRepository.projectAllOnce(any()) } returnsMany listOf(
                emptyList(),
                listOf(
                    stockProjection(
                        medicine = medicine,
                        state = MedicineStockState.USER_LOW,
                    )
                ),
            )
            coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit

            val viewModel = MedicationLogEntryViewModel(
                medicationLogRepository = medicationLogRepository,
                medicationGroupRepository = medicationGroupRepository,
                medicationReminderScheduler = medicationReminderScheduler,
                medicineStockRepository = medicineStockRepository,
            )
            viewModel.initializeQuickLog(
                groupId = groupId,
                scheduledFor = scheduledFor,
                medicine = medicine,
                applicationType = MedicationApplicationType.ORAL,
                doseInstruction = doseInstruction,
                medicationCount = 1
            )
            advanceUntilIdle()
            viewModel.updateAppliedDate(scheduledFor.toLocalDate())
            viewModel.updateAppliedTime(scheduledFor.toLocalTime().plusMinutes(15))

            viewModel.saveEntry()
            advanceUntilIdle()

            assertEquals(
                PostLogStockWarning.Single(medicine, MedicineStockState.USER_LOW),
                viewModel.uiState.value.postLogStockWarning,
            )

            viewModel.consumePostLogStockWarning()
            assertNull(viewModel.uiState.value.postLogStockWarning)
        }

    @Test
    fun saveEntry_afterHealthySaveLeavesPostLogStockWarningNull() = runTest {
        val groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6")
        val scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0)
        val group = testMedicationGroup(
            groupId = groupId,
            name = "Nightly estradiol",
            colorKey = MedicationGroupColorKey.INDIGO
        )
        val medicine = estradiolMedicine
        val doseInstruction = DoseInstruction.TabletFraction(1, 1)
        every { medicationGroupRepository.getCachedGroup(groupId) } returns group
        coEvery {
            medicationLogRepository.saveEntry(
                uuid = null,
                medicineUuid = medicine.uuid,
                applicationType = MedicationApplicationType.ORAL,
                doseInstruction = doseInstruction,
                sourceGroupUuid = groupId,
                appliedAt = any(),
                scheduledFor = scheduledFor,
                count = 1,
            )
        } returns Unit
        coEvery { medicineStockRepository.projectAllOnce(any()) } returns listOf(
            stockProjection(
                medicine = medicine,
                state = MedicineStockState.HEALTHY,
            )
        )
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit

        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicineStockRepository = medicineStockRepository,
        )
        viewModel.initializeQuickLog(
            groupId = groupId,
            scheduledFor = scheduledFor,
            medicine = medicine,
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = doseInstruction,
            medicationCount = 1
        )
        advanceUntilIdle()
        viewModel.updateAppliedDate(scheduledFor.toLocalDate())
        viewModel.updateAppliedTime(scheduledFor.toLocalTime().plusMinutes(15))

        viewModel.saveEntry()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isSaved)
        assertNull(viewModel.uiState.value.postLogStockWarning)
    }

    @Test
    fun saveEntry_editDoesNotComputePostLogStockWarning() = runTest {
        val entryId = UUID.fromString("8cc17f1e-3343-45dd-b3ce-5c8f20686f21")
        val entry = testMedicationLogEntry(
            uuid = entryId,
            medicine = estradiolMedicine,
            applicationType = MedicationApplicationType.ORAL,
            sourceGroupUuid = null,
            appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 21, 15)),
        )
        coEvery { medicationLogRepository.getEntries(listOf(entryId)) } returns listOf(entry)
        coEvery {
            medicationLogRepository.saveEntry(
                uuid = entryId,
                medicineUuid = estradiolMedicine.uuid,
                applicationType = MedicationApplicationType.ORAL,
                doseInstruction = DoseInstruction.TabletFraction(1, 1),
                sourceGroupUuid = null,
                appliedAt = any(),
                scheduledFor = null,
                count = 1,
            )
        } returns Unit
        coEvery { medicineStockRepository.projectAllOnce(any()) } returns listOf(
            stockProjection(
                medicine = estradiolMedicine,
                state = MedicineStockState.OUT,
            )
        )
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit

        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicineStockRepository = medicineStockRepository,
        )
        viewModel.initialize(listOf(entryId.toString()))
        advanceUntilIdle()

        viewModel.saveEntry()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isSaved)
        assertNull(viewModel.uiState.value.postLogStockWarning)
        coVerify(exactly = 0) { medicineStockRepository.projectAllOnce(any()) }
    }

    @Test
    fun saveEntry_bulkEditDoesNotComputePostLogStockWarning() = runTest {
        val firstEntryId = UUID.fromString("8cc17f1e-3343-45dd-b3ce-5c8f20686f22")
        val secondEntryId = UUID.fromString("8cc17f1e-3343-45dd-b3ce-5c8f20686f23")
        val entries = listOf(
            testMedicationLogEntry(
                uuid = firstEntryId,
                medicine = estradiolMedicine,
                applicationType = MedicationApplicationType.ORAL,
                sourceGroupUuid = null,
                appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 21, 15)),
            ),
            testMedicationLogEntry(
                uuid = secondEntryId,
                medicine = estradiolMedicine,
                applicationType = MedicationApplicationType.ORAL,
                sourceGroupUuid = null,
                appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 21, 15)),
            ),
        )
        coEvery {
            medicationLogRepository.getEntries(
                listOf(
                    firstEntryId,
                    secondEntryId
                )
            )
        } returns entries
        coEvery {
            medicationLogRepository.saveEntries(
                uuids = listOf(firstEntryId, secondEntryId),
                medicineUuid = estradiolMedicine.uuid,
                applicationType = MedicationApplicationType.ORAL,
                doseInstruction = DoseInstruction.TabletFraction(1, 1),
                sourceGroupUuid = null,
                appliedAt = any(),
                scheduledFor = null,
                count = 1,
            )
        } returns Unit
        coEvery { medicineStockRepository.projectAllOnce(any()) } returns listOf(
            stockProjection(
                medicine = estradiolMedicine,
                state = MedicineStockState.OUT,
            )
        )
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit

        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicineStockRepository = medicineStockRepository,
        )
        viewModel.initialize(listOf(firstEntryId.toString(), secondEntryId.toString()))
        advanceUntilIdle()

        viewModel.saveEntry()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isSaved)
        assertNull(viewModel.uiState.value.postLogStockWarning)
        coVerify(exactly = 0) { medicineStockRepository.projectAllOnce(any()) }
    }

    @Test
    fun saveEntry_whenPostLogStockProjectionFailsStillSavesAndLeavesWarningNull() = runTest {
        val groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6")
        val scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0)
        val group = testMedicationGroup(
            groupId = groupId,
            name = "Nightly estradiol",
            colorKey = MedicationGroupColorKey.INDIGO
        )
        val medicine = estradiolMedicine
        val doseInstruction = DoseInstruction.TabletFraction(1, 1)
        every { medicationGroupRepository.getCachedGroup(groupId) } returns group
        coEvery {
            medicationLogRepository.saveEntry(
                uuid = null,
                medicineUuid = medicine.uuid,
                applicationType = MedicationApplicationType.ORAL,
                doseInstruction = doseInstruction,
                sourceGroupUuid = groupId,
                appliedAt = any(),
                scheduledFor = scheduledFor,
                count = 1,
            )
        } returns Unit
        coEvery { medicineStockRepository.projectAllOnce(any()) } throws RuntimeException("projection failed")
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit

        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicineStockRepository = medicineStockRepository,
        )
        viewModel.initializeQuickLog(
            groupId = groupId,
            scheduledFor = scheduledFor,
            medicine = medicine,
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = doseInstruction,
            medicationCount = 1
        )
        advanceUntilIdle()
        viewModel.updateAppliedDate(scheduledFor.toLocalDate())
        viewModel.updateAppliedTime(scheduledFor.toLocalTime().plusMinutes(15))

        viewModel.saveEntry()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isSaved)
        assertNull(viewModel.uiState.value.saveEntryResult)
        assertNull(viewModel.uiState.value.postLogStockWarning)
    }

    @Test
    fun saveEntry_whenPostLogStockProjectionIsCancelledRethrowsCancellation() = runTest {
        val groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6")
        val scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0)
        val group = testMedicationGroup(
            groupId = groupId,
            name = "Nightly estradiol",
            colorKey = MedicationGroupColorKey.INDIGO
        )
        val medicine = estradiolMedicine
        val doseInstruction = DoseInstruction.TabletFraction(1, 1)
        val cancellation = CancellationException("projection cancelled")
        every { medicationGroupRepository.getCachedGroup(groupId) } returns group
        coEvery {
            medicationLogRepository.saveEntry(
                uuid = null,
                medicineUuid = medicine.uuid,
                applicationType = MedicationApplicationType.ORAL,
                doseInstruction = doseInstruction,
                sourceGroupUuid = groupId,
                appliedAt = any(),
                scheduledFor = scheduledFor,
                count = 1,
            )
        } returns Unit
        coEvery { medicineStockRepository.projectAllOnce(any()) } throws cancellation
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit

        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicineStockRepository = medicineStockRepository,
        )
        viewModel.initializeQuickLog(
            groupId = groupId,
            scheduledFor = scheduledFor,
            medicine = medicine,
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = doseInstruction,
            medicationCount = 1
        )
        advanceUntilIdle()
        viewModel.updateAppliedDate(scheduledFor.toLocalDate())
        viewModel.updateAppliedTime(scheduledFor.toLocalTime().plusMinutes(15))

        viewModel.saveEntry()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isSaving)
        assertFalse(viewModel.uiState.value.isSaved)
        assertNull(viewModel.uiState.value.postLogStockWarning)
        coVerify(exactly = 0) { medicationReminderScheduler.rescheduleAll(any()) }
    }

    @Test
    fun saveEntry_forPatchOffQuickLogWithNullMedicineSavesPatchOffRoute() = runTest {
        val groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6")
        val scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0)
        val group = testMedicationGroup(
            groupId = groupId,
            name = "Patch schedule",
            colorKey = MedicationGroupColorKey.INDIGO,
        )
        every { medicationGroupRepository.getCachedGroup(groupId) } returns group
        coEvery {
            medicationLogRepository.saveEntry(
                uuid = null,
                medicineUuid = null,
                applicationType = MedicationApplicationType.PATCH_OFF,
                doseInstruction = DoseInstruction.Noop,
                sourceGroupUuid = groupId,
                appliedAt = any(),
                scheduledFor = scheduledFor,
                count = 1,
            )
        } returns Unit
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit

        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicineStockRepository = medicineStockRepository,
        )
        viewModel.initializeQuickLog(
            groupId = groupId,
            scheduledFor = scheduledFor,
            medicine = null,
            applicationType = MedicationApplicationType.PATCH_OFF,
            doseInstruction = DoseInstruction.Noop,
            medicationCount = 1,
        )
        advanceUntilIdle()
        viewModel.updateAppliedDate(scheduledFor.toLocalDate())
        viewModel.updateAppliedTime(scheduledFor.toLocalTime())

        viewModel.saveEntry()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isSaved)
        coVerify(exactly = 1) {
            medicationLogRepository.saveEntry(
                uuid = null,
                medicineUuid = null,
                applicationType = MedicationApplicationType.PATCH_OFF,
                doseInstruction = DoseInstruction.Noop,
                sourceGroupUuid = groupId,
                appliedAt = any(),
                scheduledFor = scheduledFor,
                count = 1,
            )
        }
    }

    @Test
    fun saveEntry_forFarQuickLog_showsFulfillmentWarning() = runTest {
        val groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6")
        val scheduledFor = LocalDateTime.of(2026, 4, 22, 9, 0)
        val group = testMedicationGroup(
            groupId = groupId,
            name = "Morning estradiol",
            colorKey = MedicationGroupColorKey.INDIGO,
            times = listOf(LocalTime.of(9, 0), LocalTime.of(11, 0))
        )
        val medicine = estradiolMedicine
        val doseInstruction = DoseInstruction.TabletFraction(1, 1)
        every { medicationGroupRepository.getCachedGroup(groupId) } returns group

        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicineStockRepository = medicineStockRepository,
        )
        viewModel.initializeQuickLog(
            groupId = groupId,
            scheduledFor = scheduledFor,
            medicine = medicine,
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = doseInstruction,
            medicationCount = 2
        )
        advanceUntilIdle()
        viewModel.updateAppliedDate(LocalDate.of(2026, 4, 22))
        viewModel.updateAppliedTime(LocalTime.of(10, 30))

        viewModel.saveEntry()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isScheduleFulfillmentWarningVisible)
        assertFalse(viewModel.uiState.value.isSaved)
        coVerify(exactly = 0) {
            medicationLogRepository.saveEntry(
                uuid = null,
                medicineUuid = medicine.uuid,
                applicationType = MedicationApplicationType.ORAL,
                doseInstruction = doseInstruction,
                sourceGroupUuid = any(),
                appliedAt = any(),
                scheduledFor = any(),
                count = any(),
            )
        }
    }

    @Test
    fun saveEntryAfterFulfillmentWarning_forFarQuickLog_keepsScheduledGroupEntry() = runTest {
        val groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6")
        val scheduledFor = LocalDateTime.of(2026, 4, 22, 9, 0)
        val group = testMedicationGroup(
            groupId = groupId,
            name = "Morning estradiol",
            colorKey = MedicationGroupColorKey.INDIGO,
            times = listOf(LocalTime.of(9, 0), LocalTime.of(11, 0))
        )
        val medicine = estradiolMedicine
        val doseInstruction = DoseInstruction.TabletFraction(1, 1)
        every { medicationGroupRepository.getCachedGroup(groupId) } returns group
        coEvery {
            medicationLogRepository.saveEntry(
                uuid = null,
                medicineUuid = medicine.uuid,
                applicationType = MedicationApplicationType.ORAL,
                doseInstruction = doseInstruction,
                sourceGroupUuid = groupId,
                scheduleTimeUuid = null,
                appliedAt = any(),
                scheduledFor = scheduledFor,
                count = 2,
            )
        } returns Unit
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit

        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicineStockRepository = medicineStockRepository,
        )
        viewModel.initializeQuickLog(
            groupId = groupId,
            scheduledFor = scheduledFor,
            medicine = medicine,
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = doseInstruction,
            medicationCount = 2
        )
        advanceUntilIdle()
        viewModel.updateAppliedDate(LocalDate.of(2026, 4, 22))
        viewModel.updateAppliedTime(LocalTime.of(10, 30))

        viewModel.saveEntry()
        assertTrue(viewModel.uiState.value.isScheduleFulfillmentWarningVisible)
        viewModel.saveEntryAfterFulfillmentWarning()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isSaved)
        coVerify(exactly = 1) {
            medicationLogRepository.saveEntry(
                uuid = null,
                medicineUuid = medicine.uuid,
                applicationType = MedicationApplicationType.ORAL,
                doseInstruction = doseInstruction,
                sourceGroupUuid = groupId,
                scheduleTimeUuid = null,
                appliedAt = any(),
                scheduledFor = scheduledFor,
                count = 2,
            )
        }
        coVerify(exactly = 1) { medicationReminderScheduler.rescheduleAll(any()) }
    }

    @Test
    fun saveEntryAfterFulfillmentWarning_forFarEditedGroupEntry_keepsScheduledGroupEntry() =
        runTest {
            val groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6")
            val entryId = UUID.fromString("73ef6a29-2149-4f13-8b2c-7f4baf23e3a6")
            val scheduledFor = LocalDateTime.of(2026, 4, 22, 9, 0)
            val medicine = estradiolMedicine
            val doseInstruction = DoseInstruction.TabletFraction(1, 1)
            val entry = testMedicationLogEntry(
                uuid = entryId,
                medicine = medicine,
                applicationType = MedicationApplicationType.ORAL,
                doseInstruction = doseInstruction,
                equivalentE2Mg = 2.0,
                sourceGroupUuid = groupId,
                appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 9, 15)),
                scheduledFor = scheduledFor
            )
            val group = testMedicationGroup(
                groupId = groupId,
                name = "Morning estradiol",
                colorKey = MedicationGroupColorKey.INDIGO,
                times = listOf(LocalTime.of(9, 0), LocalTime.of(11, 0))
            )
            coEvery { medicationLogRepository.getEntries(listOf(entryId)) } returns listOf(entry)
            coEvery { medicationGroupRepository.getGroup(groupId) } returns group
            coEvery {
                medicationLogRepository.saveEntry(
                    uuid = entryId,
                    medicineUuid = medicine.uuid,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = doseInstruction,
                    sourceGroupUuid = groupId,
                    scheduleTimeUuid = null,
                    appliedAt = any(),
                    scheduledFor = scheduledFor,
                    count = 1,
                )
            } returns Unit
            coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit

            val viewModel = MedicationLogEntryViewModel(
                medicationLogRepository = medicationLogRepository,
                medicationGroupRepository = medicationGroupRepository,
                medicationReminderScheduler = medicationReminderScheduler,
                medicineStockRepository = medicineStockRepository,
            )
            viewModel.initialize(listOf(entryId.toString()))
            advanceUntilIdle()
            viewModel.updateAppliedDate(LocalDate.of(2026, 4, 22))
            viewModel.updateAppliedTime(LocalTime.of(10, 30))

            viewModel.saveEntry()
            assertTrue(viewModel.uiState.value.isScheduleFulfillmentWarningVisible)
            viewModel.saveEntryAfterFulfillmentWarning()
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.isSaved)
            coVerify(exactly = 1) {
                medicationLogRepository.saveEntry(
                    uuid = entryId,
                    medicineUuid = medicine.uuid,
                    applicationType = MedicationApplicationType.ORAL,
                    doseInstruction = doseInstruction,
                    sourceGroupUuid = groupId,
                    scheduleTimeUuid = null,
                    appliedAt = any(),
                    scheduledFor = scheduledFor,
                    count = 1,
                )
            }
            coVerify(exactly = 1) { medicationReminderScheduler.rescheduleAll(any()) }
        }

    @Test
    fun saveEntry_forAnEditThatKeepsItsFarTime_doesNotWarnAgain() = runTest {
        val groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6")
        val entryId = UUID.fromString("73ef6a29-2149-4f13-8b2c-7f4baf23e3a6")
        val scheduledFor = LocalDateTime.of(2026, 4, 22, 9, 0)
        val doseInstruction = DoseInstruction.TabletFraction(1, 1)
        // Already logged outside its window, so not counted as completed.
        val entry = testMedicationLogEntry(
            uuid = entryId,
            medicine = estradiolMedicine,
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = doseInstruction,
            equivalentE2Mg = 2.0,
            sourceGroupUuid = groupId,
            appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 10, 30)),
            scheduledFor = scheduledFor
        )
        coEvery { medicationLogRepository.getEntries(listOf(entryId)) } returns listOf(entry)
        coEvery { medicationGroupRepository.getGroup(groupId) } returns testMedicationGroup(
            groupId = groupId,
            name = "Morning estradiol",
            colorKey = MedicationGroupColorKey.INDIGO,
            times = listOf(LocalTime.of(9, 0), LocalTime.of(11, 0))
        )
        coEvery {
            medicationLogRepository.saveEntry(
                uuid = entryId,
                medicineUuid = estradiolMedicine.uuid,
                applicationType = MedicationApplicationType.ORAL,
                doseInstruction = doseInstruction,
                sourceGroupUuid = groupId,
                scheduleTimeUuid = null,
                appliedAt = any(),
                scheduledFor = scheduledFor,
                count = 1,
            )
        } returns Unit
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit

        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicineStockRepository = medicineStockRepository,
        )
        viewModel.initialize(listOf(entryId.toString()))
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.shouldWarnScheduleWillNotBeFulfilled())

        viewModel.saveEntry()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isScheduleFulfillmentWarningVisible)
        assertTrue(viewModel.uiState.value.isSaved)
    }

    @Test
    fun saveEntry_whenRepositoryFails_updatesUiStateWithFailureResult() = runTest {
        val entryId = UUID.fromString("8cc17f1e-3343-45dd-b3ce-5c8f20686f2d")
        val entry = testMedicationLogEntry(
            uuid = entryId,
            medicine = estradiolMedicine,
            applicationType = MedicationApplicationType.ORAL,
            sourceGroupUuid = null,
            appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 21, 15))
        )
        coEvery { medicationLogRepository.getEntries(listOf(entryId)) } returns listOf(entry)
        coEvery {
            medicationLogRepository.saveEntry(
                uuid = entryId,
                medicineUuid = any(),
                applicationType = any(),
                doseInstruction = any(),
                sourceGroupUuid = null,
                appliedAt = any(),
                scheduledFor = null,
                count = 1,
            )
        } throws RuntimeException("save failed")

        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicineStockRepository = medicineStockRepository,
        )
        viewModel.initialize(listOf(entryId.toString()))
        advanceUntilIdle()

        viewModel.saveEntry()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isSaving)
        assertFalse(viewModel.uiState.value.isSaved)
        assertEquals(SaveEntryResult.FAILURE, viewModel.uiState.value.saveEntryResult)

        viewModel.consumeSaveEntryResult()
        assertNull(viewModel.uiState.value.saveEntryResult)
        coVerify(exactly = 1) {
            medicationLogRepository.saveEntry(
                uuid = entryId,
                medicineUuid = any(),
                applicationType = any(),
                doseInstruction = any(),
                sourceGroupUuid = null,
                appliedAt = any(),
                scheduledFor = null,
                count = 1,
            )
        }
        coVerify(exactly = 0) { medicationReminderScheduler.rescheduleAll(any()) }
    }

    @Test
    fun saveEntry_whenSchedulerFails_marksEntrySaved() = runTest {
        val entryId = UUID.fromString("fa9154d0-af8d-44f8-a565-46d6708ebcf2")
        val entry = testMedicationLogEntry(
            uuid = entryId,
            medicine = estradiolMedicine,
            applicationType = MedicationApplicationType.ORAL,
            sourceGroupUuid = null,
            appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 21, 15))
        )
        coEvery { medicationLogRepository.getEntries(listOf(entryId)) } returns listOf(entry)
        coEvery {
            medicationLogRepository.saveEntry(
                uuid = entryId,
                medicineUuid = any(),
                applicationType = any(),
                doseInstruction = any(),
                sourceGroupUuid = null,
                appliedAt = any(),
                scheduledFor = null,
                count = 1,
            )
        } returns Unit
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } throws RuntimeException("schedule failed")

        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicineStockRepository = medicineStockRepository,
        )
        viewModel.initialize(listOf(entryId.toString()))
        advanceUntilIdle()

        viewModel.saveEntry()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isSaving)
        assertTrue(viewModel.uiState.value.isSaved)
        assertNull(viewModel.uiState.value.saveEntryResult)
        coVerify(exactly = 1) {
            medicationLogRepository.saveEntry(
                uuid = entryId,
                medicineUuid = any(),
                applicationType = any(),
                doseInstruction = any(),
                sourceGroupUuid = null,
                appliedAt = any(),
                scheduledFor = null,
                count = 1,
            )
        }
        coVerify(exactly = 1) { medicationReminderScheduler.rescheduleAll(any()) }
    }

    @Test
    fun deleteEntry_whenRepositoryFails_updatesUiStateWithFailureResult() = runTest {
        val entryId = UUID.fromString("20de422b-b620-474f-b2d0-0e56389ebf74")
        val entry = testMedicationLogEntry(
            uuid = entryId,
            medicine = estradiolMedicine,
            applicationType = MedicationApplicationType.ORAL,
            sourceGroupUuid = null,
            appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 21, 15))
        )
        coEvery { medicationLogRepository.getEntries(listOf(entryId)) } returns listOf(entry)
        coEvery { medicationLogRepository.deleteEntries(listOf(entryId)) } throws RuntimeException("delete failed")

        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicineStockRepository = medicineStockRepository,
        )
        viewModel.initialize(listOf(entryId.toString()))
        advanceUntilIdle()

        viewModel.deleteEntry()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isDeleting)
        assertFalse(viewModel.uiState.value.isSaved)
        assertEquals(DeleteEntryResult.FAILURE, viewModel.uiState.value.deleteEntryResult)

        viewModel.consumeDeleteEntryResult()
        assertNull(viewModel.uiState.value.deleteEntryResult)
        coVerify(exactly = 1) { medicationLogRepository.deleteEntries(listOf(entryId)) }
        coVerify(exactly = 0) { medicationReminderScheduler.rescheduleAll(any()) }
    }

    @Test
    fun saveEntry_preserves_original_zone_when_editing_a_cross_zone_entry() = runTest(dispatcher) {
        // GIVEN: existing entry stored in Asia/Tokyo
        val entryId = UUID.randomUUID()
        val tokyo = ZoneId.of("Asia/Tokyo")
        val tokyoApplied = LocalDateTime.of(2026, 4, 15, 9, 0)
        val originalInstant = tokyoApplied.atZone(tokyo).toInstant()
        val existingEntry = testMedicationLogEntry(
            uuid = entryId,
            medicine = estradiolMedicine,
            applicationType = MedicationApplicationType.ORAL,
            sourceGroupUuid = null,
            appliedAt = originalInstant,
            appliedAtTimeZoneId = "Asia/Tokyo"
        )
        coEvery { medicationLogRepository.getEntries(listOf(entryId)) } returns listOf(existingEntry)
        coEvery {
            medicationLogRepository.saveEntry(
                uuid = any(),
                medicineUuid = any(),
                applicationType = any(),
                doseInstruction = any(),
                sourceGroupUuid = any(),
                scheduleTimeUuid = any(),
                appliedAt = any(),
                scheduledFor = any(),
                count = any(),
                appliedAtTimeZoneId = any()
            )
        } returns Unit
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit

        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicineStockRepository = medicineStockRepository,
            medicationReminderScheduler = medicationReminderScheduler,
        )
        viewModel.initialize(listOf(entryId.toString()))
        advanceUntilIdle()

        // Verify state was loaded with Tokyo wall-clock
        val loadedState = viewModel.uiState.value
        assertEquals(tokyo, loadedState.appliedZoneId)
        assertEquals(LocalTime.of(9, 0), loadedState.appliedTime)
        assertEquals(LocalDate.of(2026, 4, 15), loadedState.appliedDate)

        // Bump time by +20 min and save
        viewModel.updateAppliedTime(LocalTime.of(9, 20))
        viewModel.saveEntry()
        advanceUntilIdle()

        // Verify the saved appliedAt and the preserved zone
        val expectedInstant = LocalDateTime.of(2026, 4, 15, 9, 20).atZone(tokyo).toInstant()
        coVerify {
            medicationLogRepository.saveEntry(
                uuid = entryId,
                medicineUuid = any(),
                applicationType = any(),
                doseInstruction = any(),
                sourceGroupUuid = null,
                scheduleTimeUuid = any(),
                appliedAt = expectedInstant,
                scheduledFor = any(),
                count = any(),
                appliedAtTimeZoneId = "Asia/Tokyo"
            )
        }
    }

    @Test
    fun saveEntry_emits_cross_zone_toast_payload_when_zone_differs_from_device() =
        runTest(dispatcher) {
            val entryId = UUID.randomUUID()
            // Use UTC-5/UTC-4 (New York) — guaranteed to differ from any Asia/Pacific device zone.
            val newYork = ZoneId.of("America/New_York")
            val originalInstant = LocalDateTime.of(2026, 4, 15, 9, 0).atZone(newYork).toInstant()
            val existingEntry = testMedicationLogEntry(
                uuid = entryId,
                medicine = estradiolMedicine,
                applicationType = MedicationApplicationType.ORAL,
                sourceGroupUuid = null,
                appliedAt = originalInstant,
                appliedAtTimeZoneId = "America/New_York"
            )
            coEvery { medicationLogRepository.getEntries(listOf(entryId)) } returns listOf(
                existingEntry
            )
            every { medicationGroupRepository.getCachedGroup(any()) } returns null
            coEvery {
                medicationLogRepository.saveEntry(
                    uuid = any(), medicineUuid = any(),
                    applicationType = any(),
                    doseInstruction = any(), sourceGroupUuid = any(),
                    scheduleTimeUuid = any(), appliedAt = any(), scheduledFor = any(),
                    count = any(), appliedAtTimeZoneId = any()
                )
            } returns Unit
            coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit

            val viewModel = MedicationLogEntryViewModel(
                medicationLogRepository = medicationLogRepository,
                medicationGroupRepository = medicationGroupRepository,
                medicineStockRepository = medicineStockRepository,
                medicationReminderScheduler = medicationReminderScheduler,
            )
            viewModel.initialize(listOf(entryId.toString()))
            advanceUntilIdle()

            viewModel.saveEntry()
            advanceUntilIdle()

            val payload = viewModel.uiState.value.savedCrossZoneZoneText
            // Long name varies subtly across runtimes; assert we got SOMETHING and it's
            // not the bare IANA id.
            assertNotNull(payload)
            assertFalse(payload == "America/New_York")

            // After consume, the field clears.
            viewModel.consumeCrossZoneToast()
            assertNull(viewModel.uiState.value.savedCrossZoneZoneText)
        }

    @Test
    fun saveEntry_namesTheZoneInTheAppLanguage_notThePhones() = runTest(dispatcher) {
        // The app follows a phone in Japanese, which it has no strings for: it shows English.
        val phoneLocale = Locale.getDefault()
        Locale.setDefault(Locale.JAPAN)
        mockkStatic("com.mkx.hrttracker.util.LocalizationKt")
        every { appLanguageLocale() } returns Locale.ENGLISH
        try {
            val entryId = UUID.randomUUID()
            val newYork = ZoneId.of("America/New_York")
            coEvery { medicationLogRepository.getEntries(listOf(entryId)) } returns listOf(
                testMedicationLogEntry(
                    uuid = entryId,
                    medicine = estradiolMedicine,
                    applicationType = MedicationApplicationType.ORAL,
                    sourceGroupUuid = null,
                    appliedAt = LocalDateTime.of(2026, 4, 15, 9, 0).atZone(newYork).toInstant(),
                    appliedAtTimeZoneId = newYork.id,
                )
            )
            every { medicationGroupRepository.getCachedGroup(any()) } returns null
            coEvery {
                medicationLogRepository.saveEntry(
                    uuid = any(), medicineUuid = any(),
                    applicationType = any(),
                    doseInstruction = any(), sourceGroupUuid = any(),
                    scheduleTimeUuid = any(), appliedAt = any(), scheduledFor = any(),
                    count = any(), appliedAtTimeZoneId = any()
                )
            } returns Unit
            coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit
            val viewModel = MedicationLogEntryViewModel(
                medicationLogRepository = medicationLogRepository,
                medicationGroupRepository = medicationGroupRepository,
                medicineStockRepository = medicineStockRepository,
                medicationReminderScheduler = medicationReminderScheduler,
            )
            viewModel.initialize(listOf(entryId.toString()))
            advanceUntilIdle()
            // A device zone whose offset differs from New York's, so the toast shows.
            val deviceZone = TimeZone.getDefault()
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
            try {
                viewModel.saveEntry()
                advanceUntilIdle()
            } finally {
                TimeZone.setDefault(deviceZone)
            }

            assertEquals(
                newYork.getDisplayName(TextStyle.FULL, Locale.ENGLISH),
                viewModel.uiState.value.savedCrossZoneZoneText,
            )
        } finally {
            unmockkStatic("com.mkx.hrttracker.util.LocalizationKt")
            Locale.setDefault(phoneLocale)
        }
    }

    @Test
    fun saveEntry_does_not_emit_cross_zone_toast_payload_for_same_zone() = runTest(dispatcher) {
        val entryId = UUID.randomUUID()
        val deviceZone = ZoneId.systemDefault()
        val originalInstant = LocalDateTime.of(2026, 4, 15, 9, 0).atZone(deviceZone).toInstant()
        val existingEntry = testMedicationLogEntry(
            uuid = entryId,
            medicine = estradiolMedicine,
            applicationType = MedicationApplicationType.ORAL,
            sourceGroupUuid = null,
            appliedAt = originalInstant,
            appliedAtTimeZoneId = deviceZone.id
        )
        coEvery { medicationLogRepository.getEntries(listOf(entryId)) } returns listOf(existingEntry)
        every { medicationGroupRepository.getCachedGroup(any()) } returns null
        coEvery {
            medicationLogRepository.saveEntry(
                uuid = any(), medicineUuid = any(),
                applicationType = any(),
                doseInstruction = any(), sourceGroupUuid = any(),
                scheduleTimeUuid = any(), appliedAt = any(), scheduledFor = any(),
                count = any(), appliedAtTimeZoneId = any()
            )
        } returns Unit
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit

        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicineStockRepository = medicineStockRepository,
            medicationReminderScheduler = medicationReminderScheduler,
        )
        viewModel.initialize(listOf(entryId.toString()))
        advanceUntilIdle()
        viewModel.saveEntry()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.savedCrossZoneZoneText)
    }

    @Test
    fun deleteEntry_whenSchedulerFails_marksEntryDeleted() = runTest {
        val entryId = UUID.fromString("d800fa8b-71a6-48f7-9424-275d6bb56243")
        val entry = testMedicationLogEntry(
            uuid = entryId,
            medicine = estradiolMedicine,
            applicationType = MedicationApplicationType.ORAL,
            sourceGroupUuid = null,
            appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 21, 15))
        )
        coEvery { medicationLogRepository.getEntries(listOf(entryId)) } returns listOf(entry)
        coEvery { medicationLogRepository.deleteEntries(listOf(entryId)) } returns Unit
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } throws RuntimeException("schedule failed")

        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicineStockRepository = medicineStockRepository,
        )
        viewModel.initialize(listOf(entryId.toString()))
        advanceUntilIdle()

        viewModel.deleteEntry()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isDeleting)
        assertTrue(viewModel.uiState.value.isSaved)
        assertNull(viewModel.uiState.value.deleteEntryResult)
        coVerify(exactly = 1) { medicationLogRepository.deleteEntries(listOf(entryId)) }
        coVerify(exactly = 1) { medicationReminderScheduler.rescheduleAll(any()) }
    }

    @Test
    fun initializeQuickLog_forTheSameSheetWhileSaving_keepsTheSaveAndWritesOnce() = runTest {
        val groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6")
        val scheduledFor = LocalDateTime.now().withSecond(0).withNano(0)
        val saveStarted = CompletableDeferred<Unit>()
        val finishSave = CompletableDeferred<Unit>()
        every { medicationGroupRepository.getCachedGroup(groupId) } returns testMedicationGroup(
            groupId = groupId,
            name = "Evening",
            colorKey = MedicationGroupColorKey.INDIGO,
        )
        coEvery { anyNewEntrySave() } coAnswers {
            saveStarted.complete(Unit)
            finishSave.await()
        }
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit
        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicineStockRepository = medicineStockRepository,
        )
        val openSheet = {
            viewModel.initializeQuickLog(
                groupId = groupId,
                scheduledFor = scheduledFor,
                medicine = estradiolMedicine,
                applicationType = MedicationApplicationType.ORAL,
                doseInstruction = DoseInstruction.TabletFraction(1, 1),
                medicationCount = 1,
            )
        }
        openSheet()
        advanceUntilIdle()
        viewModel.saveEntry()
        advanceUntilIdle()
        saveStarted.await()

        // The activity is recreated mid-save; this activity-scoped VM survives and the
        // same sheet comes back, initializing again on composition entry.
        openSheet()
        assertTrue(
            "the sheet that came back must still show its save running",
            viewModel.uiState.value.isSaving,
        )
        viewModel.saveEntry()
        finishSave.complete(Unit)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isSaved)
        coVerify(exactly = 1) { anyNewEntrySave() }
    }

    @Test
    fun initialize_forTheSameEntriesWhileDeleting_keepsTheDeleteRunning() = runTest {
        val entryId = UUID.fromString("1c0b5b52-60a4-4a43-9d36-50e7d7a0f1c1")
        val entry = testMedicationLogEntry(
            uuid = entryId,
            medicine = estradiolMedicine,
            applicationType = MedicationApplicationType.ORAL,
            sourceGroupUuid = null,
            appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 21, 15))
        )
        val deleteStarted = CompletableDeferred<Unit>()
        val finishDelete = CompletableDeferred<Unit>()
        coEvery { medicationLogRepository.getEntries(listOf(entryId)) } returns listOf(entry)
        coEvery { medicationLogRepository.deleteEntries(listOf(entryId)) } coAnswers {
            deleteStarted.complete(Unit)
            finishDelete.await()
        }
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit
        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicineStockRepository = medicineStockRepository,
        )
        viewModel.initialize(listOf(entryId.toString()))
        advanceUntilIdle()
        viewModel.deleteEntry()
        advanceUntilIdle()
        deleteStarted.await()

        viewModel.initialize(listOf(entryId.toString()))
        assertTrue(
            "the sheet that came back must still show its delete running",
            viewModel.uiState.value.isDeleting,
        )
        finishDelete.complete(Unit)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isSaved)
    }

    @Test
    fun saveEntry_finishingAfterAnotherSheetOpened_leavesThatSheetAlone() = runTest {
        val groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6")
        val scheduledFor = LocalDateTime.now().withSecond(0).withNano(0)
        val saveStarted = CompletableDeferred<Unit>()
        val finishSave = CompletableDeferred<Unit>()
        every { medicationGroupRepository.getCachedGroup(groupId) } returns testMedicationGroup(
            groupId = groupId,
            name = "Evening",
            colorKey = MedicationGroupColorKey.INDIGO,
        )
        coEvery { anyNewEntrySave() } coAnswers {
            saveStarted.complete(Unit)
            finishSave.await()
        }
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit
        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicineStockRepository = medicineStockRepository,
        )
        viewModel.initializeQuickLog(
            groupId = groupId,
            scheduledFor = scheduledFor,
            medicine = estradiolMedicine,
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = DoseInstruction.TabletFraction(1, 1),
            medicationCount = 1,
        )
        advanceUntilIdle()
        viewModel.saveEntry()
        advanceUntilIdle()
        saveStarted.await()

        // Another slot's sheet.
        viewModel.initializeQuickLog(
            groupId = groupId,
            scheduledFor = scheduledFor.plusDays(1),
            medicine = estradiolMedicine,
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = DoseInstruction.TabletFraction(1, 1),
            medicationCount = 1,
        )
        finishSave.complete(Unit)
        advanceUntilIdle()

        assertFalse(
            "an earlier sheet's save must not close the sheet now open",
            viewModel.uiState.value.isSaved,
        )
        assertEquals(scheduledFor.plusDays(1), viewModel.uiState.value.scheduledFor)
    }

    @Test
    fun saveEntry_whenAnotherWriterLoggedTheSlotFirst_closesWithAlreadyLogged() = runTest {
        val groupId = UUID.fromString("67b2057c-9271-461d-a30d-b28fd7624fb6")
        val scheduledFor = LocalDateTime.now().withSecond(0).withNano(0)
        every { medicationGroupRepository.getCachedGroup(groupId) } returns testMedicationGroup(
            groupId = groupId,
            name = "Evening",
            colorKey = MedicationGroupColorKey.INDIGO,
        )
        coEvery { anyNewEntrySave() } throws ScheduledDoseAlreadyLoggedException()
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit
        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            medicineStockRepository = medicineStockRepository,
        )
        viewModel.initializeQuickLog(
            groupId = groupId,
            scheduledFor = scheduledFor,
            medicine = estradiolMedicine,
            applicationType = MedicationApplicationType.ORAL,
            doseInstruction = DoseInstruction.TabletFraction(1, 1),
            medicationCount = 1,
        )
        advanceUntilIdle()

        viewModel.saveEntry()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isSaved)
        assertEquals(SaveEntryResult.ALREADY_LOGGED, viewModel.uiState.value.saveEntryResult)
        assertNull(viewModel.uiState.value.postLogStockWarning)
        assertNull(viewModel.uiState.value.savedCrossZoneZoneText)
    }

    private suspend fun MockKMatcherScope.anyNewEntrySave() = medicationLogRepository.saveEntry(
        uuid = null,
        medicineUuid = any(),
        applicationType = any(),
        doseInstruction = any(),
        sourceGroupUuid = any(),
        scheduleTimeUuid = any(),
        appliedAt = any(),
        scheduledFor = any(),
        count = any(),
        appliedAtTimeZoneId = any(),
        doseAmountDelta = any(),
    )

    // The patch sheet: a patch put on Dec 1 at 08:00 UTC for 84 hours, its sheet opened Dec 4.
    private val patchId = UUID.fromString("5a7c0000-0000-0000-0000-000000000002")
    private val patchOn = Instant.parse("2026-12-01T08:00:00Z")
    private val patchEntry = testMedicationLogEntry(
        uuid = patchId,
        medicine = testMedicine(
            key = MedicationKey.ESTRADIOL_PATCH,
            preparation = MedicinePreparation.Patch(MedicinePreparation.PatchSpecification.TotalMg(valueMg = 4.0)),
        ),
        applicationType = MedicationApplicationType.PATCH_ON,
        doseInstruction = DoseInstruction.WholeUnit,
        sourceGroupUuid = null,
        appliedAt = patchOn,
        appliedAtTimeZoneId = "UTC",
    ).copy(patchWearHours = 84.0)
    private val patchNow = Instant.parse("2026-12-04T22:00:00Z")

    @Test
    fun `the record sheet shows no wear time on a patch taken off by hand`() {
        // A slot of several patch records logged apart opens the record sheet on the first.
        assertTrue(requireNotNull(buildEditingUiState(listOf(patchEntry))).showsPatchWear)
        val removed = patchEntry.copy(patchRemovedAt = patchHour(10))
        assertFalse(requireNotNull(buildEditingUiState(listOf(removed))).showsPatchWear)
    }
    private fun patchHour(hours: Long): Instant = patchOn.plus(Duration.ofHours(hours))

    private fun kotlinx.coroutines.test.TestScope.patchSheet(entry: MedicationLogEntry = patchEntry): MedicationLogEntryViewModel {
        coEvery { medicationLogRepository.getEntries(listOf(entry.uuid)) } returns listOf(entry)
        coEvery { medicationLogRepository.getEntry(entry.uuid) } returns entry
        coEvery { medicationLogRepository.removePatchNow(any(), any(), any()) } returns Unit
        coEvery { medicationLogRepository.keepWearingPatch(any(), any()) } returns Unit
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit
        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicineStockRepository = medicineStockRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            clock = Clock.fixed(patchNow, ZoneOffset.UTC),
        )
        viewModel.initialize(listOf(entry.uuid.toString()))
        advanceUntilIdle()
        return viewModel
    }

    @Test
    fun patchSheet_opensOnItsSnapshotUntilTheRecordsLand() = runTest(dispatcher) {
        // A cold start: the live records not loaded yet.
        every { medicationLogRepository.observeEntries() } returns flowOf(null)
        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicineStockRepository = medicineStockRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            clock = Clock.fixed(patchNow, ZoneOffset.UTC),
        )
        val worn = patchEntry.copy(patchWearHours = 84.0)
        coEvery { medicationLogRepository.getEntries(listOf(worn.uuid)) } returns listOf(worn)
        viewModel.observePatch(worn.uuid)
        viewModel.initialize(listOf(worn.uuid.toString()), MedicationLogEntryEditSnapshot(entries = listOf(worn)))
        advanceUntilIdle()
        assertEquals(PatchFacts(worn), viewModel.patch.value?.facts)
    }

    private suspend fun MockKMatcherScope.anyPatchSave(patchRemovedAt: Instant?) = medicationLogRepository.saveEntry(
        uuid = patchId,
        medicineUuid = any(),
        applicationType = any(),
        doseInstruction = any(),
        sourceGroupUuid = any(),
        scheduleTimeUuid = any(),
        appliedAt = any(),
        scheduledFor = any(),
        count = any(),
        appliedAtTimeZoneId = any(),
        doseAmountDelta = any(),
        patchWearHours = any(),
        patchRemovedAt = patchRemovedAt,
    )

    @Test
    fun patchSheet_somethingIsUnsavedWhileADraftDiffersFromTheRecord() = runTest(dispatcher) {
        val viewModel = patchSheet()
        val patch = PatchFacts(patchEntry)
        fun unsaved() = viewModel.uiState.value.hasUnsavedPatchEdit(patch)
        assertFalse(unsaved())
        // Before the record is loaded, or before the live record lands: nothing to save yet.
        assertFalse(MedicationLogEntryUiState().hasUnsavedPatchEdit(patch))
        viewModel.updateAppliedTime(LocalTime.of(7, 30))
        assertFalse(viewModel.uiState.value.hasUnsavedPatchEdit(null))

        // The time, then back: Save goes again.
        assertTrue(unsaved())
        viewModel.updateAppliedTime(LocalTime.of(8, 0))
        assertFalse(unsaved())
        // The date.
        viewModel.updateAppliedDate(LocalDate.of(2026, 11, 30))
        assertTrue(unsaved())
        viewModel.updateAppliedDate(LocalDate.of(2026, 12, 1))
        assertFalse(unsaved())
        // The wear time, on a worn patch (only its sheet has the switch): off, then on again.
        val worn = PatchFacts(patchEntry.copy(patchWearHours = 168.0))
        val wornSheet = patchSheet(worn.record)
        wornSheet.setPatchWear(wornSheet.uiState.value.patchWear.switched(false))
        assertTrue(wornSheet.uiState.value.hasUnsavedPatchEdit(worn))
        wornSheet.setPatchWear(wornSheet.uiState.value.patchWear.switched(true))
        assertFalse(wornSheet.uiState.value.hasUnsavedPatchEdit(worn))

        // The removal time, on a patch taken off by hand: another time, then its own again.
        val removed = PatchFacts(patchEntry.copy(patchWearHours = null, patchRemovedAt = patchHour(10)))
        val removedSheet = patchSheet(removed.record)
        assertFalse(removedSheet.uiState.value.hasUnsavedPatchEdit(removed))
        removedSheet.setPatchRemovedAt(patchHour(12))
        assertTrue(removedSheet.uiState.value.hasUnsavedPatchEdit(removed))
        removedSheet.setPatchRemovedAt(patchHour(10))
        assertFalse(removedSheet.uiState.value.hasUnsavedPatchEdit(removed))
    }

    @Test
    fun patchSheet_removeNow_closesWithItsMessage() = runTest(dispatcher) {
        val viewModel = patchSheet()
        viewModel.removePatchNow()
        advanceUntilIdle()

        // The time was not edited: the stored one stays as it is.
        coVerify(exactly = 1) { medicationLogRepository.removePatchNow(patchId, patchNow, null) }
        val state = viewModel.uiState.value
        assertTrue(state.isSaved)
        assertEquals(R.string.patch_removed_snackbar, state.patchMessage)
        coVerify(exactly = 1) { medicationReminderScheduler.rescheduleAll(any()) }
    }

    // A cold start opens the sheet on its snapshot: an action tapped then waits for Room, as Save does.
    @Test
    fun patchSheet_anActionBeforeTheRecordLoads_waitsForIt() = runTest(dispatcher) {
        coEvery { medicationLogRepository.getEntries(listOf(patchId)) } returns listOf(patchEntry)
        coEvery { medicationLogRepository.removePatchNow(any(), any(), any()) } returns Unit
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit
        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicineStockRepository = medicineStockRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            clock = Clock.fixed(patchNow, ZoneOffset.UTC),
        )
        viewModel.initialize(
            entryIds = listOf(patchId.toString()),
            editSnapshot = MedicationLogEntryEditSnapshot(entries = listOf(patchEntry)),
        )
        assertTrue(viewModel.uiState.value.isLoading)
        viewModel.removePatchNow()
        assertTrue(viewModel.uiState.value.isSaving)
        coVerify(exactly = 0) { medicationLogRepository.removePatchNow(any(), any(), any()) }

        advanceUntilIdle()

        coVerify(exactly = 1) { medicationLogRepository.removePatchNow(patchId, patchNow, null) }
        assertTrue(viewModel.uiState.value.isSaved)
        assertEquals(R.string.patch_removed_snackbar, viewModel.uiState.value.patchMessage)
    }

    @Test
    fun patchSheet_onASnapshotOfAPatchAlreadyRemoved_showsItRemoved() = runTest(dispatcher) {
        // Before the database is open: it read as worn, and "Remove now" moved the removal.
        every { medicationLogRepository.observeEntries() } returns flowOf(null)
        val removal = patchEntry.copy(
            uuid = UUID.fromString("5a7c0000-0000-0000-0000-000000000009"),
            medicine = null,
            applicationType = MedicationApplicationType.PATCH_OFF,
            doseInstruction = DoseInstruction.Noop,
            equivalentE2Mg = null,
            appliedAt = patchHour(4),
            patchWearHours = null,
        )
        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicineStockRepository = medicineStockRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            clock = Clock.fixed(patchNow, ZoneOffset.UTC),
        )
        viewModel.observePatch(patchId)
        viewModel.initialize(
            entryIds = listOf(patchId.toString()),
            editSnapshot = MedicationLogEntryEditSnapshot(entries = listOf(patchEntry), patchRemoval = removal),
        )
        advanceUntilIdle()

        assertEquals(
            PatchStatus.RemovedManually(patchHour(4), removal.uuid),
            viewModel.patch.value?.facts?.statusAt(patchNow),
        )
    }

    @Test
    fun editSheet_whoseRecordCannotBeRead_failsTheHeldSave_andTheNextSaveReadsAgain() = runTest(dispatcher) {
        // The database didn't open: this read used to crash the app.
        coEvery { medicationLogRepository.getEntries(listOf(patchId)) } throws IOException("database open failed")
        coEvery { medicationLogRepository.removePatchNow(any(), any(), any()) } returns Unit
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit
        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicineStockRepository = medicineStockRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            clock = Clock.fixed(patchNow, ZoneOffset.UTC),
        )
        viewModel.initialize(
            entryIds = listOf(patchId.toString()),
            editSnapshot = MedicationLogEntryEditSnapshot(entries = listOf(patchEntry)),
        )
        viewModel.saveEntry()
        advanceUntilIdle()
        assertEquals(SaveEntryResult.FAILURE, viewModel.uiState.value.saveEntryResult)
        assertFalse(viewModel.uiState.value.isSaving)
        // Not loaded: what it shows may be a placeholder, so a later action waits for the record too.
        assertTrue(viewModel.uiState.value.isLoading)

        viewModel.deleteEntry()
        advanceUntilIdle()
        assertEquals(DeleteEntryResult.FAILURE, viewModel.uiState.value.deleteEntryResult)

        coEvery { medicationLogRepository.getEntries(listOf(patchId)) } returns listOf(patchEntry)
        viewModel.removePatchNow()
        advanceUntilIdle()
        coVerify(exactly = 1) { medicationLogRepository.removePatchNow(patchId, patchNow, null) }
        assertTrue(viewModel.uiState.value.isSaved)
    }

    @Test
    fun editSheet_openedAgainAfterItsRecordCouldNotBeRead_readsItAgain() = runTest(dispatcher) {
        // As History opens it, by ID: it stayed on its loading indicator.
        coEvery { medicationLogRepository.getEntries(listOf(patchId)) } throws
            IOException("database open failed") andThen listOf(patchEntry)
        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicineStockRepository = medicineStockRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            clock = Clock.fixed(patchNow, ZoneOffset.UTC),
        )
        viewModel.initialize(listOf(patchId.toString()))
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isLoading)

        viewModel.initialize(listOf(patchId.toString()))
        // While that read is under way, the same sheet keeps it.
        viewModel.initialize(listOf(patchId.toString()))
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isLoading)
        coVerify(exactly = 2) { medicationLogRepository.getEntries(any()) }
    }

    @Test
    fun patchSheet_removeNowFromHistoryWhileLoading_preservesApplicationTime() = runTest(dispatcher) {
        // History already has the patch, but opens the sheet by ID while its own read is pending.
        val worn = patchEntry.copy(patchWearHours = 120.0)
        val load = CompletableDeferred<List<MedicationLogEntry>>()
        every { medicationLogRepository.observeEntries() } returns flowOf(listOf(worn))
        coEvery { medicationLogRepository.getEntries(listOf(patchId)) } coAnswers { load.await() }
        coEvery { medicationLogRepository.removePatchNow(any(), any(), any()) } returns Unit
        coEvery { medicationReminderScheduler.rescheduleAll(any()) } returns Unit
        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicineStockRepository = medicineStockRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            clock = Clock.fixed(patchNow, ZoneOffset.UTC),
        )
        viewModel.observePatch(patchId)
        viewModel.initialize(listOf(patchId.toString()))
        advanceUntilIdle()
        assertEquals(worn, viewModel.patch.value?.facts?.record)
        assertTrue(viewModel.uiState.value.isLoading)

        viewModel.removePatchNow()
        load.complete(listOf(worn))
        advanceUntilIdle()

        coVerify(exactly = 1) { medicationLogRepository.removePatchNow(patchId, patchNow, null) }
        assertTrue(viewModel.uiState.value.isSaved)
    }

    @Test
    fun patchSheet_theActionsSaveAnEditedDateAndTime() = runTest(dispatcher) {
        val edited = slot<ZonedDateTime>()
        val viewModel = patchSheet()
        viewModel.updateAppliedTime(LocalTime.of(7, 30))
        viewModel.removePatchNow()
        advanceUntilIdle()
        coVerify { medicationLogRepository.removePatchNow(patchId, patchNow, capture(edited)) }
        assertEquals(patchOn.minus(Duration.ofMinutes(30)), edited.captured.toInstant())
        assertEquals("UTC", edited.captured.zone.id)

        // Still wearing it, after it came off by its wear time: Save writes it, with the date.
        val keptSheet = patchSheet()
        keptSheet.updateAppliedDate(LocalDate.of(2026, 12, 2))
        keptSheet.keepWearingPatch()
        keptSheet.saveEntry()
        advanceUntilIdle()
        val kept = slot<ZonedDateTime>()
        coVerify { medicationLogRepository.keepWearingPatch(patchId, capture(kept)) }
        assertEquals(patchOn.plus(Duration.ofDays(1)), kept.captured.toInstant())
        assertEquals("UTC", kept.captured.zone.id)
        assertTrue(keptSheet.uiState.value.isSaved)
    }

    @Test
    fun patchSheet_stillWearingIt_isADraftThatSaveWrites() = runTest(dispatcher) {
        // Removed automatically at 84 hours, the sheet opened 2 hours later.
        val viewModel = patchSheet()
        val saved = PatchFacts(patchEntry)
        assertFalse(viewModel.uiState.value.hasUnsavedPatchEdit(saved))
        // The X on the status row: nothing is written, and the sheet has something to save.
        viewModel.keepWearingPatch()
        advanceUntilIdle()
        coVerify(exactly = 0) { medicationLogRepository.keepWearingPatch(any(), any()) }
        assertTrue(viewModel.uiState.value.patchEndCleared)
        assertTrue(viewModel.uiState.value.hasUnsavedPatchEdit(saved))
        assertFalse(viewModel.uiState.value.isSaved)

        viewModel.saveEntry()
        advanceUntilIdle()
        // Nothing else edited: the stored time, to the second, in its zone.
        val kept = slot<ZonedDateTime>()
        coVerify(exactly = 1) { medicationLogRepository.keepWearingPatch(patchId, capture(kept)) }
        assertEquals(patchOn, kept.captured.toInstant())
        assertEquals("UTC", kept.captured.zone.id)
        coVerify(exactly = 0) { medicationLogRepository.saveEntry(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) }
        val state = viewModel.uiState.value
        assertTrue(state.isSaved)
        assertNull(state.patchMessage)
        coVerify(exactly = 1) { medicationReminderScheduler.rescheduleAll(any()) }
    }

    @Test
    fun patchSheet_stillWearingIt_switchesTheWearTimeOff_andSaveWritesOnePickedSince() = runTest(dispatcher) {
        coEvery { medicationLogRepository.keepWearingPatch(any(), any(), any()) } returns Unit
        // Removed automatically at 84 hours: the X leaves its wear time off, the wheels where they were.
        val viewModel = patchSheet()
        assertEquals(84.0, viewModel.uiState.value.patchWear.hours)
        viewModel.keepWearingPatch()
        assertNull(viewModel.uiState.value.patchWear.hours)
        assertEquals(84.0, viewModel.uiState.value.patchWear.pickedHours, 0.0)

        // A wear time given again on the row that came back: saved with "Still wearing it".
        viewModel.setPatchWear(viewModel.uiState.value.patchWear.picked(96.0))
        assertTrue(viewModel.uiState.value.patchEndCleared)
        viewModel.saveEntry()
        advanceUntilIdle()
        coVerify(exactly = 1) { medicationLogRepository.keepWearingPatch(patchId, any(), 96.0) }
        assertTrue(viewModel.uiState.value.isSaved)
    }

    @Test
    fun patchSheet_aRemovalTimePickedAfterStillWearingIt_takesItsPlace() = runTest(dispatcher) {
        val viewModel = patchSheet()
        viewModel.keepWearingPatch()
        viewModel.setPatchRemovedAt(patchHour(80))
        val state = viewModel.uiState.value
        assertFalse(state.patchEndCleared)
        assertEquals(patchHour(80), state.patchRemovedAtDraft)
    }

    @Test
    fun patchSheet_theRemindersConfirmWhileItIsOpen_takesItsWearTime_andStillWearingIt() = runTest(dispatcher) {
        val records = MutableStateFlow(listOf(patchEntry))
        every { medicationLogRepository.observeEntries() } returns records
        val viewModel = patchSheet()
        viewModel.observePatch(patchId)
        advanceUntilIdle()
        viewModel.updateAppliedTime(LocalTime.of(7, 30))
        viewModel.keepWearingPatch()
        viewModel.setPatchWear(viewModel.uiState.value.patchWear.picked(96.0))

        val confirmed = patchEntry.copy(patchWearHours = null, patchRemovedAt = patchHour(84))
        records.value = listOf(confirmed)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertNull(state.patchWear.hours)
        assertFalse(state.isPatchWearEdited)
        assertFalse(state.patchEndCleared)
        // The other edit stays, and is all there is to save.
        assertEquals(LocalTime.of(7, 30), state.appliedTime)
        viewModel.updateAppliedTime(LocalTime.of(8, 0))
        assertFalse(viewModel.uiState.value.hasUnsavedPatchEdit(PatchFacts(confirmed)))

        // Given again after it, a draft stands while the record's removal stays the same.
        viewModel.keepWearingPatch()
        records.value = listOf(confirmed.copy(count = 2))
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.patchEndCleared)
    }

    @Test
    fun patchSheet_anActionWithATimeOutsideItsPlanSlot_asksFirst_asSaveDoes() = runTest(dispatcher) {
        // A daily plan at 08:00: its Dec 1 slot is met only near that time.
        val groupId = UUID.fromString("5a7c0000-0000-0000-0000-000000000003")
        val group = testMedicationGroup(
            groupId = groupId,
            name = "Patch",
            colorKey = MedicationGroupColorKey.INDIGO,
            times = listOf(LocalTime.of(8, 0)),
        )
        coEvery { medicationGroupRepository.getGroup(groupId) } returns group
        val planned = patchEntry.copy(sourceGroupUuid = groupId, scheduledFor = LocalDateTime.of(2026, 12, 1, 8, 0))
        val viewModel = patchSheet(planned)
        viewModel.updateAppliedDate(LocalDate.of(2026, 12, 3))
        viewModel.removePatchNow()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isScheduleFulfillmentWarningVisible)
        // Its confirm button repeats the action, not Save.
        assertEquals(R.string.patch_remove_now, viewModel.uiState.value.scheduleFulfillmentWarningConfirmRes)
        coVerify(exactly = 0) { medicationLogRepository.removePatchNow(any(), any(), any()) }
        viewModel.dismissScheduleFulfillmentWarning()
        viewModel.confirmPatchRemoval()
        assertEquals(R.string.patch_confirm, viewModel.uiState.value.scheduleFulfillmentWarningConfirmRes)
        // Save asks with Save.
        viewModel.dismissScheduleFulfillmentWarning()
        viewModel.saveEntry()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isScheduleFulfillmentWarningVisible)
        assertEquals(R.string.save, viewModel.uiState.value.scheduleFulfillmentWarningConfirmRes)

        // Dismissed, nothing is written; asked again and confirmed, the action runs.
        viewModel.dismissScheduleFulfillmentWarning()
        assertFalse(viewModel.uiState.value.isScheduleFulfillmentWarningVisible)
        coVerify(exactly = 0) { medicationLogRepository.removePatchNow(any(), any(), any()) }
        viewModel.removePatchNow()
        viewModel.saveEntryAfterFulfillmentWarning()
        advanceUntilIdle()
        coVerify(exactly = 1) { medicationLogRepository.removePatchNow(patchId, patchNow, any()) }
        val state = viewModel.uiState.value
        assertFalse(state.isScheduleFulfillmentWarningVisible)
        assertTrue(state.isSaved)
        assertEquals(R.string.patch_removed_snackbar, state.patchMessage)
    }

    @Test
    fun patchSheet_anEditedTimeAfterNow_isRefusedUnderTheTime() = runTest(dispatcher) {
        val viewModel = patchSheet()
        coEvery { medicationLogRepository.removePatchNow(any(), any(), any()) } throws
            PatchWriteRefusedException(PatchWriteRefusal.REMOVED_BEFORE_APPLIED)
        viewModel.updateAppliedDate(LocalDate.of(2026, 12, 5))
        viewModel.removePatchNow()
        advanceUntilIdle()
        val state = viewModel.uiState.value
        assertFalse(state.isSaved)
        assertFalse(state.isSaving)
        assertNull(state.patchMessage)
        assertEquals(R.string.patch_error_applied_after_removal, state.patchErrorRes)
        coVerify(exactly = 0) { medicationReminderScheduler.rescheduleAll(any()) }
    }

    @Test
    fun patchSheet_theRemovalTimeIsADraft_writtenOnlyBySave() = runTest(dispatcher) {
        val removed = patchEntry.copy(patchWearHours = null, patchRemovedAt = patchHour(10))
        val viewModel = patchSheet(removed)
        coEvery { anyPatchSave(patchRemovedAt = any()) } returns Unit

        viewModel.setPatchRemovedAt(patchHour(12))
        advanceUntilIdle()
        assertEquals(patchHour(12), viewModel.uiState.value.patchRemovedAtDraft)
        assertFalse(viewModel.uiState.value.isSaving)
        coVerify(exactly = 0) { anyPatchSave(patchRemovedAt = any()) }
        coVerify(exactly = 0) { medicationReminderScheduler.rescheduleAll(any()) }

        viewModel.saveEntry()
        advanceUntilIdle()
        coVerify(exactly = 1) { anyPatchSave(patchRemovedAt = patchHour(12)) }
        assertTrue(viewModel.uiState.value.isSaved)
        assertNull(viewModel.uiState.value.patchMessage)
    }

    @Test
    fun patchSheet_aRemovalTimeAfterNow_isNow() = runTest(dispatcher) {
        val viewModel = patchSheet(patchEntry.copy(patchWearHours = null, patchRemovedAt = patchHour(10)))
        viewModel.setPatchRemovedAt(patchNow.plus(Duration.ofHours(3)))
        assertEquals(patchNow, viewModel.uiState.value.patchRemovedAtDraft)
    }

    @Test
    fun patchSheet_aRemovalTimeBeforeTheApplication_isRefusedUnderTheRemovalRow() = runTest(dispatcher) {
        val viewModel = patchSheet(patchEntry.copy(patchWearHours = null, patchRemovedAt = patchHour(10)))
        coEvery { anyPatchSave(patchRemovedAt = any()) } throws
            PatchWriteRefusedException(PatchWriteRefusal.REMOVED_BEFORE_APPLIED)
        viewModel.setPatchRemovedAt(patchHour(-1))
        viewModel.saveEntry()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.isSaved)
        assertEquals(R.string.patch_error_removal_before_applied, viewModel.uiState.value.patchErrorRes)
        // Picking again clears it.
        viewModel.setPatchRemovedAt(patchHour(1))
        assertNull(viewModel.uiState.value.patchErrorRes)
    }

    @Test
    fun patchSheet_confirm_writesTheAutomaticInstant_fromAnEditedApplicationTimeToo() = runTest(dispatcher) {
        coEvery { medicationLogRepository.confirmPatchRemoval(any(), any(), any()) } returns Unit
        // Removed automatically at 84 hours: Confirm keeps that instant.
        val viewModel = patchSheet()
        viewModel.confirmPatchRemoval()
        advanceUntilIdle()
        coVerify(exactly = 1) { medicationLogRepository.confirmPatchRemoval(patchId, patchHour(84), null) }
        assertTrue(viewModel.uiState.value.isSaved)
        assertEquals(R.string.patch_confirmed_snackbar, viewModel.uiState.value.patchMessage)
        coVerify(exactly = 1) { medicationReminderScheduler.rescheduleAll(any()) }

        // Put on half an hour earlier: 84 hours after that, saved with it.
        val edited = slot<ZonedDateTime>()
        val editedSheet = patchSheet()
        editedSheet.updateAppliedTime(LocalTime.of(7, 30))
        editedSheet.confirmPatchRemoval()
        advanceUntilIdle()
        coVerify {
            medicationLogRepository.confirmPatchRemoval(patchId, patchHour(84).minus(Duration.ofMinutes(30)), capture(edited))
        }
        assertEquals(patchOn.minus(Duration.ofMinutes(30)), edited.captured.toInstant())
    }

    @Test
    fun patchSheet_confirm_keepsTheApplicationSeconds_untilTheTimeIsEdited() = runTest(dispatcher) {
        coEvery { medicationLogRepository.confirmPatchRemoval(any(), any(), any()) } returns Unit
        // Put on at 08:00:45 for 24 hours: removed automatically at 08:00:45 the next day.
        val onAt = patchOn.plusSeconds(45)
        val viewModel = patchSheet(patchEntry.copy(appliedAt = onAt, patchWearHours = 24.0))
        assertEquals(onAt, viewModel.uiState.value.appliedInstant())
        viewModel.confirmPatchRemoval()
        advanceUntilIdle()
        // The application time is not written: the record keeps its seconds.
        coVerify(exactly = 1) {
            medicationLogRepository.confirmPatchRemoval(patchId, onAt.plus(Duration.ofHours(24)), null)
        }

        // Edited, the minute picked applies.
        val edited = patchSheet(patchEntry.copy(appliedAt = onAt, patchWearHours = 24.0))
        edited.updateAppliedTime(LocalTime.of(7, 30))
        assertEquals(patchOn.minus(Duration.ofMinutes(30)), edited.uiState.value.appliedInstant())
    }

    @Test
    fun patchSheet_save_keepsTheApplicationSeconds_untilTheTimeIsEdited() = runTest(dispatcher) {
        // Put on at 08:00:45; only its wear time changes: Save keeps 08:00:45.
        val onAt = patchOn.plusSeconds(45)
        coEvery { anyPatchSave(patchRemovedAt = any()) } returns Unit
        val viewModel = patchSheet(patchEntry.copy(appliedAt = onAt, patchWearHours = 24.0))
        viewModel.setPatchWear(PatchWearDraft.of(48.0))
        viewModel.saveEntry()
        advanceUntilIdle()
        coVerify(exactly = 1) {
            medicationLogRepository.saveEntry(
                uuid = patchId,
                medicineUuid = any(),
                applicationType = any(),
                doseInstruction = any(),
                sourceGroupUuid = any(),
                scheduleTimeUuid = any(),
                appliedAt = onAt,
                scheduledFor = any(),
                count = any(),
                appliedAtTimeZoneId = any(),
                doseAmountDelta = any(),
                patchWearHours = 48.0,
                patchRemovedAt = any(),
            )
        }

        // Edited, the minute picked applies.
        val edited = patchSheet(patchEntry.copy(appliedAt = onAt, patchWearHours = 24.0))
        edited.updateAppliedTime(LocalTime.of(7, 30))
        edited.saveEntry()
        advanceUntilIdle()
        coVerify(exactly = 1) {
            medicationLogRepository.saveEntry(
                uuid = patchId,
                medicineUuid = any(),
                applicationType = any(),
                doseInstruction = any(),
                sourceGroupUuid = any(),
                scheduleTimeUuid = any(),
                appliedAt = patchOn.minus(Duration.ofMinutes(30)),
                scheduledFor = any(),
                count = any(),
                appliedAtTimeZoneId = any(),
                doseAmountDelta = any(),
                patchWearHours = any(),
                patchRemovedAt = any(),
            )
        }
    }

    @Test
    fun patchSheet_aPatchDraftedLaterPairsWithTheFirstRemovalAfterIt() {
        // Put on at 10:00, "Remove patch" at 11:00 and 12:00; moved to 11:30, it ends at 12:00.
        fun removal(at: Instant) = MedicationLogEntry(
            uuid = UUID.randomUUID(),
            medicine = null,
            category = MedicationCategory.ESTRADIOL,
            applicationType = MedicationApplicationType.PATCH_OFF,
            doseInstruction = DoseInstruction.Noop,
            equivalentE2Mg = null,
            sourceGroupUuid = null,
            appliedAt = at,
        )
        val patch = patchEntry.copy(appliedAt = patchHour(2), patchWearHours = null)
        val eleven = removal(patchHour(3))
        val noon = removal(patchHour(4))
        val sheet = patchSheetFacts(listOf(noon, patch, eleven), patchId)!!
        assertEquals(PatchFacts(patch, eleven), sheet.facts)
        val drafted = sheet.drafted(patch.copy(appliedAt = patchHour(3).plus(Duration.ofMinutes(30))))
        assertEquals(noon, drafted.laterRemoval)
        assertEquals(patchHour(4), drafted.endsAt)
    }

    @Test
    fun patchSheet_confirmWithATimeOutsideItsPlanSlot_asksWithConfirm() = runTest(dispatcher) {
        val groupId = UUID.fromString("5a7c0000-0000-0000-0000-000000000004")
        coEvery { medicationGroupRepository.getGroup(groupId) } returns testMedicationGroup(
            groupId = groupId,
            name = "Patch",
            colorKey = MedicationGroupColorKey.INDIGO,
            times = listOf(LocalTime.of(8, 0)),
        )
        coEvery { medicationLogRepository.confirmPatchRemoval(any(), any(), any()) } returns Unit
        val planned = patchEntry.copy(sourceGroupUuid = groupId, scheduledFor = LocalDateTime.of(2026, 12, 1, 8, 0))
        val viewModel = patchSheet(planned)
        viewModel.updateAppliedDate(LocalDate.of(2026, 11, 30))
        viewModel.confirmPatchRemoval()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isScheduleFulfillmentWarningVisible)
        assertEquals(R.string.patch_confirm, viewModel.uiState.value.scheduleFulfillmentWarningConfirmRes)
        coVerify(exactly = 0) { medicationLogRepository.confirmPatchRemoval(any(), any(), any()) }
        viewModel.saveEntryAfterFulfillmentWarning()
        advanceUntilIdle()
        coVerify(exactly = 1) {
            medicationLogRepository.confirmPatchRemoval(patchId, patchHour(84).minus(Duration.ofDays(1)), any())
        }
    }

    @Test
    fun patchSheet_now_draftsARemovalAtNow() = runTest(dispatcher) {
        val viewModel = patchSheet()
        viewModel.setPatchRemovedNow()
        assertEquals(patchNow, viewModel.uiState.value.patchRemovedAtDraft)
        assertTrue(viewModel.uiState.value.hasUnsavedPatchEdit(PatchFacts(patchEntry)))
        // Picked at the very instant it came off by its wear time: still a removal by hand to save.
        viewModel.setPatchRemovedAt(patchHour(84))
        assertTrue(viewModel.uiState.value.hasUnsavedPatchEdit(PatchFacts(patchEntry)))
    }

    @Test
    fun patchSheet_removeAutomaticallyOffOnAWornPatch_savesItWornUntilRemoved() = runTest(dispatcher) {
        // Worn for a week, the sheet opened on its fourth day.
        val viewModel = patchSheet(patchEntry.copy(patchWearHours = 168.0))
        viewModel.setPatchWear(viewModel.uiState.value.patchWear.switched(false))
        assertNull(viewModel.uiState.value.patchWear.hours)
        coEvery { anyPatchSave(patchRemovedAt = any()) } returns Unit
        viewModel.saveEntry()
        advanceUntilIdle()
        coVerify(exactly = 1) {
            medicationLogRepository.saveEntry(
                uuid = patchId,
                medicineUuid = any(),
                applicationType = any(),
                doseInstruction = any(),
                sourceGroupUuid = any(),
                scheduleTimeUuid = any(),
                appliedAt = any(),
                scheduledFor = any(),
                count = any(),
                appliedAtTimeZoneId = any(),
                doseAmountDelta = any(),
                patchWearHours = null,
                patchRemovedAt = null,
            )
        }
        assertTrue(viewModel.uiState.value.isSaved)
    }

    @Test
    fun quickLog_scInjectionSavedBeforeGroupLoads_keepsSubcutaneousFlag() = runTest(dispatcher) {
        val groupId = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000010")
        val tcMedicine = testMedicine(
            uuid = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000010"),
            key = MedicationKey.TESTOSTERONE_CYPIONATE,
            preparation = MedicinePreparation.InjectionMultiUseVial(
                concentrationMgPerMl = 200.0,
                vialVolumeMl = 10.0,
            ),
        )
        val scPlanMedication = MedicationGroupMedication(
            uuid = UUID.fromString("cccccccc-0000-0000-0000-000000000010"),
            medicine = tcMedicine,
            applicationType = MedicationApplicationType.INJECTION,
            doseInstruction = DoseInstruction.VolumeMl(0.5),
            count = 1,
            isSubcutaneous = true,
        )
        val groupGate = CompletableDeferred<MedicationGroup?>()
        every { medicationGroupRepository.getCachedGroup(groupId) } returns null
        coEvery { medicationGroupRepository.getGroup(groupId) } coAnswers { groupGate.await() }
        coEvery {
            medicationLogRepository.saveEntry(
                uuid = any(),
                medicineUuid = any(),
                applicationType = any(),
                doseInstruction = any(),
                sourceGroupUuid = any(),
                scheduleTimeUuid = any(),
                appliedAt = any(),
                scheduledFor = any(),
                count = any(),
                appliedAtTimeZoneId = any(),
                doseAmountDelta = any(),
                patchWearHours = any(),
                patchRemovedAt = any(),
                isSubcutaneous = any(),
            )
        } returns Unit

        val fixedClock = java.time.Clock.fixed(
            testInstant(LocalDateTime.of(2026, 4, 22, 21, 0)),
            ZoneId.systemDefault(),
        )
        // Case 1: Opened without snapshot or explicit isSubcutaneous (isLoading = true);
        // saving before getGroup finishes must pick up isSubcutaneous = true once the plan loads.
        val deferredViewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicineStockRepository = medicineStockRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            clock = fixedClock,
        )
        deferredViewModel.initializeQuickLog(
            groupId = groupId,
            scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0),
            medicine = tcMedicine,
            applicationType = MedicationApplicationType.INJECTION,
            doseInstruction = DoseInstruction.VolumeMl(0.5),
            medicationCount = 1,
        )
        assertTrue(deferredViewModel.uiState.value.isLoading)
        deferredViewModel.saveEntry()
        groupGate.complete(
            testMedicationGroup(
                groupId = groupId,
                name = "Weekly T",
                colorKey = MedicationGroupColorKey.SKY,
            ).copy(medications = listOf(scPlanMedication)),
        )
        advanceUntilIdle()

        coVerify(exactly = 1) {
            medicationLogRepository.saveEntry(
                uuid = null,
                medicineUuid = tcMedicine.uuid,
                applicationType = MedicationApplicationType.INJECTION,
                doseInstruction = DoseInstruction.VolumeMl(0.5),
                sourceGroupUuid = groupId,
                scheduleTimeUuid = null,
                appliedAt = any(),
                scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0),
                count = 1,
                appliedAtTimeZoneId = any(),
                doseAmountDelta = any(),
                patchWearHours = null,
                patchRemovedAt = null,
                isSubcutaneous = true,
            )
        }

        // Case 2: Opened with snapshot (Home quick-log, isLoading = false) carrying isSubcutaneous = true;
        // saving immediately before getGroup returns must write isSubcutaneous = true.
        val snapshotGate = CompletableDeferred<MedicationGroup?>()
        coEvery { medicationGroupRepository.getGroup(groupId) } coAnswers { snapshotGate.await() }
        val snapshotViewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicineStockRepository = medicineStockRepository,
            medicationReminderScheduler = medicationReminderScheduler,
            clock = fixedClock,
        )
        snapshotViewModel.initializeQuickLog(
            groupId = groupId,
            scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0),
            medicine = tcMedicine,
            applicationType = MedicationApplicationType.INJECTION,
            doseInstruction = DoseInstruction.VolumeMl(0.5),
            medicationCount = 1,
            isSubcutaneous = true,
            sourceGroupName = "Weekly T",
            sourceGroupColorKey = MedicationGroupColorKey.SKY,
        )
        assertEquals(true, snapshotViewModel.uiState.value.doseInstructionDraft.isSubcutaneous)
        snapshotViewModel.saveEntry()
        advanceUntilIdle()

        coVerify(exactly = 2) {
            medicationLogRepository.saveEntry(
                uuid = null,
                medicineUuid = tcMedicine.uuid,
                applicationType = MedicationApplicationType.INJECTION,
                doseInstruction = DoseInstruction.VolumeMl(0.5),
                sourceGroupUuid = groupId,
                scheduleTimeUuid = null,
                appliedAt = any(),
                scheduledFor = LocalDateTime.of(2026, 4, 22, 21, 0),
                count = 1,
                appliedAtTimeZoneId = any(),
                doseAmountDelta = any(),
                patchWearHours = null,
                patchRemovedAt = null,
                isSubcutaneous = true,
            )
        }
        snapshotGate.complete(null)
    }

    @Test
    fun editExistingScInjection_savedBeforeRoomLoads_preservesSubcutaneousFlag() = runTest(dispatcher) {
        val entryId = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000099")
        val tcMedicine = testMedicine(
            uuid = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000099"),
            key = MedicationKey.TESTOSTERONE_CYPIONATE,
            preparation = MedicinePreparation.InjectionMultiUseVial(
                concentrationMgPerMl = 200.0,
                vialVolumeMl = 10.0,
            ),
        )
        val persistedScEntry = testMedicationLogEntry(
            uuid = entryId,
            medicine = tcMedicine,
            applicationType = MedicationApplicationType.INJECTION,
            doseInstruction = DoseInstruction.VolumeMl(0.5),
            sourceGroupUuid = null,
            appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 21, 0)),
        ).copy(isSubcutaneous = true)
        // Simulate a stale/restored snapshot lacking isSubcutaneous while Room load is still in flight.
        val staleSnapshotEntry = persistedScEntry.copy(isSubcutaneous = null)
        val entriesGate = CompletableDeferred<List<com.mkx.hrttracker.model.medication.MedicationLogEntry>>()
        coEvery { medicationLogRepository.getEntries(listOf(entryId)) } coAnswers { entriesGate.await() }
        coEvery {
            medicationLogRepository.saveEntry(
                uuid = any(),
                medicineUuid = any(),
                applicationType = any(),
                doseInstruction = any(),
                sourceGroupUuid = any(),
                scheduleTimeUuid = any(),
                appliedAt = any(),
                scheduledFor = any(),
                count = any(),
                appliedAtTimeZoneId = any(),
                doseAmountDelta = any(),
                patchWearHours = any(),
                patchRemovedAt = any(),
                isSubcutaneous = any(),
            )
        } returns Unit

        val viewModel = MedicationLogEntryViewModel(
            medicationLogRepository = medicationLogRepository,
            medicationGroupRepository = medicationGroupRepository,
            medicineStockRepository = medicineStockRepository,
            medicationReminderScheduler = medicationReminderScheduler,
        )
        viewModel.initialize(
            entryIds = listOf(entryId.toString()),
            editSnapshot = MedicationLogEntryEditSnapshot(entries = listOf(staleSnapshotEntry)),
        )
        assertTrue(viewModel.uiState.value.isLoading)

        viewModel.saveEntry()
        entriesGate.complete(listOf(persistedScEntry))
        advanceUntilIdle()

        coVerify(exactly = 1) {
            medicationLogRepository.saveEntry(
                uuid = entryId,
                medicineUuid = tcMedicine.uuid,
                applicationType = MedicationApplicationType.INJECTION,
                doseInstruction = DoseInstruction.VolumeMl(0.5),
                sourceGroupUuid = null,
                scheduleTimeUuid = null,
                appliedAt = any(),
                scheduledFor = null,
                count = 1,
                appliedAtTimeZoneId = any(),
                doseAmountDelta = any(),
                patchWearHours = null,
                patchRemovedAt = null,
                isSubcutaneous = true,
            )
        }
    }

    @Test
    fun bulkEditMixedImAndScInjections_untouchedRoutePassesNullToPreservePerRecordRoutes() =
        runTest(dispatcher) {
            val scEntryId = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000101")
            val imEntryId = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000102")
            val tcMedicine = testMedicine(
                uuid = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000101"),
                key = MedicationKey.TESTOSTERONE_CYPIONATE,
                preparation = MedicinePreparation.InjectionMultiUseVial(
                    concentrationMgPerMl = 200.0,
                    vialVolumeMl = 10.0,
                ),
            )
            val appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 21, 0))
            val scEntry = testMedicationLogEntry(
                uuid = scEntryId,
                medicine = tcMedicine,
                applicationType = MedicationApplicationType.INJECTION,
                doseInstruction = DoseInstruction.VolumeMl(0.5),
                sourceGroupUuid = null,
                appliedAt = appliedAt,
            ).copy(isSubcutaneous = true)
            val imEntry = scEntry.copy(uuid = imEntryId, isSubcutaneous = false)
            coEvery {
                medicationLogRepository.getEntries(listOf(scEntryId, imEntryId))
            } returns listOf(scEntry, imEntry)
            coEvery {
                medicationLogRepository.saveEntries(
                    uuids = any(),
                    medicineUuid = any(),
                    applicationType = any(),
                    doseInstruction = any(),
                    sourceGroupUuid = any(),
                    scheduleTimeUuid = any(),
                    appliedAt = any(),
                    scheduledFor = any(),
                    count = any(),
                    appliedAtTimeZoneId = any(),
                    isSubcutaneous = any(),
                )
            } returns Unit

            // A bulk edit sends null so SQL COALESCE keeps each record's own label.
            val untouchedViewModel = MedicationLogEntryViewModel(
                medicationLogRepository = medicationLogRepository,
                medicationGroupRepository = medicationGroupRepository,
                medicineStockRepository = medicineStockRepository,
                medicationReminderScheduler = medicationReminderScheduler,
            )
            untouchedViewModel.initialize(entryIds = listOf(scEntryId.toString(), imEntryId.toString()))
            advanceUntilIdle()
            untouchedViewModel.updateAppliedTime(LocalTime.of(21, 15))
            untouchedViewModel.saveEntry()
            advanceUntilIdle()

            coVerify(exactly = 1) {
                medicationLogRepository.saveEntries(
                    uuids = listOf(scEntryId, imEntryId),
                    medicineUuid = tcMedicine.uuid,
                    applicationType = MedicationApplicationType.INJECTION,
                    doseInstruction = DoseInstruction.VolumeMl(0.5),
                    sourceGroupUuid = null,
                    scheduleTimeUuid = null,
                    appliedAt = any(),
                    scheduledFor = null,
                    count = 1,
                    appliedAtTimeZoneId = any(),
                    isSubcutaneous = null,
                )
            }
        }

    @Test
    fun bulkEditMixedImAndScInjections_deferredSaveBeforeRoomLoadsPreservesPerRecordRoutes() =
        runTest(dispatcher) {
            val scEntryId = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000103")
            val imEntryId = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000104")
            val tcMedicine = testMedicine(
                uuid = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000103"),
                key = MedicationKey.TESTOSTERONE_CYPIONATE,
                preparation = MedicinePreparation.InjectionMultiUseVial(
                    concentrationMgPerMl = 200.0,
                    vialVolumeMl = 10.0,
                ),
            )
            val appliedAt = testInstant(LocalDateTime.of(2026, 4, 22, 21, 0))
            val scEntry = testMedicationLogEntry(
                uuid = scEntryId,
                medicine = tcMedicine,
                applicationType = MedicationApplicationType.INJECTION,
                doseInstruction = DoseInstruction.VolumeMl(0.5),
                sourceGroupUuid = null,
                appliedAt = appliedAt,
            ).copy(isSubcutaneous = true)
            val imEntry = scEntry.copy(uuid = imEntryId, isSubcutaneous = false)
            val entriesGate =
                CompletableDeferred<List<com.mkx.hrttracker.model.medication.MedicationLogEntry>>()
            coEvery {
                medicationLogRepository.getEntries(listOf(scEntryId, imEntryId))
            } coAnswers { entriesGate.await() }
            coEvery {
                medicationLogRepository.saveEntries(
                    uuids = any(),
                    medicineUuid = any(),
                    applicationType = any(),
                    doseInstruction = any(),
                    sourceGroupUuid = any(),
                    scheduleTimeUuid = any(),
                    appliedAt = any(),
                    scheduledFor = any(),
                    count = any(),
                    appliedAtTimeZoneId = any(),
                    isSubcutaneous = any(),
                )
            } returns Unit

            val viewModel = MedicationLogEntryViewModel(
                medicationLogRepository = medicationLogRepository,
                medicationGroupRepository = medicationGroupRepository,
                medicineStockRepository = medicineStockRepository,
                medicationReminderScheduler = medicationReminderScheduler,
            )
            viewModel.initialize(
                entryIds = listOf(scEntryId.toString(), imEntryId.toString()),
                editSnapshot = MedicationLogEntryEditSnapshot(entries = listOf(scEntry, imEntry)),
            )
            assertTrue(viewModel.uiState.value.isLoading)

            viewModel.updateAppliedTime(LocalTime.of(21, 30))
            viewModel.saveEntry()
            entriesGate.complete(listOf(scEntry, imEntry))
            advanceUntilIdle()

            coVerify(exactly = 1) {
                medicationLogRepository.saveEntries(
                    uuids = listOf(scEntryId, imEntryId),
                    medicineUuid = tcMedicine.uuid,
                    applicationType = MedicationApplicationType.INJECTION,
                    doseInstruction = DoseInstruction.VolumeMl(0.5),
                    sourceGroupUuid = null,
                    scheduleTimeUuid = null,
                    appliedAt = any(),
                    scheduledFor = null,
                    count = 1,
                    appliedAtTimeZoneId = any(),
                    isSubcutaneous = null,
                )
            }
        }
}

private fun testMedicationGroup(
    groupId: UUID,
    name: String,
    colorKey: MedicationGroupColorKey,
    times: List<LocalTime> = listOf(LocalTime.of(21, 0)),
    archived: Boolean = false,
): MedicationGroup {
    return MedicationGroup(
        uuid = groupId,
        name = name,
        colorKey = colorKey,
        schedule = MedicationGroupSchedule(
            type = MedicationGroupScheduleType.DAILY,
            interval = 1,
            since = LocalDate.of(2026, 4, 1),
            weeklyDaysOfWeek = emptySet(),
            times = times
        ),
        medications = emptyList(),
        createdAt = testInstant(LocalDateTime.of(2026, 4, 1, 12, 0)),
        updatedAt = testInstant(LocalDateTime.of(2026, 4, 22, 12, 0)),
        archivedAt = if (archived) testInstant(LocalDateTime.of(2026, 4, 23, 12, 0)) else null,
    )
}

private fun stockProjection(
    medicine: Medicine,
    unitsRemaining: Double = 4.0,
    state: MedicineStockState = MedicineStockState.NO_RUNWAY,
): MedicineStockProjection {
    return MedicineStockProjection(
        medicine = medicine,
        dosesPerDayMagnitude = 1.0,
        totalStockUnits = unitsRemaining,
        runway = RunwayProjection.NoSchedule,
        intervalDays = null,
        maxPerAdministration = 1.0,
        state = state,
    )
}
