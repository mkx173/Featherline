package com.mkx.hrttracker.shared.crypto

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import platform.CoreCrypto.CC_SHA256
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH
import platform.CoreCrypto.CCHmac
import platform.CoreCrypto.kCCHmacAlgSHA256

@OptIn(ExperimentalForeignApi::class)
actual fun sha256(bytes: ByteArray): ByteArray {
    val digest = ByteArray(CC_SHA256_DIGEST_LENGTH)
    // Kotlin/Native rejects addressOf(0) on an empty array; pass a 1-byte dummy pointer with length 0.
    val input = if (bytes.isEmpty()) ByteArray(1) else bytes
    input.usePinned { inputPinned ->
        digest.usePinned { digestPinned ->
            CC_SHA256(
                inputPinned.addressOf(0),
                bytes.size.toUInt(),
                digestPinned.addressOf(0).reinterpret(),
            )
        }
    }
    return digest
}

@OptIn(ExperimentalForeignApi::class)
actual fun hmacSha256(key: ByteArray, message: ByteArray): ByteArray {
    val digest = ByteArray(CC_SHA256_DIGEST_LENGTH)
    val safeKey = if (key.isEmpty()) ByteArray(1) else key
    val safeMessage = if (message.isEmpty()) ByteArray(1) else message
    safeKey.usePinned { keyPinned ->
        safeMessage.usePinned { messagePinned ->
            digest.usePinned { digestPinned ->
                CCHmac(
                    kCCHmacAlgSHA256,
                    keyPinned.addressOf(0),
                    key.size.toULong(),
                    messagePinned.addressOf(0),
                    message.size.toULong(),
                    digestPinned.addressOf(0),
                )
            }
        }
    }
    return digest
}
