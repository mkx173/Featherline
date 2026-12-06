package com.mkx.hrttracker.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecoveryKeyFieldFocusTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun a_wrong_key_leaves_the_field_unfocused() {
        // A phone's window after a tap: no focus is given out on its own.
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
        var readOnly by mutableStateOf(false)
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                RecoveryKeyField(value = "ABCD", onValueChange = {}, modifier = Modifier.testTag("key"), readOnly = readOnly)
            }
        }
        val field = composeRule.onNodeWithTag("key")
        field.performClick()
        field.assertIsFocused()

        // Unlock at work, then its wrong key.
        readOnly = true
        composeRule.waitForIdle()
        field.assertIsNotFocused()
        readOnly = false
        composeRule.waitForIdle()

        field.assertIsNotFocused()
    }
}
