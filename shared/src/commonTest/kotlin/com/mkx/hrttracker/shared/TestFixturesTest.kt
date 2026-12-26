package com.mkx.hrttracker.shared

import kotlin.test.Test
import kotlin.test.assertEquals

class TestFixturesTest {
    @Test
    fun readsFixtureTextOnBothPlatforms() {
        assertEquals(
            "featherline-shared-fixture-v1\nline-two\n",
            readTestFixtureText("smoke.txt"),
        )
    }
}
