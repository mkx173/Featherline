package com.mkx.hrttracker.shared.crypto

import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

actual fun sha256(bytes: ByteArray): ByteArray =
    MessageDigest.getInstance("SHA-256").digest(bytes)

actual fun hmacSha256(key: ByteArray, message: ByteArray): ByteArray {
    // SecretKeySpec rejects an empty key array; HMAC-SHA256 treats an empty key
    // identically to a zero-padded block (RFC 2104 §2).
    val normalizedKey = if (key.isEmpty()) ByteArray(1) else key
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(SecretKeySpec(normalizedKey, "HmacSHA256"))
    return mac.doFinal(message)
}
