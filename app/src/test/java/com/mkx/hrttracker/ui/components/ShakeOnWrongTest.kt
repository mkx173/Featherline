package com.mkx.hrttracker.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A wrong key or password shakes its field, once for each try, and TalkBack can read why. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShakeOnWrongTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var attempts by mutableIntStateOf(0)
    private var x = 0f

    @Test
    fun eachWrongTry_shakesAndEndsInPlace_anEditStopsIt() {
        setField()
        assertEquals(false, movesWithin400Ms())

        attempts = 1
        assertEquals(true, movesWithin400Ms())
        assertEquals(0f, x)
        composeRule.onNodeWithTag("field").assert(SemanticsMatcher.expectValue(SemanticsProperties.Error, "Wrong"))
        // Nothing new: still.
        assertEquals(false, movesWithin400Ms())

        attempts = 2
        assertEquals(true, movesWithin400Ms())

        // Edited: no error, no shake, and the next wrong one shakes again.
        attempts = 0
        assertEquals(false, movesWithin400Ms())
        composeRule.onNodeWithTag("field").assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Error))
        attempts = 1
        assertEquals(true, movesWithin400Ms())
    }

    @Test
    fun oneAlreadyWrongWhenComposed_doesNotShake() {
        attempts = 1
        setField()

        assertEquals(false, movesWithin400Ms())
    }

    private fun setField() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            Box(
                Modifier
                    .testTag("field")
                    .shakeOnWrong(attempts, "Wrong")
                    .onGloballyPositioned { x = it.positionInRoot().x }
                    .size(50.dp)
            )
        }
    }

    private fun movesWithin400Ms(): Boolean {
        var moved = false
        repeat(32) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            moved = moved || x != 0f
        }
        return moved
    }
}
