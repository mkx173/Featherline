package com.mkx.hrttracker.data.backup

import com.mkx.hrttracker.data.backup.BackupEnvelope.AES_KEY_LENGTH_BYTES
import com.mkx.hrttracker.data.backup.BackupEnvelope.CIPHER_AES_256_GCM
import com.mkx.hrttracker.data.backup.BackupEnvelope.COMPRESSION_GZIP
import com.mkx.hrttracker.data.backup.BackupEnvelope.KDF_ARGON2_ID
import com.mkx.hrttracker.data.backup.BackupEnvelope.LEGACY_MAGIC_BYTES
import com.mkx.hrttracker.data.backup.BackupEnvelope.MAGIC_BYTES
import com.mkx.hrttracker.data.backup.BackupEnvelope.NONCE_LENGTH_BYTES
import com.mkx.hrttracker.data.backup.BackupEnvelope.requireNotNewer
import com.mkx.hrttracker.shared.IOException
import com.mkx.hrttracker.shared.crypto.aesCtr
import com.mkx.hrttracker.shared.crypto.secureRandomBytes

/** Argon2id, version 0x13. Android and iOS each bring their own library. */
fun interface BackupArgon2KeyDeriver {
    /** [password] is UTF-8 and the caller's to clear. Throws [IOException] where the key can't be derived. */
    fun deriveKey(password: ByteArray, salt: ByteArray, parameters: BackupArgon2Parameters): ByteArray
}

data class BackupArgon2Parameters(
    val timeCostInIterations: Int,
    val memoryCostInKibibyte: Int,
    val parallelism: Int,
    val hashLengthBytes: Int,
)

/**
 * A backup file under a password: container v3, and v2 for reading. A v4 file, whose key isn't
 * derived from a password, is a newer version's here.
 */
class PasswordBackupContainer(private val argon2KeyDeriver: BackupArgon2KeyDeriver) {

    /** Reads the header without a password; throws as [decrypt] does where it doesn't hold together. */
    fun validate(encryptedBytes: ByteArray) = parse(encryptedBytes).wipe()

    fun encrypt(
        plaintext: ByteArray,
        password: CharArray,
        argon2Parameters: BackupArgon2Parameters = DEFAULT_ARGON2_PARAMETERS,
        // Fixed only to make test vectors.
        randomBytes: (size: Int) -> ByteArray = ::secureRandomBytes,
    ): ByteArray {
        // The reader's own limits: a file the restore would refuse is never made.
        BackupEnvelope.requireSupportedUncompressedLength(plaintext.size.toLong())
        requireSupported(argon2Parameters)
        val salt = randomBytes(SALT_LENGTH_BYTES)
        val nonce = randomBytes(NONCE_LENGTH_BYTES)
        val header = buildHeader(
            parameters = argon2Parameters,
            salt = salt,
            nonce = nonce,
            uncompressedLengthBytes = plaintext.size.toLong(),
        )
        return try {
            withKey(password, salt, argon2Parameters) { key ->
                BackupEnvelope.seal(plaintext = plaintext, header = header, key = key, nonce = nonce)
            }
        } finally {
            header.fill(0)
            salt.fill(0)
            nonce.fill(0)
        }
    }

    /**
     * Throws [IllegalArgumentException] for a header that doesn't hold together,
     * [NewerBackupVersionException], [BackupDecryptionException] for a wrong password,
     * [DamagedBackupFileException], or another [IOException] for a file this device can't open.
     */
    fun decrypt(encryptedBytes: ByteArray, password: CharArray): ByteArray {
        val parsed = parse(encryptedBytes)
        return try {
            withKey(password, parsed.salt, parsed.argon2Parameters) { key ->
                try {
                    BackupEnvelope.open(
                        ciphertext = parsed.ciphertext,
                        header = parsed.header,
                        key = key,
                        nonce = parsed.nonce,
                        uncompressedLengthBytes = parsed.uncompressedLengthBytes.takeIf { parsed.isGzipped },
                    )
                } catch (error: BackupDecryptionException) {
                    if (opensPayloadStart(parsed, key)) throw DamagedBackupFileException(error)
                    throw error
                }
            }
        } finally {
            parsed.wipe()
        }
    }

    /**
     * Whether [key] turns the payload's first bytes into what every payload starts with, after
     * its tag failed: the password was right and the file is damaged further on. GCM encrypts as
     * CTR does, so the start opens without the rest. Damage to the salt, the nonce or the start
     * itself still reads as a wrong password: nothing in the file tells those apart.
     */
    private fun opensPayloadStart(parsed: ParsedContainer, key: ByteArray): Boolean {
        // No build writes another length: the header is what is damaged.
        if (parsed.nonce.size != NONCE_LENGTH_BYTES) return true
        // GCM's counter for the first payload block; 1 is the tag's.
        val counter = parsed.nonce + bigEndian(2, Int.SIZE_BYTES)
        val length = minOf(PAYLOAD_START_LENGTH_BYTES, parsed.ciphertext.size)
        val start = aesCtr(key = key, counter = counter, input = parsed.ciphertext.copyOf(length))
            .joinToString("") { (it.toInt() and BYTE_MASK).toChar().toString() }
        // Snapshot JSON, indented in the oldest files.
        return if (parsed.isGzipped) start.startsWith(GZIP_START) else JSON_START.matches(start)
    }

    private inline fun <T> withKey(
        password: CharArray,
        salt: ByteArray,
        parameters: BackupArgon2Parameters,
        block: (key: ByteArray) -> T,
    ): T {
        val passwordBytes = password.toUtf8ByteArray()
        val key = try {
            argon2KeyDeriver.deriveKey(password = passwordBytes, salt = salt, parameters = parameters)
        } finally {
            passwordBytes.fill(0)
        }
        return try {
            require(key.size == AES_KEY_LENGTH_BYTES) {
                "Backup key derivation returned ${key.size} bytes, expected $AES_KEY_LENGTH_BYTES."
            }
            block(key)
        } finally {
            key.fill(0)
        }
    }

    private fun buildHeader(
        parameters: BackupArgon2Parameters,
        salt: ByteArray,
        nonce: ByteArray,
        uncompressedLengthBytes: Long,
    ): ByteArray = LEGACY_MAGIC_BYTES +
            byteArrayOf(
                VERSION.toByte(),
                KDF_ARGON2_ID.toByte(),
                CIPHER_AES_256_GCM.toByte(),
                COMPRESSION_GZIP.toByte(),
            ) +
            bigEndian(uncompressedLengthBytes, Long.SIZE_BYTES) +
            bigEndian(parameters.timeCostInIterations.toLong(), Int.SIZE_BYTES) +
            bigEndian(parameters.memoryCostInKibibyte.toLong(), Int.SIZE_BYTES) +
            bigEndian(parameters.parallelism.toLong(), Int.SIZE_BYTES) +
            bigEndian(parameters.hashLengthBytes.toLong(), Int.SIZE_BYTES) +
            byteArrayOf(salt.size.toByte(), nonce.size.toByte()) +
            salt +
            nonce

    private fun parse(encryptedBytes: ByteArray): ParsedContainer {
        require(encryptedBytes.size > MAGIC_BYTES.size) {
            "Backup file is too small to be valid."
        }
        require(BackupEnvelope.hasMagic(encryptedBytes)) {
            "Backup file does not have a supported header."
        }
        val fields = HeaderReader(encryptedBytes, position = MAGIC_BYTES.size)

        val version = fields.byte()
        val fixedHeaderLength = when (version) {
            LEGACY_UNCOMPRESSED_VERSION -> FIXED_HEADER_LENGTH_V2
            VERSION -> FIXED_HEADER_LENGTH_V3
            in VERSION + 1..BYTE_MASK ->
                throw NewerBackupVersionException("Backup file version $version is newer.")
            else -> throw IllegalArgumentException("Unsupported backup file version: $version.")
        }
        require(encryptedBytes.size >= fixedHeaderLength) {
            "Backup file header is truncated."
        }
        val kdfType = fields.byte()
        requireNotNewer(kdfType, KDF_ARGON2_ID, "KDF")
        require(kdfType == KDF_ARGON2_ID) {
            "Unsupported backup KDF: $kdfType."
        }
        val cipherType = fields.byte()
        requireNotNewer(cipherType, CIPHER_AES_256_GCM, "cipher")
        require(cipherType == CIPHER_AES_256_GCM) {
            "Unsupported backup cipher: $cipherType."
        }
        // The other known id is 0, not compressed: what v2 always is.
        val compressionType = if (version == LEGACY_UNCOMPRESSED_VERSION) 0 else fields.byte()
        requireNotNewer(compressionType, COMPRESSION_GZIP, "compression")
        val uncompressedLengthBytes = if (version == LEGACY_UNCOMPRESSED_VERSION) null else fields.long()
        uncompressedLengthBytes?.let(BackupEnvelope::requireSupportedUncompressedLength)

        val argon2Parameters = BackupArgon2Parameters(
            timeCostInIterations = fields.int(),
            memoryCostInKibibyte = fields.int(),
            parallelism = fields.int(),
            hashLengthBytes = fields.int(),
        )
        requireSupported(argon2Parameters)

        val saltLength = fields.byte()
        val nonceLength = fields.byte()
        require(saltLength > 0) {
            "Backup file declares an invalid salt length."
        }
        require(nonceLength > 0) {
            "Backup file declares an invalid nonce length."
        }
        val headerLength = fixedHeaderLength + saltLength + nonceLength
        require(encryptedBytes.size > headerLength) {
            "Backup file payload is truncated."
        }
        return ParsedContainer(
            header = encryptedBytes.copyOf(headerLength),
            argon2Parameters = argon2Parameters,
            isGzipped = compressionType == COMPRESSION_GZIP,
            uncompressedLengthBytes = uncompressedLengthBytes,
            salt = fields.bytes(saltLength),
            nonce = fields.bytes(nonceLength),
            ciphertext = encryptedBytes.copyOfRange(headerLength, encryptedBytes.size),
        )
    }

    /**
     * The bounds an export and a restore share. A restore rejects hostile or corrupt KDF profiles
     * before deriving a key: Argon2 runs before AES-GCM authentication, so an unbounded
     * memory/time cost in a malicious or damaged header would otherwise hang or OOM an
     * otherwise-legitimate restore attempt. The bounds sit well above the export defaults
     * (time 3, memory 64 MiB, parallelism 1) so real backups, and headroom for future hardening,
     * stay valid.
     */
    private fun requireSupported(parameters: BackupArgon2Parameters) {
        require(parameters.timeCostInIterations in 1..MAX_ARGON2_TIME_COST) {
            "Unsupported backup Argon2 time cost."
        }
        require(parameters.memoryCostInKibibyte in 1..MAX_ARGON2_MEMORY_KIB) {
            "Unsupported backup Argon2 memory cost."
        }
        require(parameters.parallelism in 1..MAX_ARGON2_PARALLELISM) {
            "Unsupported backup Argon2 parallelism."
        }
        require(parameters.hashLengthBytes == AES_KEY_LENGTH_BYTES) {
            "Unsupported backup Argon2 hash length."
        }
    }

    private class ParsedContainer(
        val header: ByteArray,
        val argon2Parameters: BackupArgon2Parameters,
        val isGzipped: Boolean,
        // Null for v2, which doesn't say.
        val uncompressedLengthBytes: Long?,
        val salt: ByteArray,
        val nonce: ByteArray,
        val ciphertext: ByteArray,
    ) {
        fun wipe() {
            header.fill(0)
            salt.fill(0)
            nonce.fill(0)
            ciphertext.fill(0)
        }
    }

    // Every integer in the header is big-endian.
    private class HeaderReader(private val source: ByteArray, private var position: Int) {
        fun byte(): Int = integer(Byte.SIZE_BYTES).toInt()
        fun int(): Int = integer(Int.SIZE_BYTES).toInt()
        fun long(): Long = integer(Long.SIZE_BYTES)
        fun bytes(size: Int): ByteArray = source.copyOfRange(position, position + size).also { position += size }

        private fun integer(size: Int): Long =
            bytes(size).fold(0L) { value, byte -> (value shl Byte.SIZE_BITS) or (byte.toLong() and 0xFF) }
    }

    companion object {
        const val VERSION = 3
        val DEFAULT_ARGON2_PARAMETERS = BackupArgon2Parameters(
            timeCostInIterations = 3,
            memoryCostInKibibyte = 65_536,
            parallelism = 1,
            hashLengthBytes = AES_KEY_LENGTH_BYTES,
        )

        private const val LEGACY_UNCOMPRESSED_VERSION = 2
        private const val FIXED_HEADER_LENGTH_V2 = 28
        private const val FIXED_HEADER_LENGTH_V3 = 37
        private const val MAX_ARGON2_TIME_COST = 10
        private const val MAX_ARGON2_MEMORY_KIB = 256 * 1024
        private const val MAX_ARGON2_PARALLELISM = 4
        private const val SALT_LENGTH_BYTES = 16
        private const val BYTE_MASK = 0xFF
        private const val PAYLOAD_START_LENGTH_BYTES = 8

        // The magic, deflate, no flags: what every build writes.
        private const val GZIP_START = "\u001f\u008b\u0008\u0000"
        private val JSON_START = Regex("""\{\s*"[A-Za-z]+""")

        private fun bigEndian(value: Long, size: Int): ByteArray =
            ByteArray(size) { index -> (value ushr (Byte.SIZE_BITS * (size - 1 - index))).toByte() }
    }
}

/**
 * This text's UTF-8, straight into an array the caller can clear: a String of it couldn't be.
 * Throws [IOException] for half a surrogate pair, which has none.
 */
private fun CharArray.toUtf8ByteArray(): ByteArray {
    val utf8 = ByteArray(size * MAX_UTF8_BYTES_PER_CHAR)
    var length = 0
    fun put(byte: Int) {
        utf8[length++] = byte.toByte()
    }
    try {
        var index = 0
        while (index < size) {
            val char = this[index++]
            val code = when {
                !char.isSurrogate() -> char.code
                char.isHighSurrogate() && index < size && this[index].isLowSurrogate() ->
                    0x10000 + ((char.code - 0xD800) shl 10) + (this[index++].code - 0xDC00)
                else -> throw IOException("The password is not valid text.")
            }
            when {
                code < 0x80 -> put(code)
                code < 0x800 -> {
                    put(0xC0 or (code shr 6))
                    put(0x80 or (code and 0x3F))
                }
                code < 0x10000 -> {
                    put(0xE0 or (code shr 12))
                    put(0x80 or ((code shr 6) and 0x3F))
                    put(0x80 or (code and 0x3F))
                }
                else -> {
                    put(0xF0 or (code shr 18))
                    put(0x80 or ((code shr 12) and 0x3F))
                    put(0x80 or ((code shr 6) and 0x3F))
                    put(0x80 or (code and 0x3F))
                }
            }
        }
        return utf8.copyOf(length)
    } finally {
        utf8.fill(0)
    }
}

private const val MAX_UTF8_BYTES_PER_CHAR = 3
