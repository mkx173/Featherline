package com.mkx.hrttracker.ui.journal

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.mkx.hrttracker.R
import com.mkx.hrttracker.data.repository.JournalRepository
import com.mkx.hrttracker.model.journal.AnchorIcon
import com.mkx.hrttracker.model.journal.TrackedDate
import com.mkx.hrttracker.model.medication.MedicationGroupColorKey
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import com.mkx.hrttracker.util.FakeAppTimeSource
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h900dp")
class MilestonesEditModeBackTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val clock = FakeAppTimeSource(
        initialMinute = LocalDateTime.of(2026, 6, 16, 12, 0),
        initialZone = ZoneId.of("Asia/Tokyo"),
    )
    private val anchor = TrackedDate(
        id = "estradiol",
        name = "On estradiol",
        icon = AnchorIcon.MEDICATION,
        date = LocalDate.of(2024, 4, 1),
        palette = MedicationGroupColorKey.ROSE,
        pinnedOrder = 0,
    )

    private val repository: JournalRepository = mockk {
        every { getCachedTrackedDates() } returns listOf(anchor)
        every { getPreloadedAnchorSnapshot() } returns null
        every { observeTrackedDatesWithSnapshotSeed() } returns flowOf(listOf(anchor))
    }

    @After
    fun releaseMocks() = clearAllMocks()

    private fun pressBack() {
        composeRule.runOnIdle { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    @Test
    fun systemBackInEditMode_exitsEditModeInsteadOfLeavingPage() {
        val viewModel = MilestonesViewModel(repository, clock)
        var leftPageCount = 0

        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                BackHandler { leftPageCount += 1 }
                MilestonesScreen(
                    onNavigateBack = { leftPageCount += 1 },
                    viewModel = viewModel,
                )
            }
        }

        composeRule.onNodeWithContentDescription(context.getString(R.string.journal_edit)).performClick()
        composeRule.onNodeWithContentDescription(context.getString(R.string.journal_done)).assertIsDisplayed()
        assertTrue(viewModel.uiState.value.isEditMode)

        pressBack()

        assertFalse(viewModel.uiState.value.isEditMode)
        assertEquals(0, leftPageCount)
        composeRule.onNodeWithContentDescription(context.getString(R.string.journal_edit)).assertIsDisplayed()

        pressBack()

        assertEquals(1, leftPageCount)
    }

    @Test
    fun topBarBackInEditMode_exitsEditModeInsteadOfLeavingPage() {
        val viewModel = MilestonesViewModel(repository, clock)
        var leftPageCount = 0

        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                MilestonesScreen(
                    onNavigateBack = { leftPageCount += 1 },
                    viewModel = viewModel,
                )
            }
        }

        composeRule.onNodeWithContentDescription(context.getString(R.string.journal_edit)).performClick()
        composeRule.onNodeWithContentDescription(context.getString(R.string.journal_done)).assertIsDisplayed()
        assertTrue(viewModel.uiState.value.isEditMode)

        composeRule.onNodeWithContentDescription(context.getString(R.string.navigate_back))
            .performClick()

        composeRule.runOnIdle {
            assertFalse(viewModel.uiState.value.isEditMode)
            assertEquals(0, leftPageCount)
        }
        composeRule.onNodeWithContentDescription(context.getString(R.string.journal_edit)).assertIsDisplayed()

        composeRule.onNodeWithContentDescription(context.getString(R.string.navigate_back))
            .performClick()

        composeRule.runOnIdle {
            assertEquals(1, leftPageCount)
        }
    }
}
