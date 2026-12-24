package com.mkx.hrttracker.shared.crypto

expect fun sha256(bytes: ByteArray): ByteArray

expect fun hmacSha256(key: ByteArray, message: ByteArray): ByteArray
