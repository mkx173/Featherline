package com.mkx.hrttracker.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollDispatcher
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A row that scrolls sideways in a sheet and used up its own fling gets nothing claimed on top:
 * its overscroll would take the difference as speed left over and stretch in the middle of the row.
 * If this fails after a Material3 update, its sheet may be fixed: remove sidewaysFlingFix.
 */
@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class SheetSidewaysFlingTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun theSheetClaimsNoneOfASidewaysFling() {
        val dispatcher = NestedScrollDispatcher()
        lateinit var scope: CoroutineScope
        var locked by mutableStateOf(false)
        composeRule.setContent {
            HazeModalBottomSheet(
                onDismissRequest = { },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                dismissLocked = locked,
            ) {
                scope = rememberCoroutineScope()
                Box(Modifier.size(100.dp).nestedScroll(object : NestedScrollConnection {}, dispatcher))
            }
        }
        composeRule.waitForIdle()

        // Locked, the sheet leaves its connection out.
        listOf(false, true).forEach { lock ->
            locked = lock
            composeRule.waitForIdle()
            var claimed: Velocity? = null
            composeRule.runOnIdle {
                scope.launch {
                    claimed = dispatcher.dispatchPostFling(
                        consumed = Velocity(1_000f, 0f),
                        available = Velocity.Zero,
                    )
                }
            }
            composeRule.waitUntil(timeoutMillis = 5_000) { claimed != null }
            assertEquals("locked: $lock", Velocity.Zero, claimed)
        }
    }
}
