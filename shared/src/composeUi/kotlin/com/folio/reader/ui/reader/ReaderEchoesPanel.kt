package com.folio.reader.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folio.reader.ml.EchoHit
import com.folio.reader.ui.components.rememberCoverAccent
import com.folio.reader.ui.components.folioVeil
import com.folio.reader.ui.components.rememberFolioSheetMorphShape
import com.folio.reader.ui.theme.FolioTheme
import com.folio.reader.ui.theme.FolioTokens
import com.folio.reader.ui.theme.readerPanelVeilAlpha

/**
 * The Echoes side panel — cross-book resonant passages for the reader's current selection.
 *
 * Each result is a "land fragment": a low, veiled card tinted by its source book's cover accent,
 * so Echoes reads as ground surfacing beside the page rather than as search results.
 * Resonance (the cosine score) is shown as the fragment's brightness rather than a number — a
 * stronger echo is a warmer, more present card. The states are honest: a spinner while the
 * lookup runs, "No echoes found." when the library holds nothing comparable (a real answer, not
 * an error), and the fragment list otherwise.
 */
@Composable
internal fun EchoesPanel(
    state: EchoesState,
    onDismiss: () -> Unit,
    onOpenEcho: (bookId: String, spineIndex: Int?, fraction: Float?) -> Unit,
) {
    var inspected by remember(state) { mutableStateOf<EchoHit?>(null) }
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
            Column {
                Text("Echoes", style = FolioTheme.typography.titleMedium, color = FolioTheme.colors.onSurface)
                Text(
                    "Resonant passages from your other books",
                    style = FolioTheme.typography.labelSmall,
                    color = FolioTheme.colors.onSurfaceVariant,
                )
            }
            IconButton(onClick = onDismiss) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = "Close echoes",
                    tint = FolioTheme.colors.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        HorizontalDivider(color = FolioTheme.colors.outlineVariant)
        }

        if (state is EchoesState.Results && state.sourceText.isNotBlank()) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ReaderLocationLabel("YOUR SOURCE PASSAGE")
                Text(state.sourceText, style = FolioTheme.typography.bodyMedium,
                    color = FolioTheme.colors.onSurface, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            HorizontalDivider(color = FolioTheme.colors.outlineVariant)
        }

        when (state) {
            is EchoesState.Loading -> Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.TopCenter) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp))
            }
            is EchoesState.Empty, EchoesState.Idle -> Box(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 32.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                Text(
                    if (state == EchoesState.Idle) "Select a passage, then choose Echoes to follow its ideas across your library." else "No echoes found for this passage.",
                    style = FolioTheme.typography.bodyMedium,
                    color = FolioTheme.colors.onSurfaceVariant,
                )
            }
            is EchoesState.Results -> LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 12.dp, top = 12.dp, end = 12.dp,
                    bottom = 12.dp + readerImeBottomPadding(),
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                itemsIndexed(state.hits, key = { i, hit -> hit.chunkId ?: "${hit.bookId}:${hit.charStart}:$i" }) { _, hit ->
                    EchoFragmentCard(hit = hit, onInspect = { inspected = it })
                }
            }
        }
    }
    inspected?.let { hit ->
        com.folio.reader.ui.components.FolioDialog(true, { inspected = null }, title = "Related passage",
            readerMaterial = true, fillAlpha = readerWorkspaceFill(FolioTheme.readerPanelVeilAlpha)) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(hit.bookTitle.ifBlank { "Untitled" }, style = FolioTheme.typography.titleSmall,
                    color = FolioTheme.colors.onSurface)
                if (hit.spineIndex >= 0) ReaderLocationLabel("CHAPTER ${hit.spineIndex + 1}")
                Text(hit.snippet, style = FolioTheme.typography.bodyLarge, color = FolioTheme.colors.onSurface)
                Text("Inspecting this excerpt does not move your reading place.", style = FolioTheme.typography.bodySmall,
                    color = FolioTheme.colors.onSurfaceVariant)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.End,
                    modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = { inspected = null }) { Text("Back to echoes") }
                    TextButton(onClick = {
                        inspected = null
                        onOpenEcho(hit.bookId, hit.spineIndex.takeIf { it >= 0 }, hit.chapterFraction.takeIf { it >= 0f })
                    }) { Text("Read in book") }
                }
            }
        }
    }
}

/** One "land fragment": a book's resonant passage, tinted by its cover and lit by its resonance. */
@Composable
private fun EchoFragmentCard(
    hit: EchoHit,
    onInspect: (EchoHit) -> Unit,
) {
    val accent = FolioTheme.colors.accentAnnotation
    // Resonance → presence. The floor is MIN_SIMILARITY (0.35); map the useful band to a gentle
    // fill so a stronger echo reads as a warmer, more solid fragment. The band is widened so a
    // strong echo is clearly more present than a faint one, and edged with a resonance-tied
    // accent hairline that firms up the fragment's coast.
    val resonance = ((hit.score - 0.35f) / 0.35f).coerceIn(0f, 1f)
    val fillAlpha = 0.03f + resonance * 0.05f
    val hairlineAlpha = 0.12f + resonance * 0.12f
    val shape = RoundedCornerShape(FolioTokens.radiusControl)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(accent.copy(alpha = fillAlpha), shape)
            .border(1.dp, accent.copy(alpha = hairlineAlpha), shape)
            .clickable(role = Role.Button, onClickLabel = "Inspect related passage") { onInspect(hit) }
            .padding(vertical = 12.dp, horizontal = 12.dp),
    ) {
        // The fragment's ragged coast: a short accent bar down the leading edge.
        Box(Modifier.width(3.dp).height(40.dp).background(accent, RoundedCornerShape(2.dp)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = hit.snippet,
                style = FolioTheme.typography.bodyMedium,
                color = FolioTheme.colors.onSurface,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
            Text("Inspect passage", style = FolioTheme.typography.labelMedium,
                color = FolioTheme.colors.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(6.dp))
            Text(
                text = hit.bookTitle.ifBlank { "Untitled" },
                style = FolioTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
