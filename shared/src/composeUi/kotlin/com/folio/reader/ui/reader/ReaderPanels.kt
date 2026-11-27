@file:OptIn(ExperimentalSharedTransitionApi::class)

package com.folio.reader.ui.reader

import com.folio.reader.ui.components.folioPaper
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folio.reader.model.Bookmark
import com.folio.reader.model.BookTocRow
import com.folio.reader.model.Highlight
import com.folio.reader.model.Note
import com.folio.reader.model.activeTocIndex
import com.folio.reader.settings.ReaderSettings
import com.folio.reader.settings.normalized
import com.folio.reader.ui.components.FolioSharedKeys
import com.folio.reader.ui.components.EmptyState
import com.folio.reader.ui.components.FolioEyebrow
import com.folio.reader.ui.components.folioVeil
import com.folio.reader.ui.components.glassPanel
import com.folio.reader.ui.components.rememberFolioSheetMorphShape
import com.folio.reader.ui.components.rememberLegibleAccent
import com.folio.reader.ui.components.sharedTextOrNoop
import com.folio.reader.ui.theme.FolioTheme
import com.folio.reader.ui.theme.FolioTokens
import com.folio.reader.ui.theme.readerPanelVeilAlpha
import com.folio.reader.ui.theme.readerPanelAlpha
import com.folio.reader.ui.theme.readerVeilAlpha

/** Shared reader preference resolution for the embedded-page overlay host. */
@Composable
internal fun readerOverlayColors(): com.folio.reader.ui.render.OverlayColors {
    val colors = FolioTheme.colors
    fun Color.hex(): String = "#" + this.toArgb().toUInt().toString(16).padStart(8, '0').drop(2)
    return com.folio.reader.ui.render.OverlayColors(
        bg = colors.surface.hex(), fg = colors.onSurface.hex(), accent = colors.primary.hex(),
        surface = colors.surfaceVariant.hex(),
        isDark = colors.background.red * .2126f + colors.background.green * .7152f + colors.background.blue * .0722f < .45f,
        // CSS backdrop-filter can diffuse the embedded page itself.
        veilAlpha = readerPanelAlpha(FolioTheme.readerVeilAlpha, canBlur = true),
        sheen = com.folio.reader.ui.theme.folioSheenGain(),
    )
}

private fun Int.argbHex(): String = "#" + toUInt().toString(16).padStart(8, '0').drop(2)

/**
 * Builds the page-side glass overlay HTML for platforms whose embedded browser
 * occludes Compose overlays; null everywhere else. Mirrors which panel is open.
 */
internal fun readerOverlayHtml(
    occludes: Boolean,
    showReaderPanel: Boolean,
    showToc: Boolean,
    showAnnotations: Boolean,
    noteDraftFor: String?,
    settings: ReaderSettings,
    tocEntries: List<BookTocRow>,
    currentChapterIndex: Int,
    currentFraction: Float,
    bookmarks: List<Bookmark>,
    highlights: List<Highlight>,
    notes: List<Note>,
    quickFontNames: List<String>,
    readerThemePreset: com.folio.reader.settings.Theme,
    overlayColors: com.folio.reader.ui.render.OverlayColors,
    chapterLabel: (spineIndex: Int?, chapterId: String?) -> String
): String? = when {
    !occludes -> null
    showReaderPanel -> com.folio.reader.ui.render.OverlayUi.settings(
        fontSize = settings.fontSize,
        lineHeight = settings.lineHeight,
        margin = settings.margins.left,
        fontFamily = settings.fontFamily,
        fontOptions = quickFontNames,
        themeId = settings.themeId,
        layoutMode = settings.layoutMode.normalized.name,
        themes = com.folio.reader.settings.Theme.PICKER.map { t ->
            com.folio.reader.ui.render.OverlayUi.ThemeSwatch(
                id = t.id,
                name = t.name,
                background = t.background.argbHex(),
                ink = t.primaryText.argbHex(),
            )
        },
        highlightColors = readerThemePreset.highlightColors.map { it.argbHex() },
        highlightIndex = settings.highlightColorIndex,
        c = overlayColors
    )
    showToc -> com.folio.reader.ui.render.OverlayUi.toc(
        entries = tocEntries,
        current = currentChapterIndex,
        currentFraction = currentFraction,
        c = overlayColors
    )
    noteDraftFor != null -> {
        val hl = highlights.firstOrNull { it.id == noteDraftFor }
        com.folio.reader.ui.render.OverlayUi.noteComposer(
            highlightId = noteDraftFor ?: "",
            quote = hl?.selectedText?.take(280) ?: "",
            existing = hl?.noteId?.let { nid -> notes.firstOrNull { it.id == nid }?.content } ?: "",
            c = overlayColors
        )
    }

    showAnnotations -> com.folio.reader.ui.render.OverlayUi.annotations(
        bookmarks = bookmarks.map {
            com.folio.reader.ui.render.OverlayUi.AnnotationRow("bm", it.id, it.label?.takeIf { l -> l.isNotBlank() } ?: "Bookmark", chapterLabel(it.spineIndex, it.chapterId))
        },
        highlights = highlights.filter { !it.isDeleted }.map { h ->
            com.folio.reader.ui.render.OverlayUi.AnnotationRow(
                kind = "hl", id = h.id,
                title = h.selectedText.take(80).ifBlank { "(highlight)" },
                sub = chapterLabel(h.spineIndex, h.chapterId),
                note = h.noteId?.let { nid -> notes.firstOrNull { it.id == nid && !it.isDeleted }?.content },
                noteId = h.noteId,
                canNote = true
            )
        },
        // Only notes no highlight owns; linked ones render under their highlight.
        notes = notes.filter { n -> highlights.none { it.noteId == n.id } }.map {
            com.folio.reader.ui.render.OverlayUi.AnnotationRow("nt", it.id, it.content.take(80).ifBlank { "(note)" }, chapterLabel(it.spineIndex, it.chapterId))
        },
        c = overlayColors
    )
    else -> null
}

@Composable
fun TOCSidebar(
    entries: List<BookTocRow>,
    currentIndex: Int,
    currentFraction: Float,
    onChapterClick: (BookTocRow) -> Unit,
    onDismiss: () -> Unit
) {
    // Glass, because it sits over the page. A 26dp leading sweep so the panel
    // reads as sliding in from the edge rather than being pasted on. §16: the
    // sweep enters reading as a capsule and settles to 26dp.
    val tocShape = rememberFolioSheetMorphShape(
        RoundedCornerShape(topStart = FolioTokens.radiusSheetSweep, bottomStart = FolioTokens.radiusSheetSweep)
    )
    // Monochromatic palettes put `primary` within a hair of `surface`, so the
    // current-chapter marker has to pass the contrast guard rather than trust the
    // raw accent. Each theme keeps its own hue; only unreadable values move.
    val accent = rememberLegibleAccent(FolioTheme.colors.primary)
    Column(
        modifier = Modifier
            .readerPanelBody()
    ) {
        if (!LocalReaderWorkspace.current) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 4.dp, top = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
                Text(
                    "Contents",
                    style = FolioTheme.typography.titleMedium,
                    color = FolioTheme.colors.onSurface
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Close",
                        tint = FolioTheme.colors.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            HorizontalDivider(color = FolioTheme.colors.outlineVariant)

        }
            // The row that contains a chapter. Navigation names only some of the spine
            // files, so the active row is the last one that starts at or before the
            // position on screen — for heading-less books several rows share one spine
            // file, so the within-chapter fraction breaks the tie (see activeTocIndex).
            val activeRow = entries.activeTocIndex(currentIndex, currentFraction)
            val initialScrollIndex = (activeRow - 1).coerceAtLeast(0)
            // Positioned on open only. While the panel stays open the list belongs
            // to the user — re-scrolling on chapter changes is what made it jump.
            val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialScrollIndex)

            LazyColumn(state = listState, modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = readerImeBottomPadding())) {
                itemsIndexed(entries, key = { _, row -> "${row.chapterIndex}:${row.paragraph}:${row.title}" }) { index, row ->
                    val isCurrent = index == activeRow
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onChapterClick(row) }
                            // The current row gets a wash of its own so the state is
                            // visible without relying on the 3dp marker alone.
                            .background(
                                if (isCurrent) accent.copy(alpha = 0.12f) else Color.Transparent
                            )
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ReaderLocationLabel("${index + 1}".padStart(2, '0'), Modifier.width(34.dp))
                        Text(row.title, maxLines = 3, overflow = TextOverflow.Ellipsis,
                            style = FolioTheme.typography.titleSmall,
                            color = if (isCurrent) accent else FolioTheme.colors.onSurface,
                            modifier = Modifier.weight(1f))
                        if (isCurrent) Box(Modifier.padding(start = 8.dp).size(5.dp)
                            .background(FolioTheme.colors.accentProgress, androidx.compose.foundation.shape.CircleShape))
                    }
                }
            }
        }
}

@Composable
fun AnnotationsSidebar(
    bookmarks: List<Bookmark>,
    highlights: List<Highlight>,
    notes: List<Note>,
    onDismiss: () -> Unit,
    onRemoveBookmark: (String) -> Unit,
    onRemoveHighlight: (String) -> Unit,
    onRemoveNote: (String) -> Unit,
    onSetHighlightNote: (highlightId: String, content: String) -> Unit = { _, _ -> },
    chapterLabel: (spineIndex: Int?, chapterId: String?) -> String = { spine, _ -> "Spine ${(spine ?: 0) + 1}" },
    onJump: (kind: String, id: String) -> Unit = { _, _ -> },
    onCommitHighlightNote: ((String, String, (Boolean) -> Unit) -> Unit)? = null,
) {
    val experience = com.folio.reader.experience.LocalReaderExperience.current
    var noteDraftFor by remember { mutableStateOf<String?>(null) }
    var noteContent by rememberSaveable { mutableStateOf("") }
    var drafts by rememberSaveable { mutableStateOf(hashMapOf<String, String>()) }
    var saving by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }
    val noteById = notes.filter { !it.isDeleted }.associateBy { it.id }
    // Notes no highlight owns — everything made before notes lived on highlights.
    val orphanNotes = notes.filter { n -> !n.isDeleted && highlights.none { it.noteId == n.id } }

    Column(
        modifier = Modifier
            .readerPanelBody()
            .padding(vertical = 8.dp)
    ) {
        if (!LocalReaderWorkspace.current) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Annotations",
                style = FolioTheme.typography.titleLarge,
                color = FolioTheme.colors.onSurface,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onDismiss) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = "Close annotations",
                    tint = FolioTheme.colors.onSurfaceVariant
                )
            }
        }
        }
        LazyColumn(modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = readerImeBottomPadding())) {
            item { com.folio.reader.experience.ReaderSavedTools() }
            if (bookmarks.isNotEmpty()) {
                item { SectionHeader("Bookmarks (${bookmarks.size})", Icons.Filled.Bookmark) }
                items(bookmarks, key = { "bm:${it.id}" }) { bookmark ->
                    AnnotationRow(
                        title = bookmark.label ?: "Saved place",
                        subtitle = chapterLabel(bookmark.spineIndex, bookmark.chapterId),
                        leadingIcon = Icons.Filled.Bookmark,
                        onClick = { onJump("bm", bookmark.id) },
                        onDelete = { onRemoveBookmark(bookmark.id) }
                    )
                }
            }
            val grouped = highlights.filter { !it.isDeleted }.sortedBy { it.spineIndex }
                .groupBy { it.spineIndex to it.chapterId }
            grouped.forEach { (chapter, passages) ->
                item(key = "chapter:${chapter.first}:${chapter.second}") {
                    SectionHeader(chapterLabel(chapter.first, chapter.second), Icons.Filled.Highlight)
                }
                items(passages, key = { "hl:${it.id}" }) { highlight ->
                    val linked = highlight.noteId?.let { noteById[it] }
                    AnnotationRow(
                        title = highlight.selectedText.ifBlank { "Saved passage" },
                        subtitle = "",
                        accentColor = Color(highlight.effectiveColor),
                        note = linked?.content,
                        onNote = {
                            saveFailed = false
                            noteContent = drafts[highlight.id] ?: linked?.content.orEmpty()
                            noteDraftFor = highlight.id
                        },
                        onClick = { onJump("hl", highlight.id) },
                        onDelete = { onRemoveHighlight(highlight.id); experience?.environment?.perform { repository.removeSource(highlight.id) } },
                        onExport = experience?.let { { it.export(highlight.id) } },
                        onReview = experience?.let { { it.review(highlight.id) } },
                        hasDraft = highlight.id in drafts,
                        // §17: the passage in the note composer is the same text as
                        // this row, so the composer's passage lifts out of the row it
                        // was opened from. Both sides are Compose — the highlight in
                        // the *page* is HTML inside the reader surface and cannot
                        // publish a key, which is why this pairs with the composer
                        // rather than with the page (see FolioSharedKeys).
                        morphKey = FolioSharedKeys.highlightToNote(highlight.id),
                    )
                }
            }
            if (orphanNotes.isNotEmpty()) {
                item { SectionHeader("Notes (${orphanNotes.size})", Icons.AutoMirrored.Filled.Notes) }
                items(orphanNotes, key = { "nt:${it.id}" }) { note ->
                    AnnotationRow(
                        title = note.content.ifBlank { "Saved note" },
                        subtitle = chapterLabel(note.spineIndex, note.chapterId),
                        leadingIcon = Icons.AutoMirrored.Filled.Notes,
                        onClick = { onJump("nt", note.id) },
                        onDelete = { onRemoveNote(note.id); experience?.environment?.perform { repository.removeSource(note.id) } },
                        onExport = experience?.let { { it.export(note.id) } },
                        onReview = experience?.let { { it.review(note.id) } }
                    )
                }
            }
            if (bookmarks.isEmpty() && highlights.none { !it.isDeleted } && orphanNotes.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.AutoMirrored.Filled.Notes,
                        headline = "Nothing here yet",
                        body = "Bookmark spots, then select text to highlight and write a note on it.",
                    )
                }
            }
        }
    }

    noteDraftFor?.let { highlightId ->
        val passage = highlights.firstOrNull { it.id == highlightId }?.selectedText.orEmpty()
        NoteComposerDialog(
            passage = passage,
            noteContent = noteContent,
            onNoteChange = { noteContent = it; drafts = HashMap(drafts).apply { put(highlightId, it) } },
            onSave = {
                if (!saving) {
                    saving = true
                    saveFailed = false
                    val finish: (Boolean) -> Unit = { saved ->
                        saving = false
                        saveFailed = !saved
                        if (saved) {
                            noteContent = ""
                            drafts = HashMap(drafts).apply { remove(highlightId) }
                            noteDraftFor = null
                        }
                    }
                    if (onCommitHighlightNote != null) onCommitHighlightNote(highlightId, noteContent.trim(), finish)
                    else { onSetHighlightNote(highlightId, noteContent.trim()); finish(true) }
                }
            },
            onDismiss = { noteDraftFor = null },
            onCancel = { noteContent = ""; drafts = HashMap(drafts).apply { remove(highlightId) }; noteDraftFor = null },
            // Same key its row published, so the passage shown here is the one
            // that was tapped.
            morphKey = FolioSharedKeys.highlightToNote(highlightId),
            saving = saving,
            saveFailed = saveFailed,
        )
    }
}

@Composable
private fun SectionHeader(text: String, icon: ImageVector? = null) {
    // `secondary` is a fill role in several palettes and lands close to the veil,
    // so section headers take the guarded value.
    val label = rememberLegibleAccent(
        FolioTheme.colors.secondary,
        fallback = FolioTheme.colors.onSurfaceVariant,
        minRatio = 3.0,
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = label
            )
        }
        FolioEyebrow(text = text, accent = label)
    }
}

@Composable
private fun AnnotationRow(
    title: String,
    subtitle: String,
    accentColor: Color? = null,
    leadingIcon: ImageVector? = null,
    note: String? = null,
    onNote: (() -> Unit)? = null,
    onClick: () -> Unit = {},
    onDelete: () -> Unit,
    onExport: (() -> Unit)? = null,
    onReview: (() -> Unit)? = null,
    hasDraft: Boolean = false,
    /**
     * §17 shared-element key, paired with the same key on the page this row
     * points at. Null for rows with no in-page counterpart (orphan notes), which
     * simply do not morph. The modifier is inert wherever no shared transition
     * scope is present, so this is safe on every platform.
     */
    morphKey: Any? = null,
) {
    val accent = FolioTheme.colors.accentAnnotation
    var more by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()
        .then(if (morphKey != null) Modifier.sharedTextOrNoop(morphKey) else Modifier)
        .clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (subtitle.isNotBlank()) ReaderLocationLabel(subtitle)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
            if (accentColor != null) Box(Modifier.width(2.dp).height(42.dp).background(accentColor))
            else if (leadingIcon != null) Icon(leadingIcon, null, Modifier.size(18.dp), accent)
            Text(title, style = FolioTheme.typography.bodyLarge, color = FolioTheme.colors.onSurface,
                maxLines = 5, overflow = TextOverflow.Ellipsis)
        }
        if (!note.isNullOrBlank()) Column(Modifier.padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ReaderLocationLabel("YOUR NOTE")
            Text(note, style = FolioTheme.typography.bodyLarge,
                color = FolioTheme.colors.onSurface, maxLines = 5, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (onNote != null) TextButton(onClick = onNote) {
                Text(if (hasDraft) "Resume draft" else if (note.isNullOrBlank()) "Add note" else "Edit note", color = accent)
            }
            Spacer(Modifier.weight(1f))
            Box {
                IconButton(onClick = { more = true }) {
                    Icon(Icons.Filled.MoreHoriz, "Saved item actions", Modifier.size(20.dp), FolioTheme.colors.onSurfaceVariant)
                }
                com.folio.reader.ui.components.FolioMenu(more, { more = false }, readerMaterial = true) {
                    if (onExport != null) DropdownMenuItem(text = { Text("Export") }, onClick = { more = false; onExport() })
                    if (onReview != null) DropdownMenuItem(text = { Text("Review later") }, onClick = { more = false; onReview() })
                    DropdownMenuItem(text = { Text("Delete saved item") }, onClick = { more = false; confirmDelete = true })
                }
            }
        }
        HorizontalDivider(color = FolioTheme.colors.outlineVariant)
    }
    if (confirmDelete) com.folio.reader.ui.components.FolioDialog(true, { confirmDelete = false },
        title = "Delete saved item?", readerMaterial = true,
        fillAlpha = readerWorkspaceFill(FolioTheme.readerPanelVeilAlpha)) {
        Text(title, style = FolioTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { confirmDelete = false }) { Text("Keep") }
            TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Delete") }
        }
    }
}
