package com.mkx.hrttracker.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom

class RecoveryKeyTest {
    @Test
    fun generated_keys_are_16_canonical_symbols_that_parse_to_themselves() {
        val secureRandom = SecureRandom()
        repeat(500) {
            val key = RecoveryKey.generate(secureRandom)
            assertEquals(16, key.length)
            assertTrue(key, key.all { it in "0123456789ABCDEFGHJKMNPQRSTVWXYZ" })
            assertEquals(key, RecoveryKey.parse(key))
            assertEquals(key, RecoveryKey.parse(RecoveryKey.format(key)))
        }
    }

    @Test
    fun generate_encodes_bytes_as_crockford_base32() {
        val allOnes = object : SecureRandom() {
            override fun nextBytes(bytes: ByteArray) = bytes.fill(0xFF.toByte())
        }
        val allZeros = object : SecureRandom() {
            override fun nextBytes(bytes: ByteArray) = bytes.fill(0)
        }

        assertEquals("ZZZZZZZZZZZZZZZZ", RecoveryKey.generate(allOnes))
        assertEquals("0000000000000000", RecoveryKey.generate(allZeros))
    }

    @Test
    fun id_is_a_word_and_three_hex_digits_of_the_slot_ids_hash() {
        // recovery-key-id-vectors.json freezes the values; this only reads the shape.
        assertEquals("Ball-2ca", RecoveryKey.id("00000000-0000-4000-8000-000000000001"))
        assertTrue(RecoveryKey.id("").matches(Regex("[A-Z][a-z]*-[0-9a-f]{3}")))
        // Case is not folded: another slot id, another ID.
        assertNotEquals(
            RecoveryKey.id("3f9a1c2b-7d4e-4a10-9c55-0123456789ab"),
            RecoveryKey.id("3F9A1C2B-7D4E-4A10-9C55-0123456789AB"),
        )
    }

    @Test
    fun passkey_id_is_six_hex_digits_of_the_slot_ids_hash() {
        // recovery-key-id-vectors.json freezes the values; this only reads the shape.
        assertEquals("11e594", RecoveryKey.passkeyId("00000000-0000-4000-8000-000000000001"))
        assertTrue(RecoveryKey.passkeyId("").matches(Regex("[0-9a-f]{6}")))
    }

    @Test
    fun entry_name_is_the_app_name_with_the_key_id() {
        assertEquals("Featherline (Maple-7ad)", RecoveryKey.entryName("Featherline", "Maple-7ad"))
        assertEquals("Featherline", RecoveryKey.entryName("Featherline", null))
    }

    @Test
    fun format_groups_symbols_in_fours() {
        assertEquals("K7QM-3XRT-9F2B-HW4D", RecoveryKey.format("K7QM3XRT9F2BHW4D"))
    }

    @Test
    fun parse_ignores_case_spaces_and_dashes() {
        assertEquals("K7QM3XRT9F2BHW4D", RecoveryKey.parse("k7qm-3xrt-9f2b-hw4d"))
        assertEquals("K7QM3XRT9F2BHW4D", RecoveryKey.parse("  K7QM 3XRT\t9F2B\nHW4D "))
        assertEquals("K7QM3XRT9F2BHW4D", RecoveryKey.parse("K7QM--3XRT-9F2B-HW4D-"))
    }

    @Test
    fun parse_reads_o_as_zero_and_i_or_l_as_one() {
        assertEquals("0011000000000000", RecoveryKey.parse("oOiL-0000-0000-0000"))
        assertEquals("1111000000000000", RecoveryKey.parse("IiLl-OOOO-oooo-0000"))
    }

    @Test
    fun parse_rejects_u_wrong_lengths_and_other_characters() {
        assertNull(RecoveryKey.parse("U7QM-3XRT-9F2B-HW4D"))
        assertNull(RecoveryKey.parse("u7qm-3xrt-9f2b-hw4d"))
        assertNull(RecoveryKey.parse("K7QM-3XRT-9F2B-HW4"))
        assertNull(RecoveryKey.parse("K7QM-3XRT-9F2B-HW4DX"))
        assertNull(RecoveryKey.parse("K7QM_3XRT-9F2B-HW4D"))
        assertNull(RecoveryKey.parse("K7QM-3XRT-9F2B-HW4!"))
        assertNull(RecoveryKey.parse("ı7QM-3XRT-9F2B-HW4D"))
        assertNull(RecoveryKey.parse(""))
    }

    @Test
    fun is_full_counts_symbols_valid_or_not() {
        assertTrue(RecoveryKey.isFull("U7QM-3XRT-9F2B-HW4D"))
        assertTrue(RecoveryKey.isFull("K7QM-3XRT-9F2B-HW4!"))
        assertTrue(!RecoveryKey.isFull("K7QM-3XRT-9F2B-HW4"))
        assertTrue(!RecoveryKey.isFull(""))
    }

    @Test
    fun parse_folds_full_width_symbols_and_skips_unicode_dashes_and_format_characters() {
        // Full-width letters and digits from a CJK keyboard.
        assertEquals("K7QM3XRT9F2BHW4D", RecoveryKey.parse("\uFF2B\uFF17\uFF31\uFF2D-3XRT-9F2B-HW4D"))
        assertEquals("K7QM3XRT9F2BHW4D", RecoveryKey.parse("ｋ７ｑｍ－３ｘｒｔ－９ｆ２ｂ－ｈｗ４ｄ"))
        // En dash, em dash, hyphen, non-breaking hyphen and the minus sign.
        assertEquals("K7QM3XRT9F2BHW4D", RecoveryKey.parse("K7QM\u20133XRT\u20149F2B\u2010HW4D\u2011\u2212"))
        // Zero-width space, zero-width joiner, BOM and a no-break space.
        assertEquals("K7QM3XRT9F2BHW4D", RecoveryKey.parse("\uFEFFK7QM\u200B3XRT\u200D9F2B\u00A0HW4D"))
    }

    @Test
    fun parse_still_rejects_u_and_wrong_lengths_after_folding() {
        assertNull(RecoveryKey.parse("\uFF35" + "7QM-3XRT-9F2B-HW4D"))
        assertNull(RecoveryKey.parse("K7QM\u20133XRT\u20149F2B\u2010HW4"))
        assertNull(RecoveryKey.parse("K7QM\u200B3XRT\u200B9F2B\u200BHW4DX"))
    }

    @Test
    fun symbols_keeps_invalid_characters_for_parse_to_reject() {
        assertEquals("K7QMU", RecoveryKey.symbols("k7qm-u"))
        assertEquals("K7QM!", RecoveryKey.symbols("k7qm !"))
    }

    @Test
    fun field_symbols_reads_only_the_start_of_a_long_paste_and_keeps_16() {
        assertEquals("K7QM3XRT9F2BHW4D", RecoveryKey.fieldSymbols(" k7qm-3xrt-9f2b-hw4d\n"))
        assertEquals("K7QM3XRT9F2BHW4D", RecoveryKey.fieldSymbols("k7qm-3xrt-9f2b-hw4d-x"))
        assertEquals(16, RecoveryKey.fieldSymbols("A".repeat(1_000_000)).length)
    }

    @Test
    fun field_input_in_a_full_key_replaces_the_symbols_after_what_went_in() {
        // Z typed after D replaces E; nothing drops off the end.
        assertEquals("ABCDZFGHJKMNPQRS" to 5, RecoveryKey.fieldInput("ABCDzEFGHJKMNPQRS", 5))
        // Typed at the end: nothing goes in, the cursor stays at 16.
        assertEquals("ABCDEFGHJKMNPQRS" to 16, RecoveryKey.fieldInput("ABCDEFGHJKMNPQRSZ", 17))
        // A field that isn't full inserts, folded.
        assertEquals("ABZCD" to 3, RecoveryKey.fieldInput("ABzCD", 3))
        assertEquals(IntRange(4, 3), RecoveryKey.fieldOverflow(16, 4))
    }

    @Test
    fun field_input_cuts_what_went_in_when_too_few_symbols_follow() {
        // "xy-z" pasted after Q: R and S are replaced and the Z is cut.
        assertEquals("ABCDEFGHJKMNPQXY" to 16, RecoveryKey.fieldInput("ABCDEFGHJKMNPQxy-zRS", 18))
        assertEquals(16..18, RecoveryKey.fieldOverflow(19, 17))
        // Enough follow: they are replaced, the cursor after what went in.
        assertEquals("ABCDXYZHJKMNPQRS" to 7, RecoveryKey.fieldInput("ABCDxyzEFGHJKMNPQRS", 7))
    }
}
