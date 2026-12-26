package com.mkx.hrttracker.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material3.SecureTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import com.mkx.hrttracker.R

/**
 * The app's text field, a tonal plate one step above what it sits on ([LocalContainerTone]:
 * surfaceContainerLow on a page, surfaceContainer on a sheet or a page's card, surfaceContainerHighest
 * on a dialog), with 16dp corners and no outline or indicator line in any state. Its [label]
 * sits above the plate and never moves. On an error the label and what was typed are in the
 * error colour; the error line, where it needs words, is an [HrtErrorText] as [supportingText].
 * Focus changes no colour: the cursor shows it. Disabled fades the whole field to 38%,
 * together; read-only (blocked by other work) keeps its look.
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
) {
    // As TextField's own String overload keeps its cursor, with [showing]'s rule for a value set
    // from outside: every chip, stepper and unit switch that fills a field goes through here.
    // ponytail: a caller whose state arrives a frame after typing would see the cursor jump to
    // the end; all of them update it within the frame, as TextField's own overload needs too.
    var fieldState by remember { mutableStateOf(TextFieldValue(value)) }
    // Set by typing and read by the composition after it, whose value is the caller's answer.
    val typed = remember { booleanArrayOf(false) }
    val field = fieldState.showing(value, typed = typed[0])
    SideEffect {
        typed[0] = false
        if (field != fieldState) fieldState = field
    }
    var lastText by remember(value) { mutableStateOf(value) }
    HrtTextFieldFrame(label, enabled, isError, modifier) { fieldModifier, colors, interactionSource ->
        TextField(
            value = field,
            onValueChange = { newField ->
                if (newField != fieldState) typed[0] = true
                fieldState = newField
                val changed = lastText != newField.text
                lastText = newField.text
                if (changed) onValueChange(newField.text)
            },
            modifier = fieldModifier,
            enabled = enabled,
            readOnly = readOnly,
            textStyle = textStyle,
            placeholder = placeholderSlot(placeholder, textStyle),
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            suffix = suffixSlot(suffix),
            supportingText = supportingSlot(supportingText),
            isError = isError,
            visualTransformation = visualTransformation,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            singleLine = singleLine,
            minLines = minLines,
            interactionSource = interactionSource,
            shape = MaterialTheme.shapes.large,
            colors = colors,
        )
    }
}

/**
 * This field showing [value]. A value that something other than typing set (a chip, a stepper,
 * a unit switch) has the cursor at its end, so typing carries on after it. One the caller gave
 * back for what was [typed] (an edit refused or cleaned) leaves the cursor where it was, as far
 * as the text reaches.
 */
internal fun TextFieldValue.showing(value: String, typed: Boolean): TextFieldValue = when {
    text == value -> this
    typed -> copy(text = value)
    else -> copy(text = value, selection = TextRange(value.length))
}

/** [HrtTextField] for a caller that places the cursor itself. */
@Composable
fun HrtTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    label: String?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
) {
    HrtTextFieldFrame(label, enabled, isError, modifier) { fieldModifier, colors, interactionSource ->
        TextField(
            value = value,
            onValueChange = onValueChange,
            modifier = fieldModifier,
            enabled = enabled,
            textStyle = MaterialTheme.typography.bodyLarge,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            supportingText = supportingSlot(supportingText),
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
            supportingText = supportingSlot(supportingText),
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

/**
 * [HrtTextField] for a password or PIN, hidden as the system's "Show passwords" setting says: its
 * last character typed shown for a moment, or nothing shown. [visible] shows it all. The keyboard
 * is a password one with no autocorrect, as M3's own secure field asks for. [readOnly] keeps its
 * look and takes neither focus nor typing.
 */
@Composable
fun HrtSecureTextField(
    state: TextFieldState,
    label: String?,
    modifier: Modifier = Modifier,
    visible: Boolean = false,
    readOnly: Boolean = false,
    trailingIcon: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    imeAction: ImeAction = ImeAction.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
) {
    HrtTextFieldFrame(label, true, isError, modifier) { fieldModifier, colors, interactionSource ->
        SecureTextField(
            state = state,
            modifier = fieldModifier.focusProperties { canFocus = !readOnly },
            textStyle = MaterialTheme.typography.bodyLarge,
            trailingIcon = trailingIcon,
            supportingText = supportingSlot(supportingText),
            isError = isError,
            // SecureTextField has no readOnly: blocked, it drops what is typed and keeps its look.
            inputTransformation = if (readOnly) InputTransformation { revertAllChanges() } else null,
            textObfuscationMode = if (visible) TextObfuscationMode.Visible else TextObfuscationMode.System,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                autoCorrectEnabled = false,
                imeAction = imeAction,
            ),
            onKeyboardAction = onKeyboardAction,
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

// M3 insets the supporting line by a fixed 16dp: this starts it 12dp earlier, at the label's 4dp.
private fun supportingSlot(content: @Composable (() -> Unit)?): @Composable (() -> Unit)? = content?.let {
    {
        Box(
            Modifier.layout { measurable, constraints ->
                val shift = 12.dp.roundToPx()
                val placeable = measurable.measure(constraints.offset(horizontal = shift))
                layout(placeable.width - shift, placeable.height) { placeable.placeRelative(-shift, 0) }
            },
        ) { it() }
    }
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
        errorTextColor = scheme.error.faded(),
        focusedContainerColor = plate,
        unfocusedContainerColor = plate,
        disabledContainerColor = plate,
        errorContainerColor = plate,
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
        disabledIndicatorColor = Color.Transparent,
        errorIndicatorColor = Color.Transparent,
        focusedLeadingIconColor = muted,
        unfocusedLeadingIconColor = muted,
        disabledLeadingIconColor = muted,
        focusedTrailingIconColor = muted,
        unfocusedTrailingIconColor = muted,
        disabledTrailingIconColor = muted,
        focusedPlaceholderColor = muted,
        unfocusedPlaceholderColor = muted,
        disabledPlaceholderColor = muted,
        focusedSupportingTextColor = muted,
        unfocusedSupportingTextColor = muted,
        disabledSupportingTextColor = muted,
        focusedSuffixColor = muted,
        unfocusedSuffixColor = muted,
        disabledSuffixColor = muted,
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label != null) {
            Text(
                text = label,
                // As MedicationEditorSectionLabel, so a field's label and a section's read alike.
                style = MaterialTheme.typography.titleSmall,
                color = (if (isError) scheme.error else scheme.onSurfaceVariant).faded(),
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

/** The error icon and a line of text: a field's supporting line on an error. TalkBack reads it as it comes. */
@Composable
fun HrtErrorText(text: String, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.bodySmall
    val color = MaterialTheme.colorScheme.error
    // As Compose sizes the line: from the font's size, as Android scales large text less than small.
    val lineHeight = with(LocalDensity.current) { style.fontSize.toDp() } * (style.lineHeight.value / style.fontSize.value)
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_error),
            contentDescription = null,
            // As tall as a line of the text, with the icon drawn in its middle: on the first line.
            modifier = Modifier.size(width = 16.dp, height = lineHeight),
            tint = color,
        )
        Text(text = text, style = style, color = color)
    }
}

/**
 * Shakes a field whose key or password was wrong: with its text in the error colour, that says so
 * without a line. [attempts] counts the wrong ones and is 0 once the field is edited; each more
 * shakes it again, and one already shaken (composed anew after a rotation) doesn't. With
 * animations off only the colour shows. [message] is for TalkBack; null where a snackbar says it.
 */
@Composable
internal fun Modifier.shakeOnWrong(attempts: Int, message: String?): Modifier {
    val view = LocalView.current
    val offset = remember { Animatable(0f) }
    val shaken = remember { intArrayOf(attempts) }
    LaunchedEffect(attempts) {
        val isNew = attempts > shaken[0]
        shaken[0] = attempts
        // Edited mid-shake: back in place at once.
        offset.snapTo(0f)
        if (!isNew) return@LaunchedEffect
        // Deprecated for live regions, but this field's would read the whole key out first.
        @Suppress("DEPRECATION")
        message?.let(view::announceForAccessibility)
        offset.animateTo(
            targetValue = 0f,
            animationSpec = keyframes {
                durationMillis = 400
                -8f at 50
                8f at 120
                -6f at 190
                6f at 260
                -3f at 330
            },
        )
    }
    return graphicsLayer { translationX = offset.value.dp.toPx() }
        .semantics { if (attempts > 0 && message != null) error(message) }
}

private const val DISABLED_ALPHA = 0.38f
