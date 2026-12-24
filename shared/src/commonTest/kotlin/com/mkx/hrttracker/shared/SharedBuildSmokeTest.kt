package com.mkx.hrttracker.shared

import kotlin.test.Test
import kotlin.test.assertEquals

class SharedBuildSmokeTest {
    @Test
    fun greetingIncludesModuleAndName() {
        assertEquals("Hello from shared, Featherline", SharedBuildSmoke.greeting("Featherline"))
    }
}
