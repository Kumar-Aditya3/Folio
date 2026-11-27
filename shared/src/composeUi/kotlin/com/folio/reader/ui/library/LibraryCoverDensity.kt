package com.folio.reader.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.folio.reader.ui.theme.FolioTokens
import kotlin.math.floor

internal const val DEFAULT_COVER_SIZE = 106f
internal const val COVER_SIZE_KEY = "library.books.cover-size"

// Null outside the Android Library body; zero restores the original full-width shelf.
internal val LocalLibraryCategoryReveal = compositionLocalOf<Float?> { null }

@Composable
internal fun libraryBodyStartGutter(normal: Dp): Dp = normal * (1f - (LocalLibraryCategoryReveal.current ?: 0f))

internal fun normalizedCoverSize(value: Float): Float =
    if (value.isFinite()) value.coerceIn(88f, 176f) else DEFAULT_COVER_SIZE

internal fun shelfColumnCount(
    width: Float,
    requestedSize: Float,
    spacing: Float,
    fontScale: Float,
): Int {
    if (!width.isFinite() || width <= 0f) return 1
    val typeScale = if (fontScale.isFinite()) fontScale.coerceIn(1f, 1.4f) else 1f
    val gap = if (spacing.isFinite()) spacing.coerceAtLeast(0f) else 16f
    val size = normalizedCoverSize(requestedSize) * typeScale
    val maximum = if (width < 560f) 3 else 8
    val minimum = if (width >= 320f && typeScale <= 1.3f) 2 else 1
    return floor((width + gap) / (size + gap)).toInt().coerceIn(minimum, maximum)
}

@Composable
internal fun bookShelfColumns(viewportWidth: Dp, coverSize: Float): Int {
    val gutter = FolioTokens.gutter
    val width = viewportWidth - libraryBodyStartGutter(gutter) - gutter
    return shelfColumnCount(width.value, coverSize, FolioTokens.space3.value, LocalDensity.current.fontScale)
}
