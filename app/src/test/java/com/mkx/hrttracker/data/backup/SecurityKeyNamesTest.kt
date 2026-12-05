package com.mkx.hrttracker.data.backup

import org.junit.Assert.assertEquals
import org.junit.Test

class SecurityKeyNamesTest {
    @Test
    fun a_name_no_other_key_has_stays() {
        assertEquals("YubiKey 5 NFC", uniqueSecurityKeyName("YubiKey 5 NFC", listOf("Titan")))
        assertEquals("YubiKey 5 NFC", uniqueSecurityKeyName("YubiKey 5 NFC", emptyList()))
    }

    @Test
    fun a_taken_name_ignoring_case_gets_the_first_free_number() {
        assertEquals("YubiKey 5 NFC-2", uniqueSecurityKeyName("YubiKey 5 NFC", listOf("yubikey 5 nfc")))
        assertEquals(
            "YubiKey 5 NFC-4",
            uniqueSecurityKeyName("YubiKey 5 NFC", listOf("YubiKey 5 NFC", "YubiKey 5 NFC-2", "YUBIKEY 5 NFC-3")),
        )
        // A gap is filled.
        assertEquals("Key-2", uniqueSecurityKeyName("Key", listOf("Key", "Key-3")))
    }
}
