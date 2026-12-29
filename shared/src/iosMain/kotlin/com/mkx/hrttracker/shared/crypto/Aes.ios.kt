package com.mkx.hrttracker.shared.crypto

import com.mkx.hrttracker.shared.GeneralSecurityException
import com.mkx.hrttracker.shared.pinned
import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.DelicateCryptographyApi
import dev.whyoleg.cryptography.algorithms.AES
import dev.whyoleg.cryptography.operations.IvAuthenticatedCipher
import dev.whyoleg.cryptography.providers.cryptokit.CryptoKit
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.CoreCrypto.CCCryptorCreateWithMode
import platform.CoreCrypto.CCCryptorRefVar
import platform.CoreCrypto.CCCryptorRelease
import platform.CoreCrypto.CCCryptorUpdate
import platform.CoreCrypto.ccNoPadding
import platform.CoreCrypto.kCCAlgorithmAES
import platform.CoreCrypto.kCCDecrypt
import platform.CoreCrypto.kCCModeCTR
import platform.CoreCrypto.kCCModeOptionCTR_BE
import platform.CoreCrypto.kCCSuccess
import platform.Security.SecRandomCopyBytes
import platform.Security.errSecSuccess
import platform.Security.kSecRandomDefault
import platform.posix.size_tVar

private const val GCM_NONCE_LENGTH_BYTES = 12
private const val GCM_TAG_LENGTH_BYTES = 16

// CommonCrypto has no public GCM, and Kotlin can't call CryptoKit, which is Swift: this library does.
private fun gcm(key: ByteArray): IvAuthenticatedCipher = CryptographyProvider.CryptoKit.get(AES.GCM)
    .keyDecoder().decodeFromByteArrayBlocking(AES.Key.Format.RAW, key).cipher()

@OptIn(DelicateCryptographyApi::class)
actual fun aesGcmEncrypt(key: ByteArray, nonce: ByteArray, aad: ByteArray, plaintext: ByteArray): ByteArray =
    gcm(key).encryptWithIvBlocking(nonce, plaintext, aad)

@OptIn(DelicateCryptographyApi::class)
actual fun aesGcmDecrypt(key: ByteArray, nonce: ByteArray, aad: ByteArray, ciphertext: ByteArray): ByteArray {
    // Android's cipher takes no other nonce either.
    if (nonce.size != GCM_NONCE_LENGTH_BYTES || ciphertext.size < GCM_TAG_LENGTH_BYTES) {
        throw GeneralSecurityException("Not an AES-GCM ciphertext.", null)
    }
    return try {
        gcm(key).decryptWithIvBlocking(nonce, ciphertext, aad)
    } catch (error: RuntimeException) {
        throw GeneralSecurityException("The AES-GCM tag does not match.", error)
    }
}

@OptIn(ExperimentalForeignApi::class)
actual fun aesCtr(key: ByteArray, counter: ByteArray, input: ByteArray): ByteArray = memScoped {
    val output = ByteArray(input.size)
    val cryptor = alloc<CCCryptorRefVar>()
    val created = pinned(key) { keyPointer ->
        pinned(counter) { counterPointer ->
            CCCryptorCreateWithMode(
                kCCDecrypt, kCCModeCTR, kCCAlgorithmAES, ccNoPadding, counterPointer, keyPointer, key.size.convert(),
                null, 0u, 0, kCCModeOptionCTR_BE, cryptor.ptr,
            )
        }
    }
    if (created != kCCSuccess) throw GeneralSecurityException("AES-CTR did not start: $created.", null)
    try {
        val moved = alloc<size_tVar>()
        val updated = pinned(input) { inputPointer ->
            pinned(output) { outputPointer ->
                CCCryptorUpdate(
                    cryptor.value, inputPointer, input.size.convert(), outputPointer, output.size.convert(), moved.ptr,
                )
            }
        }
        if (updated != kCCSuccess) throw GeneralSecurityException("AES-CTR failed: $updated.", null)
    } finally {
        CCCryptorRelease(cryptor.value)
    }
    output
}

@OptIn(ExperimentalForeignApi::class)
actual fun secureRandomBytes(size: Int): ByteArray = ByteArray(size).also { bytes ->
    val status = pinned(bytes) { SecRandomCopyBytes(kSecRandomDefault, size.convert(), it) }
    check(status == errSecSuccess) { "No random bytes: $status." }
}
