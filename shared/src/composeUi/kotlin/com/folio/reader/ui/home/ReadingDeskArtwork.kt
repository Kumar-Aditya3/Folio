package com.folio.reader.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.folio.reader.ui.components.FolioArtwork
import com.folio.reader.ui.components.FolioArtworkField
import com.folio.reader.ui.theme.MotionKey
import com.folio.reader.ui.theme.rememberMotionAnimation
import kotlin.math.abs

internal fun deskArtworkWeight(index: Int, position: Float, count: Int): Float =
    (1f - abs(shelfRelative(index, position, count))).coerceIn(0f, 1f)

@Composable
internal fun ReadingDeskArtwork(items: List<ReadingNowItem>, controller: RevolvingShelfState,
    animated: Boolean, enabled: Boolean, modifier: Modifier = Modifier) {
    val strength by animateFloatAsState(if (animated && controller.moving) .34f else .52f,
        animationSpec = if (animated) rememberMotionAnimation<Float>(MotionKey.ShelfFadeSwap) else snap(),
        label = "deskArtworkEmphasis")
    FolioArtworkField(items.map { FolioArtwork(it.shelfKey(), it.coverPath,
        it.sourceId.takeIf { _ -> it.kind == HomeItemKind.MANGA }, it.thumbnailUrl) },
        weight = { deskArtworkWeight(it, controller.position, items.size) },
        offset = { shelfRelative(it, controller.position, items.size) },
        // Keep the travelling artwork visible without flooding the glass with cover colour.
        animated = animated, enabled = enabled, strength = strength, modifier = modifier)
}
