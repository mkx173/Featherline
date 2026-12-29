package com.mkx.hrttracker.data.backup

import com.lambdapioneer.argon2kt.Argon2Kt
import com.lambdapioneer.argon2kt.Argon2Mode
import com.mkx.hrttracker.data.backup.BackupEnvelope.AES_KEY_LENGTH_BYTES
import com.mkx.hrttracker.data.backup.BackupEnvelope.CIPHER_AES_256_GCM
import com.mkx.hrttracker.data.backup.BackupEnvelope.COMPRESSION_GZIP
import com.mkx.hrttracker.data.backup.BackupEnvelope.KDF_ARGON2_ID
import com.mkx.hrttracker.data.backup.BackupEnvelope.MAGIC_BYTES
import com.mkx.hrttracker.data.backup.BackupEnvelope.NONCE_LENGTH_BYTES
import com.mkx.hrttracker.data.backup.BackupEnvelope.hasMagic
import com.mkx.hrttracker.data.backup.BackupEnvelope.requireNotNewer
import com.mkx.hrttracker.data.backup.BackupEnvelope.requireSupportedUncompressedLength
import com.mkx.hrttracker.shared.crypto.hmacSha256
import java.io.IOException
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Every backup file this app opens: container v4 here, under the backup master key, and the
 * password containers v2 and v3 through [PasswordBackupContainer].
 */
@Singleton
class BackupCrypto internal constructor(
    backupArgon2KeyDeriver: BackupArgon2KeyDeriver,
) {
    private val passwordContainer = PasswordBackupContainer(backupArgon2KeyDeriver)

    @Inject
    constructor() : this(Argon2KtBackupArgon2KeyDeriver())

    fun decryptSnapshotJson(
        encryptedBytes: ByteArray,
        password: CharArray,
    ): String {
        val plaintextBytes = decrypt(
            encryptedBytes = encryptedBytes,
            password = password,
        )
        return try {
            plaintextBytes.toString(Charsets.UTF_8)
        } finally {
            plaintextBytes.fill(0)
        }
    }

    fun validateEncryptedBackupContainer(
        encryptedBytes: ByteArray,
    ) {
        if (isKeyContainer(encryptedBytes)) {
            parseKeyContainer(encryptedBytes).wipe()
        } else {
            passwordContainer.validate(encryptedBytes)
        }
    }

    // Container v4: the key is the backup master key, whose [payloadKey]
    // encrypts, and the optional keyring rides in the header so the AES-GCM
    // tag covers it.
    fun encryptWithKey(
        plaintext: ByteArray,
        key: ByteArray,
        keyringJson: String?,
        secureRandom: SecureRandom = SecureRandom(),
    ): ByteArray {
        require(key.size == AES_KEY_LENGTH_BYTES) {
            "Backup key is ${key.size} bytes, expected $AES_KEY_LENGTH_BYTES."
        }
        val keyringBytes = keyringJson?.toByteArray(Charsets.UTF_8) ?: ByteArray(0)
        require(keyringBytes.size <= MAX_KEYRING_JSON_BYTES) {
            "Keyring exceeds the maximum supported size."
        }
        // The reader's own limit: a file it would refuse is never written.
        requireSupportedUncompressedLength(plaintext.size.toLong())
        val nonce = ByteArray(NONCE_LENGTH_BYTES)
        secureRandom.nextBytes(nonce)

        val header = buildKeyHeader(
            nonce = nonce,
            keyringBytes = keyringBytes,
            uncompressedLengthBytes = plaintext.size.toLong(),
        )
        val payloadKey = payloadKey(key)
        return try {
            BackupEnvelope.seal(plaintext = plaintext, header = header, key = payloadKey, nonce = nonce)
        } finally {
            payloadKey.fill(0)
            header.fill(0)
            nonce.fill(0)
        }
    }

    // MK is only ever an HMAC key (here, the keyring's mkCheck and its
    // recovery-key wrap), never the AES key itself: each use has its own label.
    // Internal for the frozen vectors' check.
    internal fun payloadKey(mk: ByteArray): ByteArray =
        hmacSha256(key = mk, message = PAYLOAD_KEY_LABEL.toByteArray(Charsets.UTF_8))

    fun decryptWithKey(
        encryptedBytes: ByteArray,
        key: ByteArray,
    ): ByteArray {
        require(key.size == AES_KEY_LENGTH_BYTES) {
            "Backup key is ${key.size} bytes, expected $AES_KEY_LENGTH_BYTES."
        }
        if (!isKeyContainer(encryptedBytes)) {
            passwordContainer.validate(encryptedBytes)
            throw IllegalArgumentException("Backup file is password-protected.")
        }
        val parsedContainer = parseKeyContainer(encryptedBytes)
        val payloadKey = payloadKey(key)
        return try {
            BackupEnvelope.open(
                ciphertext = parsedContainer.ciphertext,
                header = parsedContainer.header,
                key = payloadKey,
                nonce = parsedContainer.nonce,
                uncompressedLengthBytes = parsedContainer.uncompressedLengthBytes,
            )
        } finally {
            payloadKey.fill(0)
            parsedContainer.wipe()
        }
    }

    // The header's version byte, for a container that already passed
    // [validateEncryptedBackupContainer].
    fun peekContainerVersion(
        encryptedBytes: ByteArray,
    ): Int = encryptedBytes[MAGIC_BYTES.size].toInt() and BYTE_MASK

    // Reads the embedded keyring before any tag check, so the result is
    // untrusted until the keyring decoder has bounded and parsed it. Null for
    // v2/v3 files and for a v4 file whose keyring length is 0, which no build
    // writes (the restore refuses it as incompatible).
    fun peekKeyring(
        encryptedBytes: ByteArray,
    ): String? {
        if (!isKeyContainer(encryptedBytes)) {
            passwordContainer.validate(encryptedBytes)
            return null
        }
        val parsedContainer = parseKeyContainer(encryptedBytes)
        return try {
            val keyringLength = parsedContainer.keyringLength
            if (keyringLength == 0) {
                null
            } else {
                String(
                    parsedContainer.header,
                    parsedContainer.header.size - keyringLength,
                    keyringLength,
                    Charsets.UTF_8,
                )
            }
        } finally {
            parsedContainer.wipe()
        }
    }

    internal fun encrypt(
        plaintext: ByteArray,
        password: CharArray,
        secureRandom: SecureRandom = SecureRandom(),
    ): ByteArray = passwordContainer.encrypt(
        plaintext = plaintext,
        password = password,
        randomBytes = { size -> ByteArray(size).also(secureRandom::nextBytes) },
    )

    internal fun decrypt(
        encryptedBytes: ByteArray,
        password: CharArray,
    ): ByteArray {
        if (isKeyContainer(encryptedBytes)) {
            parseKeyContainer(encryptedBytes).wipe()
            throw IllegalArgumentException("Backup file is not password-protected.")
        }
        return passwordContainer.decrypt(encryptedBytes = encryptedBytes, password = password)
    }

    private fun isKeyContainer(encryptedBytes: ByteArray): Boolean =
        hasMagic(encryptedBytes) &&
                encryptedBytes.size > MAGIC_BYTES.size &&
                peekContainerVersion(encryptedBytes) == KEY_BACKUP_CONTAINER_VERSION

    private fun buildKeyHeader(
        nonce: ByteArray,
        keyringBytes: ByteArray,
        uncompressedLengthBytes: Long,
    ): ByteArray {
        return ByteBuffer.allocate(FIXED_HEADER_LENGTH_V4 + keyringBytes.size)
            .put(MAGIC_BYTES)
            .put(KEY_BACKUP_CONTAINER_VERSION.toByte())
            .put(KDF_NONE.toByte())
            .put(CIPHER_AES_256_GCM.toByte())
            .put(COMPRESSION_GZIP.toByte())
            .putLong(uncompressedLengthBytes)
            .put(ByteArray(ARGON2_PARAMETER_COUNT * Int.SIZE_BYTES))
            .put(0.toByte())
            .put(nonce.size.toByte())
            .put(nonce)
            .putInt(keyringBytes.size)
            .put(keyringBytes)
            .array()
    }

    // v4 keeps the v3 field layout, but the KDF is NONE, the Argon2 fields and
    // salt are empty, and a length-prefixed keyring follows the nonce. The
    // keyring length is capped before anything is sized from it.
    private fun parseKeyContainer(
        encryptedBytes: ByteArray,
    ): ParsedKeyContainer {
        require(encryptedBytes.size >= FIXED_HEADER_LENGTH_V4) {
            "Backup file header is truncated."
        }
        val afterVersion = MAGIC_BYTES.size + 1
        val buffer = ByteBuffer.wrap(encryptedBytes, afterVersion, encryptedBytes.size - afterVersion)
        val kdfType = buffer.get().toInt() and BYTE_MASK
        requireNotNewer(kdfType, KDF_ARGON2_ID, "KDF")
        require(kdfType == KDF_NONE) {
            "Unsupported backup KDF: $kdfType."
        }
        val cipherType = buffer.get().toInt() and BYTE_MASK
        requireNotNewer(cipherType, CIPHER_AES_256_GCM, "cipher")
        require(cipherType == CIPHER_AES_256_GCM) {
            "Unsupported backup cipher: $cipherType."
        }
        val compressionType = buffer.get().toInt() and BYTE_MASK
        requireNotNewer(compressionType, COMPRESSION_GZIP, "compression")
        require(compressionType == COMPRESSION_GZIP) {
            "Unsupported backup compression: $compressionType."
        }
        val uncompressedLengthBytes = buffer.long
        requireSupportedUncompressedLength(uncompressedLengthBytes)
        repeat(ARGON2_PARAMETER_COUNT) {
            require(buffer.int == 0) {
                "Backup file declares unexpected Argon2 parameters."
            }
        }
        val saltLength = buffer.get().toInt() and BYTE_MASK
        val nonceLength = buffer.get().toInt() and BYTE_MASK
        require(saltLength == 0) {
            "Backup file declares an invalid salt length."
        }
        require(nonceLength == NONCE_LENGTH_BYTES) {
            "Backup file declares an invalid nonce length."
        }
        val nonce = ByteArray(nonceLength)
        buffer.get(nonce)
        val keyringLength = buffer.int
        require(keyringLength in 0..MAX_KEYRING_JSON_BYTES) {
            "Backup file declares an invalid keyring length."
        }
        require(buffer.remaining() > keyringLength) {
            "Backup file payload is truncated."
        }
        val headerLength = buffer.position() + keyringLength

        return ParsedKeyContainer(
            header = encryptedBytes.copyOfRange(0, headerLength),
            uncompressedLengthBytes = uncompressedLengthBytes,
            nonce = nonce,
            ciphertext = encryptedBytes.copyOfRange(headerLength, encryptedBytes.size),
            keyringLength = keyringLength,
        )
    }

    companion object {
        internal const val KEY_BACKUP_CONTAINER_VERSION = 4
        internal const val MAX_KEYRING_JSON_BYTES = 64 * 1024
        private const val KDF_NONE = 0
        // v3 fixed fields, a 12-byte nonce, then the 4-byte keyring length.
        private const val FIXED_HEADER_LENGTH_V4 = 53
        private const val ARGON2_PARAMETER_COUNT = 4
        private const val BYTE_MASK = 0xFF
        private const val PAYLOAD_KEY_LABEL = "featherline-payload-v1"
    }
}

private class ParsedKeyContainer(
    // The keyring is its last [keyringLength] bytes.
    val header: ByteArray,
    val uncompressedLengthBytes: Long,
    val nonce: ByteArray,
    val ciphertext: ByteArray,
    val keyringLength: Int,
) {
    fun wipe() {
        header.fill(0)
        nonce.fill(0)
        ciphertext.fill(0)
    }
}

private class Argon2KtBackupArgon2KeyDeriver : BackupArgon2KeyDeriver {
    private val argon2Kt by lazy(LazyThreadSafetyMode.NONE) { Argon2Kt() }

    override fun deriveKey(
        password: ByteArray,
        salt: ByteArray,
        parameters: BackupArgon2Parameters,
    ): ByteArray {
        return try {
            argon2Kt.hash(
                Argon2Mode.ARGON2_ID,
                password,
                salt,
                parameters.timeCostInIterations,
                parameters.memoryCostInKibibyte,
                parameters.parallelism,
                parameters.hashLengthBytes,
            ).rawHashAsByteArray()
        } catch (error: Throwable) {
            if (error is VirtualMachineError || error is ThreadDeath) {
                throw error
            }
            throw IOException("Unable to derive the backup encryption key.", error)
        }
    }
}

/**
 * [snapshot] as a container v4 file under the backup master key [mk], with
 * [keyringJson] embedded. The caller reads the key and the keyring apart, and a
 * Replace may come between: a keyring that isn't [mk]'s is refused, since that
 * file would open with nothing. Manual export and the scheduled backup share it.
 */
/**
 * This phone's keyring isn't what a restore accepts ([KeyringCrypto.requireIntact]), so no
 * backup is made with it. An [IllegalArgumentException], as a keyring that isn't the key's is.
 */
class DamagedKeyringException(cause: Exception) : IllegalArgumentException("The keyring is damaged.", cause)

internal fun encryptBackupSnapshot(
    snapshot: BackupSnapshot,
    mk: ByteArray,
    keyringJson: String,
    backupCrypto: BackupCrypto,
    keyringCrypto: KeyringCrypto,
): ByteArray {
    val keyring = keyringCrypto.decode(keyringJson)
    // What a restore refuses is never written: the recovery key couldn't open the file.
    try {
        keyringCrypto.requireIntact(keyring)
    } catch (error: Exception) {
        throw DamagedKeyringException(error)
    }
    require(keyringCrypto.mkCheckMatches(mk, keyring)) {
        "The keyring does not belong to this master key."
    }
    val json = BackupSnapshotJsonCodec.encode(snapshot).toByteArray(Charsets.UTF_8)
    return try {
        backupCrypto.encryptWithKey(json, mk, keyringJson)
    } finally {
        json.fill(0)
    }
}
