package com.mkx.hrttracker.data.backup

import com.mkx.hrttracker.data.repository.BloodTestRepository
import com.mkx.hrttracker.data.repository.MedicationGroupRepository
import com.mkx.hrttracker.data.repository.MedicationLogRepository
import com.mkx.hrttracker.data.repository.MedicineRepository
import com.mkx.hrttracker.data.repository.SettingsRepository
import com.mkx.hrttracker.data.repository.UserProfileRepository
import com.mkx.hrttracker.data.importer.ExternalImportParser
import com.mkx.hrttracker.data.repository.toMedicineModel
import com.mkx.hrttracker.data.repository.toMedicineModelStrict
import com.mkx.hrttracker.model.bloodtest.BloodTestPanel
import com.mkx.hrttracker.model.medication.MedicationApplicationType
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicationGroup
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.MedicationLogEntry
import com.mkx.hrttracker.model.medication.Medicine
import com.mkx.hrttracker.model.medication.MedicineIdentityKey
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.MedicineSelection
import com.mkx.hrttracker.model.medication.MedicineStock
import com.mkx.hrttracker.model.personalization.UserProfile
import com.mkx.hrttracker.model.settings.SettingsState
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.util.UUID

class BackupImportedTestosteroneRoundTripTest {
    @Test
    fun exportAndValidateRestore_roundTripsAllFourImportedTestosteroneMedicineTypes() = runTest {
        val now = Instant.parse("2026-12-24T12:00:00Z")
        val importedInjectionPrep = MedicinePreparation.ImportedInjection(
            administeredMg = 100.0,
            ester = MedicationKey.TESTOSTERONE_CYPIONATE,
        )
        val importedInjection = Medicine(
            uuid = UUID.fromString("00000000-0000-4000-8000-00000000a001"),
            selection = MedicineSelection.Custom("External tracker"),
            category = MedicationCategory.TESTOSTERONE,
            preparation = importedInjectionPrep,
            displayName = null,
            identityKey = MedicineIdentityKey.external(
                sourceApp = "oyama",
                applicationType = MedicationApplicationType.INJECTION,
                compound = MedicationKey.TESTOSTERONE_CYPIONATE.name,
                doseKey = MedicineIdentityKey.importedDoseKey(importedInjectionPrep),
            ),
            createdAt = now,
            updatedAt = now,
            archivedAt = null,
            stock = MedicineStock(),
            importedFromExternalTracker = true,
        )

        val importedGelPrep = MedicinePreparation.ImportedGel(appliedEstradiolMg = 50.0)
        val importedGel = Medicine(
            uuid = UUID.fromString("00000000-0000-4000-8000-00000000a002"),
            selection = MedicineSelection.Custom("External tracker"),
            category = MedicationCategory.TESTOSTERONE,
            preparation = importedGelPrep,
            displayName = null,
            identityKey = MedicineIdentityKey.external(
                sourceApp = "oyama",
                applicationType = MedicationApplicationType.GEL,
                compound = MedicationKey.TESTOSTERONE_GEL.name,
                doseKey = MedicineIdentityKey.importedDoseKey(importedGelPrep),
            ),
            createdAt = now,
            updatedAt = now,
            archivedAt = null,
            stock = MedicineStock(),
            importedFromExternalTracker = true,
        )

        val importedPatchPrep = MedicinePreparation.Patch(
            MedicinePreparation.PatchSpecification.TotalMg(4.0),
        )
        val importedPatch = Medicine(
            uuid = UUID.fromString("00000000-0000-4000-8000-00000000a003"),
            selection = MedicineSelection.Catalog(MedicationKey.TESTOSTERONE_PATCH),
            category = MedicationCategory.TESTOSTERONE,
            preparation = importedPatchPrep,
            displayName = "Testosterone patch",
            identityKey = MedicineIdentityKey.external(
                sourceApp = "oyama",
                applicationType = MedicationApplicationType.PATCH_ON,
                compound = MedicationKey.TESTOSTERONE_PATCH.name,
                doseKey = MedicineIdentityKey.importedDoseKey(importedPatchPrep),
            ),
            createdAt = now,
            updatedAt = now,
            archivedAt = null,
            stock = MedicineStock(),
            importedFromExternalTracker = true,
        )

        val importedCapsulePrep = MedicinePreparation.Capsule(strengthMgPerCapsule = 225.0)
        val importedCapsule = Medicine(
            uuid = UUID.fromString("00000000-0000-4000-8000-00000000a004"),
            selection = MedicineSelection.Catalog(MedicationKey.TESTOSTERONE_UNDECYLATE),
            category = MedicationCategory.TESTOSTERONE,
            preparation = importedCapsulePrep,
            displayName = "Testosterone undecanoate",
            identityKey = MedicineIdentityKey.external(
                sourceApp = "oyama",
                applicationType = MedicationApplicationType.ORAL,
                compound = MedicationKey.TESTOSTERONE_UNDECYLATE.name,
                doseKey = MedicineIdentityKey.importedDoseKey(importedCapsulePrep),
            ),
            createdAt = now,
            updatedAt = now,
            archivedAt = null,
            stock = MedicineStock(),
            importedFromExternalTracker = true,
        )

        val exportService = exportServiceFor(listOf(importedInjection, importedGel, importedPatch, importedCapsule))

        val json = exportService.buildBackupSnapshotJson(now)
        val decoded = requireNotNull(BackupSnapshotJsonCodec.decode(json))
        assertEquals(MedicationKey.TESTOSTERONE_GEL.name, decoded.medicines[1].medicationKey)

        val validated = decoded.toValidatedSnapshot("com.mkx.hrttracker")
        val restored = validated.medicines.map { entity -> entity.toMedicineModel() }
        assertEquals(4, restored.size)
        assertTrue(restored.all { it.importedFromExternalTracker })
        assertTrue(restored.all { it.category == MedicationCategory.TESTOSTERONE })
        assertEquals(importedInjectionPrep, restored[0].preparation)
        assertEquals(importedGelPrep, restored[1].preparation)
        assertEquals(importedPatchPrep, restored[2].preparation)
        assertEquals(importedCapsulePrep, restored[3].preparation)
    }

    @Test
    fun everyOtherDrugAnImportCreates_roundTrips() = runTest {
        val now = Instant.parse("2026-12-29T12:00:00Z")
        val rows = listOf("FIN", "DUT", "RALOX", "LEUP", "TRIP", "P4", "MPA", "NET", "ANA", "LET", "EXE", "CUSTOM")
            .joinToString { ester ->
                val route = if (ester == "LEUP" || ester == "TRIP") "injection" else "oral"
                """{ "id": "$ester", "timeH": 1, "route": "$route", "ester": "$ester", "customName": "A | b", "doseMG": 2.5 }"""
            }
        val parsed = ExternalImportParser().parse(
            """{"format":"kira-hrt","meta":{"version":3},"modes":{"transfem":{"events":[$rows],"labResults":[]}}}""",
        )
        assertEquals(12, parsed.medicationDoses.size)
        val medicines = parsed.medicationDoses.map { dose ->
            val identity = requireNotNull(dose.medicineIdentity)
            Medicine(
                uuid = UUID.randomUUID(),
                selection = identity.selection,
                category = identity.category,
                preparation = identity.preparation,
                displayName = identity.displayName,
                identityKey = identity.identityKey,
                createdAt = now,
                updatedAt = now,
                archivedAt = null,
                stock = MedicineStock(),
                importedFromExternalTracker = true,
            )
        }

        val json = exportServiceFor(medicines).buildBackupSnapshotJson(now)
        val validated = requireNotNull(BackupSnapshotJsonCodec.decode(json)).toValidatedSnapshot("com.mkx.hrttracker")

        assertEquals(medicines, validated.medicines.map { it.toMedicineModelStrict() })
    }

    @Test(expected = IllegalArgumentException::class)
    fun toValidatedSnapshot_rejectsImportedInjectionWithMismatchedCategoryAndEsterKey() {
        val now = 1_700_000_000_000L
        val snapshot = BackupSnapshot(
            exportedAtEpochMillis = now,
            app = BackupAppSnapshot(packageName = "com.mkx.hrttracker"),
            settings = BackupSettingsSnapshot(
                onboardingCompleted = false,
                remindersEnabled = false,
                darkModeOption = "SYSTEM",
                adaptiveColorEnabled = true,
                pureBlackEnabled = false,
                hazeBlurEnabled = true,
                appLanguageOption = "SYSTEM",
                homeE2DisplayUnit = "pg_ml",
                calibrationDefaultUnits = emptyMap(),
            ),
            userProfile = BackupUserProfileSnapshot(
                weightKg = null,
                weightOriginalValue = null,
                weightOriginalUnit = "KG",
                updatedAtEpochMillis = null,
            ),
            medicines = listOf(
                BackupMedicineSnapshot(
                    uuid = "00000000-0000-4000-8000-00000000a099",
                    selectionKind = "CUSTOM",
                    medicationKey = MedicationKey.TESTOSTERONE_CYPIONATE.name,
                    customMedicationName = "External tracker",
                    customMedicationNameNormalized = "external tracker",
                    category = MedicationCategory.ESTRADIOL.name,
                    preparationType = "IMPORTED_INJECTION",
                    strengthMgPerTablet = null,
                    strengthMgPerVial = 100.0,
                    concentrationMgPerMl = null,
                    vialVolumeMl = null,
                    concentrationPercent = null,
                    sachetWeightGrams = null,
                    containerWeightGrams = null,
                    patchTotalMg = null,
                    patchReleaseRateMcgPerDay = null,
                    displayName = null,
                    identityKey = "external:oyama:INJECTION:TC:mg:100",
                    createdAtEpochMillis = now,
                    updatedAtEpochMillis = now,
                    archivedAtEpochMillis = null,
                    importedFromExternalTracker = true,
                )
            ),
            medicationGroups = emptyList(),
            medicationLogs = emptyList(),
            customBloodAnalytes = emptyList(),
            bloodTestPanels = emptyList(),
        )
        snapshot.toValidatedSnapshot("com.mkx.hrttracker")
    }
}

/** The real export of these records, for a round trip through [toValidatedSnapshot]. */
internal fun exportServiceFor(
    medicines: List<Medicine>,
    logs: List<MedicationLogEntry> = emptyList(),
    panels: List<BloodTestPanel> = emptyList(),
    groups: List<MedicationGroup> = emptyList(),
): BackupExportService {
    val settingsRepository = mockk<SettingsRepository> {
        every { onboardingCompleted } returns flowOf(false)
        every { pkCalibrationIntroSeen } returns flowOf(false)
        every { stockNudgeEnabledFlow } returns flowOf(true)
        every { stockNudgeUserEnabledFlow } returns flowOf(false)
        every { homeCardLayoutFlow } returns flowOf(com.mkx.hrttracker.model.home.HomeCardLayout())
        coEvery { getCurrentSettings() } returns SettingsState()
    }
    val userProfileRepository = mockk<UserProfileRepository> {
        coEvery { getCurrentProfile() } returns UserProfile()
    }
    val medicineRepository = mockk<MedicineRepository> {
        coEvery { getAll() } returns medicines
    }
    val groupRepository = mockk<MedicationGroupRepository> {
        coEvery { getGroups() } returns groups
    }
    val logRepository = mockk<MedicationLogRepository> {
        coEvery { getEntries() } returns logs
    }
    val bloodTestRepository = mockk<BloodTestRepository> {
        coEvery { getCustomAnalytes() } returns emptyList()
        coEvery { getPanels() } returns panels
    }
    val backupCrypto = BackupCrypto(TestBackupArgon2KeyDeriver())
    val database: com.mkx.hrttracker.data.local.HrtTrackerDatabase = mockk()
    val databaseHolder: com.mkx.hrttracker.data.local.DatabaseHolder = mockk {
        coEvery { withTransaction<Any?>(any()) } coAnswers {
            firstArg<suspend (com.mkx.hrttracker.data.local.HrtTrackerDatabase) -> Any?>().invoke(database)
        }
    }
    return BackupExportService(
        context = mockk(relaxed = true) { every { packageName } returns "com.mkx.hrttracker" },
        databaseHolder = databaseHolder,
        settingsRepository = settingsRepository,
        userProfileRepository = userProfileRepository,
        medicineRepository = medicineRepository,
        medicationGroupRepository = groupRepository,
        medicationLogRepository = logRepository,
        bloodTestRepository = bloodTestRepository,
        pkCalibrationStorageRepository = mockk { coEvery { getAllMetadata() } returns emptyList() },
        widgetAppearanceRepository = mockk {
            coEvery { currentEffective(null) } returns com.mkx.hrttracker.widget.WidgetAppearance.Default
            coEvery { migrateFromLegacySettingsIfNeeded() } returns false
        },
        journalRepository = mockk {
            coEvery { getTrackedDateEntities() } returns emptyList()
            coEvery { getNoteEntities() } returns emptyList()
        },
        backupCrypto = backupCrypto,
        keyringCrypto = KeyringCrypto(backupCrypto),
    )
}
