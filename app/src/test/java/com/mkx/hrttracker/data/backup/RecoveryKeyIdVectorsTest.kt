package com.mkx.hrttracker.data.backup

import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import org.junit.Assert.assertEquals
import org.junit.Test
import java.security.MessageDigest

/**
 * Checks [RecoveryKey.id], its word list and [RecoveryKey.passkeyId] against the frozen
 * `src/test/resources/backup/recovery-key-id-vectors.json`, which the iOS app
 * reads too. Never regenerate the file to make this pass.
 */
class RecoveryKeyIdVectorsTest {
    private val vectors: Map<String, Any?> = run {
        val json = checkNotNull(javaClass.getResourceAsStream("/backup/recovery-key-id-vectors.json")).use {
            it.readBytes().toString(Charsets.UTF_8)
        }
        val type = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
        checkNotNull(Moshi.Builder().build().adapter<Map<String, Any?>>(type).fromJson(json))
    }

    @Test
    fun the_word_list_is_bip39_english_unchanged() {
        val bytes = checkNotNull(RecoveryKey::class.java.getResourceAsStream("/com/mkx/hrttracker/data/backup/bip39-english.txt")).use { it.readBytes() }
        val sha256 = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val words = bytes.toString(Charsets.UTF_8).removeSuffix("\n").split("\n")

        assertEquals(vectors["wordListSha256"], sha256)
        assertEquals(2048, words.size)
        assertEquals(words.sorted().distinct(), words)
        assertEquals(emptyList<String>(), words.filterNot { it.matches(Regex("[a-z]+")) })
    }

    @Test
    fun each_slot_id_gives_its_frozen_id() {
        @Suppress("UNCHECKED_CAST")
        val ids = vectors["ids"] as List<Map<String, String>>

        for (case in ids) assertEquals(case["slotId"], case["id"], RecoveryKey.id(checkNotNull(case["slotId"])))
    }

    @Test
    fun each_slot_id_gives_its_frozen_passkey_id() {
        @Suppress("UNCHECKED_CAST")
        val ids = vectors["passkeyIds"] as List<Map<String, String>>

        for (case in ids) assertEquals(case["slotId"], case["id"], RecoveryKey.passkeyId(checkNotNull(case["slotId"])))
    }
}
