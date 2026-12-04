package com.mkx.hrttracker.ui.settings

import androidx.compose.ui.test.junit4.createComposeRule
import com.mkx.hrttracker.data.backup.BackUpNowStatus
import com.mkx.hrttracker.data.backup.ScheduledBackupError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

/**
 * A folder out of reach is the Folder row's error: Backups is unavailable with no count,
 * and Back up now keeps when the last backup was, unless its own run failed on the folder.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AutoBackupRowsFolderTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val now = Instant.parse("2026-12-04T12:00:00Z")
    private val state = AutoBackupUiState(
        isLoaded = true,
        isOn = true,
        folderName = "Featherline",
        lastSuccessAt = now.minusSeconds(10),
        onSince = now.minusSeconds(86_400 * 10L),
        error = ScheduledBackupError.FOLDER,
        files = emptyList(),
    )

    @Test
    fun folderOutOfReach_disablesBackups_andBackUpNowKeepsItsLastLine() {
        lateinit var rows: AutoBackupRows
        lateinit var failed: AutoBackupRows
        lateinit var keyError: AutoBackupRows
        composeRule.setContent {
            rows = autoBackupRows(state, backUpNow = null, isBatteryOptimizationExempt = false, now = now)
            failed = autoBackupRows(state, BackUpNowStatus.FAILED, isBatteryOptimizationExempt = false, now = now)
            keyError = autoBackupRows(state.copy(error = ScheduledBackupError.KEY), null, false, now)
        }
        composeRule.waitForIdle()

        assertTrue(rows.isFolderUnreachable)
        assertNull(rows.countLabel)
        assertEquals("Last backed up just now", rows.statusLine)
        assertFalse(rows.isStatusError)
        assertFalse(rows.showBackgroundRow)

        assertEquals("Unable to reach the backup folder. Choose it again.", failed.statusLine)
        assertTrue(failed.isStatusError)

        assertFalse(keyError.isFolderUnreachable)
        assertEquals("0 backups", keyError.countLabel)
        assertTrue(keyError.isStatusError)
    }
}
