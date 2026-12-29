package com.mkx.hrttracker.shared.crypto

import com.mkx.hrttracker.shared.GeneralSecurityException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class AesTest {
    // Test case 16 of the GCM specification (McGrew and Viega).
    private val key = "feffe9928665731c6d6a8f9467308308feffe9928665731c6d6a8f9467308308".hexToByteArray()
    private val nonce = "cafebabefacedbaddecaf888".hexToByteArray()
    private val aad = "feedfacedeadbeeffeedfacedeadbeefabaddad2".hexToByteArray()
    private val plaintext = (
        "d9313225f88406e5a55909c5aff5269a86a7a9531534f7da2e4c303d8a318a72" +
            "1c3c0c95956809532fcf0e2449a6b525b16aedf5aa0de657ba637b39"
        ).hexToByteArray()
    private val ciphertext = (
        "522dc1f099567d07f47f37a32a84427d643a8cdcbfe5c0c97598a2bd2555d1aa" +
            "8cb08e48590dbb3da7b08b1056828838c5f61e6393ba7a0abcc9f662"
        ).hexToByteArray()
    private val tag = "76fc6ece0f4e1768cddf8853bb2d551b".hexToByteArray()

    @Test
    fun gcmMatchesThePublishedVector() {
        assertContentEquals(ciphertext + tag, aesGcmEncrypt(key, nonce, aad, plaintext))
        assertContentEquals(plaintext, aesGcmDecrypt(key, nonce, aad, ciphertext + tag))
    }

    @Test
    fun gcmRefusesAnyChange() {
        val sealed = ciphertext + tag
        fun flipped(bytes: ByteArray, index: Int) = bytes.copyOf().also { it[index] = (it[index].toInt() xor 1).toByte() }
        assertFailsWith<GeneralSecurityException> { aesGcmDecrypt(flipped(key, 0), nonce, aad, sealed) }
        assertFailsWith<GeneralSecurityException> { aesGcmDecrypt(key, flipped(nonce, 0), aad, sealed) }
        assertFailsWith<GeneralSecurityException> { aesGcmDecrypt(key, nonce, flipped(aad, 0), sealed) }
        assertFailsWith<GeneralSecurityException> { aesGcmDecrypt(key, nonce, aad, flipped(sealed, 0)) }
        assertFailsWith<GeneralSecurityException> { aesGcmDecrypt(key, nonce, aad, flipped(sealed, sealed.lastIndex)) }
        assertFailsWith<GeneralSecurityException> { aesGcmDecrypt(key, nonce, aad, ByteArray(0)) }
        assertFailsWith<GeneralSecurityException> { aesGcmDecrypt(key, nonce, aad, tag.copyOf(15)) }
    }

    // GCM's payload is CTR from a counter of 2.
    @Test
    fun ctrOpensTheStartOfAGcmPayload() {
        val counter = nonce + byteArrayOf(0, 0, 0, 2)
        assertContentEquals(plaintext, aesCtr(key, counter, ciphertext))
        assertContentEquals(plaintext.copyOf(5), aesCtr(key, counter, ciphertext.copyOf(5)))
        assertEquals(0, aesCtr(key, counter, ByteArray(0)).size)
    }
}
