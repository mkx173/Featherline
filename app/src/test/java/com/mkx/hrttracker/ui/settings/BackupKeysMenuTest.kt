package com.mkx.hrttracker.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.mkx.hrttracker.data.backup.KeyringCrypto
import com.mkx.hrttracker.data.backup.KeyringSlot
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A key row's ⋮: a security key offers Rename and Remove, a passkey Remove only; blocked, it opens nothing. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupKeysMenuTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val securityKey = previewKeyringSlot(KeyringCrypto.SLOT_TYPE_SECURITY_KEY).copy(name = "Desk key")
    private val passkey = previewKeyringSlot(KeyringCrypto.SLOT_TYPE_PASSKEY)
    private val calls = mutableListOf<Pair<String, KeyringSlot>>()

    private fun setContent(isInProgress: Boolean = false) {
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                BackupKeysScreenContent(
                    slots = listOf(passkey, securityKey),
                    addKeyChoice = AddKeyChoice.BOTH,
                    isInProgress = isInProgress,
                    onNavigateBack = {},
                    onAddClick = {},
                    onRemoveSlotClick = { calls += "remove" to it },
                    onRenameSlotClick = { calls += "rename" to it },
                )
            }
        }
    }

    @Test
    fun securityKey_offersRenameAndRemove() {
        setContent()
        composeRule.onNodeWithContentDescription("More options for Desk key").performClick()
        composeRule.onNodeWithText("Remove").assertExists()
        composeRule.onNodeWithText("Rename").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("rename" to securityKey), calls)
    }

    @Test
    fun passkey_offersRemoveOnly() {
        setContent()
        composeRule.onNodeWithContentDescription("More options for Passkey").performClick()
        composeRule.onNodeWithText("Rename").assertDoesNotExist()
        composeRule.onNodeWithText("Remove").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("remove" to passkey), calls)
    }

    @Test
    fun blocked_opensNothing() {
        setContent(isInProgress = true)
        composeRule.onNodeWithContentDescription("More options for Desk key").performClick()
        composeRule.onNodeWithText("Remove").assertDoesNotExist()
    }
}
