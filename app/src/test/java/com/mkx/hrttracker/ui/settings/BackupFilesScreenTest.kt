package com.mkx.hrttracker.ui.settings

import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.mkx.hrttracker.data.backup.StoredBackup
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupFilesScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun partialDeleteEndingDuringRecreation_clearsTheRemainingSelection() {
        val deleted = StoredBackup("1", "first.flbackup", 1, 0)
        val failed = StoredBackup("2", "second.flbackup", 1, 0)
        val backups = MutableStateFlow(
            AutoBackupUiState(isLoaded = true, isOn = true, files = listOf(deleted, failed)),
        )
        val viewModel = mockk<BackupSettingsViewModel>(relaxUnitFun = true)
        every { viewModel.uiState } returns MutableStateFlow(BackupSettingsUiState())
        every { viewModel.autoBackup } returns backups
        every { viewModel.securityKeyStatus } returns MutableStateFlow(null)
        every { viewModel.backupRestoreEvents } returns MutableSharedFlow()
        every { viewModel.isSavedKeyOffered } returns false
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            DisposableEffect(Unit) {
                onDispose {
                    // The app-scoped delete finishes after state is saved and before the next screen.
                    if (backups.value.isDeleting) {
                        backups.value = backups.value.copy(isDeleting = false, files = listOf(failed))
                    }
                }
            }
            HrtTrackerTheme(dynamicColor = false) {
                BackupFilesScreen(onNavigateBack = {}, onErrorMessage = {}, onDoneMessage = {}, viewModel = viewModel)
            }
        }
        composeRule.onAllNodesWithContentDescription("Select backup")[0].performClick()
        composeRule.onNodeWithContentDescription("Select all").performClick()
        restoration.emulateSavedInstanceStateRestore()
        composeRule.onAllNodesWithContentDescription("Backup selected").assertCountEquals(2)

        backups.value = backups.value.copy(isDeleting = true)
        composeRule.onAllNodesWithContentDescription("Backup selected").assertCountEquals(2)
        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithContentDescription("Select backup").assertExists()
        composeRule.onNodeWithContentDescription("Backup selected").assertDoesNotExist()
    }
}
