package com.mkx.hrttracker.data.backup

import com.mkx.hrttracker.R
import com.mkx.hrttracker.ui.settings.BackupRestoreEvent
import com.mkx.hrttracker.ui.settings.messageRes
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class BackupCryptoTest {
    private val backupCrypto = BackupCrypto(TestBackupArgon2KeyDeriver())

    @Test
    fun encrypt_writes_v3_gzip_container_and_decrypt_round_trips_with_empty_password() {
        val plaintext = """{"snapshotVersion":1}""".toByteArray()
        val encryptedBytes = backupCrypto.encrypt(
            plaintext = plaintext,
            password = charArrayOf(),
            secureRandom = SecureRandom(),
        )
        val decryptedBytes = backupCrypto.decrypt(
            encryptedBytes = encryptedBytes,
            password = charArrayOf(),
        )

        // A v3 envelope is v1.4.2's format, and a recovery slot's: it keeps the old magic.
        assertEquals("HRTBKP1", encryptedBytes.copyOf(7).toString(Charsets.US_ASCII))
        assertEquals(
            PasswordBackupContainer.VERSION.toByte(),
            encryptedBytes[BackupEnvelope.MAGIC_BYTES.size],
        )
        assertEquals(1.toByte(), encryptedBytes[BackupEnvelope.MAGIC_BYTES.size + 3])
        assertEquals(
            plaintext.size.toLong(),
            ByteBuffer.wrap(
                encryptedBytes,
                BackupEnvelope.MAGIC_BYTES.size + V3_UNCOMPRESSED_LENGTH_OFFSET_AFTER_MAGIC,
                Long.SIZE_BYTES,
            ).long,
        )
        assertEquals("""{"snapshotVersion":1}""", decryptedBytes.toString(Charsets.UTF_8))
    }

    @Test
    fun encrypt_compresses_plaintext_before_encryption() {
        val repeatedJson = buildString {
            append("""{"medicationLogs":[""")
            repeat(400) { index ->
                if (index > 0) append(',')
                append(
                    """
                    {
                      "uuid": "00000000-0000-0000-0000-000000000001",
                      "category": "ESTRADIOL",
                      "applicationType": "ORAL",
                      "doseValueMg": 2.0
                    }
                    """.trimIndent()
                )
            }
            append("]}")
        }
        val plaintext = repeatedJson.toByteArray()
        val password = "secret".toCharArray()
        val v2EncryptedBytes = encryptLegacyV2Uncompressed(
            plaintext = plaintext,
            password = password,
        )
        val v3EncryptedBytes = backupCrypto.encrypt(
            plaintext = plaintext,
            password = password,
            secureRandom = SecureRandom(),
        )

        assertTrue(
            "Expected gzip v3 container (${v3EncryptedBytes.size} bytes) to be smaller than v2 (${v2EncryptedBytes.size} bytes).",
            v3EncryptedBytes.size < v2EncryptedBytes.size / 2,
        )
        assertEquals(
            repeatedJson,
            backupCrypto.decrypt(v3EncryptedBytes, password).toString(Charsets.UTF_8)
        )
    }

    @Test
    fun decrypt_accepts_legacy_v2_uncompressed_container() {
        val encryptedBytes = encryptLegacyV2Uncompressed(
            plaintext = """{"snapshotVersion":1}""".toByteArray(),
            password = "secret".toCharArray(),
        )

        val decryptedBytes = backupCrypto.decrypt(
            encryptedBytes = encryptedBytes,
            password = "secret".toCharArray(),
        )

        assertEquals(2.toByte(), encryptedBytes[BackupEnvelope.MAGIC_BYTES.size])
        assertEquals("""{"snapshotVersion":1}""", decryptedBytes.toString(Charsets.UTF_8))
    }

    @Test
    fun decrypt_rejects_v3_container_declaring_more_than_max_restore_size() {
        val encryptedBytes = encryptV3GzipWithDeclaredLength(
            compressedPayload = gzip("""{"snapshotVersion":1}""".toByteArray()),
            password = "secret".toCharArray(),
            declaredUncompressedLengthBytes = MAX_BACKUP_JSON_BYTES + 1,
        )

        val error = runCatching {
            backupCrypto.decrypt(encryptedBytes = encryptedBytes, password = "secret".toCharArray())
        }.exceptionOrNull()

        // Too large for this app, not malformed: the generic failure (B5).
        assertEquals(
            R.string.settings_backup_restore_unable,
            BackupRestoreEvent.Failure(checkNotNull(error)).messageRes(),
        )
    }

    @Test
    fun decrypt_rejects_v3_gzip_payload_exceeding_declared_length() {
        val encryptedBytes = encryptV3GzipWithDeclaredLength(
            compressedPayload = gzip("""{"snapshotVersion":1}""".toByteArray()),
            password = "secret".toCharArray(),
            declaredUncompressedLengthBytes = 0,
        )

        try {
            backupCrypto.decrypt(
                encryptedBytes = encryptedBytes,
                password = "secret".toCharArray(),
            )
            fail("Expected v3 backup containers with mismatched payload lengths to be rejected.")
        } catch (error: IOException) {
            assertTrue(
                "Expected decompression failure, got: ${error.message}",
                error.message?.contains("Unable to decompress") == true,
            )
        }
    }

    // v3, then v2 as written (indented) and compact.
    private fun passwordFiles(): List<ByteArray> = listOf(
        backupCrypto.encrypt(
            plaintext = """{"snapshotVersion":1}""".toByteArray(),
            password = "secret".toCharArray(),
            secureRandom = SecureRandom(),
        ),
        encryptLegacyV2Uncompressed("{\n  \"snapshotVersion\": 1\n}".toByteArray(), "secret".toCharArray()),
        encryptLegacyV2Uncompressed("""{"snapshotVersion":1}""".toByteArray(), "secret".toCharArray()),
    )

    private fun decryptError(encryptedBytes: ByteArray, password: String): Throwable? = runCatching {
        backupCrypto.decrypt(encryptedBytes = encryptedBytes, password = password.toCharArray())
    }.exceptionOrNull()

    @Test
    fun decrypt_wrong_password_is_not_a_damaged_file() {
        passwordFiles().forEach { file ->
            repeat(200) { n -> assertTrue(decryptError(file, "wrong$n") is BackupDecryptionException) }
        }
    }

    @Test
    fun decrypt_damaged_file_with_the_right_password_is_not_a_wrong_password() {
        passwordFiles().forEach { file ->
            val flipped = file.copyOf().also { it[it.lastIndex] = (it.last().toInt() xor 0x01).toByte() }
            assertTrue(decryptError(flipped, "secret") is DamagedBackupFileException)
            // Cut short, as by a download that stopped.
            assertTrue(decryptError(file.copyOf(file.size - 20), "secret") is DamagedBackupFileException)
            // Damaged, but this password isn't its own either.
            assertTrue(decryptError(flipped, "wrong") is BackupDecryptionException)
        }
    }

    @Test
    fun decrypt_rejects_unsupported_container_version() {
        val encryptedBytes = ByteArray(BackupEnvelope.MAGIC_BYTES.size + 1)
        BackupEnvelope.MAGIC_BYTES.copyInto(encryptedBytes, destinationOffset = 0)
        encryptedBytes[BackupEnvelope.MAGIC_BYTES.size] = 1

        try {
            backupCrypto.decrypt(
                encryptedBytes = encryptedBytes,
                password = "secret".toCharArray(),
            )
            fail("Expected unsupported backup container versions to be rejected.")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }

    @Test
    fun decrypt_rejects_truncated_v2_header_without_buffer_underflow() {
        val truncatedBytes = ByteArray(BackupEnvelope.MAGIC_BYTES.size + 10)
        BackupEnvelope.MAGIC_BYTES.copyInto(truncatedBytes, destinationOffset = 0)
        truncatedBytes[BackupEnvelope.MAGIC_BYTES.size] = 2

        try {
            backupCrypto.decrypt(
                encryptedBytes = truncatedBytes,
                password = "secret".toCharArray(),
            )
            fail("Expected truncated v2 backup headers to be rejected.")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }

    @Test
    fun decrypt_rejects_argon2_time_cost_above_cap() {
        assertRejectsArgon2Params(v3ContainerWithArgon2Params(timeCost = 11))
    }

    @Test
    fun decrypt_rejects_argon2_memory_cost_above_cap() {
        assertRejectsArgon2Params(v3ContainerWithArgon2Params(memoryKib = 256 * 1024 + 1))
    }

    @Test
    fun decrypt_rejects_argon2_parallelism_above_cap() {
        assertRejectsArgon2Params(v3ContainerWithArgon2Params(parallelism = 5))
    }

    @Test
    fun decrypt_rejects_argon2_hash_length_other_than_aes256() {
        assertRejectsArgon2Params(v3ContainerWithArgon2Params(hashLength = 16))
    }

    @Test
    fun encrypt_with_key_writes_v4_and_round_trips_with_embedded_keyring() {
        val plaintext = """{"snapshotVersion":1}""".toByteArray()
        val keyringJson = """{"version":1,"slots":[]}"""
        val encryptedBytes = backupCrypto.encryptWithKey(plaintext, MASTER_KEY, keyringJson)

        assertEquals("FLNBKUP", encryptedBytes.copyOf(7).toString(Charsets.US_ASCII))
        assertEquals(4.toByte(), encryptedBytes[BackupEnvelope.MAGIC_BYTES.size])
        assertEquals(0.toByte(), encryptedBytes[V4_KDF_OFFSET])
        assertEquals(keyringJson.length, ByteBuffer.wrap(encryptedBytes, V4_KEYRING_LENGTH_OFFSET, 4).int)
        assertEquals(keyringJson, backupCrypto.peekKeyring(encryptedBytes))
        backupCrypto.validateEncryptedBackupContainer(encryptedBytes)
        assertArrayEquals(plaintext, backupCrypto.decryptWithKey(encryptedBytes, MASTER_KEY))
    }

    @Test
    fun a_v4_file_with_the_old_magic_still_opens_and_a_third_magic_is_not_a_backup() {
        val plaintext = """{"snapshotVersion":1}""".toByteArray()
        val keyringJson = """{"version":1,"slots":[]}"""
        val current = backupCrypto.encryptWithKey(plaintext, MASTER_KEY, keyringJson)
        val headerLength = V4_KEYRING_LENGTH_OFFSET + 4 + keyringJson.length
        // What builds before FLNBKUP wrote: the same header after the magic, all of it the AAD.
        val header = BackupEnvelope.LEGACY_MAGIC_BYTES + current.copyOfRange(7, headerLength)
        val payloadKey = Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(MASTER_KEY, "HmacSHA256"))
            doFinal("featherline-payload-v1".toByteArray())
        }
        val old = header + Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(payloadKey, "AES"), GCMParameterSpec(128, current, V4_KEYRING_LENGTH_OFFSET - 12, 12))
            updateAAD(header)
            doFinal(gzip(plaintext))
        }

        backupCrypto.validateEncryptedBackupContainer(old)
        assertEquals(keyringJson, backupCrypto.peekKeyring(old))
        assertArrayEquals(plaintext, backupCrypto.decryptWithKey(old, MASTER_KEY))
        val other = "FLNBKP3".toByteArray() + current.copyOfRange(7, current.size)
        try {
            backupCrypto.validateEncryptedBackupContainer(other)
            fail("Expected a third magic to be refused.")
        } catch (error: IllegalArgumentException) {
            assertEquals("Backup file does not have a supported header.", error.message)
        }
    }

    @Test
    fun encrypt_with_key_round_trips_without_keyring() {
        val plaintext = """{"snapshotVersion":1}""".toByteArray()
        val encryptedBytes = backupCrypto.encryptWithKey(plaintext, MASTER_KEY, keyringJson = null)

        assertEquals(0, ByteBuffer.wrap(encryptedBytes, V4_KEYRING_LENGTH_OFFSET, 4).int)
        assertNull(backupCrypto.peekKeyring(encryptedBytes))
        assertArrayEquals(plaintext, backupCrypto.decryptWithKey(encryptedBytes, MASTER_KEY))
    }

    @Test
    fun v4_payload_is_under_mks_payload_subkey_and_not_mk_itself() {
        val encryptedBytes = backupCrypto.encryptWithKey(byteArrayOf(1, 2, 3), MASTER_KEY, keyringJson = null)
        val headerLength = V4_KEYRING_LENGTH_OFFSET + 4
        fun opensWith(key: ByteArray): Boolean = runCatching {
            Cipher.getInstance("AES/GCM/NoPadding").run {
                init(
                    Cipher.DECRYPT_MODE,
                    SecretKeySpec(key, "AES"),
                    GCMParameterSpec(128, encryptedBytes, V4_KEYRING_LENGTH_OFFSET - 12, 12),
                )
                updateAAD(encryptedBytes, 0, headerLength)
                doFinal(encryptedBytes, headerLength, encryptedBytes.size - headerLength)
            }
        }.isSuccess
        // The label is part of the format: files written today must open later.
        val payloadKey = Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(MASTER_KEY, "HmacSHA256"))
            doFinal("featherline-payload-v1".toByteArray())
        }

        assertFalse(opensWith(MASTER_KEY))
        assertTrue(opensWith(payloadKey))
    }

    @Test
    fun peek_keyring_returns_null_for_password_containers() {
        val encryptedBytes = backupCrypto.encrypt(
            plaintext = """{"snapshotVersion":1}""".toByteArray(),
            password = charArrayOf(),
        )

        assertNull(backupCrypto.peekKeyring(encryptedBytes))
    }

    @Test
    fun decrypt_with_key_rejects_wrong_key() {
        val encryptedBytes = backupCrypto.encryptWithKey(byteArrayOf(1, 2, 3), MASTER_KEY, "{}")

        assertDecryptWithKeyFails(encryptedBytes, key = ByteArray(32))
    }

    @Test
    fun decrypt_with_key_rejects_any_flipped_byte_in_keyring_length_keyring_or_ciphertext() {
        val keyringJson = """{"version":1,"slots":[]}"""
        val encryptedBytes = backupCrypto.encryptWithKey(byteArrayOf(1, 2, 3), MASTER_KEY, keyringJson)
        val keyringStart = V4_KEYRING_LENGTH_OFFSET + 4
        val indices = (V4_KEYRING_LENGTH_OFFSET until keyringStart) +
                listOf(keyringStart, keyringStart + keyringJson.length - 1) +
                listOf(keyringStart + keyringJson.length, encryptedBytes.lastIndex)

        indices.forEach { index ->
            val tampered = encryptedBytes.copyOf()
            tampered[index] = (tampered[index].toInt() xor 0x01).toByte()
            assertDecryptWithKeyFails(tampered, MASTER_KEY)
        }
    }

    @Test
    fun v4_rejects_non_zero_kdf_argon2_fields_and_salt_length() {
        val encryptedBytes = backupCrypto.encryptWithKey(byteArrayOf(1, 2, 3), MASTER_KEY, "{}")
        listOf(
            V4_KDF_OFFSET to 2,
            V4_ARGON2_OFFSET + 3 to 1,
            V4_SALT_LENGTH_OFFSET to 16,
            V4_SALT_LENGTH_OFFSET + 1 to 16,
        ).forEach { (offset, value) ->
            val tampered = encryptedBytes.copyOf()
            tampered[offset] = value.toByte()
            try {
                backupCrypto.validateEncryptedBackupContainer(tampered)
                fail("Expected v4 header with byte $offset = $value to be rejected.")
            } catch (_: IllegalArgumentException) {
                // Expected.
            }
        }
    }

    @Test
    fun v4_rejects_oversize_or_negative_keyring_length_before_reading_it() {
        // Enough trailing bytes that only the length cap can reject the header.
        val encryptedBytes = backupCrypto.encryptWithKey(byteArrayOf(1, 2, 3), MASTER_KEY, null) +
                ByteArray(BackupCrypto.MAX_KEYRING_JSON_BYTES + 32)
        listOf(BackupCrypto.MAX_KEYRING_JSON_BYTES + 1, -1, Int.MAX_VALUE).forEach { length ->
            val tampered = encryptedBytes.copyOf()
            ByteBuffer.wrap(tampered).putInt(V4_KEYRING_LENGTH_OFFSET, length)
            try {
                backupCrypto.validateEncryptedBackupContainer(tampered)
                fail("Expected keyring length $length to be rejected.")
            } catch (error: IllegalArgumentException) {
                assertTrue(error.message, error.message?.contains("keyring length") == true)
            }
        }
    }

    @Test
    fun encrypt_refuses_a_payload_no_restore_would_open() {
        val tooLarge = ByteArray((MAX_BACKUP_JSON_BYTES + 1).toInt())

        val password = runCatching { backupCrypto.encrypt(plaintext = tooLarge, password = charArrayOf('p')) }
        val key = runCatching { backupCrypto.encryptWithKey(tooLarge, key = ByteArray(32), keyringJson = null) }

        assertTrue(password.exceptionOrNull() is IOException)
        assertTrue(key.exceptionOrNull() is IOException)
    }

    @Test
    fun encrypt_with_key_rejects_oversize_keyring() {
        try {
            backupCrypto.encryptWithKey(
                byteArrayOf(1),
                MASTER_KEY,
                " ".repeat(BackupCrypto.MAX_KEYRING_JSON_BYTES + 1),
            )
            fail("Expected an oversize keyring to be rejected.")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }

    @Test
    fun password_and_key_paths_reject_each_others_containers() {
        val v4 = backupCrypto.encryptWithKey(byteArrayOf(1, 2, 3), MASTER_KEY, "{}")
        val v3 = backupCrypto.encrypt(plaintext = byteArrayOf(1, 2, 3), password = charArrayOf())

        try {
            backupCrypto.decrypt(v4, charArrayOf())
            fail("Expected the password path to reject a v4 container.")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
        try {
            backupCrypto.decryptWithKey(v3, MASTER_KEY)
            fail("Expected the key path to reject a v3 container.")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }

    private fun assertDecryptWithKeyFails(encryptedBytes: ByteArray, key: ByteArray) {
        try {
            backupCrypto.decryptWithKey(encryptedBytes, key)
            fail("Expected v4 decryption to fail.")
        } catch (_: IOException) {
            // Expected: tag failure.
        } catch (_: IllegalArgumentException) {
            // Expected: a changed keyring length no longer parses.
        }
    }

    private fun assertRejectsArgon2Params(encryptedBytes: ByteArray) {
        try {
            backupCrypto.decrypt(encryptedBytes = encryptedBytes, password = charArrayOf())
            fail("Expected unsupported Argon2 parameters to be rejected before key derivation.")
        } catch (_: IllegalArgumentException) {
            // Expected — rejected during header parse, before the KDF runs.
        }
    }

    private fun v3ContainerWithArgon2Params(
        timeCost: Int = 3,
        memoryKib: Int = 65_536,
        parallelism: Int = 1,
        hashLength: Int = 32,
    ): ByteArray {
        val salt = ByteArray(V2_SALT_LENGTH_BYTES) { index -> (index + 1).toByte() }
        val nonce = ByteArray(V2_NONCE_LENGTH_BYTES) { index -> (index + 17).toByte() }
        val header = ByteBuffer.allocate(V3_FIXED_HEADER_LENGTH + salt.size + nonce.size)
            .put(BackupEnvelope.LEGACY_MAGIC_BYTES)
            .put(PasswordBackupContainer.VERSION.toByte())
            .put(2.toByte())
            .put(1.toByte())
            .put(1.toByte())
            .putLong(64L)
            .putInt(timeCost)
            .putInt(memoryKib)
            .putInt(parallelism)
            .putInt(hashLength)
            .put(salt.size.toByte())
            .put(nonce.size.toByte())
            .put(salt)
            .put(nonce)
            .array()
        // One trailing ciphertext byte keeps the container structurally complete
        // for the parse steps that run after the Argon2 parameter checks.
        return header + byteArrayOf(0)
    }

    private fun encryptV3GzipWithDeclaredLength(
        compressedPayload: ByteArray,
        password: CharArray,
        declaredUncompressedLengthBytes: Long,
    ): ByteArray {
        val parameters = PasswordBackupContainer.DEFAULT_ARGON2_PARAMETERS
        val salt = ByteArray(V2_SALT_LENGTH_BYTES) { index -> (index + 1).toByte() }
        val nonce = ByteArray(V2_NONCE_LENGTH_BYTES) { index -> (index + 17).toByte() }
        val header = ByteBuffer.allocate(V3_FIXED_HEADER_LENGTH + salt.size + nonce.size)
            .put(BackupEnvelope.LEGACY_MAGIC_BYTES)
            .put(PasswordBackupContainer.VERSION.toByte())
            .put(2.toByte())
            .put(1.toByte())
            .put(1.toByte())
            .putLong(declaredUncompressedLengthBytes)
            .putInt(parameters.timeCostInIterations)
            .putInt(parameters.memoryCostInKibibyte)
            .putInt(parameters.parallelism)
            .putInt(parameters.hashLengthBytes)
            .put(salt.size.toByte())
            .put(nonce.size.toByte())
            .put(salt)
            .put(nonce)
            .array()
        val rawKey = TestBackupArgon2KeyDeriver().deriveKey(
            password = password.concatToString().toByteArray(),
            salt = salt,
            parameters = parameters,
        )
        val ciphertext = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(rawKey, "AES"),
                GCMParameterSpec(128, nonce),
            )
            cipher.updateAAD(header)
            cipher.doFinal(compressedPayload)
        } finally {
            rawKey.fill(0)
        }
        return ByteArray(header.size + ciphertext.size).also { container ->
            header.copyInto(container)
            ciphertext.copyInto(container, destinationOffset = header.size)
        }
    }

    private fun encryptLegacyV2Uncompressed(
        plaintext: ByteArray,
        password: CharArray,
    ): ByteArray {
        val parameters = PasswordBackupContainer.DEFAULT_ARGON2_PARAMETERS
        val salt = ByteArray(V2_SALT_LENGTH_BYTES) { index -> (index + 1).toByte() }
        val nonce = ByteArray(V2_NONCE_LENGTH_BYTES) { index -> (index + 17).toByte() }
        val header = ByteBuffer.allocate(V2_FIXED_HEADER_LENGTH + salt.size + nonce.size)
            .put(BackupEnvelope.LEGACY_MAGIC_BYTES)
            .put(2.toByte())
            .put(2.toByte())
            .put(1.toByte())
            .putInt(parameters.timeCostInIterations)
            .putInt(parameters.memoryCostInKibibyte)
            .putInt(parameters.parallelism)
            .putInt(parameters.hashLengthBytes)
            .put(salt.size.toByte())
            .put(nonce.size.toByte())
            .put(salt)
            .put(nonce)
            .array()
        val rawKey = TestBackupArgon2KeyDeriver().deriveKey(
            password = password.concatToString().toByteArray(),
            salt = salt,
            parameters = parameters,
        )
        val ciphertext = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(rawKey, "AES"),
                GCMParameterSpec(128, nonce),
            )
            cipher.updateAAD(header)
            cipher.doFinal(plaintext)
        } finally {
            rawKey.fill(0)
        }
        return ByteArray(header.size + ciphertext.size).also { container ->
            header.copyInto(container)
            ciphertext.copyInto(container, destinationOffset = header.size)
        }
    }

    private fun gzip(plaintext: ByteArray): ByteArray {
        val outputStream = ByteArrayOutputStream()
        GZIPOutputStream(outputStream).use { gzipStream ->
            gzipStream.write(plaintext)
        }
        return outputStream.toByteArray()
    }

    private companion object {
        private const val V2_FIXED_HEADER_LENGTH = 28
        private const val V3_FIXED_HEADER_LENGTH = 37
        private const val V2_SALT_LENGTH_BYTES = 16
        private const val V2_NONCE_LENGTH_BYTES = 12
        private const val V3_UNCOMPRESSED_LENGTH_OFFSET_AFTER_MAGIC = 4
        private const val MAX_BACKUP_JSON_BYTES = 128L * 1024L * 1024L
        private const val V4_KDF_OFFSET = 8
        private const val V4_ARGON2_OFFSET = 19
        private const val V4_SALT_LENGTH_OFFSET = 35
        private const val V4_KEYRING_LENGTH_OFFSET = 49
        private val MASTER_KEY = ByteArray(32) { index -> (index * 7).toByte() }
    }
}
