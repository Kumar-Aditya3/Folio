package com.folio.reader.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.*

/** Continuous superellipse shoulders for diffused panels. Optical lenses keep their exact rounded SDF. */
@Immutable
internal data class StudioContinuousShape(val original: Shape) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val outline = original.createOutline(size, layoutDirection, density)
        val radii = when {
            outline is Outline.Rounded -> floatArrayOf(outline.roundRect.topLeftCornerRadius.x,
                outline.roundRect.topRightCornerRadius.x, outline.roundRect.bottomRightCornerRadius.x,
                outline.roundRect.bottomLeftCornerRadius.x)
            original is FolioSoftShape -> with(density) {
                if (layoutDirection == LayoutDirection.Ltr) floatArrayOf(original.topStart.toPx(), original.topEnd.toPx(),
                    original.bottomEnd.toPx(), original.bottomStart.toPx())
                else floatArrayOf(original.topEnd.toPx(), original.topStart.toPx(), original.bottomStart.toPx(), original.bottomEnd.toPx())
            }
            else -> return outline
        }
        val w = size.width.coerceAtLeast(0f); val h = size.height.coerceAtLeast(0f)
        val fit = minOf(1f, w / (radii[0] + radii[1]).coerceAtLeast(1f), w / (radii[2] + radii[3]).coerceAtLeast(1f),
            h / (radii[0] + radii[3]).coerceAtLeast(1f), h / (radii[1] + radii[2]).coerceAtLeast(1f))
        val (tl, tr, br, bl) = radii.map { it.coerceAtLeast(0f) * fit }
        val path = Path()
        fun corner(cx: Float, cy: Float, radius: Float, start: Double) {
            for (step in 1..32) {
                val angle = start + PI / 2 * step / 32
                val c = cos(angle); val s = sin(angle)
                val x = cx + radius * (sign(c) * abs(c).pow(.5)).toFloat()
                val y = cy + radius * (sign(s) * abs(s).pow(.5)).toFloat()
                path.lineTo(x.coerceIn(0f, w), y.coerceIn(0f, h))
            }
        }
        path.moveTo(tl, 0f); path.lineTo(w - tr, 0f); corner(w - tr, tr, tr, -PI/2)
        path.lineTo(w, h - br); corner(w - br, h - br, br, 0.0)
        path.lineTo(bl, h); corner(bl, h - bl, bl, PI/2)
        path.lineTo(0f, tl); corner(tl, tl, tl, PI)
        path.close()
        return Outline.Generic(path)
    }
}

@Composable
internal fun rememberStudioShape(original: Shape): Shape {
    val enabled = LocalMaterialPreferences.current.enabled
    return remember(original, enabled) { if (enabled) StudioContinuousShape(original) else original }
}
