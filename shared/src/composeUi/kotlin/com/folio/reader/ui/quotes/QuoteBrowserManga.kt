package com.folio.reader.ui.quotes

import com.folio.reader.ui.components.FolioPaperSheet
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folio.reader.manga.MangaNote
import com.folio.reader.ui.theme.FolioTheme

/** A personal note with the source chapter resolved, when it is still available. */
data class MangaQuoteItem(
    val note: MangaNote,
    val mangaId: String,
    val mangaTitle: String,
    val chapterTitle: String?
) {
    val canOpenPage: Boolean get() = chapterTitle != null && note.chapterId.isNotBlank() && note.pageIndex >= 0
}

@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
internal fun MangaQuoteCard(
    item: MangaQuoteItem,
    onClick: () -> Unit,
    compact: Boolean = false,
    opensPage: Boolean = false,
) {
    var expanded by rememberSaveable(item.note.id) { mutableStateOf(false) }
    FolioPaperSheet {
        Text(
            text = item.note.content,
            style = FolioTheme.typography.bodyLarge,
            color = FolioTheme.colors.onSurface,
            maxLines = if (expanded) Int.MAX_VALUE else if (compact) 3 else 8,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = item.mangaTitle,
            style = FolioTheme.typography.labelLarge,
            color = FolioTheme.colors.onSurface,
        )
        Text(
            text = "${item.chapterTitle?.ifBlank { "Chapter" } ?: "Chapter unavailable"} \u00B7 Page ${item.note.pageIndex + 1}",
            style = FolioTheme.typography.bodySmall,
            color = FolioTheme.colors.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = onClick) { Text(if (opensPage) "Open page ${item.note.pageIndex + 1}" else "Open series details") }
            TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Show less" else "Read full note") }
        }
    }
}
