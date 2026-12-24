package com.mkx.hrttracker.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mkx.hrttracker.data.local.HrtTrackerDatabase
import com.mkx.hrttracker.data.local.MedicationLogEntryEntity
import com.mkx.hrttracker.model.medication.DoseInstruction
import com.mkx.hrttracker.model.medication.DoseInstructionKind
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.testMedicine
import com.mkx.hrttracker.model.pk.HomeE2ChartWindowOption
import com.mkx.hrttracker.model.pk.PkHormone
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeDaoPatchOffTest {
    private lateinit var database: HrtTrackerDatabase

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            HrtTrackerDatabase::class.java,
        )
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun getTestosteronePkEntries_includesGlobalEstradiolCategoryPatchOffAndStopsTestosteronePatch() = runTest {
        val zoneId = ZoneId.of("UTC")
        val now = LocalDateTime.of(2026, 12, 24, 12, 0)
        val patchOnAt = now.minusDays(3).atZone(zoneId).toInstant()
        val patchOffAt = now.minusDays(2).atZone(zoneId).toInstant()
        val tPatchPrep = MedicinePreparation.Patch(
            MedicinePreparation.PatchSpecification.ReleaseRateMcgPerDay(5000.0),
        )
        val tPatch = com.mkx.hrttracker.model.medication.Medicine(
            uuid = UUID.fromString("00000000-0000-4000-8000-00000000c001"),
            selection = com.mkx.hrttracker.model.medication.MedicineSelection.Catalog(
                MedicationKey.TESTOSTERONE_PATCH,
            ),
            category = MedicationCategory.TESTOSTERONE,
            preparation = tPatchPrep,
            displayName = null,
            identityKey = com.mkx.hrttracker.model.medication.MedicineIdentityKey.catalog(
                MedicationKey.TESTOSTERONE_PATCH,
                tPatchPrep,
            ),
            createdAt = patchOnAt,
            updatedAt = patchOnAt,
            archivedAt = null,
            stock = com.mkx.hrttracker.model.medication.MedicineStock(),
        )
        database.medicineDao().insert(tPatch.toEntity())

        val patchOnEntity = MedicationLogEntryEntity(
            uuid = "00000000-0000-4000-8000-00000000c002",
            category = MedicationCategory.TESTOSTERONE.name,
            medicineUuid = tPatch.uuid.toString(),
            applicationType = MedicationApplicationType.PATCH_ON.name,
            doseInstructionKind = DoseInstructionKind.WHOLE_UNIT.name,
            tabletFractionNumerator = null,
            tabletFractionDenominator = null,
            doseVolumeMl = null,
            doseWeightGrams = null,
            equivalentE2Mg = null,
            sourceGroupUuid = null,
            scheduleTimeUuid = null,
            appliedAtEpochMillis = patchOnAt.toEpochMilli(),
            appliedAtTimeZoneId = zoneId.id,
            scheduledForIso = null,
            count = 1,
        )
        val patchOffEntity = MedicationLogEntryEntity(
            uuid = "00000000-0000-4000-8000-00000000c003",
            category = MedicationCategory.ESTRADIOL.name,
            medicineUuid = null,
            applicationType = MedicationApplicationType.PATCH_OFF.name,
            doseInstructionKind = DoseInstructionKind.NOOP.name,
            tabletFractionNumerator = null,
            tabletFractionDenominator = null,
            doseVolumeMl = null,
            doseWeightGrams = null,
            equivalentE2Mg = null,
            sourceGroupUuid = null,
            scheduleTimeUuid = null,
            appliedAtEpochMillis = patchOffAt.toEpochMilli(),
            appliedAtTimeZoneId = zoneId.id,
            scheduledForIso = null,
            count = 1,
        )
        database.medicationLogDao().insertEntries(listOf(patchOnEntity, patchOffEntity))

        val pkEntities = database.homeDao().getTestosteronePkEntries(
            startEpochMillis = now.minusDays(10).atZone(zoneId).toInstant().toEpochMilli(),
            endEpochMillis = Long.MAX_VALUE,
        )
        assertEquals(2, pkEntities.size)
        assertTrue(pkEntities.any { it.applicationType == MedicationApplicationType.PATCH_OFF.name })

        // Global PATCH_OFF must NOT surface as a latest estradiol dose for Home hero/toggle.
        val latestEstradiol = database.homeDao().getLatestEstradiolEntryOnOrBefore(
            onOrBeforeEpochMillis = Long.MAX_VALUE,
        )
        org.junit.Assert.assertNull(latestEstradiol)

        val medicinesByUuid = mapOf(tPatch.uuid.toString() to tPatch)
        val models = pkEntities.map { it.toMedicationLogEntryModel(medicinesByUuid) }
        val withoutRemoval = E2Derivation.deriveHomeEstimate(
            inputs = E2Inputs(
                estradiolEntries = emptyList(),
                plannedSources = emptyList(),
                weightKg = 70.0,
                option = HomeE2ChartWindowOption.SEVEN_DAYS,
                fit = null,
                hormone = PkHormone.TESTOSTERONE,
                testosteroneEntries = models.filter {
                    it.applicationType != MedicationApplicationType.PATCH_OFF
                },
            ),
            now = now,
            zoneId = zoneId,
            onBandFailure = {},
        )
        val withRemoval = E2Derivation.deriveHomeEstimate(
            inputs = E2Inputs(
                estradiolEntries = emptyList(),
                plannedSources = emptyList(),
                weightKg = 70.0,
                option = HomeE2ChartWindowOption.SEVEN_DAYS,
                fit = null,
                hormone = PkHormone.TESTOSTERONE,
                testosteroneEntries = models,
            ),
            now = now,
            zoneId = zoneId,
            onBandFailure = {},
        )

        val unremovedTail = withoutRemoval.projection.concentrations.last()
        val removedTail = withRemoval.projection.concentrations.last()
        assertTrue(
            "Global PATCH_OFF ($removedTail) must stop testosterone patch release ($unremovedTail)",
            removedTail < unremovedTail * 0.5,
        )
    }
}
