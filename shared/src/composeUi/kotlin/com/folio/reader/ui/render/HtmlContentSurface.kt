package com.folio.reader.ui.render

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import com.folio.reader.model.Highlight
import com.folio.reader.model.ReadingPosition
import com.folio.reader.settings.ReaderSettings

/** Desktop chrome and native input share the browser's page-turn implementation. */
internal class ReaderPageNavigator {
    var onTurn: ((Int) -> Unit)? = null
    var onFocus: (() -> Unit)? = null
    fun turn(direction: Int) { onTurn?.invoke(direction) }
    fun focus() { onFocus?.invoke() }
}

internal val LocalReaderPageNavigator = staticCompositionLocalOf<ReaderPageNavigator?> { null }

/** Result from actual rendered-text Find, not from the search index's approximate location. */
internal val LocalReaderFindResult = staticCompositionLocalOf<((query: String, occurrence: Int, found: Boolean) -> Unit)?> { null }

internal fun readerFindMessage(message: String): Triple<String, Int, Boolean>? {
    val parts = message.split(':', limit = 5)
    if (parts.size != 5 || parts[0] != "folio-find" || parts[2] !in setOf("found", "missing")) return null
    val occurrence = parts[3].toIntOrNull()?.takeIf { it >= 0 } ?: return null
    val query = runCatching { java.net.URLDecoder.decode(parts[4], "UTF-8") }.getOrNull() ?: return null
    return Triple(query, occurrence, parts[2] == "found")
}

/**
 * Platform HTML surface. Android uses WebView so EPUB CSS and resources are
 * interpreted by a browser. Desktop uses the embedded JCEF Chromium runtime.
 * No Compose fallback — the browser owns rendering to preserve EPUB CSS/pagination.
 *
 * Continuous layout renders [sections] — one entry per chapter of the window —
 * as a single scrolling document (see [ContinuousEngine]); [windowed] is true
 * whenever the sections come from a chapter window, even a one-section one, and
 * false for plain single-section content like reflowed documents. The
 * [WindowOp] mutations let the host grow or trim the window on screen without a
 * reload.
 */
@Composable
expect fun HtmlContentSurface(
    sections: List<ReaderSection>,
    windowed: Boolean,
    anchorChapterId: String?,
    settings: ReaderSettings,
    position: ReadingPosition?,
    highlights: List<Highlight>,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onProgress: (Float) -> Unit,
    onPageChange: (Int, Int) -> Unit,
    /** Spine index of the section the viewport centre sits in (-1 when unknown). */
    onVisibleSection: (spineIndex: Int) -> Unit = {},
    onExtendForward: () -> Unit = {},
    onExtendBackward: () -> Unit = {},
    windowOp: WindowOp? = null,
    /** Acknowledges an applied window mutation, gating the next extension. */
    onWindowOpApplied: (nonce: Long) -> Unit = {},
    onChapterEnd: () -> Unit = {},
    onChapterStart: () -> Unit = {},
    onTap: () -> Unit = {},
    onLinkClick: ((String) -> Unit)?,
    onResolveResource: suspend (chapterHref: String, src: String) -> String?,
    /** Carries the section's chapter id: a windowed selection may sit in a chapter that is not the anchor. */
    onHighlightParagraph: ((chapterId: String, paragraphIndex: Int, selectedText: String) -> Unit)? = null,
    onSelectionChanged: ((chapterId: String, paragraphIndex: Int, selectedText: String?) -> Unit)? = null,
    clearSelectionRequest: Long? = null,
    seekRequest: Pair<Float, Long>? = null,
    seekTargetRequest: Pair<String, Long>? = null,
    /**
     * Fired on the first frame the chapter's text actually paints — the WebView's
     * onPageFinished (Android) / the main frame's onLoadEnd (desktop), not when the
     * HTML string is merely ready. The reader uses this to dissolve the morph cover
     * plate on real paint, closing the blank-paper gap between the two. May fire
     * more than once (e.g. reloads); callers should treat it as idempotent.
     */
    onContentReady: () -> Unit = {},
    onSelectionBounds: ((ReaderSelectionBounds?) -> Unit)? = null,
)

/**
 * True when the platform HTML surface is a heavyweight native window that paints
 * above anything Compose draws on top of it. The reader chrome must then reserve
 * its own space (bars/panels sit beside the page) instead of floating over it.
 */
expect fun htmlSurfaceOccludesOverlays(): Boolean
