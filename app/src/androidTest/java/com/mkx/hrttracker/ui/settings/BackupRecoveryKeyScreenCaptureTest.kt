package com.mkx.hrttracker.ui.settings

import android.Manifest
import android.os.ParcelFileDescriptor
import android.view.WindowManager
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The two windows where the recovery key is typed or scanned stay out of screenshots. */
class BackupRecoveryKeyScreenCaptureTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun the_unlock_page_window_is_secure() {
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                BackupUnlockPage(
                    displayName = "backup.hrtbackup",
                    state = BackupRestoreKeyUiState(isUnlocked = false, canAdopt = false),
                    isRestoring = false,
                    onInputChange = {},
                    onUnlock = {},
                    onScan = {},
                    onCancel = {},
                )
            }
        }

        val dialogView = (composeRule.onNode(isDialog()).fetchSemanticsNode().root as ViewRootForTest).view
        val flags = (dialogView.rootView.layoutParams as WindowManager.LayoutParams).flags

        assertTrue(flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
    }

    @Test
    fun the_scanner_opens_as_a_secure_window() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        // The shell command, read to its end: UiAutomation.grantRuntimePermission is API 28+.
        ParcelFileDescriptor.AutoCloseInputStream(
            instrumentation.uiAutomation.executeShellCommand(
                "pm grant ${context.packageName} ${Manifest.permission.CAMERA}"
            )
        ).use { it.readBytes() }
        // The options Scan launches with (BackupSettingsScreen).
        val intent = ScanContract().createIntent(
            context,
            ScanOptions()
                .setCaptureActivity(RecoveryKeyScanActivity::class.java)
                .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                .setOrientationLocked(false)
                .setBeepEnabled(false)
                .setPrompt("Scan\nhint"),
        )

        ActivityScenario.launch<RecoveryKeyScanActivity>(intent).use { scenario ->
            scenario.onActivity { activity ->
                assertTrue(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
            }
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
        }
    }
}
