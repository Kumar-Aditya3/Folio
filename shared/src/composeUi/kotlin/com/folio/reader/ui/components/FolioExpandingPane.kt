package com.folio.reader.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt

/** Measure the final panel once; only its material changes bounds, never its text or targets. */
@Composable
internal fun FolioExpandingPane(
    anchor: Rect?, progress: Float, material: Modifier, modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var origin by remember { mutableStateOf<Offset?>(null) }
    val source = anchor?.takeIf { it.width > 0f && it.height > 0f }
    val phase = if (source == null) 1f else progress.coerceIn(0f, 1f)
    Layout(modifier = modifier.onGloballyPositioned { origin = it.positionInWindow() },
        content = { Box(material); Box { content() } }) { measurables, constraints ->
        val body = measurables[1].measure(constraints)
        val from = source
        val width = ((from?.width ?: body.width.toFloat()) * (1f - phase) + body.width * phase)
            .roundToInt().coerceAtLeast(1)
        val height = ((from?.height ?: body.height.toFloat()) * (1f - phase) + body.height * phase)
            .roundToInt().coerceAtLeast(1)
        val glass = measurables[0].measure(Constraints.fixed(width, height))
        val x = if (from != null) ((from.left - (origin?.x ?: from.left)) * (1f - phase)).roundToInt() else 0
        val y = if (from != null) ((from.top - (origin?.y ?: from.top)) * (1f - phase)).roundToInt() else 0
        layout(body.width, body.height) {
            // Absolute placement: the anchor and window origin already use physical coordinates.
            glass.place(x, y)
            body.placeWithLayer(0, 0) {
                alpha = ((phase - .22f) / .78f).coerceIn(0f, 1f)
                clip = true
            }
        }
    }
}
