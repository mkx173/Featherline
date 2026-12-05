package com.mkx.hrttracker.data.backup

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.work.WorkInfo
import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import java.io.IOException
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** One scheduled backup run against an in-memory folder, a real store and real crypto. */
class ScheduledBackupRunTest {
    @get:Rule
    val tmpFolder = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val store by lazy {
        ScheduledBackupStore(
            PreferenceDataStoreFactory.create(scope = scope, produceFile = { tmpFolder.newFile("scheduled_backup.preferences_pb") }),
        )
    }
    private val storage = FakeStorage()
    private val backupCrypto = BackupCrypto(TestBackupArgon2KeyDeriver())
    private val keyringCrypto = KeyringCrypto(backupCrypto)
    private val mk = ByteArray(32) { 7 }
    private val keyringJson = keyringCrypto.encode(keyringCrypto.newKeyring(mk, RecoveryKey.generate(), now = 1L))
    private var snapshot = snapshot()
    private var now = Instant.parse("2026-10-26T03:00:00Z")

    @After
    fun tearDown() {
        scope.cancel()
    }

    private suspend fun run(
        readKey: suspend () -> BackupKeyMaterial? = { BackupKeyMaterial(mk.copyOf(), keyringJson) },
        validate: (String) -> Unit = ::validate,
        kind: ScheduledBackupKind = ScheduledBackupKind.AUTO,
    ): ScheduledBackupOutcome = runScheduledBackup(
        store = store,
        storageFor = { storage },
        readKey = readKey,
        buildSnapshot = { snapshot.copy(exportedAtEpochMillis = it.toEpochMilli()) },
        validateSnapshotJson = validate,
        backupCrypto = backupCrypto,
        keyringCrypto = keyringCrypto,
        deviceId = DEVICE_ID,
        model = "SM-S948Q",
        now = now,
        kind = kind,
    )

    private fun validate(json: String) {
        requireNotNull(BackupSnapshotJsonCodec.decode(json)).toValidatedSnapshot("com.mkx.hrttracker")
    }

    private suspend fun turnOn() = store.setFolder("content://folder")

    private fun ownName(day: Int) = "featherline-auto-SM-S948Q-$DEVICE_ID-2026-10-${"%02d".format(day)}_03-00-00Z.hrtbackup"

    @Test
    fun off_writesNothing() = runBlocking {
        assertEquals(ScheduledBackupOutcome.UNCHANGED, run())
        assertTrue(storage.files.isEmpty())
    }

    @Test
    fun theFirstRun_writesOneFileThatRestores_andRecordsIt() = runBlocking {
        turnOn()

        assertEquals(ScheduledBackupOutcome.WRITTEN, run())

        val (file, bytes) = storage.files.values.single()
        assertEquals("featherline-auto-SM-S948Q-$DEVICE_ID-2026-10-26_03-00-00Z.flbackup", file.name)
        // The same file Backup to file writes: its keyring inside, opened with the key.
        assertEquals(keyringJson, backupCrypto.peekKeyring(bytes))
        validate(backupCrypto.decryptWithKey(bytes, mk).toString(Charsets.UTF_8))
        val state = store.current()
        assertEquals(file.id, state.lastFileId)
        assertNotNull(state.lastHash)
        assertEquals(now, state.lastSuccessAt)
        assertNull(state.error)
    }

    @Test
    fun unchangedData_writesNothing_butCountsAsABackup() = runBlocking {
        turnOn()
        run()
        now += Duration.ofDays(1)

        assertEquals(ScheduledBackupOutcome.UNCHANGED, run())

        assertEquals(1, storage.files.size)
        assertEquals(now, store.current().lastSuccessAt)
    }

    @Test
    fun aFileDeletedFromTheFolder_isWrittenAgain() = runBlocking {
        turnOn()
        run()
        storage.files.clear()
        now += Duration.ofDays(1)

        run()

        assertEquals(1, storage.files.size)
    }

    @Test
    fun changedData_orTheSameDataWithAChangedKeyring_writesANewFile() = runBlocking {
        turnOn()
        run()
        now += Duration.ofDays(1)
        snapshot = snapshot.copy(settings = snapshot.settings.copy(darkModeOption = "DARK"))
        run()
        assertEquals(2, storage.files.size)

        now += Duration.ofDays(1)
        val slotAdded = keyringCrypto.encode(keyringCrypto.newKeyring(mk, RecoveryKey.generate(), now = 2L))
        run(readKey = { BackupKeyMaterial(mk.copyOf(), slotAdded) })

        assertEquals(3, storage.files.size)
    }

    @Test
    fun aCorruptReadBack_deletesTheNewFile_prunesNothing_andRetries() = runBlocking {
        turnOn()
        (10..20).forEach { storage.seed(ownName(it)) }
        storage.corruptOnGet = true

        assertEquals(ScheduledBackupOutcome.RETRY, run())

        assertEquals((10..20).map(::ownName), storage.names())
        assertNull(store.current().lastFileId)
    }

    @Test
    fun aSnapshotThatWontRestore_isDeleted_andRetried() = runBlocking {
        turnOn()

        assertEquals(ScheduledBackupOutcome.RETRY, run(validate = { throw IllegalArgumentException("Unknown medicine.") }))

        assertTrue(storage.files.isEmpty())
        assertNull(store.current().error)
    }

    @Test
    fun retention_keepsThisPhonesNewest10_andNeverAnotherPhonesOrAManualFile() = runBlocking {
        turnOn()
        (15..25).forEach { storage.seed(ownName(it)) }
        val others = listOf(
            "featherline-auto-SM-S948Q-b4e5f6a7-2026-10-01_03-00-00Z.hrtbackup",
            "featherline-auto-SM-G981B-b4e5f6a7-2026-10-02_03-00-00Z.hrtbackup",
            "featherline-auto-SM-G981B-b4e5f6a7-2026-10-03_03-00-00Z.hrtbackup",
            "featherline-backup-2026-10-01_09-15-00.hrtbackup",
            "featherline-backup-2026-10-02_21-40-00.hrtbackup",
        )
        others.forEach(storage::seed)

        run()

        // The 11 seeded and the new one: the two oldest go.
        assertEquals(setOf(ownName(15), ownName(16)), storage.deleted.toSet())
        assertTrue(storage.names().containsAll(others))
        assertEquals(10, storage.names().count { parseScheduledBackupName(it)?.deviceId == DEVICE_ID })
    }

    @Test
    fun aKeyringARestoreWouldRefuse_isTheKeysError_writingAndDeletingNothing() = runBlocking {
        turnOn()
        (20..22).forEach { storage.seed(ownName(it)) }
        store.setDeleteOldFiles(true)
        val keyring = keyringCrypto.decode(keyringJson)
        val damaged = keyringCrypto.encode(keyring.copy(slots = keyring.slots.map { it.copy(wrapped = "AAAA") }))

        assertEquals(ScheduledBackupOutcome.FAILURE, run(readKey = { BackupKeyMaterial(mk.copyOf(), damaged) }))

        assertEquals((20..22).map(::ownName), storage.names())
        assertEquals(ScheduledBackupError.KEY, store.current().error)
    }

    @Test
    fun theLastFileCutShortSince_isWrittenAgain_thoughNothingChanged() = runBlocking {
        turnOn()
        run()
        val (file, _) = storage.files.values.single()
        storage.files[file.id] = file.copy(sizeBytes = 0) to ByteArray(0)
        now += Duration.ofDays(1)

        assertEquals(ScheduledBackupOutcome.WRITTEN, run())

        val state = store.current()
        assertEquals(storage.files.getValue(state.lastFileId!!).first.sizeBytes, state.lastFileSize)
        assertTrue(state.lastFileSize!! > 0)
    }

    @Test
    fun aFileLeftByARunThatDied_goesBeforeItIsCounted() = runBlocking {
        turnOn()
        (10..19).forEach { storage.seed(ownName(it)) }
        // Newer than the ten good ones, and never verified.
        storage.seed(ownName(25))
        store.setPendingFile(ownName(25))

        assertEquals(ScheduledBackupOutcome.WRITTEN, run())

        // The cut-off file and the oldest good one: ten that restore are left, the new one among them.
        assertEquals(listOf(ownName(25), ownName(10)), storage.deleted)
        assertEquals(10, storage.files.size)
        assertNull(store.current().pendingFileName)
    }

    @Test
    fun aSecondBackupInTheSameSecond_writesNothing_andARetryDeletesNothing() = runBlocking {
        turnOn()
        assertEquals(ScheduledBackupOutcome.WRITTEN, run(kind = ScheduledBackupKind.MANUAL))
        val first = storage.names().single()

        // The same second: its name is taken, so nothing is noted, written or, later, deleted.
        storage.putError = IOException("refused")
        assertEquals(ScheduledBackupOutcome.UNCHANGED, run(kind = ScheduledBackupKind.MANUAL))
        assertNull(store.current().pendingFileName)
        now += Duration.ofSeconds(30)
        assertEquals(ScheduledBackupOutcome.RETRY, run(kind = ScheduledBackupKind.MANUAL))

        assertEquals(listOf(first), storage.names())
        assertTrue(storage.deleted.isEmpty())
    }

    @Test
    fun theSameFolderPickedAgain_stillClearsAFileLeftByARunThatDied() = runBlocking {
        turnOn()
        (10..19).forEach { storage.seed(ownName(it)) }
        storage.seed(ownName(25))
        store.setPendingFile(ownName(25))

        store.setFolder("content://folder")
        assertEquals(ScheduledBackupOutcome.WRITTEN, run())

        assertEquals(listOf(ownName(25), ownName(10)), storage.deleted)
        store.setFolder("content://another")
        assertNull(store.current().pendingFileName)
    }

    @Test
    fun afterAReplace_theNewFileIsThisPhonesOnly_andTheFlagClears() = runBlocking {
        turnOn()
        run()
        (20..22).forEach { storage.seed(ownName(it)) }
        val other = "featherline-auto-SM-G981B-b4e5f6a7-2026-10-02_03-00-00Z.hrtbackup"
        storage.seed(other)
        store.setDeleteOldFiles(true)
        now += Duration.ofHours(1)

        // Written though nothing changed: the old files go only after a verified write.
        assertEquals(ScheduledBackupOutcome.WRITTEN, run())

        val own = storage.names().filter { parseScheduledBackupName(it)?.deviceId == DEVICE_ID }
        assertEquals(listOf(store.current().lastFileId), storage.files.values.filter { it.first.name in own }.map { it.first.id })
        assertTrue(other in storage.names())
        assertFalse(store.current().deleteOldFiles)
    }

    @Test
    fun aFolderThatCantBeReached_isAFolderError_andDeletesNothing() = runBlocking {
        turnOn()
        storage.seed(ownName(20))
        storage.putError = SecurityException("Permission Denial")

        assertEquals(ScheduledBackupOutcome.FAILURE, run())

        assertEquals(ScheduledBackupError.FOLDER, store.current().error)
        assertEquals(listOf(ownName(20)), storage.names())
        // The next backup that works clears it.
        storage.putError = null
        run()
        assertNull(store.current().error)
    }

    @Test
    fun anOtherWriteFailure_retries_withoutAnError() = runBlocking {
        turnOn()
        storage.putError = IOException("Disk full")

        assertEquals(ScheduledBackupOutcome.RETRY, run())

        assertNull(store.current().error)
    }

    @Test
    fun noKey_orOneLost_isAKeyError_andAKeystoreDownForNow_retries() = runBlocking {
        turnOn()
        assertEquals(ScheduledBackupOutcome.FAILURE, run(readKey = { null }))
        assertEquals(ScheduledBackupError.KEY, store.current().error)

        store.setFolder("content://folder")
        assertEquals(ScheduledBackupOutcome.FAILURE, run(readKey = { throw BackupKeyUnreadableException(Exception()) }))
        assertEquals(ScheduledBackupError.KEY, store.current().error)

        store.setFolder("content://folder")
        assertEquals(ScheduledBackupOutcome.RETRY, run(readKey = { throw BackupKeyReadFailedException(Exception()) }))
        assertNull(store.current().error)
        assertTrue(storage.files.isEmpty())
    }

    @Test
    fun turnedOff_forgetsTheLastBackupsTime_soTurnedOnAgainIsntStale() = runBlocking {
        turnOn()
        assertEquals(ScheduledBackupOutcome.WRITTEN, run())
        assertNotNull(store.current().lastSuccessAt)

        store.setFolder(null)
        store.setFolder("content://folder")
        assertNull(store.current().lastSuccessAt)
    }

    @Test
    fun aKeyringThatIsntTheKeys_retries_writingNothing() = runBlocking {
        turnOn()
        val usedMk = ByteArray(32) { 8 }

        assertEquals(ScheduledBackupOutcome.RETRY, run(readKey = { BackupKeyMaterial(usedMk, keyringJson) }))

        assertTrue(storage.files.isEmpty())
        // The run zeroes the key it read.
        assertArrayEquals(ByteArray(32), usedMk)
    }

    @Test
    fun twoRunsAtOnce_writeOneFile() = runBlocking {
        turnOn()
        storage.yieldOnPut = true

        val first = async(Dispatchers.Default) { run() }
        val second = async(Dispatchers.Default) { run() }

        // One writes; the other, after it under the lock, finds nothing new.
        assertEquals(setOf(ScheduledBackupOutcome.WRITTEN, ScheduledBackupOutcome.UNCHANGED), setOf(first.await(), second.await()))
        assertEquals(1, storage.files.size)
    }

    @Test
    fun backUpNow_writesAKeptManualCopy_evenWithNothingNew() = runBlocking {
        turnOn()
        assertEquals(ScheduledBackupOutcome.WRITTEN, run())
        now += Duration.ofMinutes(1)

        assertEquals(ScheduledBackupOutcome.WRITTEN, run(kind = ScheduledBackupKind.MANUAL))

        assertEquals(2, storage.files.size)
        assertEquals(ScheduledBackupKind.MANUAL, parseScheduledBackupName(storage.names().last())?.kind)
        // The daily run after it finds that copy and skips.
        now += Duration.ofDays(1)
        assertEquals(ScheduledBackupOutcome.UNCHANGED, run())
    }

    @Test
    fun retentionAndAReplace_neverDeleteBackUpNowsCopies() = runBlocking {
        turnOn()
        (10..21).forEach { storage.seed(ownName(it)) }
        val manualCopies = (1..3).map { "featherline-manual-SM-S948Q-$DEVICE_ID-2026-10-0${it}_03-00-00Z.hrtbackup" }
        manualCopies.forEach(storage::seed)

        run()
        assertTrue(storage.names().containsAll(manualCopies))

        store.setDeleteOldFiles(true)
        now += Duration.ofHours(1)
        run()
        assertTrue(storage.names().containsAll(manualCopies))
        assertEquals(1, storage.names().count { parseScheduledBackupName(it)?.kind == ScheduledBackupKind.AUTO })
    }

    @Test
    fun aReminderRearmThatFails_letsTheDailyRunGoOn() = runBlocking {
        var rearmed = false

        rearmReminders({
            rearmed = true
            throw IllegalStateException("Room isn't open yet.")
        })

        assertTrue(rearmed)
    }

    @Test
    fun backUpNowsLine_followsItsRun() {
        assertEquals(BackUpNowStatus.RUNNING, backUpNowStatusOf(WorkInfo.State.ENQUEUED, runAttemptCount = 0))
        assertEquals(BackUpNowStatus.RUNNING, backUpNowStatusOf(WorkInfo.State.BLOCKED, 0))
        assertEquals(BackUpNowStatus.RUNNING, backUpNowStatusOf(WorkInfo.State.RUNNING, 0))
        // Queued again after an attempt: this one failed and will retry.
        assertEquals(BackUpNowStatus.FAILED, backUpNowStatusOf(WorkInfo.State.ENQUEUED, runAttemptCount = 1))
        assertEquals(BackUpNowStatus.WRITTEN, backUpNowStatusOf(WorkInfo.State.SUCCEEDED, 1))
        assertEquals(BackUpNowStatus.FAILED, backUpNowStatusOf(WorkInfo.State.FAILED, 1))
        assertNull(backUpNowStatusOf(WorkInfo.State.CANCELLED, 0))
    }

    // A folder in memory, files addressed by id as SAF does.
    private class FakeStorage : BackupStorage {
        val files = linkedMapOf<String, Pair<StoredBackup, ByteArray>>()
        val deleted = mutableListOf<String>()
        var putError: Exception? = null
        var corruptOnGet = false
        var yieldOnPut = false
        private var nextId = 0

        fun seed(name: String) {
            files["seed-$name"] = StoredBackup("seed-$name", name, 1, 0) to ByteArray(1)
        }

        fun names() = files.values.map { it.first.name }

        override suspend fun put(name: String, bytes: ByteArray): StoredBackup {
            putError?.let { throw it }
            if (yieldOnPut) yield()
            val file = StoredBackup("id${nextId++}", name, bytes.size.toLong(), 0)
            files[file.id] = file to bytes.copyOf()
            return file
        }

        override suspend fun list(): List<StoredBackup> = files.values.map { it.first }

        override suspend fun get(file: StoredBackup): ByteArray =
            files.getValue(file.id).second.copyOf().also { if (corruptOnGet) it[it.size - 1] = (it.last() + 1).toByte() }

        override suspend fun delete(file: StoredBackup) {
            if (files.remove(file.id) != null) deleted += file.name
        }
    }

    private companion object {
        const val DEVICE_ID = "a3f9c2d1"

        fun snapshot() = BackupSnapshot(
            exportedAtEpochMillis = 0L,
            app = BackupAppSnapshot(packageName = "com.mkx.hrttracker"),
            settings = BackupSettingsSnapshot(
                darkModeOption = "FOLLOW_SYSTEM",
                adaptiveColorEnabled = true,
                remindersEnabled = false,
                appLockGracePeriodOption = "ONE_MINUTE",
                hideScreenContentEnabled = false,
                onboardingCompleted = true,
                appLanguageOption = "ENGLISH",
                homeE2DisplayUnit = BloodUnitKey.PG_ML.storageValue,
                calibrationDefaultUnits = emptyMap(),
            ),
            userProfile = BackupUserProfileSnapshot(weightKg = null, weightOriginalValue = null, weightOriginalUnit = "KILOGRAMS"),
            medicines = emptyList(),
            medicationGroups = emptyList(),
            medicationLogs = emptyList(),
            customBloodAnalytes = emptyList(),
            bloodTestPanels = emptyList(),
        )
    }
}
