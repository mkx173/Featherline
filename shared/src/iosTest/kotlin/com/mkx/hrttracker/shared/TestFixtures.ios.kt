package com.mkx.hrttracker.shared

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.dataWithContentsOfFile
import platform.posix.memcpy

@OptIn(ExperimentalForeignApi::class)
actual fun readTestFixture(relativePath: String): ByteArray {
    val path = "${SHARED_TEST_FIXTURES_DIR.trimEnd('/')}/${relativePath.trimStart('/')}"
    val data = NSData.dataWithContentsOfFile(path)
        ?: error("Missing test fixture: $path")
    val size = data.length.toInt()
    if (size == 0) return ByteArray(0)
    return ByteArray(size).also { bytes ->
        bytes.usePinned { pinned ->
            memcpy(pinned.addressOf(0), data.bytes, data.length)
        }
    }
}
