package com.mkx.hrttracker.data.backup

import com.mkx.hrttracker.shared.GeneralSecurityException
import com.mkx.hrttracker.shared.IOException
import com.mkx.hrttracker.shared.crypto.aesGcmDecrypt
import com.mkx.hrttracker.shared.crypto.aesGcmEncrypt
import com.mkx.hrttracker.shared.gunzip
import com.mkx.hrttracker.shared.gzip

// The payload failed its tag under the right key or password: the file itself is damaged.
class DamagedBackupFileException(
    cause: Throwable,
) : IOException("The backup file is damaged.", cause)

/** The password is wrong, or the few bytes that would say it is right are damaged ([PasswordBackupContainer]). */
class BackupDecryptionException(message: String, cause: Throwable) : IOException(message, cause)

/** Written by a newer version of the app, with a format this one doesn't know yet. */
class NewerBackupVersionException(message: String) : IOException(message)

/** What every container version shares: the magic, the ids, and a gzipped payload under AES-256-GCM. */
object BackupEnvelope {
    // What a v4 file starts with. A synced folder shows file names on any
    // computer it reaches, so neither the magic nor the extension says HRT.
    // Fixed for every later envelope version too: the version byte after it
    // is what changes, so the magic carries no version.
    val MAGIC_BYTES: ByteArray = "FLNBKUP".encodeToByteArray()

    // v1.4.2's v2/v3 files, and v4 files from builds before FLNBKUP: still
    // read. Still written for the v3 envelope a recovery slot wraps MK in,
    // which is never a file of its own.
    val LEGACY_MAGIC_BYTES: ByteArray = "HRTBKP1".encodeToByteArray()

    const val KDF_ARGON2_ID = 2
    const val CIPHER_AES_256_GCM = 1
    const val COMPRESSION_GZIP = 1
    const val AES_KEY_LENGTH_BYTES = 32
    const val NONCE_LENGTH_BYTES = 12
    private const val MAX_BACKUP_JSON_BYTES = 128L * 1024L * 1024L

    /** Whether [bytes] start with either magic; both are 7 bytes, so the layout after them is one. */
    fun hasMagic(bytes: ByteArray): Boolean = listOf(MAGIC_BYTES, LEGACY_MAGIC_BYTES).any { magic ->
        bytes.size >= magic.size && bytes.copyOf(magic.size).contentEquals(magic)
    }

    // An id above the known ones is a newer app's: new ids extend the set without a bump.
    fun requireNotNewer(id: Int, highestKnown: Int, what: String) {
        if (id > highestKnown) throw NewerBackupVersionException("Backup $what $id is newer.")
    }

    fun requireSupportedUncompressedLength(uncompressedLengthBytes: Long) {
        require(uncompressedLengthBytes >= 0L) {
            "Backup file declares an invalid uncompressed payload length."
        }
        // Too large for this app to restore, not malformed.
        if (uncompressedLengthBytes > MAX_BACKUP_JSON_BYTES) {
            throw IOException("Backup file exceeds the maximum supported restore size.")
        }
    }

    /** The whole file: [header], which the tag covers too, then [plaintext] gzipped and encrypted. */
    fun seal(plaintext: ByteArray, header: ByteArray, key: ByteArray, nonce: ByteArray): ByteArray {
        val compressedPlaintext = gzip(plaintext)
        return try {
            val ciphertext = aesGcmEncrypt(key = key, nonce = nonce, aad = header, plaintext = compressedPlaintext)
            header + ciphertext
        } catch (error: GeneralSecurityException) {
            throw IOException("Unable to encrypt the backup payload.", error)
        } finally {
            compressedPlaintext.fill(0)
        }
    }

    /**
     * Opens [seal]'s ciphertext. [uncompressedLengthBytes] is the length its header declares,
     * already checked; null for a payload that isn't compressed.
     */
    fun open(
        ciphertext: ByteArray,
        header: ByteArray,
        key: ByteArray,
        nonce: ByteArray,
        uncompressedLengthBytes: Long?,
    ): ByteArray {
        val payload = try {
            aesGcmDecrypt(key = key, nonce = nonce, aad = header, ciphertext = ciphertext)
        } catch (error: GeneralSecurityException) {
            throw BackupDecryptionException("Unable to decrypt the selected backup file.", error)
        }
        if (uncompressedLengthBytes == null) return payload
        return try {
            gunzip(payload, uncompressedLengthBytes.toInt())
        } catch (error: IOException) {
            throw IOException("Unable to decompress the selected backup file.", error)
        } finally {
            payload.fill(0)
        }
    }
}
