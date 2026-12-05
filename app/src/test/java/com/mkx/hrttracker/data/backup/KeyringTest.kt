package com.mkx.hrttracker.data.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException

class KeyringTest {
    private val keyringCrypto = KeyringCrypto(BackupCrypto(TestBackupArgon2KeyDeriver()))
    private val mk = ByteArray(32) { index -> index.toByte() }

    @Test
    fun new_keyring_has_one_recovery_slot_that_unwraps_to_the_master_key() {
        val keyring = keyringCrypto.newKeyring(mk, RECOVERY_KEY, now = 1_760_140_000_000L)

        assertEquals(1, keyring.version)
        assertEquals(1_760_140_000_000L, keyring.createdAt)
        assertEquals(keyringCrypto.mkCheck(mk), keyring.mkCheck)
        assertEquals(listOf("recovery"), keyring.slots.map { it.type })
        assertArrayEquals(mk, keyringCrypto.unwrapRecovery(keyring, RECOVERY_KEY))
    }

    @Test
    fun new_keyring_gives_the_recovery_slot_the_id_the_setup_chose() {
        val slotId = keyringCrypto.freshSlotId { true }

        val keyring = keyringCrypto.newKeyring(mk, RECOVERY_KEY, now = 0L, recoverySlotId = slotId)

        assertEquals(slotId, keyring.slots.single().id)
        assertEquals(RecoveryKey.id(slotId), keyring.recoveryKeyId)
    }

    @Test
    fun fresh_slot_id_is_made_again_until_its_key_id_is_free() {
        val slotIds = (1..200).map(::slotIdAt).iterator()
        fun crypto() = KeyringCrypto(BackupCrypto(TestBackupArgon2KeyDeriver()), ::SecureRandom, slotIds::next)
        val taken = setOf(RecoveryKey.id(slotIdAt(1)), RecoveryKey.id(slotIdAt(2)))

        assertEquals(slotIdAt(3), crypto().freshSlotId { it !in taken })
        // None free: the hundredth is taken anyway.
        assertEquals(slotIdAt(103), crypto().freshSlotId { false })
    }

    private fun slotIdAt(n: Int) = "00000000-0000-4000-8000-%012x".format(n)

    @Test
    fun recovery_slot_is_a_v3_password_container() {
        val keyring = keyringCrypto.newKeyring(mk, RECOVERY_KEY, now = 0L)
        val wrapped = Base64.getDecoder().decode(keyring.slots.single().wrapped)

        assertEquals(
            BackupCrypto.CURRENT_BACKUP_CONTAINER_VERSION.toByte(),
            wrapped[BackupCrypto.MAGIC_BYTES.size],
        )
    }

    @Test
    fun unwrap_with_wrong_recovery_key_throws_wrong_recovery_key_exception() {
        val keyring = keyringCrypto.newKeyring(mk, RECOVERY_KEY, now = 0L)

        try {
            keyringCrypto.unwrapRecovery(keyring, "0000000000000000")
            fail("Expected a wrong recovery key to be rejected.")
        } catch (_: WrongRecoveryKeyException) {
            // Expected.
        }
    }

    @Test
    fun unwrap_of_corrupt_slot_is_not_a_wrong_key() {
        val keyring = keyringCrypto.newKeyring(mk, RECOVERY_KEY, now = 0L)
        val corrupt = keyring.copy(
            slots = keyring.slots.map { it.copy(wrapped = Base64.getEncoder().encodeToString(ByteArray(4))) },
        )

        try {
            keyringCrypto.unwrapRecovery(corrupt, RECOVERY_KEY)
            fail("Expected a corrupt recovery slot to be rejected.")
        } catch (error: WrongRecoveryKeyException) {
            fail("A corrupt slot must not read as a wrong key: $error")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }

    @Test
    fun mk_check_is_stable_and_differs_per_master_key() {
        val otherMk = ByteArray(32) { index -> (index + 1).toByte() }

        assertEquals(keyringCrypto.mkCheck(mk), keyringCrypto.mkCheck(mk.copyOf()))
        assertNotEquals(keyringCrypto.mkCheck(mk), keyringCrypto.mkCheck(otherMk))
        assertEquals(16, Base64.getDecoder().decode(keyringCrypto.mkCheck(mk)).size)
    }

    @Test
    fun json_round_trips() {
        val keyring = keyringCrypto.newKeyring(mk, RECOVERY_KEY, now = 42L)

        assertEquals(keyring, keyringCrypto.decode(keyringCrypto.encode(keyring)))
    }

    @Test
    fun unknown_slot_types_and_fields_are_ignored() {
        val keyring = keyringCrypto.newKeyring(mk, RECOVERY_KEY, now = 42L)
        val recoverySlot = keyring.slots.single()
        val json = """
            {
              "version": 1,
              "createdAt": 42,
              "mkCheck": "${keyring.mkCheck}",
              "recoveryKeyWrapped": "AAAA",
              "slots": [
                {
                  "type": "passkey",
                  "id": "p1",
                  "createdAt": 43,
                  "rpId": "example.com",
                  "credentialId": "Y3JlZA",
                  "prfSalt": "AAAA",
                  "nonce": "AAAA",
                  "wrapped": "AAAA"
                },
                {
                  "type": "recovery",
                  "id": "${recoverySlot.id}",
                  "createdAt": 42,
                  "wrapped": "${recoverySlot.wrapped}"
                }
              ]
            }
        """.trimIndent()

        val decoded = keyringCrypto.decode(json)

        // The passkey slot's nonce and wrapped can't unwrap MK: skipped, not fatal.
        assertEquals(listOf("recovery"), decoded.slots.map { it.type })
        assertArrayEquals(mk, keyringCrypto.unwrapRecovery(decoded, RECOVERY_KEY))
    }

    @Test
    fun a_future_slot_type_and_malformed_passkey_slots_still_open_with_the_recovery_key() {
        val keyring = keyringCrypto.newKeyring(mk, RECOVERY_KEY, now = 42L)
        val passkey = keyringCrypto.wrapPasskeySlot(mk, prfOutput, "example.com", "Y3JlZA", "c2FsdA==", now = 43L)
        val good = keyringCrypto.encode(keyring.copy(slots = keyring.slots + passkey))
        val passkeyJson = KeyringJson.parse(good).slots.last()
        listOf(
            // A slot type from a newer build, with none of this build's fields.
            """{"type":"futureKey","secret":{"kind":2}}""",
            // Passkey slots missing what every slot has, or with it in another shape.
            passkeyJson.replace("\"id\":\"${passkey.id}\",", ""),
            passkeyJson.replace("\"createdAt\":43,", ""),
            passkeyJson.replace("\"wrapped\":\"${passkey.wrapped}\"", "\"wrapped\":{\"v\":2}"),
            // One that parses but can't unwrap MK.
            passkeyJson.replace("\"nonce\":\"${passkey.nonce}\"", "\"nonce\":\"AAAA\""),
            // A credential id that isn't base64url: unlock decodes every id in its group.
            passkeyJson.replace("\"credentialId\":\"Y3JlZA\"", "\"credentialId\":\"Y3+/ZA\""),
        ).forEach { slot ->
            val json = good.dropLast(2) + ",$slot]}"

            val decoded = keyringCrypto.decode(json)
            keyringCrypto.requireIntact(decoded)

            assertEquals(slot, listOf("recovery", "passkey"), decoded.slots.map { it.type }.filter { it != "futureKey" })
            assertArrayEquals(mk, keyringCrypto.unwrapRecovery(decoded, RECOVERY_KEY))
            // Kept, as written, by the next write.
            assertEquals(slot, KeyringJson.parse(keyringCrypto.removeSlot(json, keyring.slots.single().id)).slots.last())
        }
    }

    @Test
    fun an_unreadable_recovery_slot_is_its_own_error_not_the_other_slots() {
        val keyring = keyringCrypto.newKeyring(mk, RECOVERY_KEY, now = 42L)
        val recovery = keyring.slots.single()
        listOf(
            keyring.copy(slots = listOf(recovery.copy(wrapped = "#" + recovery.wrapped.drop(1)))) to
                    "Keyring recovery slot is malformed.",
            keyring.copy(slots = listOf(recovery.copy(type = "futureKey"))) to "Keyring has no readable recovery slot.",
        ).forEach { (damaged, message) ->
            try {
                keyringCrypto.requireIntact(keyringCrypto.decode(keyringCrypto.encode(damaged)))
                fail("Expected $message")
            } catch (error: IllegalArgumentException) {
                assertEquals(message, error.message)
            }
        }
        // A recovery slot without an id is left out of the read model: no readable recovery slot.
        val noId = keyringCrypto.encode(keyring).replace("\"id\":\"${recovery.id}\",", "")
        try {
            keyringCrypto.requireIntact(keyringCrypto.decode(noId))
            fail("Expected a recovery slot without an id to be unreadable.")
        } catch (error: IllegalArgumentException) {
            assertEquals("Keyring has no readable recovery slot.", error.message)
        }
    }

    @Test
    fun a_newer_keyring_version_is_a_newer_backup_whatever_else_it_changed() {
        val valid = keyringCrypto.encode(keyringCrypto.newKeyring(mk, RECOVERY_KEY, now = 0L))

        val newer = valid.replace("\"version\":1", "\"version\":2")
        listOf(
            newer,
            """{"version":2,"slots":[]}""",
            // The version is read before the slots, so a bump that also changed them still says so.
            """{"version":2}""",
            """{"version":2,"slots":{}}""",
            newer.replace("\"type\":\"recovery\",", ""),
        ).forEach { json ->
            try {
                keyringCrypto.decode(json)
                fail("Expected a newer keyring version: $json")
            } catch (_: NewerBackupVersionException) {
                // Expected.
            }
        }
    }

    @Test
    fun keyring_without_recovery_slot_is_rejected_as_malformed() {
        val keyring = keyringCrypto.newKeyring(mk, RECOVERY_KEY, now = 0L)
        val noRecovery = keyring.copy(slots = keyring.slots.map { it.copy(type = "securityKey") })

        try {
            keyringCrypto.unwrapRecovery(noRecovery, RECOVERY_KEY)
            fail("Expected a keyring without a recovery slot to be rejected.")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }

    @Test
    fun decode_rejects_oversize_malformed_and_unknown_version_keyrings() {
        val valid = keyringCrypto.encode(keyringCrypto.newKeyring(mk, RECOVERY_KEY, now = 0L))
        val oversize = valid.dropLast(1) + " ".repeat(BackupCrypto.MAX_KEYRING_JSON_BYTES) + "}"
        val multiByteOversize = "é".repeat(BackupCrypto.MAX_KEYRING_JSON_BYTES / 2 + 1)

        listOf(
            oversize,
            multiByteOversize,
            "not json",
            "null",
            """{"version":1}""",
            """{"slots":[]}""",
            valid.replace("\"version\":1", "\"version\":0"),
            valid.replace("\"createdAt\":0,\"mkCheck\"", "\"createdAt\":\"x\",\"mkCheck\""),
        ).forEach { json ->
            try {
                keyringCrypto.decode(json)
                fail("Expected keyring to be rejected: ${json.take(40)}")
            } catch (_: IllegalArgumentException) {
                // Expected.
            }
        }
    }

    @Test
    fun recovery_key_wrapped_round_trips_under_the_master_key_only() {
        val keyring = keyringCrypto.newKeyring(mk, RECOVERY_KEY, now = 0L)

        assertEquals(RECOVERY_KEY, keyringCrypto.unwrapRecoveryKey(keyring, mk))
        assertNull(keyringCrypto.unwrapRecoveryKey(keyring.copy(recoveryKeyWrapped = null), mk))
        try {
            keyringCrypto.unwrapRecoveryKey(keyring, ByteArray(32) { 7 })
            fail("Expected another master key to fail the tag.")
        } catch (_: AEADBadTagException) {
            // Expected.
        }
    }

    @Test
    fun passkey_slot_unwraps_with_its_prf_output_only() {
        val slot = keyringCrypto.wrapPasskeySlot(mk, prfOutput, "featherline.asterismlabs.io", "Y3JlZA", "c2FsdA==", now = 5L)

        assertEquals("passkey", slot.type)
        assertEquals(5L, slot.createdAt)
        assertEquals("featherline.asterismlabs.io", slot.rpId)
        assertEquals("Y3JlZA", slot.credentialId)
        assertEquals("c2FsdA==", slot.prfSalt)
        assertEquals(12, Base64.getDecoder().decode(slot.nonce).size)
        assertArrayEquals(mk, keyringCrypto.unwrapPasskeySlot(slot, prfOutput))
        listOf(
            { keyringCrypto.unwrapPasskeySlot(slot, ByteArray(32) { 1 }) },
            // aad = slot id: a slot moved under another id fails too.
            { keyringCrypto.unwrapPasskeySlot(slot.copy(id = "other"), prfOutput) },
        ).forEach { unwrap ->
            try {
                unwrap()
                fail("Expected the GCM tag to fail.")
            } catch (_: AEADBadTagException) {
                // Expected.
            }
        }
    }

    @Test
    fun keyring_with_a_passkey_slot_round_trips_and_still_opens_with_the_recovery_key() {
        val keyring = keyringCrypto.newKeyring(mk, RECOVERY_KEY, now = 0L)
        val slot = keyringCrypto.wrapPasskeySlot(mk, prfOutput, "featherline.asterismlabs.io", "Y3JlZA", "c2FsdA==", now = 5L)
        val withPasskey = keyring.copy(slots = keyring.slots + slot)

        val decoded = keyringCrypto.decode(keyringCrypto.encode(withPasskey))

        assertEquals(withPasskey, decoded)
        assertArrayEquals(mk, keyringCrypto.unwrapRecovery(decoded, RECOVERY_KEY))
        assertArrayEquals(mk, keyringCrypto.unwrapPasskeySlot(decoded.slots.last(), prfOutput))
    }

    @Test
    fun security_key_slot_unwraps_with_its_hmac_output_only() {
        val slot = keyringCrypto.wrapSecurityKeySlot(mk, hmacOutput, "featherline-backup", "a2V5", "c2FsdA==", now = 6L)

        assertEquals(KeyringCrypto.SLOT_TYPE_SECURITY_KEY, slot.type)
        assertEquals(6L, slot.createdAt)
        assertEquals("featherline-backup", slot.rpId)
        assertEquals("a2V5", slot.credentialId)
        assertEquals("c2FsdA==", slot.hmacSalt)
        assertNull(slot.prfSalt)
        assertEquals(12, Base64.getDecoder().decode(slot.nonce).size)
        assertArrayEquals(mk, keyringCrypto.unwrapSecurityKeySlot(slot, hmacOutput))
        listOf(
            { keyringCrypto.unwrapSecurityKeySlot(slot, ByteArray(32) { 1 }) },
            { keyringCrypto.unwrapSecurityKeySlot(slot.copy(id = "other"), hmacOutput) },
        ).forEach { unwrap ->
            try {
                unwrap()
                fail("Expected the GCM tag to fail.")
            } catch (_: AEADBadTagException) {
                // Expected.
            }
        }
        // A passkey slot is not a security-key slot, and vice versa.
        try {
            keyringCrypto.unwrapPasskeySlot(slot, hmacOutput)
            fail("Expected a type check.")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }

    @Test
    fun slot_type_constants_match_the_keyring_format() {
        assertEquals("passkey", KeyringCrypto.SLOT_TYPE_PASSKEY)
        assertEquals("securityKey", KeyringCrypto.SLOT_TYPE_SECURITY_KEY)
    }

    @Test
    fun hmac_salt_survives_a_round_trip_and_a_slot_rewrite() {
        val keyring = keyringCrypto.newKeyring(mk, RECOVERY_KEY, now = 0L)
        val securityKey = keyringCrypto.wrapSecurityKeySlot(mk, hmacOutput, "featherline-backup", "a2V5", "c2FsdA==", now = 6L)
        val stored = keyringCrypto.encode(keyring.copy(slots = keyring.slots + securityKey))
        // What 1.6's Add passkey does: decode, append, encode.
        val passkey = keyringCrypto.wrapPasskeySlot(mk, prfOutput, "featherline.asterismlabs.io", "Y3JlZA", "c2FsdA==", now = 7L)
        val decoded = keyringCrypto.decode(stored)
        val rewritten = keyringCrypto.decode(keyringCrypto.encode(decoded.copy(slots = decoded.slots + passkey)))

        val kept = rewritten.slots.single { it.type == KeyringCrypto.SLOT_TYPE_SECURITY_KEY }
        assertEquals(securityKey, kept)
        assertEquals("c2FsdA==", kept.hmacSalt)
        assertArrayEquals(mk, keyringCrypto.unwrapSecurityKeySlot(kept, hmacOutput))
        assertArrayEquals(mk, keyringCrypto.unwrapRecovery(rewritten, RECOVERY_KEY))
    }

    @Test
    fun slot_aaguid_is_sealed_in_meta_and_opens_with_its_master_key_only() {
        val passkey = keyringCrypto.wrapPasskeySlot(mk, prfOutput, "example.com", "Y3JlZA", "c2FsdA==", now = 7L, aaguid = GPM)
        val keyring = keyringCrypto.newKeyring(mk, RECOVERY_KEY, now = 0L)
        val json = keyringCrypto.encode(keyring.copy(slots = keyring.slots + passkey))

        // The keyring travels readable in every backup file: no AAGUID, no name.
        assertFalse(json.contains(GPM) || json.contains("aaguid") || json.contains("Google"))
        val decoded = keyringCrypto.decode(json).slots.single { it.type == KeyringCrypto.SLOT_TYPE_PASSKEY }
        assertNull(decoded.aaguid)
        assertEquals(GPM, keyringCrypto.slotAaguid(decoded, mk))
        assertEquals(GPM, keyringCrypto.withOpenedMeta(listOf(decoded), mk).single().aaguid)
        // Another MK, or the meta moved to another slot, opens nothing.
        assertNull(keyringCrypto.slotAaguid(decoded, ByteArray(32) { 1 }))
        assertNull(keyringCrypto.slotAaguid(decoded.copy(id = "other"), mk))
        assertNull(keyringCrypto.slotAaguid(decoded.copy(meta = "AAAA"), mk))
    }

    @Test
    fun unknown_and_all_zero_aaguids_write_no_meta_and_a_keyring_without_meta_parses() {
        val zero = keyringCrypto.wrapSecurityKeySlot(
            mk, hmacOutput, "featherline-backup", "a2V5", "c2FsdA==", now = 6L, aaguid = "00000000-0000-0000-0000-000000000000",
        )
        val none = keyringCrypto.wrapSecurityKeySlot(mk, hmacOutput, "featherline-backup", "a2V5", "c2FsdA==", now = 6L)
        assertNull(zero.meta)
        assertNull(none.meta)
        val keyring = keyringCrypto.newKeyring(mk, RECOVERY_KEY, now = 0L)
        // A keyring from before meta: the slot simply has no name.
        val decoded = keyringCrypto.decode(keyringCrypto.encode(keyring.copy(slots = keyring.slots + none)))
        assertNull(keyringCrypto.withOpenedMeta(decoded.slots, mk).last().aaguid)
        assertArrayEquals(mk, keyringCrypto.unwrapSecurityKeySlot(decoded.slots.last(), hmacOutput))
    }

    @Test
    fun meta_survives_a_slot_rewrite_and_a_rewrap_reseals_it_under_the_new_master_key() {
        val keyring = keyringCrypto.newKeyring(mk, RECOVERY_KEY, now = 0L)
        val old = keyringCrypto.wrapPasskeySlot(mk, prfOutput, "example.com", "Y3JlZA", "c2FsdA==", now = 7L, aaguid = SAMSUNG)
        val stored = keyringCrypto.decode(keyringCrypto.encode(keyring.copy(slots = keyring.slots + old)))
            .slots.single { it.type == KeyringCrypto.SLOT_TYPE_PASSKEY }
        assertEquals(old.meta, stored.meta)

        // What PasskeySlots.rewrap does: the old MK opens the meta, the new MK seals it.
        val newMk = ByteArray(32) { 4 }
        val rewrapped = keyringCrypto.wrapPasskeySlot(
            newMk, prfOutput, "example.com", "Y3JlZA", "c2FsdA==", now = 8L, aaguid = keyringCrypto.slotAaguid(stored, mk),
        )
        assertEquals(SAMSUNG, keyringCrypto.slotAaguid(rewrapped, newMk))
        assertEquals("Samsung Pass", AuthenticatorNames.of(rewrapped.aaguid))
    }

    @Test
    fun a_security_keys_name_is_sealed_in_meta_and_an_old_meta_reads_without_one() {
        val named = keyringCrypto.wrapSecurityKeySlot(
            mk, hmacOutput, "featherline-backup", "a2V5", "c2FsdA==", now = 6L, aaguid = GPM, name = "Desk key",
        )
        val keyring = keyringCrypto.newKeyring(mk, RECOVERY_KEY, now = 0L)
        val json = keyringCrypto.encode(keyring.copy(slots = keyring.slots + named))

        assertFalse(json.contains("Desk key") || json.contains("name"))
        val opened = keyringCrypto.withOpenedMeta(keyringCrypto.decode(json).slots, mk).last()
        assertEquals(GPM, opened.aaguid)
        assertEquals("Desk key", opened.name)

        // A meta from before names: its AAGUID, no name.
        val old = keyringCrypto.wrapSecurityKeySlot(mk, hmacOutput, "featherline-backup", "a2V5", "c2FsdA==", now = 6L, aaguid = GPM)
        assertEquals(KeyringSlotMeta(aaguid = GPM), keyringCrypto.slotMeta(old, mk))
    }

    @Test
    fun rename_rewrites_that_slots_meta_only() {
        val keyring = keyringCrypto.newKeyring(mk, RECOVERY_KEY, now = 0L)
        val first = keyringCrypto.wrapSecurityKeySlot(mk, hmacOutput, "featherline-backup", "a2V5", "c2FsdA==", now = 6L, aaguid = GPM)
        val second = keyringCrypto.wrapSecurityKeySlot(mk, hmacOutput, "featherline-backup", "a2V5", "c2FsdA==", now = 7L)
        val json = keyringCrypto.encode(keyring.copy(slots = keyring.slots + first + second))

        val renamed = keyringCrypto.renameSlot(json, first.id, mk, "Desk key")
        val slots = keyringCrypto.decode(renamed).slots
        assertEquals(keyring.slots.single(), slots[0])
        assertEquals(second, slots[2])
        assertEquals(first.copy(meta = null, aaguid = null), slots[1].copy(meta = null))
        assertEquals(KeyringSlotMeta(GPM, "Desk key"), keyringCrypto.slotMeta(slots[1], mk))
        assertArrayEquals(mk, keyringCrypto.unwrapSecurityKeySlot(slots[1], hmacOutput))

        // A slot without meta gets one; null takes the name out again.
        val both = keyringCrypto.renameSlot(renamed, second.id, mk, "Spare")
        assertEquals("Spare", keyringCrypto.slotMeta(keyringCrypto.decode(both).slots[2], mk)?.name)
        val cleared = keyringCrypto.renameSlot(both, first.id, mk, null)
        assertEquals(KeyringSlotMeta(GPM), keyringCrypto.slotMeta(keyringCrypto.decode(cleared).slots[1], mk))
    }

    private val prfOutput = ByteArray(32) { index -> (index * 3).toByte() }
    private val hmacOutput = ByteArray(32) { index -> (index * 7).toByte() }

    private companion object {
        private const val RECOVERY_KEY = "K7QM3XRT9F2BHW4D"
        private const val GPM = "ea9b8d66-4d01-1d21-3ce4-b6b48cb575d4"
        private const val SAMSUNG = "53414d53-554e-4700-0000-000000000000"
    }
}
