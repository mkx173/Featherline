package com.mkx.hrttracker.ui.settings

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.mkx.hrttracker.R
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupRestoreWordingTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun string(id: Int) = RuntimeEnvironment.getApplication().getString(id)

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
