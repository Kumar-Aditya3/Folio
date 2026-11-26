package com.folio.reader.ui.library

import kotlin.math.floor

internal const val DEFAULT_COVER_SIZE = 106f
internal const val COVER_SIZE_KEY = "library.books.cover-size"

internal fun normalizedCoverSize(value: Float): Float =
    if (value.isFinite()) value.coerceIn(88f, 176f) else DEFAULT_COVER_SIZE

internal fun shelfColumnCount(width: Float, requestedSize: Float, spacing: Float, fontScale: Float): Int {
    if (!width.isFinite() || width <= 0f) return 1
    val typeScale = if (fontScale.isFinite()) fontScale.coerceIn(1f, 1.4f) else 1f
    val gap = if (spacing.isFinite()) spacing.coerceAtLeast(0f) else 16f
    val size = normalizedCoverSize(requestedSize) * typeScale
    val maximum = if (width < 560f) 3 else 8
    val minimum = if (width >= 320f && typeScale <= 1.3f) 2 else 1
    return floor((width + gap) / (size + gap)).toInt().coerceIn(minimum, maximum)
}
