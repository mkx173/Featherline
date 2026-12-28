package com.mkx.hrttracker.ui.main

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.height
import androidx.test.core.app.ApplicationProvider
import com.mkx.hrttracker.R
import com.mkx.hrttracker.model.bloodtest.BloodUnitKey
import java.time.Instant
import java.time.LocalDateTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The hero's calibration icon opens the estimate sheet through its callback,
 * and is absent until there is an evaluated value to describe. Neither it nor
 * the trend card below moves the page as their skeletons give way.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class MainE2HeroCalibrationIconTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun calibratedIcon_invokesTheCallback() {
        assertEquals(1, clicksOn(adjusted = true, descriptionRes = R.string.calibration_pk_hero_adjusted))
    }

    @Test
    fun populationIcon_invokesTheCallback() {
        assertEquals(1, clicksOn(adjusted = false, descriptionRes = R.string.calibration_pk_hero_population))
    }

    @Test
    fun beforeTheFirstEvaluation_thereIsNoIcon() {
        // An un-evaluated hero is not "population"; announcing it would also
        // flip to the calibrated icon a moment later.
        setHero(adjusted = null)
        assertNoIcon()
    }

    @Test
    fun whileTheValueIsASkeleton_thereIsNoIcon() {
        setHero(adjusted = false, hasEstimate = false)
        assertNoIcon()
    }

    @Test
    fun theSkeleton_isAsTallAsTheLoadedCard() {
        // The population/lab icon arrives with the value: nothing below it moves down.
        var hasEstimate by mutableStateOf(false)
        composeRule.setContent {
            Box(Modifier.testTag("hero")) { Hero(adjusted = false.takeIf { hasEstimate }, hasEstimate = hasEstimate) }
        }
        val skeleton = composeRule.onNodeWithTag("hero").getUnclippedBoundsInRoot().height
        hasEstimate = true
        composeRule.waitForIdle()

        val loaded = composeRule.onNodeWithTag("hero").getUnclippedBoundsInRoot().height
        assertEquals(skeleton.value, loaded.value, 0.5f)
    }

    @Test
    fun theTrendsSkeleton_isAsTallAsTheLoadedCard() {
        var hasEstimate by mutableStateOf(false)
        composeRule.setContent {
            Box(Modifier.testTag("chart")) {
                MainE2ChartCard(
                    section = MainE2ChartUiState(
                        points = List(29) { 40.0 + it },
                        pointXHours = List(29) { it * 6.0 },
                        windowHours = 168,
                        predictionStartXHours = 96.0,
                    ),
                    now = LocalDateTime.of(2026, 10, 11, 12, 0),
                    appLocale = Locale.US,
                    unit = "pg/mL",
                    displayUnit = BloodUnitKey.PG_ML,
                    targetRangeLow = 100.0,
                    targetRangeHigh = 200.0,
                    hasEstimate = hasEstimate,
                )
            }
        }
        val skeleton = composeRule.onNodeWithTag("chart").getUnclippedBoundsInRoot().height
        hasEstimate = true
        composeRule.waitForIdle()

        val loaded = composeRule.onNodeWithTag("chart").getUnclippedBoundsInRoot().height
        assertEquals(skeleton.value, loaded.value, 0.5f)
    }

    private fun assertNoIcon() {
        composeRule.onNodeWithContentDescription(context.getString(R.string.calibration_pk_hero_population))
            .assertDoesNotExist()
        composeRule.onNodeWithContentDescription(context.getString(R.string.calibration_pk_hero_adjusted))
            .assertDoesNotExist()
    }

    private fun clicksOn(adjusted: Boolean?, descriptionRes: Int): Int {
        val clicks = setHero(adjusted)
        composeRule.onNodeWithContentDescription(context.getString(descriptionRes)).performClick()
        return clicks()
    }

    /** Sets the hero and returns a click counter. */
    private fun setHero(adjusted: Boolean?, hasEstimate: Boolean = true): () -> Int {
        var clicks = 0
        composeRule.setContent { Hero(adjusted, hasEstimate, onCalibrationClick = { clicks += 1 }) }
        return { clicks }
    }

    @Composable
    private fun Hero(
        adjusted: Boolean?,
        hasEstimate: Boolean,
        onCalibrationClick: () -> Unit = {},
    ) {
        MainE2HeroCard(
            section = MainE2HeroUiState(currentValue = 120.0),
            clockNow = Instant.parse("2026-10-11T12:00:00Z"),
            displayUnit = BloodUnitKey.PG_ML,
            hasEstimate = hasEstimate,
            pkCalibration = adjusted?.let {
                MainPkCalibrationUiState(
                    adjusted = it,
                    limitedConfidence = false,
                    renderUnavailable = false,
                    bandUnavailable = false,
                    band = null,
                )
            },
            onCalibrationClick = onCalibrationClick,
        )
    }
}
