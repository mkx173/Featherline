package com.mkx.hrttracker.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.materialkolor.ktx.harmonize
import com.mkx.hrttracker.model.medication.MedicationGroupColorKey

// Derive darkness from the resolved theme, not isSystemInDarkTheme(): on API < 31 the
// in-app dark-mode override is applied only via AppCompatDelegate.setDefaultNightMode and
// is never baked into the Configuration isSystemInDarkTheme() reads, so the system value
// ignores the override. The hero background colors resolve the same way.
@Composable
fun isAppInDarkTheme(): Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f

@Composable
fun rememberMedicationGroupColorScheme(
    darkTheme: Boolean = isAppInDarkTheme(),
    colorKey: MedicationGroupColorKey?,
    harmonize: Boolean = false,
): ColorScheme {
    // Read the base scheme outside remember so a theme change (its identity flips) re-derives;
    // the harmonize + copy() below is otherwise pure in (baseScheme, darkTheme, colorKey,
    // harmonize), so caching it skips the per-recomposition work on every row that uses it.
    val baseScheme = MaterialTheme.colorScheme
    return remember(baseScheme, darkTheme, colorKey, harmonize) {
        val palette = MedicationGroupPalettes.getValue(colorKey)
        val container = if (darkTheme) palette.darkContainer else palette.lightContainer
        val accent = if (darkTheme) palette.darkAccent else palette.lightAccent
        val onContainer = if (darkTheme) palette.darkOnContainer else palette.lightOnContainer
        val onPrimary = if (darkTheme) palette.lightOnContainer else palette.darkOnContainer
        val (finalContainer, finalAccent, finalOnContainer, finalOnPrimary) = if (harmonize) {
            val target = baseScheme.primary
            listOf(container, accent, onContainer, onPrimary).map { it.harmonize(target) }
        } else {
            listOf(container, accent, onContainer, onPrimary)
        }
        baseScheme.copy(
            primary = finalAccent,
            onPrimary = finalOnPrimary,
            primaryContainer = finalContainer,
            onPrimaryContainer = finalAccent,
            // Carries the high-contrast text-on-container color (used for chip body text;
            // icons keep using onPrimaryContainer = accent).
            onPrimaryFixed = finalOnContainer,
        )
    }
}

internal data class HuePalette(
    val lightContainer: Color,
    val lightAccent: Color,
    val lightOnContainer: Color,
    val darkContainer: Color,
    val darkAccent: Color,
    val darkOnContainer: Color,
)

// Generated in HCT and used as is (no desaturation on top). Each key has one hue; every role
// shares a tone and chroma across keys, so no hue reads brighter or louder than the others:
//   light container 93/13, accent 47/41, on-container 23/27
//   dark  container 15/16, accent 76/37, on-container 91/22   (tone/chroma)
// Hues are spread about 36 degrees apart, and a few accent tones are nudged (light/dark) to keep
// ROSE, CORAL and AMBER apart: ROSE -5/-6, AMBER +10/+6, CITRON +4/+4, INDIGO -4/-4.
// Values = Hct.from(hue, chroma, tone + nudge).
internal val MedicationGroupPalettes: Map<MedicationGroupColorKey?, HuePalette> = mapOf(
    null to HuePalette(
        // slate (unchanged; was Radix slate with the old 0.7 desaturation baked in)
        lightContainer = Color(0xFFE8E8EA),
        lightAccent = Color(0xFF626469),
        lightOnContainer = Color(0xFF1C2024),
        darkContainer = Color(0xFF222224),
        darkAccent = Color(0xFFB2B4B7),
        darkOnContainer = Color(0xFFEDEEF0),
    ),
    MedicationGroupColorKey.ROSE to HuePalette(
        // hue 15 · accent tone -5/-6
        lightContainer = Color(0xFFFFE5E5),
        lightAccent = Color(0xFF9B4B51),
        lightOnContainer = Color(0xFF56292D),
        darkContainer = Color(0xFF381F20),
        darkAccent = Color(0xFFEA9398),
        darkOnContainer = Color(0xFFFFDDDE),
    ),
    MedicationGroupColorKey.CORAL to HuePalette(
        // hue 45
        lightContainer = Color(0xFFFFE6DB),
        lightAccent = Color(0xFFA75B33),
        lightOnContainer = Color(0xFF552C16),
        darkContainer = Color(0xFF372014),
        darkAccent = Color(0xFFFCA77D),
        darkOnContainer = Color(0xFFFFDFD1),
    ),
    MedicationGroupColorKey.AMBER to HuePalette(
        // hue 80 · accent tone +10/+6
        lightContainer = Color(0xFFFDE8CB),
        lightAccent = Color(0xFFAF8127),
        lightOnContainer = Color(0xFF4A3303),
        darkContainer = Color(0xFF31240C),
        darkAccent = Color(0xFFF6C46F),
        darkOnContainer = Color(0xFFFFE1B4),
    ),
    MedicationGroupColorKey.CITRON to HuePalette(
        // hue 115 · accent tone +4/+4
        lightContainer = Color(0xFFEDEDCF),
        lightAccent = Color(0xFF797F28),
        lightOnContainer = Color(0xFF363A0B),
        darkContainer = Color(0xFF262710),
        darkAccent = Color(0xFFC6CC77),
        darkOnContainer = Color(0xFFE7E9B6),
    ),
    MedicationGroupColorKey.SAGE to HuePalette(
        // hue 148
        lightContainer = Color(0xFFE1EFDB),
        lightAccent = Color(0xFF427C46),
        lightOnContainer = Color(0xFF1E3E20),
        darkContainer = Color(0xFF1A291A),
        darkAccent = Color(0xFF92C991),
        darkOnContainer = Color(0xFFD0EDCB),
    ),
    MedicationGroupColorKey.TEAL to HuePalette(
        // hue 182
        lightContainer = Color(0xFFDBF0E9),
        lightAccent = Color(0xFF007E6E),
        lightOnContainer = Color(0xFF003F36),
        darkContainer = Color(0xFF112A25),
        darkAccent = Color(0xFF75CBB9),
        darkOnContainer = Color(0xFFC4EEE3),
    ),
    MedicationGroupColorKey.SKY to HuePalette(
        // hue 228
        lightContainer = Color(0xFFDDEEF7),
        lightAccent = Color(0xFF05799A),
        lightOnContainer = Color(0xFF033C4E),
        darkContainer = Color(0xFF132831),
        darkAccent = Color(0xFF7DC5E5),
        darkOnContainer = Color(0xFFC8EBFC),
    ),
    MedicationGroupColorKey.INDIGO to HuePalette(
        // hue 268 · accent tone -4/-4
        lightContainer = Color(0xFFE6EAFD),
        lightAccent = Color(0xFF4864A2),
        lightOnContainer = Color(0xFF273658),
        darkContainer = Color(0xFF1F2636),
        darkAccent = Color(0xFF98B0EB),
        darkOnContainer = Color(0xFFDDE5FF),
    ),
    MedicationGroupColorKey.VIOLET to HuePalette(
        // hue 308
        lightContainer = Color(0xFFF3E7FB),
        lightAccent = Color(0xFF8062A6),
        lightOnContainer = Color(0xFF402F54),
        darkContainer = Color(0xFF2B2235),
        darkAccent = Color(0xFFCDAFF0),
        darkOnContainer = Color(0xFFF0DFFF),
    ),
    MedicationGroupColorKey.PLUM to HuePalette(
        // hue 345
        lightContainer = Color(0xFFFFE4F0),
        lightAccent = Color(0xFF9E5885),
        lightOnContainer = Color(0xFF502A42),
        darkContainer = Color(0xFF34202C),
        darkAccent = Color(0xFFEEA5D0),
        darkOnContainer = Color(0xFFFFDCED),
    ),
)
