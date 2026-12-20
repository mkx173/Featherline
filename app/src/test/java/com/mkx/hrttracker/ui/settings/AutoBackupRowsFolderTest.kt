package com.mkx.hrttracker.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createComposeRule
import com.mkx.hrttracker.data.backup.BackUpNowStatus
import com.mkx.hrttracker.data.backup.ScheduledBackupError
import com.mkx.hrttracker.data.backup.StoredBackup
import com.mkx.hrttracker.ui.components.STATUS_LINE_MIN_MILLIS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

/**
 * A folder out of reach is Manage backups' line, in the error colour, and the row stays
 * tappable; otherwise its line is the folder's name and the count. Back up now keeps when
 * the last backup was; a run of its own that fails says only "Unable to back up".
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
    fun folderOutOfReach_isManageBackupsLine_andBackUpNowKeepsItsLastLine() {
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
        assertEquals("Unable to reach the backup folder. Choose it again.", rows.listLine)
        assertEquals("Last backed up just now", rows.statusLine)
        assertFalse(rows.isStatusError)
        assertFalse(rows.showBackgroundRow)

        assertEquals("Unable to back up", failed.statusLine)
        assertTrue(failed.isStatusError)

        assertFalse(keyError.isFolderUnreachable)
        assertEquals("Featherline · 0 backups", keyError.listLine)
        assertTrue(keyError.isStatusError)
    }

    @Test
    fun staleLastBackedUp_isStatusInBold_notAnError() {
        val stale = state.copy(error = null, lastSuccessAt = now.minusSeconds(86_400 * 4L))
        lateinit var rows: AutoBackupRows
        lateinit var status: AutoBackupStatus
        lateinit var running: AutoBackupRows
        composeRule.setContent {
            rows = autoBackupRows(stale, backUpNow = null, isBatteryOptimizationExempt = false, now = now)
            status = autoBackupStatus(stale.lastSuccessAt, stale.onSince, stale.error, now)
            running = autoBackupRows(stale, BackUpNowStatus.RUNNING, isBatteryOptimizationExempt = false, now = now)
        }
        composeRule.waitForIdle()

        assertEquals("Last backed up 4 days ago", rows.statusLine)
        assertFalse(rows.isStatusError)
        assertTrue(rows.isStatusStale)
        assertTrue(rows.showBackgroundRow)
        assertFalse(status.isError)
        assertTrue(status.isStale)
        // "Backing up…" is not the stale line.
        assertFalse(running.isStatusStale)
    }

    @Test
    fun manageBackupsLine_isNameAndCount_orWhicheverIsKnown() {
        val reachable = state.copy(error = null)
        lateinit var both: AutoBackupRows
        lateinit var noName: AutoBackupRows
        lateinit var notListed: AutoBackupRows
        composeRule.setContent {
            val files = List(10) { StoredBackup(id = "$it", name = "f$it.flbackup", sizeBytes = 1, modifiedAtEpochMillis = 0) }
            both = autoBackupRows(reachable.copy(files = files), null, true, now)
            noName = autoBackupRows(reachable.copy(folderName = null, files = files), null, true, now)
            notListed = autoBackupRows(reachable.copy(files = null), null, true, now)
        }
        composeRule.waitForIdle()

        assertEquals("Featherline · 10 backups", both.listLine)
        assertFalse(both.isFolderUnreachable)
        assertEquals("10 backups", noName.listLine)
        assertEquals("Featherline", notListed.listLine)
    }

    @Test
    fun backUpNow_theCountChangesAsBackingUpLeaves_notUnderIt() {
        val one = listOf(StoredBackup(id = "1", name = "f1.flbackup", sizeBytes = 1, modifiedAtEpochMillis = 0))
        var current by mutableStateOf(state.copy(error = null, files = one) to BackUpNowStatus.RUNNING)
        lateinit var rows: AutoBackupRows
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            rows = autoBackupRows(current.first, current.second, true, now)
        }
        composeRule.mainClock.advanceTimeByFrame()

        // Written, and the folder listed again, while "Backing up…" still holds.
        current = current.first.copy(files = one + one.first().copy(id = "2")) to BackUpNowStatus.WRITTEN
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
        assertEquals("Backing up…", rows.statusLine)
        assertEquals("Featherline · 1 backup", rows.listLine)

        // The hold, then the frames that end it.
        composeRule.mainClock.advanceTimeBy(STATUS_LINE_MIN_MILLIS + 50)
        assertEquals("Backed up", rows.statusLine)
        assertEquals("Featherline · 2 backups", rows.listLine)
    }
}
