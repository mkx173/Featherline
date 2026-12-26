package com.mkx.hrttracker.shared.crypto

import kotlin.test.Test
import kotlin.test.assertEquals

class Sha256Test {
    @Test
    fun sha256MatchesNistFips180Vectors() {
        // Empty string
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            sha256(ByteArray(0)).toHexString(),
        )
        // "abc"
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            sha256("abc".encodeToByteArray()).toHexString(),
        )
        // Two-block 448-bit message from NIST CAVP / FIPS 180-4
        assertEquals(
            "248d6a61d20638b8e5c026930c3e6039a33ce45964ff2167f6ecedd419db06c1",
            sha256("abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq".encodeToByteArray()).toHexString(),
        )
    }

    @Test
    fun hmacSha256MatchesRfc4231Vectors() {
        // Test Case 1: Key = 20 bytes of 0x0b, Data = "Hi There"
        assertEquals(
            "b0344c61d8db38535ca8afceaf0bf12b881dc200c9833da726e9376c2e32cff7",
            hmacSha256(
                key = ByteArray(20) { 0x0b },
                message = "Hi There".encodeToByteArray(),
            ).toHexString(),
        )
        // Test Case 2: Key = "Jefe", Data = "what do ya want for nothing?"
        assertEquals(
            "5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843",
            hmacSha256(
                key = "Jefe".encodeToByteArray(),
                message = "what do ya want for nothing?".encodeToByteArray(),
            ).toHexString(),
        )
        // Test Case 3: Key = 20 bytes of 0xaa, Data = 50 bytes of 0xdd
        assertEquals(
            "773ea91e36800e46854db8ebd09181a72959098b3ef8c122d9635514ced565fe",
            hmacSha256(
                key = ByteArray(20) { 0xaa.toByte() },
                message = ByteArray(50) { 0xdd.toByte() },
            ).toHexString(),
        )
        // Test Case 6: Key > block size (131 bytes of 0xaa)
        assertEquals(
            "60e431591ee0b67f0d8a26aacbf5b77f8e0bc6213728c5140546040f0ee37f54",
            hmacSha256(
                key = ByteArray(131) { 0xaa.toByte() },
                message = "Test Using Larger Than Block-Size Key - Hash Key First".encodeToByteArray(),
            ).toHexString(),
        )
        // Empty key and empty message (equivalent to 64 zero-byte key)
        assertEquals(
            "b613679a0814d9ec772f95d778c35fc5ff1697c493715653c6c712144292c5ad",
            hmacSha256(
                key = ByteArray(0),
                message = ByteArray(0),
            ).toHexString(),
        )
    }
}
