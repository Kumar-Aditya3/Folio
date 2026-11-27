package com.folio.reader.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.BiasAbsoluteAlignment
import androidx.compose.ui.graphics.Color

/** Android narrows optical capture to navigation in Controls only; desktop keeps its own reach. */
internal val LocalFolioAndroidAppearance = staticCompositionLocalOf { false }

/** Keep the authored luminance and hue family while separating stock from colored glass. */
internal fun materialStock(color: Color, quiet: Float): Color =
    tintFill(color, desaturate(color, quiet.coerceIn(0f, 1f)), 1f).copy(alpha = color.alpha)

internal fun materialGlass(color: Color, counter: Color): Color =
    if (oklabChroma(color) < .008f && oklabChroma(counter) < .008f) color
    else tintFill(color, counter, .13f).copy(alpha = color.alpha)

/** Physical window coordinates: layout direction does not move the room's lamp. */
internal fun opticalLightAlignment(light: FolioLight): BiasAbsoluteAlignment = BiasAbsoluteAlignment(
    light.sourceX.coerceIn(0f, 1f) * 2f - 1f,
    light.sourceY.coerceIn(0f, 1f) * 2f - 1f,
)

internal enum class OpticalProfile { ARTWORK, CONTROL, PANEL }

internal data class OpticalRecipe(val bend: Float, val displacement: Float, val diffusion: Float, val depth: Float)

internal fun opticalRecipe(profile: OpticalProfile,
    preferences: com.folio.reader.settings.MaterialPreferences = com.folio.reader.settings.MaterialPreferences()): OpticalRecipe {
    val original = when (profile) {
    OpticalProfile.ARTWORK -> OpticalRecipe(.30f, 4f, 5f, .40f)
    OpticalProfile.CONTROL -> OpticalRecipe(.52f, 6f, 14f, .58f)
    OpticalProfile.PANEL -> OpticalRecipe(.22f, 3f, 24f, .38f)
    }
    if (!preferences.enabled) return original
    val prefs = preferences.normalized()
    val matte = when (prefs.finish) {
        com.folio.reader.settings.MaterialFinish.CRYSTAL -> .65f
        com.folio.reader.settings.MaterialFinish.SMOKED -> 1.15f
        com.folio.reader.settings.MaterialFinish.OPAL -> 1.5f
    }
    return original.copy(
        bend = original.bend * (.55f + prefs.depth * .8f),
        displacement = original.displacement * (.45f + prefs.depth),
        diffusion = (original.diffusion * matte * (1.5f - prefs.clarity)).coerceIn(3f, 34f),
        depth = (.25f + prefs.depth * .65f).coerceIn(.25f, .9f),
    )
}
