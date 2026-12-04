package com.mkx.hrttracker.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AuthenticatorNamesTest {
    @Test
    fun names_password_managers_and_security_keys_by_aaguid() {
        assertEquals("Google Password Manager", AuthenticatorNames.of("ea9b8d66-4d01-1d21-3ce4-b6b48cb575d4"))
        assertEquals("Samsung Pass", AuthenticatorNames.of("53414d53-554e-4700-0000-000000000000"))
        assertEquals("YubiKey 5 Series with NFC", AuthenticatorNames.of("2FC0579F-8113-47EA-B116-BB5A8DB9202A"))
        assertEquals("Feitian BioPass FIDO Pro", AuthenticatorNames.of("4c0cf95d-2f40-43b5-ba42-4c83a11c04ba"))
        assertEquals("Nitrokey 3", AuthenticatorNames.of("2cd2f727-f6ca-44da-8f48-5c2e5da000a2"))
        assertEquals("Google Titan Security Key v2", AuthenticatorNames.of("42b4fb4a-2866-43b2-9bf7-6c6669c2e5d3"))
        assertEquals("Feitian ePass FIDO NFC Plus", AuthenticatorNames.of("78ba3993-d784-4f44-8d6e-cc0a8ad5230e"))
        assertEquals("Thetis BLE", AuthenticatorNames.of("0d9b2e56-566b-c393-2940-f821b7f15d6d"))
        assertEquals("Ledger Nano X", AuthenticatorNames.of("fcb1bcb4-f370-078c-6993-bc24d0ae3fbe"))
        assertNull(AuthenticatorNames.of("00000000-0000-0000-0000-000000000000"))
        assertNull(AuthenticatorNames.of("12345678-1234-1234-1234-123456789abc"))
        assertNull(AuthenticatorNames.of(null))
    }

    @Test
    fun formats_aaguid_bytes_and_drops_all_zeros() {
        val bytes = ByteArray(16) { (0x10 + it).toByte() }
        assertEquals("10111213-1415-1617-1819-1a1b1c1d1e1f", AuthenticatorNames.format(bytes))
        assertNull(AuthenticatorNames.format(ByteArray(16)))
        assertNull(AuthenticatorNames.format(ByteArray(15) { 1 }))
        assertNull(AuthenticatorNames.format(null))
    }
}
