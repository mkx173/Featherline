package com.mkx.hrttracker.widget

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import com.materialkolor.hct.Hct
import kotlin.math.roundToInt

// Shared appearance-slider building blocks used by both the launcher-reconfigure editor
// (WidgetConfigScreen) and the in-app appearance dialog (SettingsScreen), so the two
// surfaces present the same accent / saturation / light-balance controls.

// Tone-60/chroma-48 cut: a recognizable, mode-independent preview of a hue.
internal fun hueSwatchColor(hue: Float): Color =
    Color(Hct.from(hue.toDouble(), 48.0, 60.0).toInt())

// A bidirectional axis reads as a signed offset from the midpoint of [valueRange], scaled
// to -50..+50 (e.g. "+30" / "0" / "-20").
internal fun centeredOffsetReadout(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
): String {
    val mid = (valueRange.start + valueRange.endInclusive) / 2f
    val offset =
        ((value - mid) / (valueRange.endInclusive - valueRange.start) * 100).roundToInt()
    return if (offset > 0) "+$offset" else offset.toString()
}

// Value-driven Slider with a custom track. Material3 1.5.0-beta02 dropped the value overload
// that took `track`, so this mirrors the stock value overload on top of the SliderState one.
@Composable
internal fun TrackSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    track: @Composable (SliderState) -> Unit,
    // The thumb in this colour (the hue slider shows the chosen hue on it).
    thumbColor: Color? = null,
    modifier: Modifier = Modifier,
) {
    val state = remember(valueRange) { SliderState(value, trackRange = valueRange) }
    state.value = value
    if (thumbColor == null) {
        Slider(state = state, onValueChange = onValueChange, modifier = modifier, track = track)
        return
    }
    val interactionSource = remember { MutableInteractionSource() }
    Slider(
        state = state,
        onValueChange = onValueChange,
        modifier = modifier,
        interactionSource = interactionSource,
        thumb = {
            SliderDefaults.Thumb(
                interactionSource = interactionSource,
                colors = SliderDefaults.colors(thumbColor = thumbColor),
            )
        },
        track = track,
    )
}

// Material 3 Expressive centered track: the active indicator grows from the track midpoint,
// marking the neutral anchor of a bidirectional axis (light balance defaults at 0.5).
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun WidgetCenteredSliderTrack(sliderState: SliderState) {
    SliderDefaults.CenteredTrack(sliderState = sliderState)
}

// Hue picker: the default expressive track tinted with the hue spectrum via SrcAtop, so the
// thumb/track gap and rounded ends match the other rows and the gradient stays continuous
// across the gap. Chroma/tone match hueSwatchColor so the bar matches the swatch dot.
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun WidgetHueSpectrumTrack(sliderState: SliderState) {
    // Stops span the hue slider's 0..359 range (HueSliderRow's valueRange), not 0..360, so
    // the colour under the thumb matches the swatch dot at every position (359 is visually
    // red, the same as 360). Remember the Brush itself — not just the stop list — so a drag
    // doesn't reallocate the gradient shader on every draw pass; the default endX resolves to
    // the full track width from the draw size when the shader is built.
    val hueBrush = remember {
        Brush.horizontalGradient(
            List(HUE_SEGMENTS + 1) { hueSwatchColor(it * 359f / HUE_SEGMENTS) },
        )
    }
    SliderDefaults.Track(
        sliderState = sliderState,
        // Opaque mask: SrcAtop keeps the track's alpha (so the gap stays a real gap) but
        // replaces its colour, so both segments read equally vivid.
        colors = SliderDefaults.colors(
            activeTrackColor = Color.Black,
            inactiveTrackColor = Color.Black,
        ),
        modifier = Modifier
            // Isolate so SrcAtop tints only the track's painted pixels, leaving the thumb
            // gap and rounded ends transparent.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(brush = hueBrush, blendMode = BlendMode.SrcAtop)
            },
    )
}

// Hue track gradient: 25 segments → 26 evenly-spaced colour stops spanning hues 0..359.
private const val HUE_SEGMENTS = 25
