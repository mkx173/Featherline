package com.mkx.hrttracker.ui.log

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

/** The patch removal row's edits, New York, 2026-11-01: 01:00-02:00 happens twice. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RepeatedHourPassTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val newYork = ZoneId.of("America/New_York")

    /** The removal after its time is set to each of [times] in turn, from [opened]. */
    private fun editedFrom(opened: String, vararg times: LocalTime): Instant {
        var removedAt by mutableStateOf(Instant.parse(opened))
        var pass: ZoneOffset? = null
        composeRule.setContent { pass = rememberRepeatedHourPass(removedAt.atZone(newYork)) }
        times.forEach { time ->
            composeRule.waitForIdle()
            val date = removedAt.atZone(newYork).toLocalDate()
            removedAt = ZonedDateTime.ofLocal(date.atTime(time), newYork, pass).toInstant()
        }
        return removedAt
    }

    @Test
    fun aTimeMovedOutOfTheHourAndBack_keepsItsPass() {
        val secondPass = "2026-11-01T06:30:00Z"
        assertEquals(Instant.parse(secondPass), editedFrom(secondPass, LocalTime.of(2, 30), LocalTime.of(1, 30)))
    }

    @Test
    fun aTimeMovedIntoTheHour_isOnItsFirstPass() {
        assertEquals(Instant.parse("2026-11-01T05:30:00Z"), editedFrom("2026-11-01T13:00:00Z", LocalTime.of(1, 30)))
    }
}
