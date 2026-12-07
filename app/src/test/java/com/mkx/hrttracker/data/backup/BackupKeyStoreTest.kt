package com.mkx.hrttracker.data.backup

import com.mkx.hrttracker.data.local.FakeWrappedSecret
import com.mkx.hrttracker.data.local.WrappedSecretLostException
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.SecureRandom

class BackupKeyStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val keyringCrypto = KeyringCrypto(BackupCrypto(TestBackupArgon2KeyDeriver()))
    private val mk = ByteArray(32) { index -> index.toByte() }
    private val masterKeySecret = FakeWrappedSecret()
    private val recoveryKeySecret = FakeWrappedSecret()
    private val keyringFile by lazy { tempFolder.root.resolve("files/keyring.json") }

    // A newer build's field must survive: the store keeps the JSON verbatim.
    private val keyringJson by lazy {
        keyringCrypto.encode(keyringCrypto.newKeyring(mk, RECOVERY_KEY, now = CREATED_AT))
            .replaceFirst("{", "{\"futureField\":\"future\",")
    }

    private fun TestScope.newStore(): BackupKeyStore {
        tempFolder.root.resolve("files").mkdirs()
        tempFolder.root.resolve("no_backup").mkdirs()
        return BackupKeyStore(
            masterKeySecret = masterKeySecret,
            recoveryKeySecret = recoveryKeySecret,
            keyringFile = keyringFile,
            keyringTempFile = tempFolder.root.resolve("no_backup/keyring.json.tmp"),
            usedKeyIdsFile = tempFolder.root.resolve("no_backup/used_recovery_key_ids"),
            keyringCrypto = keyringCrypto,
            appScope = backgroundScope,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
    }

    @Test
    fun install_then_read_back() = runTest {
        newStore().install(mk, RECOVERY_KEY, keyringJson)

        // A fresh store (new process) evaluates the state from disk.
        val store = newStore()
        val keyState = store.keyState
        assertNull(keyState.value)
        testScheduler.runCurrent()
        val keyId = checkNotNull(keyringCrypto.decode(keyringJson).recoveryKeyId)
        assertEquals(BackupKeyState.Key(recoveryCreatedAt = CREATED_AT, recoveryKeyId = keyId), keyState.value)
        assertArrayEquals(mk, store.masterKey())
        assertEquals(RECOVERY_KEY, store.recoveryKey())
        assertEquals(keyringJson, store.keyringJson())
        assertArrayEquals(keyringJson.toByteArray(Charsets.UTF_8), keyringFile.readBytes())
    }

    @Test
    fun an_installed_keys_id_stays_used_after_the_key_goes() = runTest {
        val keyId = checkNotNull(keyringCrypto.decode(keyringJson).recoveryKeyId)
        val store = newStore()
        assertTrue(store.isKeyIdFree(keyId))

        store.install(mk, RECOVERY_KEY, keyringJson)
        store.clear()

        assertFalse(store.isKeyIdFree(keyId))
        // A new process reads it back.
        assertFalse(newStore().isKeyIdFree(keyId))
        assertTrue(newStore().isKeyIdFree("Maple-7ad"))
    }

    @Test
    fun recovery_keys_and_passkeys_share_one_list_of_used_ids() = runTest {
        val store = newStore()
        store.install(mk, RECOVERY_KEY, keyringJson)
        val recoverySlotId = keyringCrypto.decode(keyringJson).slots.single().id
        val passkey = keyringCrypto.wrapPasskeySlot(
            mk, ByteArray(32) { 2 }, "example.com", "Y3JlZA", "c2FsdA==", now = 7L, slotId = "passkey-slot",
        )
        val securityKey = keyringCrypto.wrapSecurityKeySlot(mk, ByteArray(32) { 3 }, "example.com", "a2V5", "c2FsdA==", now = 8L)
        assertTrue(store.isKeyIdFree(RecoveryKey.passkeyId("passkey-slot")))

        store.replaceKeyring(keyringCrypto.addSlot(keyringCrypto.addSlot(keyringJson, passkey), securityKey))

        assertFalse(newStore().isKeyIdFree(RecoveryKey.passkeyId("passkey-slot")))
        // A security key has no ID, so its slot's takes nothing.
        assertNull(securityKey.keyId)
        assertTrue(newStore().isKeyIdFree(RecoveryKey.id(securityKey.id)))
        assertTrue(newStore().isKeyIdFree(RecoveryKey.passkeyId(securityKey.id)))
        // A new recovery key skips the recovery key's ID, a new passkey the passkey's.
        val slotIds = listOf(recoverySlotId, "free-slot", "passkey-slot", "free-slot").iterator()
        val crypto = KeyringCrypto(BackupCrypto(TestBackupArgon2KeyDeriver()), ::SecureRandom, slotIds::next)
        assertEquals("free-slot", crypto.freshSlotId(isFree = newStore()::isKeyIdFree))
        assertEquals("free-slot", crypto.freshSlotId(RecoveryKey::passkeyId, newStore()::isKeyIdFree))
    }

    @Test
    fun a_used_id_is_matched_case_aside() = runTest {
        // An ID recorded before IDs were capitalised.
        newStore()
        tempFolder.root.resolve("no_backup/used_recovery_key_ids").writeText("maple-7ad\n")

        assertFalse(newStore().isKeyIdFree("Maple-7ad"))
        assertFalse(newStore().isKeyIdFree("maple-7ad"))
    }

    @Test
    fun key_state_names_each_slot_by_the_aaguid_its_meta_holds() = runTest {
        val store = newStore()
        store.install(mk, RECOVERY_KEY, keyringJson)
        val keyring = keyringCrypto.decode(keyringJson)
        val passkey = keyringCrypto.wrapPasskeySlot(
            mk, ByteArray(32) { 2 }, "example.com", "Y3JlZA", "c2FsdA==", now = 7L,
            aaguid = "ea9b8d66-4d01-1d21-3ce4-b6b48cb575d4",
        )
        store.replaceKeyring(keyringCrypto.encode(keyring.copy(slots = keyring.slots + passkey)))

        // A fresh store reads it back from disk, the AAGUID opened with MK.
        val fresh = newStore()
        fresh.masterKey()?.fill(0)
        val state = fresh.keyState.value as BackupKeyState.Key
        assertEquals("Google Password Manager", AuthenticatorNames.of(state.passkeySlots.single().aaguid))
        assertFalse(keyringFile.readText().contains("ea9b8d66"))
    }

    @Test
    fun keyring_without_prefs_is_no_key_and_the_file_is_deleted() = runTest {
        newStore().install(mk, RECOVERY_KEY, keyringJson)
        masterKeySecret.clear()

        assertNoKey(newStore())
        assertFalse(keyringFile.exists())
        assertNull(recoveryKeySecret.value)
    }

    @Test
    fun prefs_without_keyring_is_no_key_and_the_prefs_are_cleared() = runTest {
        newStore().install(mk, RECOVERY_KEY, keyringJson)
        keyringFile.delete()

        assertNoKey(newStore())
        assertNull(masterKeySecret.value)
        assertNull(recoveryKeySecret.value)
    }

    @Test
    fun mk_check_mismatch_is_no_key() = runTest {
        newStore().install(mk, RECOVERY_KEY, keyringJson)
        masterKeySecret.write(ByteArray(32) { 7 })

        assertNoKey(newStore())
        assertFalse(keyringFile.exists())
        assertNull(masterKeySecret.value)
    }

    // A keyring this build can't decode may be a newer build's (downgrade), so
    // both halves stay on disk for it. Install still overwrites them.
    @Test
    fun undecodable_keyring_is_no_key_but_is_left_in_place() = runTest {
        newStore().install(mk, RECOVERY_KEY, keyringJson)
        val newerKeyring = keyringJson.replace("\"version\":1", "\"version\":2")
        keyringFile.writeText(newerKeyring)

        val store = newStore()
        assertNoKey(store)
        assertEquals(newerKeyring, keyringFile.readText())
        assertArrayEquals(mk, masterKeySecret.value)
        assertEquals(RECOVERY_KEY.toByteArray().toList(), recoveryKeySecret.value?.toList())

        store.install(mk, RECOVERY_KEY, keyringJson)
        assertEquals(keyringJson, store.keyringJson())
    }

    // Damaged on disk, though it decodes and is this key's: a restore would refuse a backup
    // made with it, and the Recovery key page (the way to Replace) couldn't show its key.
    @Test
    fun a_keyring_a_restore_would_refuse_is_no_key_and_set_up_replaces_it() = runTest {
        newStore().install(mk, RECOVERY_KEY, keyringJson)
        val damaged = keyringCrypto.encode(keyringCrypto.decode(keyringJson).copy(recoveryKeyWrapped = "AAAA"))
        keyringFile.writeText(damaged)

        val store = newStore()
        assertNoKey(store)
        assertNull(store.masterKey())
        assertEquals(damaged, keyringFile.readText())

        store.install(mk, RECOVERY_KEY, keyringJson)
        assertEquals(keyringJson, store.keyringJson())
    }

    @Test
    fun undecodable_keyring_without_mk_is_deleted() = runTest {
        newStore().install(mk, RECOVERY_KEY, keyringJson)
        keyringFile.writeText("{not json")
        masterKeySecret.clear()

        assertNoKey(newStore())
        assertFalse(keyringFile.exists())
    }

    @Test
    fun lone_recovery_key_is_swept() = runTest {
        newStore().install(mk, RECOVERY_KEY, keyringJson)
        masterKeySecret.clear()
        keyringFile.delete()

        assertNoKey(newStore())
        assertNull(recoveryKeySecret.value)
    }

    @Test
    fun clear_is_no_key() = runTest {
        val store = newStore()
        store.install(mk, RECOVERY_KEY, keyringJson)
        store.clear()

        assertNoKey(store)
        assertFalse(keyringFile.exists())
        assertNull(masterKeySecret.value)
        assertNull(recoveryKeySecret.value)
    }

    @Test
    fun install_rejects_a_keyring_for_another_mk_and_keeps_the_current_key() = runTest {
        val store = newStore()
        store.install(mk, RECOVERY_KEY, keyringJson)

        val result = runCatching { store.install(ByteArray(32) { 7 }, null, keyringJson) }

        assertTrue(result.exceptionOrNull() is IllegalArgumentException)
        assertArrayEquals(mk, store.masterKey())
        assertEquals(RECOVERY_KEY, store.recoveryKey())
    }

    @Test
    fun install_rejects_an_all_zero_mk_whose_keyring_matches_it() = runTest {
        val store = newStore()
        store.install(mk, RECOVERY_KEY, keyringJson)
        val zeroMk = ByteArray(32)
        val zeroKeyringJson = keyringCrypto.encode(keyringCrypto.newKeyring(zeroMk, RECOVERY_KEY, now = CREATED_AT))

        val result = runCatching { store.install(zeroMk, RECOVERY_KEY, zeroKeyringJson) }

        assertTrue(result.exceptionOrNull() is IllegalArgumentException)
        assertArrayEquals(mk, store.masterKey())
    }

    @Test
    fun lost_keystore_key_is_unreadable_not_no_key_and_clears_nothing() = runTest {
        val store = newStore()
        store.install(mk, RECOVERY_KEY, keyringJson)
        masterKeySecret.readError = WrappedSecretLostException("Keystore")

        val error = runCatching { store.masterKey() }.exceptionOrNull()

        assertTrue(error is BackupKeyUnreadableException)
        assertTrue(keyringFile.isFile)
        assertTrue(recoveryKeySecret.value != null)
    }

    @Test
    fun other_keystore_failure_is_a_read_failure_and_the_key_is_back_once_it_passes() = runTest {
        val store = newStore()
        store.install(mk, RECOVERY_KEY, keyringJson)
        masterKeySecret.readError = IllegalStateException("Keystore")

        val error = runCatching { store.masterKey() }.exceptionOrNull()

        // Not the type the UI reads as No key and answers with a new key.
        assertTrue(error is BackupKeyReadFailedException)
        masterKeySecret.readError = null
        assertArrayEquals(mk, store.masterKey())
        assertEquals(RECOVERY_KEY, store.recoveryKey())
    }

    @Test
    fun a_lost_keystore_key_reads_as_lost_until_a_new_key_is_installed() = runTest {
        newStore().install(mk, RECOVERY_KEY, keyringJson)
        masterKeySecret.readError = WrappedSecretLostException("Keystore")
        val store = newStore()
        val keyState = store.keyState
        testScheduler.runCurrent()

        // Not null: the page would wait on it for good.
        assertEquals(BackupKeyState.Lost, keyState.value)

        // Set up again installs over it.
        masterKeySecret.readError = null
        store.install(mk, RECOVERY_KEY, keyringJson)
        assertEquals(BackupKeyState.Key(recoveryCreatedAt = CREATED_AT, recoveryKeyId = keyringCrypto.decode(keyringJson).recoveryKeyId), keyState.value)
    }

    @Test
    fun a_first_read_that_failed_is_read_again_on_retry() = runTest {
        newStore().install(mk, RECOVERY_KEY, keyringJson)
        val store = newStore()
        masterKeySecret.readError = IllegalStateException("Keystore")
        val keyState = store.keyState
        testScheduler.runCurrent()
        assertNull(keyState.value)

        masterKeySecret.readError = null
        store.retryKeyState()
        testScheduler.runCurrent()

        assertEquals(BackupKeyState.Key(recoveryCreatedAt = CREATED_AT, recoveryKeyId = keyringCrypto.decode(keyringJson).recoveryKeyId), keyState.value)
    }

    @Test
    fun install_that_fails_at_either_secret_keeps_the_current_key() = runTest {
        val newMk = ByteArray(32) { 7 }
        val newKeyringJson = keyringCrypto.encode(keyringCrypto.newKeyring(newMk, "new recovery key", now = CREATED_AT))
        for (failing in listOf(recoveryKeySecret, masterKeySecret)) {
            val store = newStore()
            store.install(mk, RECOVERY_KEY, keyringJson)
            failing.writeError = IllegalStateException("Keystore")

            val result = runCatching { store.install(newMk, "new recovery key", newKeyringJson) }

            assertTrue(result.exceptionOrNull() is IllegalStateException)
            failing.writeError = null
            // A fresh store reads the disk: the old key, whole.
            val reread = newStore()
            assertArrayEquals(mk, reread.masterKey())
            assertEquals(keyringJson, reread.keyringJson())
            // MK's failure comes after the new recovery key went in.
            assertEquals(RECOVERY_KEY, reread.recoveryKey())
        }
    }

    @Test
    fun install_whose_write_changes_the_secret_and_then_fails_keeps_the_current_key() = runTest {
        val newMk = ByteArray(32) { 7 }
        val newKeyringJson = keyringCrypto.encode(keyringCrypto.newKeyring(newMk, "new recovery key", now = CREATED_AT))
        for (failing in listOf(recoveryKeySecret, masterKeySecret)) {
            val store = newStore()
            store.install(mk, RECOVERY_KEY, keyringJson)
            // The disk stays full: putting the old value back fails the same way.
            failing.writeErrorAfterChange = IllegalStateException("commit")

            val result = runCatching { store.install(newMk, "new recovery key", newKeyringJson) }

            assertTrue(result.exceptionOrNull() is IllegalStateException)
            // The same process reads on, and sees the old key, whole.
            assertArrayEquals(mk, store.masterKey())
            assertEquals(keyringJson, store.keyringJson())
            // Never the new recovery key beside the old MK: not shown, and not
            // left in the stored copy, which Show no longer reads first.
            assertEquals(RECOVERY_KEY, store.recoveryKey())
            assertArrayEquals(RECOVERY_KEY.toByteArray(), recoveryKeySecret.value)
            failing.writeErrorAfterChange = null
            store.install(mk, RECOVERY_KEY, keyringJson)
        }
    }

    @Test
    fun a_stored_recovery_key_left_by_a_failed_rotation_is_never_the_one_shown() = runTest {
        newStore().install(mk, RECOVERY_KEY, keyringJson)
        // The rotation's recovery key reached the disk, its MK didn't, and
        // nothing could be put back: what the next process start reads.
        recoveryKeySecret.value = "GHJKMNPQRSTVWXYZ".toByteArray()

        val shown = checkNotNull(newStore().recoveryKey())

        assertEquals(RECOVERY_KEY, shown)
        assertArrayEquals(mk, keyringCrypto.unwrapRecovery(keyringCrypto.decode(keyringJson), shown))
    }

    @Test
    fun replace_old_exports_open_with_the_old_recovery_key_only_new_ones_with_the_new_only() = runTest {
        val backupCrypto = BackupCrypto(TestBackupArgon2KeyDeriver())
        val store = newStore()
        store.install(mk, RECOVERY_KEY, keyringJson)
        suspend fun export(): ByteArray = backupCrypto.encryptWithKey(
            PLAINTEXT,
            checkNotNull(store.masterKey()),
            store.keyringJson(),
        )
        // Opening a file on another phone: the recovery slot, then the payload.
        fun open(file: ByteArray, recoveryKey: String): ByteArray? = try {
            val keyring = keyringCrypto.decode(checkNotNull(backupCrypto.peekKeyring(file)))
            backupCrypto.decryptWithKey(file, keyringCrypto.unwrapRecovery(keyring, recoveryKey))
        } catch (_: WrongRecoveryKeyException) {
            null
        }
        val before = export()

        val newMk = ByteArray(32) { 9 }
        val newRecoveryKey = "GHJKMNPQRSTVWXYZ"
        store.install(newMk, newRecoveryKey, keyringCrypto.encode(keyringCrypto.newKeyring(newMk, newRecoveryKey, now = 2L)))
        val after = export()

        assertArrayEquals(PLAINTEXT, open(before, RECOVERY_KEY))
        assertNull(open(before, newRecoveryKey))
        assertArrayEquals(PLAINTEXT, open(after, newRecoveryKey))
        assertNull(open(after, RECOVERY_KEY))
    }

    @Test
    fun replace_keyring_keeps_mk_and_recovery_key_and_rejects_another_mk() = runTest {
        val store = newStore()
        store.install(mk, RECOVERY_KEY, keyringJson)
        val keyring = keyringCrypto.decode(keyringJson)
        val slot = keyringCrypto.wrapPasskeySlot(mk, ByteArray(32) { 1 }, "featherline.asterismlabs.io", "aWQ", "c2FsdA==", now = 9L)
        val withPasskey = keyringCrypto.encode(keyring.copy(slots = keyring.slots + slot))

        store.replaceKeyring(withPasskey)

        assertEquals(withPasskey, store.keyringJson())
        assertEquals(withPasskey, keyringFile.readText())
        assertFalse(tempFolder.root.resolve("no_backup/keyring.json.tmp").exists())
        assertArrayEquals(mk, store.masterKey())
        assertEquals(RECOVERY_KEY, store.recoveryKey())
        assertEquals(listOf(slot), (store.keyState.value as BackupKeyState.Key).passkeySlots)

        val otherMk = ByteArray(32) { 7 }
        val foreign = keyringCrypto.encode(keyringCrypto.newKeyring(otherMk, RECOVERY_KEY, now = 3L))
        assertTrue(runCatching { store.replaceKeyring(foreign) }.exceptionOrNull() is IllegalArgumentException)
        assertEquals(withPasskey, keyringFile.readText())
    }

    @Test
    fun replace_keyring_at_no_key_writes_nothing() = runTest {
        val store = newStore()

        assertTrue(runCatching { store.replaceKeyring(keyringJson) }.isFailure)
        assertFalse(keyringFile.exists())
    }

    private suspend fun assertNoKey(store: BackupKeyStore) {
        assertNull(store.masterKey())
        assertNull(store.recoveryKey())
        assertNull(store.keyringJson())
        assertEquals(BackupKeyState.NoKey, store.keyState.value)
    }

    private companion object {
        private const val RECOVERY_KEY = "0123456789ABCDEF"
        private const val CREATED_AT = 1_760_140_000_000L
        private val PLAINTEXT = "{\"version\":4}".toByteArray()
    }
}
