package com.folio.reader.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/**
 * The app's living-background **field**: a different [Mirage](https://github.com/AndroidPoet/mirage)
 * AGSL shader per theme, chosen for that theme's concept by [folioFieldKindFor] and fed that
 * theme's own palette.
 *
 * ## Why a composable and not a `Modifier`
 *
 * The field used to be a `Modifier` that compiled a hand-rolled AGSL string in a draw cache. The
 * Mirage shaders are *composables* ([io.androidpoet.mirage] exposes `Metaballs`, `Warp`, … as
 * `@Composable` surfaces), so the field is now a composable layer placed behind the content rather
 * than a modifier in the chain. The caller stacks it over the fallback ramp (see
 * [FolioThemeBackground]); where the shader runs it is opaque and covers that fallback edge to
 * edge, and where it cannot run it draws nothing and the fallback shows through.
 *
 * ## Richness, not brightness
 *
 * Every family is fed the theme's authored, full-chroma pools and accents and composites by
 * blending (never additive `Plus`), so the field keeps the palette's chroma instead of climbing
 * toward white — the "rich, not merely bright" discipline the previous field kept failing.
 *
 * ## Motion and the capability gate
 *
 * Mirage is AGSL, so it is Android 33+ only; the desktop/Skiko face and pre-33 Android draw
 * nothing ([folioThemeFieldSupported] is false there) and the fallback stands alone. When
 * [animate] is false the shader is handed `speed = 0`, which freezes it at zero per-frame cost —
 * the same picture, still — rather than being removed, so reduce-motion still shows the theme's
 * field.
 *
 * @param kind which Mirage family to paint (resolved from the pack id).
 * @param top the field ramp's top colour ([FolioAtmosphere.fieldTop]).
 * @param bottom the field ramp's bottom colour ([FolioAtmosphere.fieldBottom]).
 * @param pools the theme's authored aurora hues, with the screen's emphasis applied.
 * @param accents the theme's primary/secondary/tertiary accents, for families that read best
 *   from the loud end of the palette.
 * @param isDark which face we are on.
 * @param animate false parks the drift (reduce-motion).
 */
@Composable
expect fun FolioThemeField(
    kind: FolioFieldKind,
    top: Color,
    bottom: Color,
    pools: List<Color>,
    accents: List<Color>,
    isDark: Boolean,
    animate: Boolean,
    vibrancy: Float = VIBRANCY_NEUTRAL,
    modifier: Modifier = Modifier,
)

/** Whether the Mirage field can draw on this platform: Android API 33+ only. */
expect fun folioThemeFieldSupported(): Boolean

/** A closed, backdrop-toned colour loop for large facets and revolving panels. */
internal fun folioFacetedFieldPalette(
    back: Color,
    pools: List<Color>,
    accents: List<Color>,
    colourShare: Float,
): List<Color> {
    val share = colourShare.coerceIn(0f, 1f)
    if (share == 0f) return List(4) { back }
    // Ambient lights are designed to coexist; foreground/status accents are not large fills.
    val sources = pools.take(2).ifEmpty { accents.take(2) }
    val first = mixOklab(back, sources.firstOrNull() ?: back, share)
    val second = mixOklab(back, sources.getOrNull(1) ?: sources.firstOrNull() ?: back, share)
    // Bridge both directions so wrapping the shader's palette never jumps between distant hues.
    return listOf(first, mixOklab(first, second, 0.4f), second, mixOklab(first, second, 0.6f))
}

/**
 * The whole ground plane, stacked. The fallback ramp-plus-bloom field is painted first as the
 * universal base; the per-theme Mirage shader is layered opaquely over it when the platform can
 * run it, keyed on the live [LocalFolioPackId] so each theme paints its own animation. One call,
 * placed once behind every screen (see `MainActivity` / desktop `Main`).
 */
@Composable
fun FolioThemeBackground(modifier: Modifier = Modifier, emphasis: Float = 1f) {
    val atmo = FolioTheme.atmosphere
    val colors = FolioTheme.colors
    val packId = LocalFolioPackId.current
    val overrides = LocalFolioFieldOverrides.current
    val choice = folioFieldChoiceFor(packId, overrides)
    val motion = LocalMotion.current
    val layer = folioFieldLayer(choice, folioThemeFieldSupported(), LocalFolioWindowVisible.current && rememberFolioFieldVisible(),
        motion.fieldIntensityFactor * emphasis)
    val animate = layer != FolioFieldLayer.Ramp && !folioFieldPaused() && rememberMotionEnabled() &&
        !motion.reduced && motion.fieldSpeedFactor > 0f
    val kind = (choice as? FolioFieldChoice.Animated)?.kind
    Box(modifier) {
        // Always paint the stock ramp; a compatibility field is the only moving fallback.
        Box(
            Modifier.fillMaxSize().folioSilkBackground(
                forceStatic = layer != FolioFieldLayer.Fallback || !animate,
                blooms = layer == FolioFieldLayer.Fallback ||
                    (layer == FolioFieldLayer.Field && kind?.coversGroundPlane() == false),
                emphasis = emphasis * motion.fieldIntensityFactor,
            )
        )
        if (layer == FolioFieldLayer.Field && kind != null) {
            val fieldPools = remember(atmo.pools, atmo.fieldTop, emphasis) {
                folioFieldPaletteAtEmphasis(atmo.pools, atmo.fieldTop, emphasis)
            }
            val fieldAccents = remember(colors, atmo.fieldTop, emphasis) {
                folioFieldPaletteAtEmphasis(listOf(colors.primary, colors.secondary, colors.tertiary), atmo.fieldTop, emphasis)
            }
            val materialBackground = kind.materialBackground()
            if (materialBackground != null) FolioStudioField(materialBackground, Modifier.fillMaxSize(), emphasis, animate = animate)
            else if (kind.isOpticalField()) FolioOpticalField(kind, atmo.fieldTop, atmo.fieldBottom,
                fieldPools, animate, emphasis, Modifier.fillMaxSize())
            else
            FolioThemeField(
                kind = kind,
                top = atmo.fieldTop,
                bottom = atmo.fieldBottom,
                pools = fieldPools,
                accents = fieldAccents,
                isDark = atmo.isDark,
                animate = animate,
                vibrancy = atmo.vibrancy,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

internal enum class FolioFieldLayer { Ramp, Fallback, Field }

internal fun folioFieldLayer(choice: FolioFieldChoice, shaderSupported: Boolean, visible: Boolean, intensity: Float): FolioFieldLayer {
    if (!visible || !(intensity > 0f) || choice !is FolioFieldChoice.Animated) return FolioFieldLayer.Ramp
    val kind = choice.kind
    return if (shaderSupported || kind.isOpticalField() || kind.materialBackground() != null) FolioFieldLayer.Field
    else FolioFieldLayer.Fallback
}

/** Quiet working surfaces without another full-screen compositing layer. */
internal fun folioFieldPaletteAtEmphasis(palette: List<Color>, ground: Color, emphasis: Float): List<Color> {
    val share = emphasis.coerceIn(0f, 1f)
    return when (share) {
        1f -> palette
        0f -> palette.map { ground }
        else -> palette.map { mixOklab(ground, it, share) }
    }
}
