package com.mkx.hrttracker.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.minus
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The app's buttons with an icon and a label (DESIGN.md, The Labeled Icon Rule). Each icon sits
 * in a 24dp box and the padding on its side is 2dp short of the other, so the icon and label
 * read as centered.
 */
@Composable
fun HrtButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    iconPainter: Painter? = null,
    iconModifier: Modifier = Modifier,
    iconSpacing: Dp = 8.dp,
    iconContentDescription: String? = null,
    trailingIcon: ImageVector? = null,
    trailingIconContentDescription: String? = null,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    compact: Boolean = false,
    contentPadding: PaddingValues? = null,
    // For a ButtonGroup's animateWidth, which follows the presses.
    interactionSource: MutableInteractionSource? = null,
) {
    val leading = iconPainter ?: icon?.let { rememberVectorPainter(it) }
    ButtonContainer(compact = compact) {
        Button(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            colors = colors,
            contentPadding = contentPadding ?: opticalContentPadding(leading != null, trailingIcon != null),
            interactionSource = interactionSource,
        ) {
            ButtonIconLabel(
                text, leading, iconModifier, iconSpacing, iconContentDescription,
                trailingIcon, trailingIconContentDescription,
            )
        }
    }
}

@Composable
fun HrtFilledTonalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    iconPainter: Painter? = null,
    iconModifier: Modifier = Modifier,
    iconSpacing: Dp = 8.dp,
    iconContentDescription: String? = null,
    trailingIcon: ImageVector? = null,
    trailingIconContentDescription: String? = null,
    colors: ButtonColors = ButtonDefaults.filledTonalButtonColors(),
    compact: Boolean = false,
    contentPadding: PaddingValues? = null,
    // For a ButtonGroup's animateWidth, which follows the presses.
    interactionSource: MutableInteractionSource? = null,
) {
    val leading = iconPainter ?: icon?.let { rememberVectorPainter(it) }
    ButtonContainer(compact = compact) {
        FilledTonalButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            colors = colors,
            contentPadding = contentPadding ?: opticalContentPadding(leading != null, trailingIcon != null),
            interactionSource = interactionSource,
        ) {
            ButtonIconLabel(
                text, leading, iconModifier, iconSpacing, iconContentDescription,
                trailingIcon, trailingIconContentDescription,
            )
        }
    }
}

private fun opticalContentPadding(hasLeadingIcon: Boolean, hasTrailingIcon: Boolean): PaddingValues =
    ButtonDefaults.contentPaddingFor(buttonHeight = ButtonDefaults.MinHeight).minus(
        PaddingValues(
            start = if (hasLeadingIcon) 2.dp else 0.dp,
            end = if (hasTrailingIcon) 2.dp else 0.dp,
        )
    )

@Composable
private fun ButtonIconLabel(
    text: String,
    leading: Painter?,
    iconModifier: Modifier,
    iconSpacing: Dp,
    iconContentDescription: String?,
    trailingIcon: ImageVector?,
    trailingIconContentDescription: String?,
) {
    if (leading != null) {
        Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            Icon(painter = leading, contentDescription = iconContentDescription, modifier = iconModifier)
        }
        Spacer(modifier = Modifier.size(iconSpacing))
    }
    LocalizedButtonLabelText(text = text)
    if (trailingIcon != null) {
        Spacer(modifier = Modifier.size(iconSpacing))
        Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = trailingIcon,
                contentDescription = trailingIconContentDescription,
                modifier = iconModifier,
            )
        }
    }
}

@Composable
private fun ButtonContainer(
    compact: Boolean,
    content: @Composable () -> Unit,
) {
    if (compact) {
        CompositionLocalProvider(
            LocalMinimumInteractiveComponentSize provides Dp.Unspecified,
            content = content,
        )
    } else {
        content()
    }
}

@Composable
internal fun LocalizedButtonLabelText(
    text: String,
    modifier: Modifier = Modifier,
    textStyle: TextStyle? = null,
) {
    Text(
        text = text,
        modifier = modifier,
        style = textStyle ?: LocalTextStyle.current
    )
}
