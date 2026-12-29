package com.mkx.hrttracker.shared.crypto

import com.mkx.hrttracker.shared.GeneralSecurityException

/** AES-GCM with a 128-bit tag, which ends the result. */
expect fun aesGcmEncrypt(key: ByteArray, nonce: ByteArray, aad: ByteArray, plaintext: ByteArray): ByteArray

/** Opens [aesGcmEncrypt]'s result; throws [GeneralSecurityException] where the tag doesn't match. */
expect fun aesGcmDecrypt(key: ByteArray, nonce: ByteArray, aad: ByteArray, ciphertext: ByteArray): ByteArray

/** AES-CTR from the 16-byte big-endian [counter], either way. Checks nothing. */
expect fun aesCtr(key: ByteArray, counter: ByteArray, input: ByteArray): ByteArray

expect fun secureRandomBytes(size: Int): ByteArray
