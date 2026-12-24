package com.mkx.hrttracker.data.repository

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.mkx.hrttracker.data.backup.BackupCrypto
import com.mkx.hrttracker.data.backup.BackupExportService
import com.mkx.hrttracker.data.backup.BackupSnapshotJsonCodec
import com.mkx.hrttracker.data.backup.KeyringCrypto
import com.mkx.hrttracker.data.backup.TestBackupArgon2KeyDeriver
import com.mkx.hrttracker.data.local.DatabaseHolder
import com.mkx.hrttracker.data.local.HrtTrackerDatabase
import com.mkx.hrttracker.model.home.HomeCardLayout
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.Medicine
import com.mkx.hrttracker.model.medication.MedicineIdentityKey
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.MedicineSelection
import com.mkx.hrttracker.model.medication.MedicineStock
import com.mkx.hrttracker.model.personalization.UserProfile
import com.mkx.hrttracker.model.settings.SettingsState
import com.mkx.hrttracker.widget.WidgetAppearance
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GelActuationEditTest {
    private lateinit var database: HrtTrackerDatabase
    private lateinit var databaseHolder: DatabaseHolder
    private lateinit var medicineRepository: MedicineRepository

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            HrtTrackerDatabase::class.java,
        )
            .allowMainThreadQueries()
            .build()
        databaseHolder = mockk {
            every { databaseFlow } returns kotlinx.coroutines.flow.MutableStateFlow(database)
            coEvery { get() } returns database
            coEvery { awaitOpen() } returns database
            coEvery { withTransaction<Any?>(any()) } coAnswers {
                val block = firstArg<suspend (HrtTrackerDatabase) -> Any?>()
                database.withTransaction { block(database) }
            }
        }
        val gate = mockk<HomeSnapshotRepository> {
            coEvery { runHomeDataMutation<Any?>(any()) } coAnswers {
                firstArg<suspend () -> Any?>().invoke()
            }
        }
        medicineRepository = MedicineRepository(
            databaseHolder = databaseHolder,
            homeSnapshotRepository = gate,
            stockMutator = mockk(relaxed = true),
            appScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined),
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun updateDetails_gelActuationStrength_updatesColumnIdentityKeyAndExportsCleanly() = runTest {
        val now = Instant.parse("2026-12-24T12:00:00Z")
        val uuid = UUID.fromString("00000000-0000-4000-8000-00000000e001")
        val initialPrep = MedicinePreparation.GelActuation(mgPerActuation = 12.5)
        val initial = Medicine(
            uuid = uuid,
            selection = MedicineSelection.Catalog(MedicationKey.TESTOSTERONE_GEL),
            category = MedicationCategory.TESTOSTERONE,
            preparation = initialPrep,
            displayName = null,
            identityKey = MedicineIdentityKey.catalog(MedicationKey.TESTOSTERONE_GEL, initialPrep),
            createdAt = now,
            updatedAt = now,
            archivedAt = null,
            stock = MedicineStock(),
        )
        database.medicineDao().insert(initial.toEntity())

        val updatedPrep = MedicinePreparation.GelActuation(mgPerActuation = 20.25)
        medicineRepository.updateDetails(
            uuid = uuid,
            rename = false,
            displayName = null,
            preparation = updatedPrep,
            now = now.plusSeconds(60),
        )

        val persisted = requireNotNull(database.medicineDao().getByUuid(uuid.toString()))
        assertEquals(20.25, requireNotNull(persisted.gelMgPerActuation), 1e-9)
        assertEquals(
            MedicineIdentityKey.catalog(MedicationKey.TESTOSTERONE_GEL, updatedPrep),
            persisted.identityKey,
        )
        val tolerantRead = persisted.toMedicineModelOrNull()
        assertNotNull(tolerantRead)
        assertEquals(updatedPrep, tolerantRead!!.preparation)

        val backupCrypto = BackupCrypto(TestBackupArgon2KeyDeriver())
        val exportService = BackupExportService(
            context = mockk(relaxed = true) { every { packageName } returns "com.mkx.hrttracker" },
            databaseHolder = databaseHolder,
            settingsRepository = mockk {
                every { onboardingCompleted } returns flowOf(false)
                every { pkCalibrationIntroSeen } returns flowOf(false)
                every { stockNudgeEnabledFlow } returns flowOf(true)
                every { stockNudgeUserEnabledFlow } returns flowOf(false)
                every { homeCardLayoutFlow } returns flowOf(HomeCardLayout())
                coEvery { getCurrentSettings() } returns SettingsState()
            },
            userProfileRepository = mockk { coEvery { getCurrentProfile() } returns UserProfile() },
            medicineRepository = medicineRepository,
            medicationGroupRepository = mockk { coEvery { getGroups() } returns emptyList() },
            medicationLogRepository = mockk { coEvery { getEntries() } returns emptyList() },
            bloodTestRepository = mockk {
                coEvery { getCustomAnalytes() } returns emptyList()
                coEvery { getPanels() } returns emptyList()
            },
            pkCalibrationStorageRepository = mockk { coEvery { getAllMetadata() } returns emptyList() },
            widgetAppearanceRepository = mockk {
                coEvery { currentEffective(null) } returns WidgetAppearance.Default
                coEvery { migrateFromLegacySettingsIfNeeded() } returns false
            },
            journalRepository = mockk {
                coEvery { getTrackedDateEntities() } returns emptyList()
                coEvery { getNoteEntities() } returns emptyList()
            },
            backupCrypto = backupCrypto,
            keyringCrypto = KeyringCrypto(backupCrypto),
        )
        val json = exportService.buildBackupSnapshotJson(now.plusSeconds(120))
        val decoded = requireNotNull(BackupSnapshotJsonCodec.decode(json))
        assertEquals(20.25, requireNotNull(decoded.medicines.single().gelMgPerActuation), 1e-9)
    }
}
