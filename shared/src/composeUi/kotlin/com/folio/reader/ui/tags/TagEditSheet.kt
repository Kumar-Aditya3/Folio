package com.folio.reader.ui.tags

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.folio.reader.model.Book
import com.folio.reader.model.Highlight
import com.folio.reader.model.Tag
import com.folio.reader.ui.components.folioBackdropSource
import com.folio.reader.ui.components.FolioCoverPlate
import com.folio.reader.ui.components.FolioEyebrow
import com.folio.reader.ui.components.FolioRule
import com.folio.reader.ui.components.folioPaper
import com.folio.reader.ui.components.folioPageWash
import com.folio.reader.ui.components.rememberLegibleAccent
import com.folio.reader.ui.theme.FolioShapes
import com.folio.reader.ui.theme.FolioTheme

internal val TagPresetColors = listOf(
    0xFFF44336.toInt(),
    0xFFFF9800.toInt(),
    0xFFFFEB3B.toInt(),
    0xFF4CAF50.toInt(),
    0xFF00BCD4.toInt(),
    0xFF2196F3.toInt(),
    0xFF3F51B5.toInt(),
    0xFF9C27B0.toInt(),
    0xFFE91E63.toInt(),
    0xFF795548.toInt(),
    0xFF607D8B.toInt(),
    0xFF000000.toInt()
)

@Composable
internal fun TagDetailView(
    detail: TagDetailItem,
    topInset: Dp,
    headerState: com.folio.reader.ui.components.FolioHeaderState,
    onHighlightClick: (Highlight, Book) -> Unit,
    onBookClick: (Book) -> Unit
) {
    LazyColumn(
        // The masthead's own height is paid as content padding, so the first row
        // clears the glass while everything after it scrolls underneath.
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = topInset + 16.dp,
            bottom = 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(headerState.nestedScrollConnection)
            .folioBackdropSource().folioPageWash()
    ) {
        item {
            // §12.3: uncoloured tags fall back to the annotation hue (tags are
            // reader labels, kin to highlights) rather than the generic primary.
            val tagColor = detail.tag.color?.let { Color(it) } ?: FolioTheme.colors.accentAnnotation
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FolioEyebrow("Books & highlights")
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(12.dp).background(tagColor, CircleShape)
                        .border(1.dp, FolioTheme.colors.outline.copy(alpha = .4f), CircleShape))
                    Text(
                        detail.tag.name,
                        style = FolioTheme.typography.headlineMedium,
                        color = rememberLegibleAccent(tagColor),
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    "${detail.books.size} book${if (detail.books.size != 1) "s" else ""} \u00B7 ${detail.highlights.size} highlight${if (detail.highlights.size != 1) "s" else ""}",
                    style = FolioTheme.typography.bodyMedium, color = FolioTheme.colors.onSurfaceVariant)
                Text("Manga assignments are not shown here. Find them in series details.",
                    style = FolioTheme.typography.bodySmall, color = FolioTheme.colors.onSurfaceVariant)
                FolioRule()
            }
        }

        if (detail.books.isEmpty() && detail.highlights.isEmpty()) item(key = "tag-detail-empty") {
            Text("No books or highlights use this tag yet.", style = FolioTheme.typography.bodyLarge,
                color = FolioTheme.colors.onSurfaceVariant)
        }

        if (detail.books.isNotEmpty()) {
            item {
                Text(
                    "Books",
                    style = FolioTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            items(detail.books, key = { "book:${it.id}" }) { book ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onBookClick(book) }
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FolioCoverPlate(book.coverPath, book.title, book.displayAuthor,
                            width = 42.dp, shape = FolioShapes.plateSmall, small = true)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                book.title,
                                style = FolioTheme.typography.bodyLarge,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                book.displayAuthor,
                                style = FolioTheme.typography.bodySmall,
                                color = FolioTheme.colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text("Open book details", style = FolioTheme.typography.labelSmall,
                                color = FolioTheme.colors.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                    FolioRule()
                }
            }
        }

        if (detail.highlights.isNotEmpty()) {
            item {
                Text(
                    "Highlights",
                    style = FolioTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            items(detail.highlights, key = { "highlight:${it.highlight.id}" }) { hw ->
                val hlColor = hw.highlight.effectiveColor.let { Color(it) }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .folioPaper()
                        .clickable { onHighlightClick(hw.highlight, hw.book) }
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .background(hlColor, RoundedCornerShape(2.dp))
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "\u201C${hw.highlight.selectedText}\u201D",
                            style = FolioTheme.typography.bodyMedium,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            hw.book.title,
                            style = FolioTheme.typography.bodySmall,
                            color = FolioTheme.colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(if (hw.highlight.startLocator.isNotBlank()) "Open saved passage" else "Open chapter",
                            style = FolioTheme.typography.labelSmall, color = FolioTheme.colors.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TagEditDialog(
    title: String,
    initialName: String,
    initialColor: Int?,
    onConfirm: (String, Int?) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var selectedColor by remember { mutableStateOf<Int?>(initialColor) }

    // §16 P5: the app's own in-window pane rather than Material's `AlertDialog` (see FolioDialog).
    com.folio.reader.ui.components.FolioDialog(
        expanded = true,
        onDismissRequest = onDismiss,
        title = title,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Tag name") },
                    singleLine = true
                )

                Text(
                    "Color",
                    style = FolioTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )

                // A non-scrolling wrap grid: the pane content already lives in a
                // vertical scroll (FolioOverlayHost), and a LazyVerticalGrid nested in
                // that is measured with infinite height — which crashes. 13 fixed
                // swatches wrap into rows of six with no scroll container of their own.
                FlowRow(
                    maxItemsInEachRow = 6,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    ColorSwatch(
                        color = null,
                        selected = selectedColor == null,
                        onClick = { selectedColor = null }
                    )
                    TagPresetColors.forEach { color ->
                        ColorSwatch(
                            color = color,
                            selected = selectedColor == color,
                            onClick = { selectedColor = color }
                        )
                    }
                }
            }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { onConfirm(name, selectedColor) },
                enabled = name.isNotBlank()
            ) {
                Text("Save")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColorPickerDialog(
    currentColor: Int?,
    onColorSelected: (Int?) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedColor by remember { mutableStateOf(currentColor) }

    com.folio.reader.ui.components.FolioDialog(
        expanded = true,
        onDismissRequest = onDismiss,
        title = "Choose Color",
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                // Non-scrolling wrap grid — see TagEditDialog: a lazy grid nested in the
                // pane's own vertical scroll is measured with infinite height and crashes.
                FlowRow(
                    maxItemsInEachRow = 6,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    ColorSwatch(
                        color = null,
                        selected = selectedColor == null,
                        onClick = { selectedColor = null }
                    )
                    TagPresetColors.forEach { color ->
                        ColorSwatch(
                            color = color,
                            selected = selectedColor == color,
                            onClick = { selectedColor = color }
                        )
                    }
                }
            }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
            Spacer(Modifier.width(8.dp))
            Button(onClick = { onColorSelected(selectedColor) }) {
                Text("Apply")
            }
        }
    }
}

@Composable
private fun ColorSwatch(
    color: Int?,
    selected: Boolean,
    onClick: () -> Unit
) {
    val fill = color?.let { Color(it) } ?: FolioTheme.colors.surfaceContainerHighest
    Box(
        modifier = Modifier
            .size(48.dp)
            .border(if (selected) 2.dp else 1.dp,
                if (selected) FolioTheme.colors.onSurface else FolioTheme.colors.outline.copy(alpha = .4f), CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = color?.let { "Color #%06X".format(it and 0xFFFFFF) } ?: "Default color" }
            .padding(5.dp)
            .background(fill, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (color == null) {
            Text("\u00D8", style = FolioTheme.typography.labelLarge,
                color = FolioTheme.colors.onSurface)
        } else if (selected) {
            Icon(
                Icons.Filled.Check,
                contentDescription = null,
                tint = rememberLegibleAccent(FolioTheme.colors.onSurface, background = fill)
            )
        }
    }
}

@Composable
internal fun DeleteTagDialog(
    tag: Tag,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    com.folio.reader.ui.components.FolioDialog(
        expanded = true,
        onDismissRequest = onDismiss,
        title = "Delete \u201C${tag.name}\u201D?",
    ) {
        Text("This removes the tag from books, highlights and manga series, including manga assignments not counted in this index. This cannot be undone.")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
            Spacer(Modifier.width(8.dp))
            Button(onClick = onConfirm) {
                Text("Delete")
            }
        }
    }
}
