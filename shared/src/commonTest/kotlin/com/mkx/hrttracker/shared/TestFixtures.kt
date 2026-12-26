package com.mkx.hrttracker.shared

/**
 * Reads a test fixture from `shared/src/commonTest/fixtures/<relativePath>`.
 */
expect fun readTestFixture(relativePath: String): ByteArray

fun readTestFixtureText(relativePath: String): String =
    readTestFixture(relativePath).decodeToString()
