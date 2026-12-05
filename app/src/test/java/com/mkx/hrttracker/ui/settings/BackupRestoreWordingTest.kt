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

    // "Backup restored": Use keeps the file's key, Skip and the X don't.
    @Test
    fun restoredPage_yesAdopts_noAndXDont() {
        val finishes = mutableListOf<Boolean>()
        composeRule.setContent { BackupRestoredPage(onFinish = { finishes += it }) }
        composeRule.onNodeWithText(string(R.string.settings_backup_restore_success)).assertExists()
        composeRule.onNodeWithText(string(R.string.settings_backup_restore_adopt_key)).assertExists()
        composeRule.onNodeWithText(string(R.string.settings_backup_restore_adopt_use)).performClick()
        composeRule.onNodeWithText(string(R.string.settings_backup_restore_adopt_skip)).performClick()
        composeRule.onNodeWithContentDescription(string(R.string.settings_backup_restore_adopt_skip)).performClick()

        assertEquals(listOf(true, false, false), finishes)
    }
}
