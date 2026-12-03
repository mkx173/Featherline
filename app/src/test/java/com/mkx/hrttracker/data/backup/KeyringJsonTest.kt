package com.mkx.hrttracker.data.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class KeyringJsonTest {
    private val keyringCrypto = KeyringCrypto(BackupCrypto(TestBackupArgon2KeyDeriver()))
    private val mk = ByteArray(32) { index -> index.toByte() }
    private val prfOutput = ByteArray(32) { index -> (index * 3).toByte() }
    private val hmacOutput = ByteArray(32) { index -> (index * 7).toByte() }

    // A keyring from a newer build: a member, a field on a known slot and a slot
    // type this build doesn't model, with number forms a model would rewrite.
    private val newer: String by lazy {
        val keyring = keyringCrypto.newKeyring(mk, RECOVERY_KEY, now = 1_760_140_000_000L)
        val passkey = keyringCrypto.wrapPasskeySlot(mk, prfOutput, "example.com", "Y3JlZA", "c2FsdA==", now = 2L)
        keyringCrypto.encode(keyring.copy(slots = keyring.slots + passkey))
            .replace("\"slots\":[", "\"sync\":{\"epoch\":1.50,\"peers\":[-0,1e3,12345678901234567890]},\"slots\":[")
            .replace("\"type\":\"passkey\",", "\"type\":\"passkey\",\"transports\":[\"hybrid\"],\"weight\":2.0,")
            .dropLast(2) + ",{\"type\":\"futureKey\",\"id\":\"f1\",\"createdAt\":5,\"wrapped\":\"\",\"payload\":{\"a\":\"\\u00e9\"}}]}"
    }

    @Test
    fun re_encoding_with_no_edit_gives_the_same_json() {
        val parsed = KeyringJson.parse(newer)

        assertEquals(newer, parsed.withSlots(parsed.slots))
    }

    @Test
    fun whitespace_inside_a_member_or_slot_is_kept_between_them_it_is_not() {
        val pretty = """
            {
              "version": 1,
              "sync": { "epoch": 1.50 },
              "slots": [ { "type": "futureKey", "id": "f1" } ]
            }
        """.trimIndent()
        val parsed = KeyringJson.parse(pretty)

        assertEquals(
            """{"version":1,"sync":{ "epoch": 1.50 },"slots":[{ "type": "futureKey", "id": "f1" }]}""",
            parsed.withSlots(parsed.slots),
        )
    }

    @Test
    fun add_slot_appends_it_and_keeps_every_other_byte() {
        val securityKey = keyringCrypto.wrapSecurityKeySlot(mk, hmacOutput, "example.com", "a2V5", "c2FsdA==", now = 3L)

        val added = keyringCrypto.addSlot(newer, securityKey)

        val slotJson = KeyringJson.parse(added).slots.last()
        assertEquals(newer.dropLast(2) + "," + slotJson + "]}", added)
        assertEquals(securityKey, keyringCrypto.decode(added).slots.last())
        assertArrayEquals(mk, keyringCrypto.unwrapSecurityKeySlot(keyringCrypto.decode(added).slots.last(), hmacOutput))
    }

    @Test
    fun remove_slot_drops_only_that_slot() {
        val passkeyJson = KeyringJson.parse(newer).slots[1]
        val passkeyId = checkNotNull(KeyringJson.stringField(passkeyJson, "id"))

        val removed = keyringCrypto.removeSlot(newer, passkeyId)

        assertEquals(newer.replace(",$passkeyJson", ""), removed)
        // A slot the read model can't hold can still be removed by its id.
        assertEquals(newer.replace(",{\"type\":\"futureKey\",\"id\":\"f1\",\"createdAt\":5,\"wrapped\":\"\",\"payload\":{\"a\":\"\\u00e9\"}}", ""), keyringCrypto.removeSlot(newer, "f1"))
        // An id that isn't there changes nothing.
        assertEquals(newer, keyringCrypto.removeSlot(newer, "missing"))
    }

    @Test
    fun relink_after_replace_keeps_the_new_keyrings_unknown_parts() {
        // Keep (E2) appends the old passkey rewrapped under the new MK: an add.
        val newMk = ByteArray(32) { 9 }
        val rewrapped = keyringCrypto.wrapPasskeySlot(newMk, prfOutput, "example.com", "Y3JlZA", "c2FsdA==", now = 4L)
        val removed = keyringCrypto.removeSlot(newer, KeyringJson.stringField(KeyringJson.parse(newer).slots[1], "id")!!)

        val relinked = keyringCrypto.addSlot(removed, rewrapped)

        assertEquals(removed.dropLast(2) + "," + KeyringJson.parse(relinked).slots.last() + "]}", relinked)
    }

    @Test
    fun parse_rejects_what_is_not_a_keyring() {
        listOf(
            "not json",
            "null",
            "[]",
            """{"version":1}""",
            """{"version":1,"slots":{}}""",
            """{"version":1,"slots":[{"id":"x"}]}""",
            """{"version":1,"slots":[{"type":1}]}""",
            """{"version":1,"slots":["recovery"]}""",
            """{"version":1,"slots":[]} trailing""",
        ).forEach { json ->
            try {
                KeyringJson.parse(json)
                fail("Expected a rejection: $json")
            } catch (_: IllegalArgumentException) {
                // Expected.
            }
        }
    }

    private companion object {
        private const val RECOVERY_KEY = "K7QM3XRT9F2BHW4D"
    }
}
