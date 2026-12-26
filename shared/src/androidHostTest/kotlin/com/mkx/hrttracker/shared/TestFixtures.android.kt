package com.mkx.hrttracker.shared

import java.io.File

actual fun readTestFixture(relativePath: String): ByteArray {
    val file = File(SHARED_TEST_FIXTURES_DIR, relativePath)
    require(file.exists() && file.isFile) { "Missing test fixture: ${file.absolutePath}" }
    return file.readBytes()
}
