package com.mkx.hrttracker.ui.settings

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.test.swipeUp
import kotlin.math.abs
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.settings.ReminderRepeats
import com.mkx.hrttracker.ui.components.ScrollFieldDefaults
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ReminderRepeatsPickerTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val countWheel get() = wheel(R.string.settings_reminder_repeats_count)
    private val intervalWheel get() = wheel(R.string.settings_reminder_repeats_interval)

    // A tap on the row under the center turns the wheel to it, and once it rests that's saved.
    @Test
    fun aTurnedWheel_savesOnceItRests() {
        val saved = mutableListOf<ReminderRepeats>()
        composeRule.setContent {
            ReminderRepeatsWheels(repeats = ReminderRepeats(count = 3, intervalMinutes = 15), onRepeatsChange = { saved += it })
        }
        composeRule.waitForIdle()

        countWheel.tapRowBelow()
        composeRule.waitForIdle()

        assertEquals(listOf(ReminderRepeats(count = 4, intervalMinutes = 15)), saved)
        assertEquals("4", countWheel.state())
    }

    // Opening writes nothing, and a save landing late, from a turn a moment ago, is no turn.
    @Test
    fun untouchedWheels_writeNothing_evenWhenASaveLandsLate() {
        var repeats by mutableStateOf(ReminderRepeats(count = 3, intervalMinutes = 15))
        val saved = mutableListOf<ReminderRepeats>()
        composeRule.setContent {
            ReminderRepeatsWheels(repeats = repeats, onRepeatsChange = { saved += it })
        }
        composeRule.waitForIdle()

        repeats = ReminderRepeats(count = 1, intervalMinutes = 30)
        composeRule.waitForIdle()

        assertEquals(emptyList<ReminderRepeats>(), saved)
    }

    // Repeats switched off while the count wheel is still turning: the wheel's settling saves
    // nothing, and the switch's Off stands.
    @Test
    fun aWheelSettlingAfterRepeatsTurnedOff_savesNothing() {
        var repeats by mutableStateOf(ReminderRepeats(count = 3, intervalMinutes = 15))
        val saved = mutableListOf<ReminderRepeats>()
        composeRule.setContent {
            ReminderRepeatsWheels(repeats = repeats, onRepeatsChange = { saved += it })
        }
        composeRule.waitForIdle()
        val row = rowPx()
        countWheel.performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, -row * 1.3f / 10)) }
        }
        composeRule.waitForIdle()

        repeats = ReminderRepeats(count = 0, intervalMinutes = 15)
        composeRule.waitForIdle()
        countWheel.performTouchInput { up() }
        composeRule.waitForIdle()

        assertEquals(emptyList<ReminderRepeats>(), saved)
    }

    // A turn reports scrolling until the wheels rest and the turn is saved, so Settings keeps the
    // wheels open through a close tapped mid-turn, as patch wear time does.
    @Test
    fun aTurn_reportsScrollingUntilItIsSaved() {
        val events = mutableListOf<String>()
        var scrolling = false
        composeRule.setContent {
            ReminderRepeatsWheels(
                repeats = ReminderRepeats(count = 3, intervalMinutes = 15),
                onRepeatsChange = { events += "save:${it.count}" },
                onScrollingChange = {
                    scrolling = it
                    events += if (it) "turning" else "rest"
                },
            )
        }
        composeRule.waitForIdle()
        events.clear()

        val row = rowPx()
        countWheel.performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, -row * 1.3f / 10)) }
        }
        composeRule.waitForIdle()
        assertTrue("Expected scrolling while the wheel turns: $events", scrolling)

        countWheel.performTouchInput { up() }
        composeRule.waitForIdle()

        val saveIndex = events.indexOf("save:4")
        assertTrue("Expected the turn saved: $events", saveIndex >= 0)
        assertTrue("Scrolling cleared before the save: $events", saveIndex < events.lastIndexOf("rest"))
        assertFalse(scrolling)
    }

    // A drag of 1.3 rows and a release turns the wheel one row, from 3 to 4.
    @Test
    fun aDragPastARow_turnsTheWheel() {
        val saved = mutableListOf<ReminderRepeats>()
        composeRule.setContent {
            ReminderRepeatsWheels(repeats = ReminderRepeats(count = 3, intervalMinutes = 15), onRepeatsChange = { saved += it })
        }
        composeRule.waitForIdle()
        val row = rowPx()
        countWheel.performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, -row * 1.3f / 10)) }
            up()
        }
        composeRule.waitForIdle()

        assertEquals(ReminderRepeats(count = 4, intervalMinutes = 15), saved.last())
    }

    // After a process death Settings composes the default repeats first, then the stored ones:
    // the wheels come back as they were, and the default is never written.
    @Test
    fun aTurnedWheel_survivesRestoration_andTheDefaultIsNotWritten() {
        val stored = ReminderRepeats(count = 2, intervalMinutes = 30)
        val saved = mutableListOf<ReminderRepeats>()
        var defaultsComposed = 0
        val restorationTester = StateRestorationTester(composeRule)
        restorationTester.setContent {
            var loaded by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { loaded = true }
            if (!loaded) defaultsComposed++
            ReminderRepeatsWheels(
                repeats = if (loaded) stored else ReminderRepeats(),
                onRepeatsChange = { saved += it },
            )
        }
        composeRule.waitForIdle()
        countWheel.tapRowBelow()
        composeRule.waitForIdle()
        assertEquals(listOf(ReminderRepeats(count = 3, intervalMinutes = 30)), saved)
        val before = defaultsComposed

        restorationTester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()

        assertTrue("the default composed first after the restore", defaultsComposed > before)
        assertEquals("3", countWheel.state())
        assertEquals(intervalLabel(30), intervalWheel.state())
        assertTrue("nothing but the turn was written", saved.all { it == ReminderRepeats(count = 3, intervalMinutes = 30) })
    }

    // Dragged past its last item, the wheel stretches; the page around it stays where it was.
    @Test
    fun aDragPastTheEnd_leavesThePageBehindStill() {
        val page = ScrollState(0)
        composeRule.setContent {
            Column(Modifier.height(300.dp).verticalScroll(page)) {
                ReminderRepeatsWheels(
                        repeats = ReminderRepeats(count = 4, intervalMinutes = 15),
                    onRepeatsChange = {},
                )
                Spacer(Modifier.height(1000.dp))
            }
        }
        composeRule.waitForIdle()
        val row = rowPx()
        countWheel.performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, -row * 2f / 10)) }
            up()
        }
        composeRule.waitForIdle()

        assertEquals(0, page.value)
    }

    // A top app bar colors itself by how far its content reports scrolling: a turned wheel reports
    // nothing, by drag or by fling.
    @Test
    fun turningAWheel_reportsNoScrollToTheScreenAbove() {
        var reported = 0f
        val above = object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                reported += abs(consumed.y) + abs(available.y)
                return Offset.Zero
            }
        }
        val saved = mutableListOf<ReminderRepeats>()
        composeRule.setContent {
            Box(Modifier.nestedScroll(above)) {
                ReminderRepeatsWheels(repeats = ReminderRepeats(count = 3, intervalMinutes = 15), onRepeatsChange = { saved += it })
            }
        }
        composeRule.waitForIdle()
        val row = rowPx()
        countWheel.performTouchInput { swipeUp(startY = centerY, endY = centerY - row * 1.3f, durationMillis = 100) }
        composeRule.waitForIdle()

        assertEquals(0f, reported)
        assertTrue("the wheel turned", saved.isNotEmpty())
    }

    // Returning to the stored value while an earlier write is still pending still emits the
    // second write so storage does not stay stuck on the intermediate value.
    @Test
    fun returningToInitialValueWhileFirstWriteIsPending_emitsSecondWrite() {
        val saved = mutableListOf<ReminderRepeats>()
        composeRule.setContent {
            // repeats stays at 3 to simulate the first DataStore write still being in flight.
            ReminderRepeatsWheels(
                repeats = ReminderRepeats(count = 3, intervalMinutes = 15),
                onRepeatsChange = { saved += it },
            )
        }
        composeRule.waitForIdle()

        countWheel.tapRowBelow()
        composeRule.waitForIdle()
        assertEquals("4", countWheel.state())

        countWheel.tapRowAbove()
        composeRule.waitForIdle()
        assertEquals("3", countWheel.state())

        assertEquals(
            listOf(
                ReminderRepeats(count = 4, intervalMinutes = 15),
                ReminderRepeats(count = 3, intervalMinutes = 15),
            ),
            saved,
        )
    }

    private fun wheel(label: Int): SemanticsNodeInteraction =
        composeRule.onNodeWithContentDescription(RuntimeEnvironment.getApplication().getString(label))

    private fun SemanticsNodeInteraction.state(): String? =
        fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)

    private fun SemanticsNodeInteraction.tapRowAbove() = performTouchInput {
        click(center - Offset(0f, rowPx()))
    }

    private fun SemanticsNodeInteraction.tapRowBelow() = performTouchInput {
        click(center + Offset(0f, rowPx()))
    }

    private fun rowPx(): Float = with(composeRule.density) { ScrollFieldDefaults.ItemHeight.toPx() }

    private fun intervalLabel(minutes: Int): String = RuntimeEnvironment.getApplication()
        .getString(R.string.settings_reminder_repeats_interval_value, minutes)
}
