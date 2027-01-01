package com.mkx.hrttracker.ui.components

import android.util.TypedValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.mkx.hrttracker.ui.theme.HrtTrackerTheme
import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/**
 * A dialog opened from a sheet has the theme of one opened from a page. With the sheet window's own,
 * based on Theme.DeviceDefault, One UI made the time picker as wide as the screen; no other system
 * here shows that, so this compares the themes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SheetDialogThemeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var inSheet by mutableStateOf(false)

    @Composable
    private fun Confirm(text: String) = HazeAlertDialog(onDismissRequest = {}, confirmButton = { Text(text) })

    // Every public attribute the dialog on top resolves, by name.
    private fun dialogTheme(text: String): Map<String, String> {
        composeRule.onNodeWithText(text).assertExists()
        val theme = ShadowDialog.getLatestDialog().context.theme
        return android.R.attr::class.java.fields.filter { Modifier.isStatic(it.modifiers) }.mapNotNull { attribute ->
            val value = TypedValue()
            if (!theme.resolveAttribute(attribute.getInt(null), value, true)) return@mapNotNull null
            attribute.name to "${value.type} ${value.data} ${value.resourceId}"
        }.toMap()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun aDialogInASheet_hasTheThemeOfOneOnAPage() {
        composeRule.setContent {
            HrtTrackerTheme(dynamicColor = false) {
                if (inSheet) {
                    HazeModalBottomSheet(
                        onDismissRequest = {},
                        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                    ) { Confirm("In the sheet") }
                } else {
                    Confirm("On the page")
                }
            }
        }
        val onPage = dialogTheme("On the page")
        inSheet = true
        val fromSheet = dialogTheme("In the sheet")

        assertEquals(emptyMap<String, String>(), fromSheet.filter { (name, value) -> onPage[name] != value })
        assertEquals(onPage.keys, fromSheet.keys)
    }
}
