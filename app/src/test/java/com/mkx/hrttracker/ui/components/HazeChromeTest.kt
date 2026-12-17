package com.mkx.hrttracker.ui.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HazeChromeTest {
    @Test
    fun haze_blur_is_supported_on_android_13_and_newer() {
        assertFalse(isHazeBlurSupported(sdkInt = 30))
        assertFalse(isHazeBlurSupported(sdkInt = 31))
        assertFalse(isHazeBlurSupported(sdkInt = 32))
        assertTrue(isHazeBlurSupported(sdkInt = 33))
        assertTrue(isHazeBlurSupported(sdkInt = 35))
    }

    @Test
    fun effective_haze_blur_requires_supported_platform_and_enabled_preference() {
        assertFalse(effectiveHazeBlurEnabled(preferenceEnabled = true, sdkInt = 32))
        assertFalse(effectiveHazeBlurEnabled(preferenceEnabled = false, sdkInt = 33))
        assertTrue(effectiveHazeBlurEnabled(preferenceEnabled = true, sdkInt = 33))
    }
}
