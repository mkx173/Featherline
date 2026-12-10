package com.mkx.hrttracker.ui.components

import androidx.compose.animation.core.animateFloatAsState
import android.view.ViewConfiguration
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The app's text field, a tonal plate one step above what it sits on ([LocalContainerTone]:
 * surfaceContainerLow on a page, surfaceContainer on a sheet or a page's card, surfaceContainerHighest
 * on a dialog), with 16dp corners and no outline or indicator line in any state. Its [label]
 * sits above the plate and never moves: primary while focused, the error colour on an error.
 * Focus tints the plate with 8% primary. The error line is [supportingText]. Disabled fades the
 * whole field to 38%, together; read-only (blocked by other work) keeps its look.
 *
 * [modifier] is the plate's (focus, test tags, semantics).
 */
// ponytail: M3 puts a label above (TextFieldLabelPosition.Above) on its TextFieldState overload
// only; drawn here instead, so the value overloads look the same. The label's text is the
// field's, as M3's own label merges into it.
@Composable
fun HrtTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    placeholder: String? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    suffix: String? = null,
    supportingText: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    minLines: Int = 1,
    // The plate's: a segment's corners in an HrtDateTimeGroup.
    shape: Shape = MaterialTheme.shapes.large,
) {
    HrtTextFieldFrame(label, enabled, isError, modifier) { fieldModifier, colors, interactionSource ->
        TextField(
            value = value,
            onValueChange = onValueChange,
            modifier = fieldModifier,
            enabled = enabled,
            readOnly = readOnly,
            textStyle = textStyle,
            placeholder = placeholderSlot(placeholder, textStyle),
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            suffix = suffixSlot(suffix),
            supportingText = supportingText,
            isError = isError,
            visualTransformation = visualTransformation,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            singleLine = singleLine,
            minLines = minLines,
            interactionSource = interactionSource,
            shape = shape,
            colors = colors,
        )
    }
}

/**
 * A read-only [HrtTextField] that opens a picker ([onOpen]): a tap, seen on the Initial pass
 * before the field takes it, or TalkBack's double-tap. The field's own semantics would only focus
 * it, so the box around it clears them and reads as one button, "[description], [value]" (after
 * the [label], if any), with the error line's [errorText]. A press held past the tap timeout is
 * told to [pressInteractions], as a clickable in a scrolling sheet tells it, so a scroll that
 * starts on the field doesn't show one.
 */
@Composable
fun HrtPickerField(
    value: String,
    description: String,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    errorText: String? = null,
    shape: Shape = MaterialTheme.shapes.large,
    pressInteractions: MutableInteractionSource? = null,
) {
    val currentOnOpen by rememberUpdatedState(onOpen)
    Box(
        modifier.clearAndSetSemantics {
            contentDescription = listOfNotNull(label, description).joinToString(", ")
            stateDescription = value
            role = Role.Button
            onClick(label = description) {
                currentOnOpen()
                true
            }
            errorText?.let { error(it) }
        },
    ) {
        HrtTextField(
            value = value,
            onValueChange = {},
            label = label,
            readOnly = true,
            singleLine = true,
            leadingIcon = leadingIcon,
            isError = errorText != null,
            supportingText = errorText?.let { text -> { Text(text) } },
            shape = shape,
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(pressInteractions) {
                    coroutineScope {
                        awaitEachGesture {
                            val down = awaitFirstDown(pass = PointerEventPass.Initial)
                            val press = PressInteraction.Press(down.position)
                            val shown = launch {
                                delay(ViewConfiguration.getTapTimeout().toLong())
                                pressInteractions?.tryEmit(press)
                            }
                            val up = waitForUpOrCancellation(pass = PointerEventPass.Initial)
                            if (shown.isCompleted) {
                                pressInteractions?.tryEmit(
                                    if (up != null) PressInteraction.Release(press) else PressInteraction.Cancel(press),
                                )
                            } else {
                                shown.cancel()
                            }
                            if (up != null) currentOnOpen()
                        }
                    }
                },
        )
    }
}

/** [HrtTextField] for a caller that places the cursor itself. */
@Composable
fun HrtTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    label: String?,
    modifier: Modifier = Modifier,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
) {
    HrtTextFieldFrame(label, true, isError, modifier) { fieldModifier, colors, interactionSource ->
        TextField(
            value = value,
            onValueChange = onValueChange,
            modifier = fieldModifier,
            textStyle = MaterialTheme.typography.bodyLarge,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            supportingText = supportingText,
            isError = isError,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            singleLine = singleLine,
            interactionSource = interactionSource,
            shape = MaterialTheme.shapes.large,
            colors = colors,
        )
    }
}

/** [HrtTextField] over a [TextFieldState], for input and output transformations. */
@Composable
fun HrtTextField(
    state: TextFieldState,
    label: String?,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    placeholder: String? = null,
    supportingText: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    inputTransformation: InputTransformation? = null,
    outputTransformation: OutputTransformation? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
    lineLimits: TextFieldLineLimits = TextFieldLineLimits.Default,
    readOnly: Boolean = false,
) {
    HrtTextFieldFrame(label, true, isError, modifier) { fieldModifier, colors, interactionSource ->
        TextField(
            state = state,
            modifier = fieldModifier,
            readOnly = readOnly,
            textStyle = textStyle,
            placeholder = placeholderSlot(placeholder, textStyle),
            supportingText = supportingText,
            isError = isError,
            inputTransformation = inputTransformation,
            outputTransformation = outputTransformation,
            keyboardOptions = keyboardOptions,
            onKeyboardAction = onKeyboardAction,
            lineLimits = lineLimits,
            interactionSource = interactionSource,
            shape = MaterialTheme.shapes.large,
            colors = colors,
        )
    }
}

// ponytail: always a slot, never null. M3 1.5.0 (TextFieldImpl) remembers whether a placeholder
// can show without a key, so one that starts null stays hidden after it arrives until the field
// leaves composition. Drop this when M3 keys that remember.
private fun placeholderSlot(placeholder: String?, textStyle: TextStyle): @Composable () -> Unit = {
    if (placeholder != null) Text(text = placeholder, style = textStyle)
}

// ponytail: always a slot, never null, for the same M3 1.5.0 bug as placeholderSlot: whether a
// prefix or suffix shows is remembered without a key, so a unit that arrives after the first frame
// (typed into an empty field) stays hidden. An empty slot costs the input 2dp of width.
// Drop this with placeholderSlot.
private fun suffixSlot(suffix: String?): @Composable () -> Unit = {
    if (suffix != null) Text(text = suffix)
}

@Composable
private fun HrtTextFieldFrame(
    label: String?,
    enabled: Boolean,
    isError: Boolean,
    modifier: Modifier,
    field: @Composable (Modifier, TextFieldColors, MutableInteractionSource) -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    // One fraction for every colour: M3 animates some of a field's colours on disable
    // and snaps others, so they would finish apart.
    val fade by animateFloatAsState(targetValue = if (enabled) 0f else 1f, label = "hrtTextFieldDisabled")
    val scheme = MaterialTheme.colorScheme
    val containerColor = scheme.toneAbove(LocalContainerTone.current)
    fun Color.faded() = lerp(this, copy(alpha = alpha * DISABLED_ALPHA), fade)
    val text = scheme.onSurface.faded()
    val muted = scheme.onSurfaceVariant.faded()
    val plate = containerColor.faded()
    val colors = TextFieldDefaults.colors(
        focusedTextColor = text,
        unfocusedTextColor = text,
        disabledTextColor = text,
        errorTextColor = text,
        focusedContainerColor = scheme.primary.copy(alpha = FOCUS_TINT_ALPHA).compositeOver(containerColor),
        unfocusedContainerColor = plate,
        disabledContainerColor = plate,
        errorContainerColor = plate,
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
        disabledIndicatorColor = Color.Transparent,
        errorIndicatorColor = Color.Transparent,
        unfocusedLeadingIconColor = muted,
        disabledLeadingIconColor = muted,
        unfocusedTrailingIconColor = muted,
        disabledTrailingIconColor = muted,
        unfocusedPlaceholderColor = muted,
        disabledPlaceholderColor = muted,
        unfocusedSupportingTextColor = muted,
        disabledSupportingTextColor = muted,
        unfocusedSuffixColor = muted,
        disabledSuffixColor = muted,
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label != null) {
            Text(
                text = label,
                // As MedicationEditorSectionLabel, so a field's label and a section's read alike.
                style = MaterialTheme.typography.titleSmall,
                color = when {
                    isError -> scheme.error
                    focused -> scheme.primary
                    else -> scheme.onSurfaceVariant
                }.faded(),
                // Its 4 dp above too, so a field after a card sits as a section after one.
                modifier = Modifier
                    .padding(start = 4.dp, end = 4.dp, top = 4.dp)
                    .clearAndSetSemantics {},
            )
        }
        field(
            if (label != null) modifier.semantics { this.text = AnnotatedString(label) } else modifier,
            colors,
            interactionSource,
        )
    }
}

private const val DISABLED_ALPHA = 0.38f
private const val FOCUS_TINT_ALPHA = 0.08f
