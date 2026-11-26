package com.folio.reader.ui.theme

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.dp
import com.folio.reader.settings.*
import com.folio.reader.ui.components.CoverLight
import com.folio.reader.ui.components.LocalGlassCapabilities
import com.folio.reader.ui.components.shapePath
import kotlin.math.*

val LocalMaterialPreferences = compositionLocalOf { MaterialPreferences() }
/** Navigation keeps its functional glass; decorative absorption never outlines its envelope. */
internal val LocalMaterialEdgeTint = compositionLocalOf { true }
internal val LocalMaterialLightScene = compositionLocalOf<MaterialLightScene?> { null }

/** Color comes from the theme unless a reader explicitly selects a dye. */
internal fun studioPigment(colors: FolioColors, preferences: MaterialPreferences): Color = when (preferences.pigment) {
    MaterialPigment.THEME -> colors.primaryAccent
    MaterialPigment.JADE -> Color(0xFF3F9279)
    MaterialPigment.PLUM -> Color(0xFF9467AA)
    MaterialPigment.GRAPHITE -> Color(0xFFAA8754)
    MaterialPigment.MARINE -> Color(0xFF528BAC)
}

internal fun studioGlassPigment(colors: FolioColors, settings: MaterialPreferences): Color {
    val source = studioPigment(colors, settings)
    val amount = settings.color.coerceIn(0f, 1f)
    return if (amount >= 1f) source else mixOklab(desaturate(source, 1f), source, amount)
}

internal data class MaterialEmitter(val bounds: Rect, val light: CoverLight, val coordinates: LayoutCoordinates? = null)
internal data class MaterialIllumination(val corners: List<Color>, val detail: Float, val strength: Float)

/** Entries belong to composed covers and are removed on disposal; scrolling only invalidates draws. */
@Stable
internal class MaterialLightScene {
    internal val emitters = mutableStateMapOf<Any, MaterialEmitter>()

    fun illumination(bounds: Rect, fallback: Color): MaterialIllumination {
        val center = bounds.center
        val candidates = emitters.values.mapNotNull { emitter ->
            val coordinates = emitter.coordinates
            if (coordinates != null && !coordinates.isAttached) return@mapNotNull null
            // Reading the composed transform here also follows the revolving shelf's layer motion.
            val source = coordinates?.boundsInRoot() ?: emitter.bounds
            if (source.width <= 0f || source.height <= 0f) return@mapNotNull null
            val dx = maxOf(source.left - center.x, 0f, center.x - source.right)
            val dy = maxOf(source.top - center.y, 0f, center.y - source.bottom)
            val reach = maxOf(source.width, source.height, bounds.height, 48f) * 2.4f
            (if (source == emitter.bounds) emitter else emitter.copy(bounds = source)) to
                (1f - hypot(dx, dy) / reach).coerceIn(0f, 1f)
        }.filter { it.second > 0f }.sortedByDescending { it.second }.take(3)
        if (candidates.isEmpty()) return MaterialIllumination(List(4) { fallback }, 0f, 0f)
        val sum = candidates.sumOf { it.second.toDouble() }.toFloat().coerceAtLeast(.001f)
        val corners = List(4) { corner ->
            var result = fallback
            var accumulated = .28f
            for ((emitter, weight) in candidates) {
                // A pane sees the nearest portion of a cover; sampling stays spatial as it passes.
                val point = when (corner) {
                    0 -> bounds.topLeft; 1 -> bounds.topRight; 2 -> bounds.bottomRight; else -> bounds.bottomLeft
                }
                val x = ((point.x - emitter.bounds.left) / emitter.bounds.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
                val y = ((point.y - emitter.bounds.top) / emitter.bounds.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
                val top = mixOklab(emitter.light.topLeft, emitter.light.topRight, x)
                val bottom = mixOklab(emitter.light.bottomLeft, emitter.light.bottomRight, x)
                val color = mixOklab(top, bottom, y)
                result = mixOklab(result, color, weight / (accumulated + weight))
                accumulated += weight
            }
            result
        }
        return MaterialIllumination(corners,
            candidates.sumOf { (it.first.light.detail * it.second).toDouble() }.toFloat() / sum,
            candidates.maxOf { it.second })
    }
}

/** Attach only to artwork, never to glass; prevents capture/lighting feedback cycles. */
@Composable
internal fun Modifier.studioLightSource(light: CoverLight?): Modifier {
    val scene = LocalMaterialLightScene.current ?: return this
    if (light == null) return this
    val token = remember { Any() }
    DisposableEffect(scene, token) { onDispose { scene.emitters.remove(token) } }
    SideEffect { scene.emitters[token]?.let { if (it.light != light) scene.emitters[token] = it.copy(light = light) } }
    return onGloballyPositioned { coordinates ->
        val bounds = coordinates.boundsInRoot()
        if (coordinates.isAttached) scene.emitters[token] = MaterialEmitter(bounds, light, coordinates)
        else scene.emitters.remove(token)
    }
}

/** Beer-style absorption budget: increasing thickness concentrates pigment into a narrow edge. */
internal fun materialEdgeAbsorption(depth: Float, pigment: Float): Float =
    (1f - exp(-(.45f + 1.7f * depth.coerceIn(0f, 1f)) * pigment.coerceIn(0f, 1f))) * .72f

internal fun materialAdaptiveVeil(detail: Float, clarity: Float): Float =
    (.025f + detail.coerceIn(0f, 1f) * (.09f + .07f * clarity.coerceIn(0f, 1f))).coerceAtMost(.18f)

/** No text displacement. The body veil precedes content; absorption/reflections occupy its edge. */
@Composable
internal fun Modifier.studioGlassFinish(shape: Shape, base: Color, reader: Boolean = false): Modifier {
    val prefs = LocalMaterialPreferences.current
    if (!prefs.enabled || !LocalMaterialEdgeTint.current || !LocalGlassCapabilities.current.specular) return this
    val colors = FolioTheme.colors
    val pigment = studioGlassPigment(colors, prefs)
    val scene = if (reader) null else LocalMaterialLightScene.current
    val lamp = LocalFolioLight.current ?: FolioLight.Default
    val sheen = folioSheenGain()
    val bounds = remember { mutableStateOf(Rect.Zero) }
    val absorption = materialEdgeAbsorption(prefs.depth, prefs.color)
    return onGloballyPositioned { bounds.value = it.boundsInRoot() }.drawWithCache {
        val path = shapePath(shape)
        val edge = (1f + prefs.depth * 2.2f).dp.toPx().coerceAtMost(size.minDimension * .12f)
        val radius = size.maxDimension.coerceAtLeast(1f) * .9f
        val anchors = listOf(Offset.Zero, Offset(size.width, 0f), Offset(size.width, size.height), Offset(0f, size.height))
        val lampPoint = Offset(size.width * lamp.sourceX, size.height * lamp.sourceY)
        onDrawWithContent {
            val light = scene?.illumination(bounds.value, pigment) ?: MaterialIllumination(List(4) { pigment }, 0f, 0f)
            clipPath(path) {
                // Coarse cover detail is sampled once during decode, never with GPU readback.
                drawPath(path, base.copy(alpha = materialAdaptiveVeil(light.detail, prefs.clarity)))
            }
            drawContent()
            clipPath(path) {
                for (index in 0..3) {
                    val color = mixOklab(pigment, light.corners[index], .62f * light.strength * prefs.color)
                    drawPath(path, Brush.radialGradient(listOf(color.copy(alpha = absorption * .60f), Color.Transparent),
                        center = anchors[index], radius = radius), style = Stroke(edge * 2f))
                }
                val soft = prefs.finish != MaterialFinish.CRYSTAL
                val highlight = mixOklab(pigment, colors.onSurface, if (luminanceOf(base) < .5f) .50f else .15f)
                drawPath(path, Brush.radialGradient(listOf(highlight.copy(alpha = .34f * sheen), Color.Transparent),
                    center = lampPoint, radius = radius * if (soft) 1.3f else .68f),
                    style = Stroke(if (soft) edge * 1.35f else .85.dp.toPx()))
                if (prefs.finish == MaterialFinish.OPAL) {
                    drawPath(path, Brush.linearGradient(listOf(pigment.copy(alpha = .16f * sheen),
                        mixOklab(desaturate(colors.secondaryAccent, 1f), colors.secondaryAccent, prefs.color)
                            .copy(alpha = .09f * sheen), Color.Transparent)), style = Stroke(edge * 2.8f))
                }
            }
        }
    }
}

/** Concentric insets keep their band width; zero never becomes a negative corner. */
internal fun materialInsetCorner(outer: Float, inset: Float): Float = (outer - inset).coerceAtLeast(0f)

internal fun materialMotionDuration(milliseconds: Int, factor: Float): Int =
    if (!factor.isFinite() || factor <= 0f) 0 else (milliseconds / factor).roundToInt().coerceIn(0, 2000)

@Composable
internal fun materialDuration(milliseconds: Int, channel: MotionChannel = MotionChannel.CHROME): Int =
    if (LocalMotion.current.reduced || !rememberMotionEnabled()) 0
    else materialMotionDuration(milliseconds, LocalMotionPreferences.current.factorFor(channel))

/** The outside-only shadow cannot show through transparent glass as an inset dark rectangle. */
@Composable
internal fun Modifier.studioGlassShadow(shape: Shape): Modifier {
    val prefs = LocalMaterialPreferences.current
    if (!prefs.enabled || !LocalMaterialEdgeTint.current || !LocalGlassCapabilities.current.specular || prefs.depth <= 0f) return this
    val colors = FolioTheme.colors
    val pigment = studioGlassPigment(colors, prefs)
    val scene = LocalMaterialLightScene.current
    val lamp = LocalFolioLight.current ?: FolioLight.Default
    val bounds = remember { mutableStateOf(Rect.Zero) }
    return onGloballyPositioned { bounds.value = it.boundsInRoot() }.drawWithCache {
        val path = shapePath(shape)
        val dx = (0.5f - lamp.sourceX) * 14.dp.toPx() * prefs.depth
        val dy = (0.5f - lamp.sourceY) * 18.dp.toPx() * prefs.depth
        onDrawBehind {
            val local = scene?.illumination(bounds.value, pigment)
            val dye = mixOklab(pigment, local?.corners?.get(2) ?: pigment, .45f * (local?.strength ?: 0f) * prefs.color)
            clipPath(path, ClipOp.Difference) {
                translate(dx, dy) {
                    for (index in 1..4) drawPath(path, dye.copy(alpha = .035f * prefs.depth / index),
                        style = Stroke((index * 3f).dp.toPx()))
                }
            }
        }
    }
}
