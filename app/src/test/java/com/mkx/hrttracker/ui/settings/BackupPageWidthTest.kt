package com.mkx.hrttracker.ui.settings

import android.content.Context
import androidx.activity.ComponentDialog
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import com.mkx.hrttracker.R
import com.mkx.hrttracker.ui.components.LocalAppContentStartInset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** The full-screen backup pages keep to the column the app's pages have, clear of a camera cutout. */
@RunWith(RobolectricTestRunner::class)
class BackupPageWidthTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    @Config(sdk = [34], qualifiers = "w1000dp-h700dp-land-mdpi")
    fun onATablet_thePageIsAColumnInTheMiddle_besideNoNavigation() {
        setPage()
        // 640dp in the middle of 1000dp, the button 24dp inside it on each side.
        val button = button()
        assertEquals(1000f / 2, (button.left + button.right).value / 2, 1f)
        assertEquals(640f - 2 * 24, button.width.value, 1f)
        assertTrue(close().left >= 180.dp)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w600dp-h400dp-land-mdpi")
    fun onAPhoneOnItsSide_thePageStandsClearOfTheCutout() {
        setPage()
        val before = close().left
        composeRule.runOnUiThread {
            val decor = (ShadowDialog.getLatestDialog() as ComponentDialog).window!!.decorView
            ViewCompat.dispatchApplyWindowInsets(
                decor,
                WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(50, 0, 0, 0))
                    .build(),
            )
        }
        composeRule.waitForIdle()

        assertEquals(before.value + 50, close().left.value, 1f)
        assertEquals(600f - 24, button().right.value, 1f)
    }

    private fun close() = composeRule.onNodeWithContentDescription(context.getString(R.string.cancel)).getUnclippedBoundsInRoot()

    // Unlock's text is centred in the button, whose own bounds are the node's.
    private fun button() = composeRule.onNodeWithText(context.getString(R.string.settings_backup_unlock)).getUnclippedBoundsInRoot()

    private fun setPage() {
        composeRule.setContent {
            // As on a tablet, with the navigation at the side.
            CompositionLocalProvider(LocalAppContentStartInset provides 100.dp) {
                BackupUnlockPage(
                    displayName = "backup.json",
                    state = BackupRestoreKeyUiState(isUnlocked = false, canAdopt = false),
                    isRestoring = false,
                    onInputChange = {},
                    onUnlock = {},
                    onScan = {},
                    onCancel = {},
                )
            }
        }
        composeRule.waitForIdle()
    }
}
