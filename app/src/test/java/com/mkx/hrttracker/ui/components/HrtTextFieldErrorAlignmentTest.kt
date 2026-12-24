package com.mkx.hrttracker.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A field's error line starts where its label does, 4dp in, and ends at M3's own 16dp. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HrtTextFieldErrorAlignmentTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun errorLine_startsAtTheLabel() = assertEdges(LayoutDirection.Ltr, left = 4f, right = 284f)

    @Test
    fun errorLine_startsAtTheLabel_rightToLeft() = assertEdges(LayoutDirection.Rtl, left = 16f, right = 296f)

    private fun assertEdges(direction: LayoutDirection, left: Float, right: Float) {
        val edges = mutableMapOf<String, Pair<Float, Float>>()
        composeRule.setContent {
            val density = LocalDensity.current.density
            fun Modifier.record(name: String) = onGloballyPositioned {
                val x = it.positionInRoot().x
                edges[name] = x / density to (x + it.size.width) / density
            }
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                Column(Modifier.width(300.dp)) {
                    HrtTextField(
                        value = "1",
                        onValueChange = {},
                        label = "Label",
                        modifier = Modifier.width(300.dp).record("fieldPlain"),
                        supportingText = { HrtErrorText("Wrong", Modifier.fillMaxWidth().record("plain")) },
                        isError = true,
                    )
                    HrtSecureTextField(
                        state = TextFieldState("1"),
                        label = "Label",
                        modifier = Modifier.width(300.dp).record("fieldSecure"),
                        supportingText = { HrtErrorText("Wrong", Modifier.fillMaxWidth().record("secure")) },
                        isError = true,
                    )
                }
            }
        }
        composeRule.waitForIdle()
        listOf("plain" to "fieldPlain", "secure" to "fieldSecure").forEach { (line, field) ->
            val origin = edges.getValue(field).first
            assertEquals(line, left, edges.getValue(line).first - origin, 1f)
            assertEquals(line, right, edges.getValue(line).second - origin, 1f)
        }
    }
}
