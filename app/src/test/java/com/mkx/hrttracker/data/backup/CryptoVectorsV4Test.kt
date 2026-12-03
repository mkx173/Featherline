package com.mkx.hrttracker.data.backup

import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.yubico.yubikit.fido.client.extensions.HmacSecretExtension
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Base64

/**
 * Checks this build against the frozen vectors in
 * `src/test/resources/backup/crypto-vectors-v4.json`, which the iOS app reads
 * too. Nothing here encrypts: every value comes from the file, so a changed
 * label, header field or slot layout fails here instead of in shipped files.
 * Never regenerate the file to make this pass.
 */
class CryptoVectorsV4Test {
    private val vectors: Map<String, Any?> = run {
        val json = checkNotNull(javaClass.getResourceAsStream("/backup/crypto-vectors-v4.json")).use {
            it.readBytes().toString(Charsets.UTF_8)
        }
        val type = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
        checkNotNull(Moshi.Builder().build().adapter<Map<String, Any?>>(type).fromJson(json))
    }

    // The real Argon2id: the recovery slot's key comes from it, as on iOS.
    private val backupCrypto = BackupCrypto(BouncyCastleArgon2KeyDeriver())
    private val keyringCrypto = KeyringCrypto(backupCrypto)
    private val mk = bytes("masterKey")
    private val keyringJson = string("keyringJson")

    @Test
    fun mk_check_and_payload_key_derive_from_the_master_key() {
        assertEquals(string("mkCheck"), keyringCrypto.mkCheck(mk))
        assertEquals(string("mkCheck"), keyringCrypto.decode(keyringJson).mkCheck)
        assertArrayEquals(bytes("payloadKey"), backupCrypto.payloadKey(mk).encoded)
    }

    @Test
    fun the_recovery_slot_opens_with_the_recovery_key() {
        val keyring = keyringCrypto.decode(keyringJson).also(keyringCrypto::requireIntact)

        assertArrayEquals(mk, keyringCrypto.unwrapRecovery(keyring, string("recoveryKey")))
        assertEquals(string("recoveryKey"), keyringCrypto.unwrapRecoveryKey(keyring, mk))
    }

    @Test
    fun the_recovery_key_is_named_by_its_slot_id() {
        val keyring = keyringCrypto.decode(keyringJson)

        assertEquals(string("recoveryKeyId"), keyring.recoveryKeyId)
        assertEquals(string("passwordManagerEntry"), RecoveryKey.entryName("Featherline", keyring.recoveryKeyId))
    }

    @Test
    fun the_passkey_slot_opens_with_its_prf_output() {
        val passkey = section("passkey")
        val slot = keyringCrypto.decode(keyringJson).slots.single { it.id == passkey["slotId"] }

        assertEquals(KeyringCrypto.SLOT_TYPE_PASSKEY, slot.type)
        assertEquals(passkey["prfSalt"], slot.prfSalt)
        assertArrayEquals(mk, keyringCrypto.unwrapPasskeySlot(slot, decode(passkey["prfOutput"])))
        assertEquals(passkey["aaguid"], keyringCrypto.slotAaguid(slot, mk))
    }

    @Test
    fun the_security_key_slot_opens_with_its_hmac_secret_output() {
        val securityKey = section("securityKey")
        val slot = keyringCrypto.decode(keyringJson).slots.single { it.id == securityKey["slotId"] }

        assertEquals(KeyringCrypto.SLOT_TYPE_SECURITY_KEY, slot.type)
        assertEquals(securityKey["hmacSalt"], slot.hmacSalt)
        assertArrayEquals(mk, keyringCrypto.unwrapSecurityKeySlot(slot, decode(securityKey["hmacOutput"])))
    }

    @Test
    fun the_salt_sent_to_a_security_key_is_the_webauthn_prf_hash_of_hmac_salt() {
        val securityKey = section("securityKey")
        // yubikit's own step (what the app sends), not a copy of it: private,
        // so a yubikit update that moves it fails here and needs a look.
        val prfSalt = HmacSecretExtension::class.java.getDeclaredMethod("prfSalt", ByteArray::class.java)
            .apply { isAccessible = true }

        assertArrayEquals(
            decode(securityKey["saltSentToKey"]),
            prfSalt.invoke(HmacSecretExtension(), decode(securityKey["hmacSalt"])) as ByteArray,
        )
    }

    @Test
    fun the_whole_file_decrypts_to_the_payload() {
        val file = bytes("file")

        assertEquals("FLNBKUP", file.copyOf(7).toString(Charsets.US_ASCII))
        backupCrypto.validateEncryptedBackupContainer(file)
        assertEquals(keyringJson, backupCrypto.peekKeyring(file))
        assertEquals(string("payloadJson"), backupCrypto.decryptWithKey(file, mk).toString(Charsets.UTF_8))
    }

    @Test
    fun a_file_with_the_old_magic_decrypts_to_the_same_payload() {
        val file = bytes("fileLegacyMagic")

        assertEquals("HRTBKP1", file.copyOf(7).toString(Charsets.US_ASCII))
        assertEquals(keyringJson, backupCrypto.peekKeyring(file))
        assertEquals(string("payloadJson"), backupCrypto.decryptWithKey(file, mk).toString(Charsets.UTF_8))
    }

    private fun string(name: String): String = vectors[name] as String
    private fun bytes(name: String): ByteArray = decode(vectors[name])

    @Suppress("UNCHECKED_CAST")
    private fun section(name: String): Map<String, Any?> = vectors[name] as Map<String, Any?>
    private fun decode(value: Any?): ByteArray = Base64.getDecoder().decode(value as String)
}

// ponytail: Bouncy Castle rides in on Robolectric's test classpath; declare it
// as a testImplementation if Robolectric ever drops it.
internal class BouncyCastleArgon2KeyDeriver : BackupArgon2KeyDeriver {
    override fun deriveKey(password: CharArray, salt: ByteArray, parameters: BackupArgon2Parameters): ByteArray {
        val generator = Argon2BytesGenerator()
        generator.init(
            Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                .withSalt(salt)
                .withIterations(parameters.timeCostInIterations)
                .withMemoryAsKB(parameters.memoryCostInKibibyte)
                .withParallelism(parameters.parallelism)
                .build()
        )
        return ByteArray(parameters.hashLengthBytes).also {
            generator.generateBytes(String(password).toByteArray(Charsets.UTF_8), it)
        }
    }
}
