package com.mkx.hrttracker.data.backup

import com.lambdapioneer.argon2kt.Argon2Kt
import com.lambdapioneer.argon2kt.Argon2Mode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BackupCrypto internal constructor(
    private val backupArgon2KeyDeriver: BackupArgon2KeyDeriver,
) {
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
        parseContainer(encryptedBytes).wipe()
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

        val compressedPlaintext = gzip(plaintext)
        return try {
            val header = buildKeyHeader(
                nonce = nonce,
                keyringBytes = keyringBytes,
                uncompressedLengthBytes = plaintext.size.toLong(),
            )
            try {
                encryptWithAesGcm(
                    plaintext = compressedPlaintext,
                    nonce = nonce,
                    header = header,
                    key = payloadKey(key),
                )
            } finally {
                header.fill(0)
            }
        } finally {
            compressedPlaintext.fill(0)
            nonce.fill(0)
        }
    }

    // MK is only ever an HMAC key (here, the keyring's mkCheck and its
    // recovery-key wrap), never the AES key itself: each use has its own label.
    // Internal for the frozen vectors' check.
    internal fun payloadKey(mk: ByteArray): SecretKeySpec {
        val mac = Mac.getInstance(HMAC_ALGORITHM)
        mac.init(SecretKeySpec(mk, HMAC_ALGORITHM))
        val rawKey = mac.doFinal(PAYLOAD_KEY_LABEL.toByteArray(Charsets.UTF_8))
        return try {
            SecretKeySpec(rawKey, AES_KEY_ALGORITHM)
        } finally {
            rawKey.fill(0)
        }
    }

    fun decryptWithKey(
        encryptedBytes: ByteArray,
        key: ByteArray,
    ): ByteArray {
        require(key.size == AES_KEY_LENGTH_BYTES) {
            "Backup key is ${key.size} bytes, expected $AES_KEY_LENGTH_BYTES."
        }
        val parsedContainer = parseContainer(encryptedBytes)
        return try {
            require(parsedContainer.argon2Parameters == null) {
                "Backup file is password-protected."
            }
            decryptParsedContainer(
                parsedContainer = parsedContainer,
                key = payloadKey(key),
            )
        } finally {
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
        val parsedContainer = parseContainer(encryptedBytes)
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
        argon2Parameters: BackupArgon2Parameters = DEFAULT_ARGON2_PARAMETERS,
    ): ByteArray {
        // As [encryptWithKey]: a file the restore would refuse is never made.
        requireSupportedUncompressedLength(plaintext.size.toLong())
        val salt = ByteArray(SALT_LENGTH_BYTES)
        val nonce = ByteArray(NONCE_LENGTH_BYTES)
        secureRandom.nextBytes(salt)
        secureRandom.nextBytes(nonce)

        val compressedPlaintext = gzip(plaintext)
        return try {
            val header = buildArgon2Header(
                parameters = argon2Parameters,
                salt = salt,
                nonce = nonce,
                uncompressedLengthBytes = plaintext.size.toLong(),
            )
            val key = deriveSecretKey(
                password = password,
                salt = salt,
                argon2Parameters = argon2Parameters,
            )
            try {
                encryptWithAesGcm(
                    plaintext = compressedPlaintext,
                    nonce = nonce,
                    header = header,
                    key = key,
                )
            } finally {
                header.fill(0)
            }
        } finally {
            compressedPlaintext.fill(0)
            salt.fill(0)
            nonce.fill(0)
        }
    }

    internal fun decrypt(
        encryptedBytes: ByteArray,
        password: CharArray,
    ): ByteArray {
        val parsedContainer = parseContainer(encryptedBytes)
        return try {
            val argon2Parameters = requireNotNull(parsedContainer.argon2Parameters) {
                "Backup file is not password-protected."
            }
            val key = deriveSecretKey(
                password = password,
                salt = parsedContainer.salt,
                argon2Parameters = argon2Parameters,
            )
            try {
                decryptParsedContainer(
                    parsedContainer = parsedContainer,
                    key = key,
                )
            } catch (error: BackupDecryptionException) {
                if (opensPayloadStart(parsedContainer, key)) throw DamagedBackupFileException(error)
                throw error
            }
        } finally {
            parsedContainer.wipe()
        }
    }

    /**
     * Whether [key] turns the payload's first bytes into what every payload starts with, after
     * its tag failed: the password was right and the file is damaged further on. GCM encrypts as
     * CTR does, so the start opens without the rest. Damage to the salt, the nonce or the start
     * itself still reads as a wrong password: nothing in the file tells those apart.
     */
    private fun opensPayloadStart(parsedContainer: ParsedBackupContainer, key: SecretKeySpec): Boolean {
        // No build writes another length: the header is what is damaged.
        if (parsedContainer.nonce.size != NONCE_LENGTH_BYTES) return true
        val cipher = Cipher.getInstance(CTR_TRANSFORMATION)
        // GCM's counter for the first payload block; 1 is the tag's.
        val counter = ByteBuffer.allocate(AES_BLOCK_LENGTH_BYTES).put(parsedContainer.nonce).putInt(2).array()
        cipher.init(Cipher.DECRYPT_MODE, key, IvParameterSpec(counter))
        val length = minOf(PAYLOAD_START_LENGTH_BYTES, parsedContainer.ciphertext.size)
        val start = cipher.doFinal(parsedContainer.ciphertext, 0, length).toString(Charsets.ISO_8859_1)
        return when (parsedContainer.compressionType) {
            COMPRESSION_GZIP -> start.startsWith(GZIP_START)
            // Snapshot JSON, indented in the oldest files.
            else -> JSON_START.matches(start)
        }
    }

    private fun decryptParsedContainer(
        parsedContainer: ParsedBackupContainer,
        key: SecretKeySpec,
    ): ByteArray {
        return try {
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                key,
                GCMParameterSpec(GCM_TAG_LENGTH_BITS, parsedContainer.nonce),
            )
            cipher.updateAAD(parsedContainer.header)
            val decryptedPayload = cipher.doFinal(parsedContainer.ciphertext)
            try {
                when (parsedContainer.compressionType) {
                    COMPRESSION_NONE -> decryptedPayload
                    COMPRESSION_GZIP -> gunzip(
                        compressedPayload = decryptedPayload,
                        expectedUncompressedLengthBytes = checkNotNull(
                            parsedContainer.uncompressedLengthBytes
                        ),
                    )

                    else -> error("Unexpected backup compression: ${parsedContainer.compressionType}.")
                }
            } finally {
                if (parsedContainer.compressionType != COMPRESSION_NONE) {
                    decryptedPayload.fill(0)
                }
            }
        } catch (error: GeneralSecurityException) {
            throw BackupDecryptionException("Unable to decrypt the selected backup file.", error)
        }
    }

    private fun deriveSecretKey(
        password: CharArray,
        salt: ByteArray,
        argon2Parameters: BackupArgon2Parameters,
    ): SecretKeySpec {
        val rawKey = backupArgon2KeyDeriver.deriveKey(
            password = password,
            salt = salt,
            parameters = argon2Parameters,
        )
        return try {
            require(rawKey.size == AES_KEY_LENGTH_BYTES) {
                "Backup key derivation returned ${rawKey.size} bytes, expected $AES_KEY_LENGTH_BYTES."
            }
            SecretKeySpec(rawKey, AES_KEY_ALGORITHM)
        } finally {
            rawKey.fill(0)
        }
    }

    private fun encryptWithAesGcm(
        plaintext: ByteArray,
        nonce: ByteArray,
        header: ByteArray,
        key: SecretKeySpec,
    ): ByteArray {
        return try {
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(
                Cipher.ENCRYPT_MODE,
                key,
                GCMParameterSpec(GCM_TAG_LENGTH_BITS, nonce),
            )
            cipher.updateAAD(header)
            val ciphertext = cipher.doFinal(plaintext)
            try {
                ByteArray(header.size + ciphertext.size).also { container ->
                    header.copyInto(container, destinationOffset = 0)
                    ciphertext.copyInto(container, destinationOffset = header.size)
                }
            } finally {
                ciphertext.fill(0)
            }
        } catch (error: GeneralSecurityException) {
            throw IOException("Unable to encrypt the backup payload.", error)
        }
    }

    private fun buildArgon2Header(
        parameters: BackupArgon2Parameters,
        salt: ByteArray,
        nonce: ByteArray,
        uncompressedLengthBytes: Long,
    ): ByteArray {
        return ByteBuffer.allocate(FIXED_HEADER_LENGTH_V3 + salt.size + nonce.size)
            .put(LEGACY_MAGIC_BYTES)
            .put(CURRENT_BACKUP_CONTAINER_VERSION.toByte())
            .put(KDF_ARGON2_ID.toByte())
            .put(CIPHER_AES_256_GCM.toByte())
            .put(COMPRESSION_GZIP.toByte())
            .putLong(uncompressedLengthBytes)
            .putInt(parameters.timeCostInIterations)
            .putInt(parameters.memoryCostInKibibyte)
            .putInt(parameters.parallelism)
            .putInt(parameters.hashLengthBytes)
            .put(salt.size.toByte())
            .put(nonce.size.toByte())
            .put(salt)
            .put(nonce)
            .array()
    }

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

    private fun parseContainer(
        encryptedBytes: ByteArray,
    ): ParsedBackupContainer {
        require(encryptedBytes.size > MAGIC_BYTES.size) {
            "Backup file is too small to be valid."
        }

        require(hasMagic(encryptedBytes)) {
            "Backup file does not have a supported header."
        }
        val buffer = ByteBuffer.wrap(encryptedBytes, MAGIC_BYTES.size, encryptedBytes.size - MAGIC_BYTES.size)

        val backupVersion = buffer.get().toInt() and BYTE_MASK
        val fixedHeaderLength = when (backupVersion) {
            LEGACY_UNCOMPRESSED_BACKUP_CONTAINER_VERSION -> FIXED_HEADER_LENGTH_V2
            CURRENT_BACKUP_CONTAINER_VERSION -> FIXED_HEADER_LENGTH_V3
            KEY_BACKUP_CONTAINER_VERSION -> FIXED_HEADER_LENGTH_V4
            in KEY_BACKUP_CONTAINER_VERSION + 1..BYTE_MASK ->
                throw NewerBackupVersionException("Backup file version $backupVersion is newer.")
            else -> throw IllegalArgumentException("Unsupported backup file version: $backupVersion.")
        }
        require(encryptedBytes.size >= fixedHeaderLength) {
            "Backup file header is truncated."
        }
        if (backupVersion == KEY_BACKUP_CONTAINER_VERSION) {
            return parseKeyContainer(
                encryptedBytes = encryptedBytes,
                buffer = buffer,
            )
        }
        return parseArgon2Container(
            encryptedBytes = encryptedBytes,
            buffer = buffer,
            backupVersion = backupVersion,
        )
    }

    private fun requireNotNewer(id: Int, highestKnown: Int, what: String) {
        if (id > highestKnown) throw NewerBackupVersionException("Backup $what $id is newer.")
    }

    private fun parseArgon2Container(
        encryptedBytes: ByteArray,
        buffer: ByteBuffer,
        backupVersion: Int,
    ): ParsedBackupContainer {
        val kdfType = buffer.get().toInt() and BYTE_MASK
        // An id above the known ones is a newer app's: new ids extend the set without a bump.
        requireNotNewer(kdfType, KDF_ARGON2_ID, "KDF")
        require(kdfType == KDF_ARGON2_ID) {
            "Unsupported backup KDF: $kdfType."
        }
        val cipherType = buffer.get().toInt() and BYTE_MASK
        requireNotNewer(cipherType, CIPHER_AES_256_GCM, "cipher")
        require(cipherType == CIPHER_AES_256_GCM) {
            "Unsupported backup cipher: $cipherType."
        }
        val compressionType = when (backupVersion) {
            LEGACY_UNCOMPRESSED_BACKUP_CONTAINER_VERSION -> COMPRESSION_NONE
            CURRENT_BACKUP_CONTAINER_VERSION -> buffer.get().toInt() and BYTE_MASK
            else -> error("Unexpected backup file version: $backupVersion.")
        }
        requireNotNewer(compressionType, SUPPORTED_COMPRESSION_TYPES.max(), "compression")
        require(compressionType in SUPPORTED_COMPRESSION_TYPES) {
            "Unsupported backup compression: $compressionType."
        }
        val uncompressedLengthBytes = when (backupVersion) {
            LEGACY_UNCOMPRESSED_BACKUP_CONTAINER_VERSION -> null
            CURRENT_BACKUP_CONTAINER_VERSION -> buffer.long
            else -> error("Unexpected backup file version: $backupVersion.")
        }
        if (uncompressedLengthBytes != null) {
            requireSupportedUncompressedLength(uncompressedLengthBytes)
        }

        val argon2Parameters = BackupArgon2Parameters(
            timeCostInIterations = buffer.int,
            memoryCostInKibibyte = buffer.int,
            parallelism = buffer.int,
            hashLengthBytes = buffer.int,
        )
        // Reject hostile or corrupt KDF profiles before deriving a key. Argon2
        // runs before AES-GCM authentication, so an unbounded memory/time cost
        // in a malicious or damaged header would otherwise hang or OOM an
        // otherwise-legitimate restore attempt. The bounds sit well above the
        // export defaults (time 3, memory 64 MiB, parallelism 1) so real
        // backups — and headroom for future hardening — stay valid.
        require(argon2Parameters.timeCostInIterations in 1..MAX_ARGON2_TIME_COST) {
            "Backup file declares an unsupported Argon2 time cost."
        }
        require(argon2Parameters.memoryCostInKibibyte in 1..MAX_ARGON2_MEMORY_KIB) {
            "Backup file declares an unsupported Argon2 memory cost."
        }
        require(argon2Parameters.parallelism in 1..MAX_ARGON2_PARALLELISM) {
            "Backup file declares an unsupported Argon2 parallelism."
        }
        require(argon2Parameters.hashLengthBytes == AES_KEY_LENGTH_BYTES) {
            "Backup file declares an unsupported Argon2 hash length."
        }

        return finishParsingContainer(
            encryptedBytes = encryptedBytes,
            buffer = buffer,
            argon2Parameters = argon2Parameters,
            compressionType = compressionType,
            uncompressedLengthBytes = uncompressedLengthBytes,
        )
    }

    // v4 keeps the v3 field layout, but the KDF is NONE, the Argon2 fields and
    // salt are empty, and a length-prefixed keyring follows the nonce. The
    // keyring length is capped before anything is sized from it.
    private fun parseKeyContainer(
        encryptedBytes: ByteArray,
        buffer: ByteBuffer,
    ): ParsedBackupContainer {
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
        requireNotNewer(compressionType, SUPPORTED_COMPRESSION_TYPES.max(), "compression")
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

        return ParsedBackupContainer(
            header = encryptedBytes.copyOfRange(0, headerLength),
            argon2Parameters = null,
            compressionType = compressionType,
            uncompressedLengthBytes = uncompressedLengthBytes,
            salt = ByteArray(0),
            nonce = nonce,
            ciphertext = encryptedBytes.copyOfRange(headerLength, encryptedBytes.size),
            keyringLength = keyringLength,
        )
    }

    private fun requireSupportedUncompressedLength(uncompressedLengthBytes: Long) {
        require(uncompressedLengthBytes >= 0L) {
            "Backup file declares an invalid uncompressed payload length."
        }
        // Too large for this app to restore, not malformed.
        if (uncompressedLengthBytes > MAX_BACKUP_JSON_BYTES) {
            throw IOException("Backup file exceeds the maximum supported restore size.")
        }
    }

    private fun finishParsingContainer(
        encryptedBytes: ByteArray,
        buffer: ByteBuffer,
        argon2Parameters: BackupArgon2Parameters,
        compressionType: Int,
        uncompressedLengthBytes: Long?,
    ): ParsedBackupContainer {
        val saltLength = buffer.get().toInt() and BYTE_MASK
        val nonceLength = buffer.get().toInt() and BYTE_MASK
        require(saltLength > 0) {
            "Backup file declares an invalid salt length."
        }
        require(nonceLength > 0) {
            "Backup file declares an invalid nonce length."
        }
        require(buffer.remaining() > saltLength + nonceLength) {
            "Backup file payload is truncated."
        }

        val salt = ByteArray(saltLength)
        buffer.get(salt)
        val nonce = ByteArray(nonceLength)
        buffer.get(nonce)
        val headerLength = buffer.position()
        val ciphertextLength = encryptedBytes.size - headerLength
        require(ciphertextLength > 0) {
            "Backup file ciphertext is missing."
        }

        return ParsedBackupContainer(
            header = encryptedBytes.copyOfRange(0, headerLength),
            argon2Parameters = argon2Parameters,
            compressionType = compressionType,
            uncompressedLengthBytes = uncompressedLengthBytes,
            salt = salt,
            nonce = nonce,
            ciphertext = encryptedBytes.copyOfRange(headerLength, encryptedBytes.size),
        )
    }

    private fun gzip(plaintext: ByteArray): ByteArray {
        val outputStream = ByteArrayOutputStream()
        GZIPOutputStream(outputStream).use { gzipStream ->
            gzipStream.write(plaintext)
        }
        return outputStream.toByteArray()
    }

    private fun gunzip(
        compressedPayload: ByteArray,
        expectedUncompressedLengthBytes: Long,
    ): ByteArray {
        return try {
            GZIPInputStream(ByteArrayInputStream(compressedPayload)).use { gzipStream ->
                val outputStream = ByteArrayOutputStream()
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var totalBytes = 0L
                while (true) {
                    val bytesRead = gzipStream.read(buffer)
                    if (bytesRead == -1) break
                    totalBytes += bytesRead.toLong()
                    if (totalBytes > MAX_BACKUP_JSON_BYTES) {
                        throw IOException("Backup file exceeds the maximum supported restore size.")
                    }
                    if (totalBytes > expectedUncompressedLengthBytes) {
                        throw IOException("Backup file does not match its declared payload length.")
                    }
                    outputStream.write(buffer, 0, bytesRead)
                }
                if (totalBytes != expectedUncompressedLengthBytes) {
                    throw IOException("Backup file does not match its declared payload length.")
                }
                outputStream.toByteArray()
            }
        } catch (error: IOException) {
            throw IOException("Unable to decompress the selected backup file.", error)
        }
    }

    companion object {
        internal const val CURRENT_BACKUP_CONTAINER_VERSION = 3
        internal const val KEY_BACKUP_CONTAINER_VERSION = 4
        internal const val MAX_KEYRING_JSON_BYTES = 64 * 1024
        internal val DEFAULT_ARGON2_PARAMETERS = BackupArgon2Parameters(
            timeCostInIterations = 3,
            memoryCostInKibibyte = 65_536,
            parallelism = 1,
            hashLengthBytes = AES_KEY_LENGTH_BYTES,
        )
        // What a v4 file starts with. A synced folder shows file names on any
        // computer it reaches, so neither the magic nor the extension says HRT.
        // Fixed for every later envelope version too: the version byte after it
        // is what changes, so the magic carries no version.
        internal val MAGIC_BYTES: ByteArray = "FLNBKUP".encodeToByteArray()
        // v1.4.2's v2/v3 files, and v4 files from builds before FLNBKUP: still
        // read. Still written for the v3 envelope a recovery slot wraps MK in,
        // which is never a file of its own.
        internal val LEGACY_MAGIC_BYTES: ByteArray = "HRTBKP1".encodeToByteArray()

        /** Whether [bytes] start with either magic; both are 7 bytes, so the layout after them is one. */
        internal fun hasMagic(bytes: ByteArray): Boolean = listOf(MAGIC_BYTES, LEGACY_MAGIC_BYTES).any { magic ->
            bytes.size >= magic.size && bytes.copyOf(magic.size).contentEquals(magic)
        }

        private const val LEGACY_UNCOMPRESSED_BACKUP_CONTAINER_VERSION = 2
        private const val KDF_NONE = 0
        private const val KDF_ARGON2_ID = 2
        private const val CIPHER_AES_256_GCM = 1
        private const val COMPRESSION_NONE = 0
        private const val COMPRESSION_GZIP = 1
        private val SUPPORTED_COMPRESSION_TYPES = setOf(COMPRESSION_NONE, COMPRESSION_GZIP)
        private const val FIXED_HEADER_LENGTH_V2 = 28
        private const val FIXED_HEADER_LENGTH_V3 = 37
        // v3 fixed fields, a 12-byte nonce, then the 4-byte keyring length.
        private const val FIXED_HEADER_LENGTH_V4 = 53
        private const val ARGON2_PARAMETER_COUNT = 4
        private const val MAX_BACKUP_JSON_BYTES = 128L * 1024L * 1024L
        private const val MAX_ARGON2_TIME_COST = 10
        private const val MAX_ARGON2_MEMORY_KIB = 256 * 1024
        private const val MAX_ARGON2_PARALLELISM = 4
        private const val SALT_LENGTH_BYTES = 16
        private const val NONCE_LENGTH_BYTES = 12
        private const val GCM_TAG_LENGTH_BITS = 128
        private const val AES_KEY_LENGTH_BYTES = 32
        private const val BYTE_MASK = 0xFF
        private const val AES_KEY_ALGORITHM = "AES"
        private const val HMAC_ALGORITHM = "HmacSHA256"
        private const val PAYLOAD_KEY_LABEL = "featherline-payload-v1"
        private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val CTR_TRANSFORMATION = "AES/CTR/NoPadding"
        private const val AES_BLOCK_LENGTH_BYTES = 16
        private const val PAYLOAD_START_LENGTH_BYTES = 8
        // The magic, deflate, no flags: what GZIPOutputStream always writes.
        private const val GZIP_START = "\u001f\u008b\u0008\u0000"
        private val JSON_START = Regex("""\{\s*"[A-Za-z]+""")
    }
}

internal fun interface BackupArgon2KeyDeriver {
    fun deriveKey(
        password: CharArray,
        salt: ByteArray,
        parameters: BackupArgon2Parameters,
    ): ByteArray
}

internal data class BackupArgon2Parameters(
    val timeCostInIterations: Int,
    val memoryCostInKibibyte: Int,
    val parallelism: Int,
    val hashLengthBytes: Int,
)

private data class ParsedBackupContainer(
    val header: ByteArray,
    // Null for v4, whose key is supplied directly instead of derived.
    val argon2Parameters: BackupArgon2Parameters?,
    val compressionType: Int,
    val uncompressedLengthBytes: Long?,
    val salt: ByteArray,
    val nonce: ByteArray,
    val ciphertext: ByteArray,
    // v4 only: the keyring is the last [keyringLength] bytes of [header].
    val keyringLength: Int = 0,
) {
    fun wipe() {
        header.fill(0)
        salt.fill(0)
        nonce.fill(0)
        ciphertext.fill(0)
    }
}

private class Argon2KtBackupArgon2KeyDeriver : BackupArgon2KeyDeriver {
    private val argon2Kt by lazy(LazyThreadSafetyMode.NONE) { Argon2Kt() }

    override fun deriveKey(
        password: CharArray,
        salt: ByteArray,
        parameters: BackupArgon2Parameters,
    ): ByteArray {
        val passwordBytes = password.toUtf8ByteArray()
        return try {
            argon2Kt.hash(
                Argon2Mode.ARGON2_ID,
                passwordBytes,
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
        } finally {
            passwordBytes.fill(0)
        }
    }
}

private fun CharArray.toUtf8ByteArray(): ByteArray {
    val encodedBuffer = StandardCharsets.UTF_8
        .newEncoder()
        .encode(CharBuffer.wrap(this))
    return try {
        ByteArray(encodedBuffer.remaining()).also { encodedBytes ->
            encodedBuffer.get(encodedBytes)
        }
    } finally {
        if (encodedBuffer.hasArray()) {
            encodedBuffer.array().fill(0)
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
