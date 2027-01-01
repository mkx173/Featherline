package com.mkx.hrttracker.data.repository

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.mkx.hrttracker.data.local.DatabaseHolder
import com.mkx.hrttracker.data.local.HrtTrackerDatabase
import com.mkx.hrttracker.model.medication.MedicationCategory
import com.mkx.hrttracker.model.medication.MedicationKey
import com.mkx.hrttracker.model.medication.MedicinePreparation
import com.mkx.hrttracker.model.medication.MedicineSelection
import com.mkx.hrttracker.util.ToastManager
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Issue 121: a display name makes its own medication, so two brands of one drug and strength can both be kept. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NamedMedicineIdentityTest {
    private val databaseHolder: DatabaseHolder = mockk()
    private val gate: HomeSnapshotRepository = mockk()
    private lateinit var database: HrtTrackerDatabase
    private lateinit var repository: MedicineRepository

    private val valerate2mg = MedicinePreparation.Pill(strengthMgPerTablet = 2.0)

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            HrtTrackerDatabase::class.java,
        ).allowMainThreadQueries().build()
        coEvery { databaseHolder.get() } returns database
        every { databaseHolder.databaseFlow } returns MutableStateFlow(null)
        coEvery { databaseHolder.withTransaction<Any?>(any()) } coAnswers {
            database.withTransaction { firstArg<suspend (HrtTrackerDatabase) -> Any?>().invoke(database) }
        }
        coEvery { gate.runHomeDataMutation<Any?>(any()) } coAnswers { firstArg<suspend () -> Any?>().invoke() }
        mockkObject(ToastManager)
        every { ToastManager.showMessageRes(any()) } just Runs
        repository = MedicineRepository(
            databaseHolder = databaseHolder,
            homeSnapshotRepository = gate,
            stockMutator = MedicineStockMutator(),
            appScope = CoroutineScope(StandardTestDispatcher()),
        )
    }

    @After
    fun tearDown() {
        unmockkObject(ToastManager)
        database.close()
    }

    private suspend fun add(name: String?) = repository.findOrCreateForCatalog(
        medicationKey = MedicationKey.ESTRADIOL_VALERATE,
        preparation = valerate2mg,
        displayName = name,
    )

    @Test
    fun aSecondBrandIsItsOwnMedicationAndTheSameNameIsTheSameOne() = runTest {
        val estrade = add("Estrade")
        val progynova = add("Progynova")
        val unnamed = add(null)

        assertNotEquals(estrade.uuid, progynova.uuid)
        assertNotEquals(estrade.uuid, unnamed.uuid)
        assertNotEquals(progynova.uuid, unnamed.uuid)
        assertEquals(estrade.uuid, add("  estrade ").uuid)
        assertEquals(unnamed.uuid, add(null).uuid)
        // Every row reads back: its stored key is the one its name gives.
        assertEquals(3, repository.getAll().size)
    }

    @Test
    fun theSameNameInAnotherUnicodeFormIsTheSameMedication() = runTest {
        val nfc = "Estradi\u00f3l"
        val nfd = "Estradio\u0301l"
        suspend fun custom(name: String, displayName: String?) = repository.findOrCreateForCustom(
            customMedicationName = name,
            displayName = displayName,
            category = MedicationCategory.CUSTOM,
            preparation = valerate2mg,
        )

        val named = add(nfd)
        assertEquals(nfc, named.displayName)
        assertEquals(named.uuid, add(nfc).uuid)
        val custom = custom(nfd, nfd)
        assertEquals(MedicineSelection.Custom(nfc), custom.selection)
        assertEquals(custom.uuid, custom(nfc, nfc).uuid)

        val other = add("Other")
        try {
            repository.setDisplayName(other.uuid, nfd)
            fail("Renamed to a name in use")
        } catch (_: MedicineIdentityCollisionException) {
        }
        repository.setDisplayName(other.uuid, "$nfd 2")
        assertEquals("$nfc 2", repository.getByUuid(other.uuid)?.displayName)
        assertEquals(3, repository.getAll().size)
    }

    @Test
    fun aStoredKeyOfAnotherStrengthLoadsButNeverStandsInForThatStrength() = runTest {
        val twoMg = add(null)
        val row = database.medicineDao().getByUuid(twoMg.uuid.toString())!!
        val fourMgKey = row.identityKey.replace("=2", "=4")
        database.medicineDao().insertAll(listOf(row.copy(identityKey = fourMgKey)))

        val loaded = repository.getByUuid(twoMg.uuid)
        assertEquals(valerate2mg, loaded?.preparation)
        assertEquals(twoMg.identityKey, loaded?.identityKey)
        try {
            repository.findOrCreateForCatalog(
                medicationKey = MedicationKey.ESTRADIOL_VALERATE,
                preparation = MedicinePreparation.Pill(strengthMgPerTablet = 4.0),
                displayName = null,
            )
            fail("The 2 mg medication was returned for 4 mg")
        } catch (_: IllegalStateException) {
        }
    }

    // Two rows could then share one key, which makes restore refuse the whole backup.
    @Test
    fun aStoredKeySpelledAnotherWayIsUsableButFailsTheBackupRead() = runTest {
        val first = add(null)
        val row = database.medicineDao().getByUuid(first.uuid.toString())!!
        database.medicineDao().insertAll(listOf(row.copy(identityKey = row.identityKey + ".0")))
        add(null)

        assertEquals(List(2) { first.identityKey }, repository.getAllActive().map { it.identityKey })
        try {
            repository.getAll()
            fail("A backup would hold two medications with one key")
        } catch (_: IllegalStateException) {
        }
    }

    // Restore needs the prefix on every imported medication.
    @Test
    fun anImportedMedicationWithoutAnImportedKeyIsUsableButFailsTheBackupRead() = runTest {
        val row = database.medicineDao().getByUuid(add(null).uuid.toString())!!
        val external = "transmtf|ORAL|ESTRADIOL_VALERATE|mg:2"
        for (key in listOf(external, row.identityKey)) {
            database.medicineDao().insertAll(listOf(row.copy(identityKey = key, importedFromExternalTracker = true)))
            assertEquals(1, repository.getAllActive().size)
            try {
                repository.getAll()
                fail("A backup would hold an imported medication keyed $key")
            } catch (_: IllegalStateException) {
            }
        }
        database.medicineDao().insertAll(listOf(row.copy(identityKey = "E|$external", importedFromExternalTracker = true)))
        assertEquals("E|$external", repository.getAll().single().identityKey)
    }

    @Test
    fun aRenameToANameTakenAtThatStrengthIsRefusedAndAFreeOneIsKept() = runTest {
        val estrade = add("Estrade")
        val progynova = add("Progynova")
        add(null)

        assertRenameCollides(progynova.uuid, "ESTRADE")
        assertRenameCollides(progynova.uuid, null)

        repository.setDisplayName(progynova.uuid, "Progynova Bayer")
        assertEquals("Progynova Bayer", repository.getByUuid(progynova.uuid)?.displayName)
        // The old name is free again.
        assertNotEquals(progynova.uuid, add("Progynova").uuid)
        assertEquals(estrade.uuid, add("Estrade").uuid)
    }

    @Test
    fun aRenamedMedicationKeepsItsNameThroughAPreparationEdit() = runTest {
        val estrade = add("Estrade")
        repository.updatePreparation(estrade.uuid, MedicinePreparation.Pill(strengthMgPerTablet = 1.0))

        val edited = checkNotNull(repository.getByUuid(estrade.uuid))
        assertEquals("Estrade", edited.displayName)
        assertEquals(1.0, (edited.preparation as MedicinePreparation.Pill).strengthMgPerTablet, 0.0)
        // The 2 mg slot it left is free for an unnamed one.
        assertNotEquals(estrade.uuid, add(null).uuid)
    }

    // The sheet saves a rename and a strength change together: the identity is checked from both.
    @Test
    fun aRenameWithAStrengthChangeIsCheckedAtTheNewStrength_andARefusalSavesNeither() = runTest {
        val estrade = add("Estrade")
        add("Progynova")
        val progynova1mg = MedicinePreparation.Pill(strengthMgPerTablet = 1.0)

        repository.updateDetails(estrade.uuid, rename = true, displayName = "Progynova", preparation = progynova1mg)

        val edited = checkNotNull(repository.getByUuid(estrade.uuid))
        assertEquals("Progynova", edited.displayName)
        assertEquals(progynova1mg, edited.preparation)

        // Back to 2 mg under the name Progynova 2 mg already has: refused, and nothing is saved.
        try {
            repository.updateDetails(estrade.uuid, rename = true, displayName = "progynova", preparation = valerate2mg)
            fail("Expected Progynova 2 mg to collide")
        } catch (_: MedicineIdentityCollisionException) {
        }
        val unchanged = checkNotNull(repository.getByUuid(estrade.uuid))
        assertEquals("Progynova", unchanged.displayName)
        assertEquals(progynova1mg, unchanged.preparation)
    }

    private suspend fun assertRenameCollides(uuid: java.util.UUID, name: String?) {
        val before = repository.getByUuid(uuid)?.displayName
        try {
            repository.setDisplayName(uuid, name)
            fail("Expected renaming to \"$name\" to collide")
        } catch (_: MedicineIdentityCollisionException) {
        }
        assertEquals(before, repository.getByUuid(uuid)?.displayName)
    }

    @Test
    fun clearingAFreeNameGivesTheUnnamedKey() = runTest {
        val estrade = add("Estrade")
        repository.setDisplayName(estrade.uuid, null)

        assertNull(repository.getByUuid(estrade.uuid)?.displayName)
        assertEquals(estrade.uuid, add(null).uuid)
    }
}
