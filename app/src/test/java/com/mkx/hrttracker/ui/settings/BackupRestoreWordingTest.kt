package com.mkx.hrttracker.ui.settings

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.mkx.hrttracker.R
import com.mkx.hrttracker.data.local.MedicationLogSummary
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupRestoreWordingTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun string(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private val newest = LocalDate.of(2026, 10, 12).atTime(9, 30)
        .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun lineFor(records: MedicationLogSummary?): Pair<String, String> {
        var line = ""
        var date = ""
        composeRule.setContent {
            line = restoreReplacesMessage(records)
            date = backupKeyDateLabel(newest)
        }
        composeRule.waitForIdle()
        return line to date
    }

    @Test
    fun withRecords_saysHowManyAndTheNewestDate() {
        val (line, date) = lineFor(MedicationLogSummary(count = 214, newestAtEpochMillis = newest))
        assertEquals("Replaces 214 records on this device, newest $date.", line)
    }

    @Test
    fun withOneRecord_saysFrom() {
        val (line, date) = lineFor(MedicationLogSummary(count = 1, newestAtEpochMillis = newest))
        assertEquals("Replaces 1 record on this device, from $date.", line)
    }

    @Test
    fun withNoRecords_saysTheData() {
        val (line, _) = lineFor(null)
        assertEquals(string(R.string.settings_backup_restore_key_message), line)
    }

    // Done, the X and the switch on "Backup restored".
    @Test
    fun restoredPage_xAndDoneFinish_theRowFlipsTheSwitch() {
        var done = 0
        val adoptChanges = mutableListOf<Boolean>()
        composeRule.setContent {
            BackupRestoredPage(state = RestoredUiState(), onAdoptChange = { adoptChanges += it }, onDone = { done++ })
        }
        composeRule.onNodeWithText(string(R.string.settings_backup_restore_success)).assertExists()
        composeRule.onNodeWithText(string(R.string.settings_backup_restore_adopt_key)).performClick()
        composeRule.onNodeWithContentDescription(string(R.string.settings_backup_key_done)).performClick()
        composeRule.onNodeWithText(string(R.string.settings_backup_key_done)).performClick()

        assertEquals(listOf(false), adoptChanges)
        assertEquals(2, done)
    }
}
