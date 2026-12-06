package com.mkx.hrttracker.data.backup

import android.content.Context
import com.mkx.hrttracker.data.local.KeystoreWrappedSecret
import com.mkx.hrttracker.data.local.WrappedSecret
import com.mkx.hrttracker.data.local.WrappedSecretLostException
import com.mkx.hrttracker.di.AppScope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

sealed interface BackupKeyState {
    data object NoKey : BackupKeyState

    /**
     * A key is stored but the Keystore can't open it, and won't again
     * ([BackupKeyUnreadableException]). Nothing is cleared; the page offers Set up, as at NoKey.
     */
    data object Lost : BackupKeyState

    // Null only if the keyring has no recovery slot, which this build never writes.
    // Slots carry their AAGUID and a security key its name, opened from their meta with MK.
    data class Key(
        val recoveryCreatedAt: Long?,
        // [RecoveryKey.id]: names the key on its page and in its password manager entry.
        val recoveryKeyId: String? = null,
        val passkeySlots: List<KeyringSlot> = emptyList(),
        val securityKeySlots: List<KeyringSlot> = emptyList(),
    ) : BackupKeyState
}

/**
 * The Keystore can't decrypt the MK blob, and retrying won't heal it
 * ([WrappedSecretLostException]). Not NoKey; callers tell it apart from
 * [BackupKeyReadFailedException] and from a plain file read failure.
 */
class BackupKeyUnreadableException(cause: Throwable) :
    IOException("The backup key can't be read.", cause)

/**
 * Any other Keystore failure reading the MK blob. It may pass, so no caller
 * takes it for No key and replaces the key this phone holds.
 */
class BackupKeyReadFailedException(cause: Throwable) :
    IOException("The backup key can't be read right now.", cause)

/**
 * The device's backup key: MK and recovery key Keystore-wrapped in prefs, and
 * the keyring as raw JSON in `files/keyring.json` (kept verbatim so fields this
 * build doesn't model survive). Both stores are excluded from Auto Backup.
 *
 * The two stores can't be written atomically, so [install] writes the keyring
 * first and MK last, and every read applies one rule: Key only when MK and the
 * keyring both exist and `mkCheck(MK)` matches. Anything else is NoKey and the
 * leftovers are deleted, so a crash mid-write lands at NoKey. A write that
 * throws instead puts the old keyring, recovery key and MK back (a prefs commit
 * that reports failure has still changed what this process reads), so the key
 * the phone held stays. The one exception to the read rule is a keyring this build
 * can't decode: it is left in place for the newer build that may have written it.
 */
@Singleton
class BackupKeyStore internal constructor(
    private val masterKeySecret: WrappedSecret,
    private val recoveryKeySecret: WrappedSecret,
    private val keyringFile: File,
    // Must be on the same filesystem as [keyringFile] for the rename.
    private val keyringTempFile: File,
    // Every recovery key ID installed on this phone, one a line. Kept past [clear].
    private val usedKeyIdsFile: File,
    private val keyringCrypto: KeyringCrypto,
    private val appScope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        keyringCrypto: KeyringCrypto,
        @AppScope appScope: CoroutineScope,
    ) : this(
        // A Keystore key that can't be loaded while the Keystore works is a
        // lost backup key: the next backup sets up a new one, where a retry
        // that never works would leave no way to back up at all.
        masterKeySecret = KeystoreWrappedSecret(
            context, KEY_ALIAS, "backup_master_key", "backup_master_key_iv", replacesUnrecoverableKey = true,
        ),
        recoveryKeySecret = KeystoreWrappedSecret(
            context, KEY_ALIAS, "backup_recovery_key", "backup_recovery_key_iv", replacesUnrecoverableKey = true,
        ),
        keyringFile = File(context.filesDir, KEYRING_FILE_NAME),
        // no_backup is never backed up or transferred, so the temp needs no
        // exclusion rule, and it sits beside files/ in the app's data dir.
        keyringTempFile = File(context.noBackupFilesDir, "$KEYRING_FILE_NAME.tmp"),
        usedKeyIdsFile = File(context.noBackupFilesDir, "used_recovery_key_ids"),
        keyringCrypto = keyringCrypto,
        appScope = appScope,
        ioDispatcher = Dispatchers.IO,
    )

    private val mutex = Mutex()

    // ponytail: read on the first ask, on the caller's thread (after [readKeyState], which
    // asks off the main thread, it is loaded): a few bytes once per process. A list that can't be read counts nothing used. Lower-cased: an ID
    // recorded before IDs were capitalised (maple-7ad) still counts for Maple-7ad.
    private val usedKeyIds: MutableSet<String> by lazy {
        ConcurrentHashMap.newKeySet<String>().apply {
            runCatching { if (usedKeyIdsFile.isFile) addAll(usedKeyIdsFile.readLines().filter(String::isNotEmpty).map(String::lowercase)) }
        }
    }

    /**
     * Whether no recovery key or passkey installed on this phone had [keyId]
     * ([RecoveryKey.id]): a new one's must be. One list for both kinds.
     */
    fun isKeyIdFree(keyId: String): Boolean = keyId.lowercase() !in usedKeyIds

    // ponytail: a record that fails leaves the key in; only a later key's [isKeyIdFree] misses it.
    // Recorded as a keyring is written: passkeys this phone held before IDs were recorded count
    // once their keyring is written again.
    private fun recordKeyIds(keyring: Keyring) {
        for (id in keyring.slots.mapNotNull { it.keyId }) {
            if (usedKeyIds.add(id.lowercase())) runCatching { usedKeyIdsFile.appendText("$id\n") }
        }
    }

    private val state = MutableStateFlow<BackupKeyState?>(null)

    /**
     * Null until the first read finishes. The first access starts that read
     * off the main thread; every call below also refreshes it.
     */
    val keyState: StateFlow<BackupKeyState?> by lazy {
        readKeyState()
        state.asStateFlow()
    }

    /** Reads again while the state is still null: the first read failed, or hasn't finished. */
    fun retryKeyState() {
        if (state.value == null) readKeyState()
    }

    private val readFailed = MutableStateFlow(false)

    /**
     * The read behind a null [keyState] failed (a Keystore that isn't answering), not
     * one still running: the Backup page stops waiting for it and shows what needs no key.
     */
    val keyReadFailed: StateFlow<Boolean> = readFailed.asStateFlow()

    private fun readKeyState() {
        appScope.launch {
            // ponytail: a Keystore failure that may pass leaves the state null; the next
            // call or retryKeyState reads again. A key lost for good reads as Lost.
            readFailed.value = runCatching { withStored { } }.isFailure
            // The used IDs and the word list, read here so Set up's tap finds both loaded.
            withContext(ioDispatcher) { isKeyIdFree(RecoveryKey.id("")) }
        }
    }

    /** A copy of MK, or null at NoKey. The caller zeroes it. */
    suspend fun masterKey(): ByteArray? = withStored { it.mk.copyOf() }

    /**
     * From the keyring where it carries one: that copy is under this MK, beside
     * the slot it opens. The stored copy is a write of its own, which an
     * install that failed halfway can leave holding another key's; it only
     * serves a keyring without `recoveryKeyWrapped`.
     */
    suspend fun recoveryKey(): String? = withStored { stored ->
        keyringCrypto.unwrapRecoveryKey(stored.keyring, stored.mk)
            ?: recoveryKeySecret.read()?.let { bytes ->
                try {
                    String(bytes, Charsets.UTF_8)
                } finally {
                    bytes.fill(0)
                }
            }
    }

    /** The keyring exactly as installed. */
    suspend fun keyringJson(): String? = withStored { it.keyringJson }

    /**
     * Replaces any existing key. [keyringJson] is stored verbatim and must be a
     * keyring for [mk]. [mk] stays the caller's to zero.
     */
    suspend fun install(mk: ByteArray, recoveryKey: String?, keyringJson: String) {
        val keyring = keyringCrypto.decode(keyringJson)
        // A key already zeroed by its holder: its check would match a keyring made from the same zeros.
        require(mk.any { it != 0.toByte() }) { "The master key is empty." }
        require(keyringCrypto.mkCheckMatches(mk, keyring)) { "The keyring does not belong to this master key." }

        withContext(ioDispatcher) {
            mutex.withLock {
                // Read before anything is written, for the catch below. A
                // secret that can't be read just now fails the install here;
                // one that is lost for good has nothing to put back.
                val oldKeyringJson = if (keyringFile.isFile) keyringFile.readText(Charsets.UTF_8) else null
                var oldRecoveryKey: ByteArray? = null
                var oldMk: ByteArray? = null
                // Set before each write: a prefs commit that reports failure
                // has already changed what this process reads back.
                var recoveryKeyTouched = false
                var mkTouched = false
                try {
                    oldRecoveryKey = readOrNullIfLost(recoveryKeySecret)
                    oldMk = readOrNullIfLost(masterKeySecret)
                    writeKeyringFile(keyringJson)
                    // Recovery key before MK: MK is the commit point, so a crash
                    // never pairs a new MK with an old recovery key.
                    val bytes = recoveryKey?.toByteArray(Charsets.UTF_8)
                    try {
                        recoveryKeyTouched = true
                        writeRecoveryKey(bytes)
                    } finally {
                        bytes?.fill(0)
                    }
                    mkTouched = true
                    masterKeySecret.write(mk)
                } catch (error: Exception) {
                    // Everything goes back. Left as they are, the new keyring
                    // wouldn't match the old MK and the next read would clear
                    // the key the phone still holds, or Show would hand out a
                    // recovery key that opens nothing.
                    runCatching {
                        if (oldKeyringJson != null) writeKeyringFile(oldKeyringJson) else keyringFile.delete()
                    }.onFailure { error.suppress(it) }
                    if (recoveryKeyTouched) {
                        runCatching { writeRecoveryKey(oldRecoveryKey) }.onFailure {
                            // A commit that reports failure may still have put it
                            // back. If not, no stored recovery key beats the new
                            // one beside the old MK.
                            val current = runCatching { recoveryKeySecret.read() }.getOrNull()
                            if (!(current contentEquals oldRecoveryKey)) runCatching { recoveryKeySecret.clear() }
                            current?.fill(0)
                            error.suppress(it)
                        }
                    }
                    if (mkTouched) {
                        // If this fails too, the next read finds a mismatch and lands at NoKey.
                        runCatching {
                            if (oldMk != null) masterKeySecret.write(oldMk) else masterKeySecret.clear()
                        }.onFailure { error.suppress(it) }
                    }
                    throw error
                } finally {
                    oldRecoveryKey?.fill(0)
                    oldMk?.fill(0)
                }
                state.value = keyStateOf(keyring, mk)
                recordKeyIds(keyring)
            }
        }
    }

    /**
     * Swaps the keyring for one of the same MK (a slot added or removed),
     * keeping MK and the recovery key. Throws when [keyringJson] belongs to
     * another MK or the phone has no key.
     */
    suspend fun replaceKeyring(keyringJson: String) {
        val keyring = keyringCrypto.decode(keyringJson)
        withContext(ioDispatcher) {
            mutex.withLock {
                val stored = readLocked() ?: throw IOException("No backup key to update.")
                try {
                    require(keyringCrypto.mkCheckMatches(stored.mk, keyring)) { "The keyring does not belong to this master key." }
                    writeKeyringFile(keyringJson)
                    state.value = keyStateOf(keyring, stored.mk)
                    recordKeyIds(keyring)
                } finally {
                    stored.mk.fill(0)
                }
            }
        }
    }

    suspend fun clear() {
        withContext(ioDispatcher) {
            mutex.withLock { clearLocked() }
        }
    }

    private suspend fun <T> withStored(block: (Stored) -> T): T? = withContext(ioDispatcher) {
        mutex.withLock {
            val stored = readLocked()
            state.value = stored?.let { keyStateOf(it.keyring, it.mk) } ?: BackupKeyState.NoKey
            stored?.let {
                try {
                    block(it)
                } finally {
                    it.mk.fill(0)
                }
            }
        }
    }

    private fun readLocked(): Stored? {
        // Keyring first, so a failed file read never strands an unzeroed MK copy.
        val keyringJson = if (keyringFile.isFile) keyringFile.readText(Charsets.UTF_8) else null
        val mk = try {
            masterKeySecret.read()
        } catch (error: WrappedSecretLostException) {
            state.value = BackupKeyState.Lost
            throw BackupKeyUnreadableException(error)
        } catch (error: Exception) {
            throw BackupKeyReadFailedException(error)
        }
        if (mk != null && keyringJson != null) {
            // Not intact (damaged on disk, so a restore would refuse it) is no key either: no
            // backup is made with it, and the page's Set up is the way to a new one.
            val keyring = runCatching { keyringCrypto.decode(keyringJson).also(keyringCrypto::requireIntact) }.getOrNull()
            if (keyring == null) {
                // ponytail: a keyring this build can't decode may be a newer
                // build's (downgrade). Leave both halves for it; the next
                // install here overwrites them anyway.
                mk.fill(0)
                return null
            }
            if (keyringCrypto.mkCheckMatches(mk, keyring)) return Stored(mk, keyringJson, keyring)
        }
        // A stray half (crash between the two writes, or an interrupted
        // Replace's mkCheck mismatch) and any leftover recovery key go.
        // Clearing nothing is a no-op, so this is cheap at NoKey.
        mk?.fill(0)
        clearLocked()
        return null
    }

    private fun clearLocked() {
        // MK first: once it's gone the state is NoKey whatever else survives.
        masterKeySecret.clear()
        keyringFile.delete()
        keyringTempFile.delete()
        recoveryKeySecret.clear()
        state.value = BackupKeyState.NoKey
    }

    // A putting-back that fails with the very same exception must not replace it.
    private fun Throwable.suppress(other: Throwable) {
        if (other !== this) addSuppressed(other)
    }

    private fun readOrNullIfLost(secret: WrappedSecret): ByteArray? = try {
        secret.read()
    } catch (_: WrappedSecretLostException) {
        null
    }

    private fun writeRecoveryKey(bytes: ByteArray?) {
        if (bytes == null) recoveryKeySecret.clear() else recoveryKeySecret.write(bytes)
    }

    private fun writeKeyringFile(keyringJson: String) {
        FileOutputStream(keyringTempFile).use { output ->
            output.write(keyringJson.toByteArray(Charsets.UTF_8))
            output.fd.sync()
        }
        if (!keyringTempFile.renameTo(keyringFile)) {
            keyringTempFile.delete()
            throw IOException("Failed to move the keyring into place.")
        }
    }

    private fun keyStateOf(keyring: Keyring, mk: ByteArray) = BackupKeyState.Key(
        recoveryCreatedAt = keyring.slots.firstOrNull { it.type == RECOVERY_SLOT_TYPE }?.createdAt,
        recoveryKeyId = keyring.recoveryKeyId,
        passkeySlots = keyringCrypto.withOpenedMeta(keyring.slots.filter { it.type == KeyringCrypto.SLOT_TYPE_PASSKEY }, mk),
        securityKeySlots = keyringCrypto.withOpenedMeta(keyring.slots.filter { it.type == KeyringCrypto.SLOT_TYPE_SECURITY_KEY }, mk),
    )

    private class Stored(val mk: ByteArray, val keyringJson: String, val keyring: Keyring)

    private companion object {
        private const val KEY_ALIAS = "featherline_backup_master_key"
        private const val KEYRING_FILE_NAME = "keyring.json"
        private const val RECOVERY_SLOT_TYPE = "recovery"
    }
}
