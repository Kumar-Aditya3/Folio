package com.folio.reader.ui.quotes

import com.folio.reader.ui.components.folioPaper
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folio.reader.manga.MangaNote
import com.folio.reader.ui.theme.FolioTheme

/** A manga reader note shown alongside book quotes in the annotation hub (§11.5). */
data class MangaQuoteItem(
    val note: MangaNote,
    val mangaId: String,
    val mangaTitle: String,
    val chapterTitle: String?
)

@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
internal fun MangaQuoteCard(
    item: MangaQuoteItem,
    onClick: () -> Unit,
    compact: Boolean = false,
) {
    var expanded by rememberSaveable(item.note.id) { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth().folioPaper().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Personal note", style = FolioTheme.typography.labelSmall,
            color = FolioTheme.colors.onSurfaceVariant)
        Text(
            text = item.note.content,
            style = FolioTheme.typography.bodyLarge,
            color = FolioTheme.colors.onSurface,
            maxLines = if (expanded) Int.MAX_VALUE else if (compact) 3 else 8,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = item.mangaTitle,
            style = FolioTheme.typography.labelMedium,
            color = FolioTheme.colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "${item.chapterTitle ?: "Chapter"} \u00B7 noted on page ${item.note.pageIndex + 1}",
            style = FolioTheme.typography.bodySmall,
            color = FolioTheme.colors.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = onClick) { Text("Open series details") }
            TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Less" else "Read note") }
        }
    }
}
