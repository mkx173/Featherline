package com.mkx.hrttracker.ui.settings

import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.mkx.hrttracker.model.settings.HrtMode
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A tap on a mode only selects it; Save applies it, once and only when it changed. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class HrtModeSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val saved = mutableListOf<HrtMode>()
    private var dismissals = 0
    private var switched = CompletableDeferred(true)

    @Test
    fun choosing_selectsWithoutSaving_andSaveApplies() {
        showSheet()
        composeRule.onNodeWithText("Feminizing").assertIsSelected()

        composeRule.onNodeWithText("Masculinizing").performClick()

        composeRule.onNodeWithText("Masculinizing").assertIsSelected()
        composeRule.onNodeWithText("Feminizing").assertIsNotSelected()
        assertEquals(emptyList<HrtMode>(), saved)

        composeRule.onNodeWithText("Save").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(HrtMode.MASCULINIZING), saved)
        assertEquals(1, dismissals)
    }

    @Test
    fun cancel_afterChoosing_savesNothing() {
        showSheet()
        composeRule.onNodeWithText("Masculinizing").performClick()

        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()

        assertEquals(emptyList<HrtMode>(), saved)
        assertEquals(1, dismissals)
    }

    @Test
    fun save_withTheCurrentMode_onlyCloses() {
        showSheet()

        composeRule.onNodeWithText("Save").performClick()
        composeRule.waitForIdle()

        assertEquals(emptyList<HrtMode>(), saved)
        assertEquals(1, dismissals)
    }

    private fun showSheet() {
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                HrtModeSheet(
                    current = HrtMode.FEMINIZING,
                    onSave = { mode -> saved += mode; switched.await() },
                    onDismissRequest = { dismissals++ },
                )
            }
        }
    }

    @Test
    fun save_beforeTheDatabaseIsOpen_holdsTheSheetUntilTheModeIsSwitched() {
        switched = CompletableDeferred()
        showSheet()
        composeRule.onNodeWithText("Masculinizing").performClick()
        composeRule.onNodeWithText("Save").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Masculinizing").assertIsSelected()
        assertEquals(0, dismissals)

        switched.complete(true)
        composeRule.waitForIdle()
        assertEquals(listOf(HrtMode.MASCULINIZING), saved)
        assertEquals(1, dismissals)
    }
}
