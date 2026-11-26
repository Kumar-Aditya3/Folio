package com.folio.reader.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.unit.dp
import com.folio.reader.settings.MaterialBackground
import kotlinx.coroutines.delay
import kotlin.math.*
import kotlin.time.TimeSource

/** Portable production artwork. The same painter runs in the workbench and render checks. */
@Composable
internal fun FolioStudioField(background: MaterialBackground, modifier: Modifier = Modifier,
    emphasis: Float = 1f, preview: Boolean = false, animate: Boolean = true) {
    val motion = LocalMotion.current
    val visible = rememberFolioFieldVisible() && LocalFolioWindowVisible.current
    val moving = animate && visible && rememberMotionEnabled() && !motion.reduced && emphasis > 0f && motion.fieldSpeedFactor > 0f
    val time = remember(background) { mutableFloatStateOf(0f) }
    LaunchedEffect(background, moving, motion.fieldSpeedFactor, preview) {
        if (!moving) return@LaunchedEffect
        val start = time.floatValue
        val mark = TimeSource.Monotonic.markNow()
        while (true) {
            delay(if (preview) 67L else 50L)
            time.floatValue = start + mark.elapsedNow().inWholeMilliseconds / 1000f * motion.fieldSpeedFactor
        }
    }
    val colors = FolioTheme.colors
    val atmosphere = FolioTheme.atmosphere
    val paint = remember(colors, atmosphere.fieldTop, atmosphere.fieldBottom, atmosphere.pools, motion.fieldIntensityFactor) {
        studioFieldPaint(colors, atmosphere.fieldTop, atmosphere.fieldBottom, atmosphere.pools, motion.fieldIntensityFactor)
    }
    StudioFieldArtwork(background, paint, { time.floatValue },
        motion.fieldScaleFactor.coerceIn(.5f, 2f), LocalFolioLight.current ?: FolioLight.Default,
        emphasis, modifier)
}

/** Animation color belongs to the theme and Animation intensity, independently of glass tint. */
internal fun studioFieldPaint(colors: FolioColors, top: Color, bottom: Color,
    pools: List<Color>, intensity: Float): OpticalFieldPaint = opticalFieldPaint(colors, top, bottom, pools, intensity)

@Composable
internal fun StudioFieldArtwork(background: MaterialBackground, paint: OpticalFieldPaint,
    seconds: () -> Float, scale: Float, light: FolioLight, emphasis: Float = 1f,
    modifier: Modifier = Modifier) {
    Box(modifier.clipToBounds().drawWithCache {
        val ground = Brush.verticalGradient(listOf(paint.top, paint.bottom))
        onDrawBehind {
            clipRect {
                drawRect(ground)
                if (emphasis <= 0f || size.minDimension <= 0f) return@clipRect
                val t = seconds()
                // Working screens soften the composition without making its structure disappear.
                val a = .65f + .35f * emphasis.coerceIn(0f, 1f)
                when (background) {
                    MaterialBackground.PRISMATIC -> prismLight(paint, t, scale, light, a)
                    MaterialBackground.CAUSTICS -> causticSheet(paint, t, scale, light, a)
                    MaterialBackground.INTERFERENCE -> interferenceArcs(paint, t, scale, light, a)
                    MaterialBackground.ECLIPSE -> eclipseLight(paint, t, scale, light, a)
                    MaterialBackground.EXISTING -> Unit
                }
            }
        }
    })
}

private fun DrawScope.prismLight(p: OpticalFieldPaint, t: Float, scale: Float, light: FolioLight, a: Float) {
    val x = size.width * (.30f + .38f * sin(t * .55f))
    val width = size.width * .62f * scale
    rotate(-24f + light.sourceX * 12f, center) {
        drawRect(Brush.horizontalGradient(listOf(Color.Transparent, p.first.copy(alpha = .78f * a),
            p.light.copy(alpha = .58f * a), Color.Transparent), x, x + width),
            Offset(x, -size.height), Size(width, size.height * 3f))
        val edge = x + width * (.64f + .06f * sin(t * .35f))
        val split = width * .12f
        drawRect(Brush.horizontalGradient(listOf(Color.Transparent, p.second.copy(alpha = .90f * a),
            p.first.copy(alpha = .65f * a), Color.Transparent), edge, edge + split),
            Offset(edge, -size.height), Size(split, size.height * 3f))
    }
}

private fun DrawScope.causticSheet(p: OpticalFieldPaint, t: Float, scale: Float, light: FolioLight, a: Float) {
    rotate((light.sourceX - .5f) * 24f, center) {
        val count = (6f / scale).roundToInt().coerceIn(4, 9)
        for (family in 0..1) for (line in -1..count) {
            val path = Path()
            for (step in 0..40) {
                val across = step / 40f
                val sway = sin(across * 7f + t * .72f + line * .63f) * .06f +
                    sin(across * 3f - t * .43f + line * .41f) * .045f
                val band = line.toFloat() / count + sway
                val x = if (family == 0) across * size.width else band * size.width
                val y = if (family == 0) band * size.height else across * size.height
                if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, p.first.copy(alpha = .25f * a), style = Stroke(15.dp.toPx()))
            drawPath(path, p.light.copy(alpha = .35f * a), style = Stroke(5.dp.toPx()))
            drawPath(path, p.second.copy(alpha = .40f * a), style = Stroke(1.6.dp.toPx()))
        }
    }
}

private fun DrawScope.interferenceArcs(p: OpticalFieldPaint, t: Float, scale: Float, light: FolioLight, a: Float) {
    val pitch = maxOf(22.dp.toPx(), size.minDimension * .10f * scale)
    for (family in 0..1) {
        val anchor = Offset(size.width * (if (family == 0) light.sourceX - .25f else 1.22f - light.sourceX * .2f),
            size.height * (.4f + .19f * sin(t * .35f + family * 1.8f)))
        val drift = t * pitch * (if (family == 0) .36f else -.30f)
        val phase = ((drift % pitch) + pitch) % pitch
        val count = (size.maxDimension * 1.7f / pitch).roundToInt().coerceAtMost(34)
        for (index in 1..count) {
            val radius = index * pitch + phase
            val color = if (family == 0) p.first else p.second
            drawOval(color.copy(alpha = .42f * a), Offset(anchor.x - radius, anchor.y - radius * 1.13f),
                Size(radius * 2f, radius * 2.26f), style = Stroke(2.2.dp.toPx()))
        }
    }
}

private fun DrawScope.eclipseLight(p: OpticalFieldPaint, t: Float, scale: Float, light: FolioLight, a: Float) {
    val radius = size.minDimension * (.44f + .05f * scale)
    val center = Offset(size.width * (.50f + .08f * sin(t * .31f)),
        size.height * (.48f + .12f * cos(t * .39f)))
    val orbit = Offset(cos(t * .58f + light.sourceX) * radius * .68f,
        sin(t * .58f + light.sourceY) * radius * .68f)
    drawCircle(Brush.radialGradient(listOf(p.light.copy(alpha = .68f * a), p.first.copy(alpha = .85f * a),
        Color.Transparent), center, radius * 1.25f), radius * 1.25f, center)
    drawCircle(p.first.copy(alpha = .76f * a), radius, center)
    drawCircle(Brush.verticalGradient(listOf(p.top, p.bottom), 0f, size.height), radius * .96f, center + orbit)
    drawCircle(p.second.copy(alpha = .55f * a), radius * .96f, center + orbit, style = Stroke(1.2.dp.toPx()))
}
