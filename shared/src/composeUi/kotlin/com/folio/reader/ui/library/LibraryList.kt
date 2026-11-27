@file:OptIn(ExperimentalSharedTransitionApi::class)

package com.folio.reader.ui.library

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folio.reader.model.Book
import com.folio.reader.model.BookStatus
import com.folio.reader.ui.components.BookCover
import com.folio.reader.ui.components.FolioProgressBar
import com.folio.reader.ui.components.FolioTabReselect
import com.folio.reader.ui.components.folioPressable
import com.folio.reader.ui.components.folioRightClick
import com.folio.reader.ui.components.FolioSharedKeys
import com.folio.reader.ui.components.LocalTabMorphActive
import com.folio.reader.ui.components.sharedElementOrNoop
import com.folio.reader.ui.components.sharedTextOrNoop
import com.folio.reader.ui.theme.FolioTheme
import com.folio.reader.ui.theme.FolioTokens

/**
 * List and compact-list presentations of the books shelf (§6 split of LibraryScreen.kt).
 *
 * [finishEstimates] is §5.1's caption source, keyed by book id; a book absent from
 * the map renders no caption rather than a placeholder.
 */
@Composable
fun BookList(
    books: List<Book>,
    onBookClick: (Book) -> Unit,
    onBookLongClick: (Book) -> Unit,
    onDeleteBook: (Book) -> Unit,
    selectedBooks: Set<String>,
    isSelectionMode: Boolean,
    finishEstimates: Map<String, String> = emptyMap()
) {
    // Re-tap on the Library nav item scrolls the shelf back to its top.
    val listScroll = rememberLazyListState()
    LaunchedEffect(listScroll) {
        FolioTabReselect.events.collect { (route, _) ->
            if (route == "library" &&
                (listScroll.firstVisibleItemIndex > 0 || listScroll.firstVisibleItemScrollOffset > 0)
            ) {
                listScroll.animateScrollToItem(0)
            }
        }
    }
    // §17 tab-morph crash guard: during a Home↔Library tab dissolve these rows are the live
    // shared-element source/target. Scrolling now disposes the cells hosting the in-flight
    // sharedElement nodes and tears them down mid-flight — the scroll-during-morph crash. The
    // dissolve is ~300ms, so freezing the list for that window is imperceptible and removes the
    // trigger. False when no provider is present (desktop), so scrolling is unaffected there.
    val tabMorphActive = LocalTabMorphActive.current
    LazyColumn(
        state = listScroll,
        userScrollEnabled = !tabMorphActive,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = com.folio.reader.ui.theme.FolioTokens.space2 +
                com.folio.reader.ui.theme.LocalFolioTopInset.current,
            bottom = com.folio.reader.ui.theme.FolioTokens.spaceMovement +
                com.folio.reader.ui.theme.LocalFolioBarInset.current
        )
    ) {
        items(books, key = { it.id }) { book ->
            BookListItem(
                book = book,
                modifier = Modifier.animateItem(),
                isSelected = book.id in selectedBooks,
                isSelectionMode = isSelectionMode,
                onClick = { onBookClick(book) },
                onLongClick = { onBookLongClick(book) },
                onDeleteBook = { onDeleteBook(book) },
                finishEstimate = finishEstimates[book.id]
            )
        }
    }
}

/**
 * A list-mode shelf row: plate, type, hairline. Selection tints the row's
 * background rather than swapping a card colour, so the artwork stays legible.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BookListItem(
    book: Book,
    modifier: Modifier = Modifier,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDeleteBook: (Book) -> Unit,
    finishEstimate: String? = null
) {
    val interaction = com.folio.reader.ui.components.rememberFolioInteraction()
    val colors = FolioTheme.colors
    val startGutter = libraryBodyStartGutter(FolioTokens.gutter)
    var menuOpen by remember { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .folioPressable(interaction, scaleTo = 0.99f)
                // Shaped, and inset to the shelf plate's own column. This used to be a
                // bare `background(...)` with no shape argument, so a selected row painted
                // a hard square-cornered slab edge-to-edge over the field — the "some rows
                // show a hard-edged box, most have nothing" half of issue 4. The row's
                // horizontal gutter moved *outside* the fill rather than being added to it,
                // so the type does not move: the tint now ends where the plate ends instead
                // of overhanging it, and it carries the same corner as every other inset.
                .padding(start = startGutter, end = FolioTokens.gutter)
                .background(
                    if (isSelected) colors.primary.copy(alpha = 0.14f)
                    else androidx.compose.ui.graphics.Color.Transparent,
                    com.folio.reader.ui.theme.FolioShapes.inset,
                )
                .combinedClickable(
                    interactionSource = interaction,
                    indication = null,
                    // Hand the loaded book to the detail screen so its cover-morph
                    // target exists on the first frame (see BookHandoff).
                    onClick = { com.folio.reader.ui.book.BookHandoff.offer(book); onClick() },
                    onLongClick = { if (isSelectionMode) onLongClick() else menuOpen = true }
                )
                .folioRightClick { if (!isSelectionMode) menuOpen = true }
                .padding(
                    vertical = com.folio.reader.ui.theme.FolioTokens.space2,
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            com.folio.reader.ui.components.FolioCoverPlate(
                coverPath = book.coverPath,
                title = book.title,
                author = book.displayAuthor,
                // §17: the list shelf hands the same plate to the detail page the
                // grid does, so both view modes morph. Without a key the list was
                // the one shelf that hard-cut on the way into a book.
                modifier = Modifier.sharedElementOrNoop(FolioSharedKeys.bookCover(book.id)),
                width = com.folio.reader.ui.theme.FolioTokens.coverInline,
                shape = com.folio.reader.ui.theme.FolioShapes.plateSmall,
                elevation = com.folio.reader.ui.theme.FolioTokens.elevationPanel,
                small = true,
                // The paired title flies in under its own key, so the plate must not
                // also draw the fallback's copy of it.
                suppressFallbackText = true,
            )

            Spacer(modifier = Modifier.width(com.folio.reader.ui.theme.FolioTokens.space3))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    book.title,
                    style = FolioTheme.typography.titleSmall,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.sharedTextOrNoop(FolioSharedKeys.bookTitle(book.id))
                )
                Text(
                    book.displayAuthor,
                    style = FolioTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                // One caption line, ordered by usefulness: progress, then the
                // projection, then a notable status.
                val caption = when {
                    book.normalizedProgress > 0 && finishEstimate != null ->
                        "${book.progressPercent}% · $finishEstimate"
                    book.normalizedProgress > 0 -> "${book.progressPercent}%"
                    book.status != BookStatus.UNREAD && book.status != BookStatus.READING ->
                        book.status.name.lowercase().replaceFirstChar { it.uppercase() }
                    else -> null
                }
                if (caption != null) {
                    Text(
                        caption,
                        style = FolioTheme.typography.labelSmall,
                        color = if (book.normalizedProgress > 0) colors.accentProgress
                        else colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // §2.6: rows use the bar, plates use the seam — never both here.
            if (book.normalizedProgress > 0 && book.normalizedProgress < 1) {
                FolioProgressBar(
                    progress = book.normalizedProgress.toFloat(),
                    modifier = Modifier.width(52.dp),
                    color = colors.accentProgress
                )
            }

            BookItemMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                onDetails = onClick,
                onSelect = onLongClick,
                onDelete = { onDeleteBook(book) },
            )
        }
        com.folio.reader.ui.components.FolioRule(
            modifier = Modifier.padding(start = startGutter, end = FolioTokens.gutter)
        )
    }
}

@Composable
fun BookCompactList(
    books: List<Book>,
    onBookClick: (Book) -> Unit,
    onBookLongClick: (Book) -> Unit,
    onDeleteBook: (Book) -> Unit,
    selectedBooks: Set<String>,
    isSelectionMode: Boolean,
    finishEstimates: Map<String, String> = emptyMap()
) {
    // Re-tap on the Library nav item scrolls the shelf back to its top.
    val listScroll = rememberLazyListState()
    LaunchedEffect(listScroll) {
        FolioTabReselect.events.collect { (route, _) ->
            if (route == "library" &&
                (listScroll.firstVisibleItemIndex > 0 || listScroll.firstVisibleItemScrollOffset > 0)
            ) {
                listScroll.animateScrollToItem(0)
            }
        }
    }
    // §17 tab-morph crash guard: same as BookList — a Home↔Library dissolve keeps these rows as
    // the live shared-element source/target, and scrolling would dispose the in-flight cells and
    // crash. Frozen for the ~300ms dissolve; false (unrestricted) off Android / desktop.
    val tabMorphActive = LocalTabMorphActive.current
    LazyColumn(
        state = listScroll,
        userScrollEnabled = !tabMorphActive,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = com.folio.reader.ui.theme.FolioTokens.space2 +
                com.folio.reader.ui.theme.LocalFolioTopInset.current,
            bottom = com.folio.reader.ui.theme.FolioTokens.spaceMovement +
                com.folio.reader.ui.theme.LocalFolioBarInset.current
        )
    ) {
        items(books, key = { it.id }) { book ->
            BookCompactItem(
                book = book,
                modifier = Modifier.animateItem(),
                isSelected = book.id in selectedBooks,
                isSelectionMode = isSelectionMode,
                onClick = { onBookClick(book) },
                onLongClick = { onBookLongClick(book) },
                onDeleteBook = { onDeleteBook(book) },
                finishEstimate = finishEstimates[book.id]
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BookCompactItem(
    book: Book,
    modifier: Modifier = Modifier,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDeleteBook: (Book) -> Unit,
    finishEstimate: String? = null
) {
    val interaction = com.folio.reader.ui.components.rememberFolioInteraction()
    val colors = FolioTheme.colors
    val startGutter = libraryBodyStartGutter(FolioTokens.gutter)
    var menuOpen by remember { mutableStateOf(false) }
    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .folioPressable(interaction, scaleTo = 0.99f)
                // Shaped and inset to the plate's column — see BookListItem.
                .padding(start = startGutter, end = FolioTokens.gutter)
                .background(
                    if (isSelected) colors.primary.copy(alpha = 0.14f)
                    else androidx.compose.ui.graphics.Color.Transparent,
                    com.folio.reader.ui.theme.FolioShapes.inset,
                )
                .combinedClickable(
                    interactionSource = interaction,
                    indication = null,
                    // hand the loaded book over so the detail cover-morph has a target
                    onClick = { com.folio.reader.ui.book.BookHandoff.offer(book); onClick() },
                    onLongClick = { if (isSelectionMode) onLongClick() else menuOpen = true }
                )
                .folioRightClick { if (!isSelectionMode) menuOpen = true }
                .padding(
                    vertical = com.folio.reader.ui.theme.FolioTokens.space1,
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            com.folio.reader.ui.components.FolioCoverPlate(
                coverPath = book.coverPath,
                title = book.title,
                author = book.displayAuthor,
                // §17: compact is a shelf view like grid and list, so it hands the
                // same plate on too. Its 30dp trim is the smallest source in the
                // app, which is exactly the case the morph earns its keep — a
                // cover growing from a thumbnail to a detail header is legible as
                // one object, where a cross-fade reads as two.
                modifier = Modifier.sharedElementOrNoop(FolioSharedKeys.bookCover(book.id)),
                width = 30.dp,
                shape = com.folio.reader.ui.theme.FolioShapes.plateSmall,
                elevation = com.folio.reader.ui.theme.FolioTokens.elevationPanel,
                small = true,
                suppressFallbackText = true,
            )

            Spacer(Modifier.width(com.folio.reader.ui.theme.FolioTokens.space3))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    book.title,
                    style = FolioTheme.typography.bodyMedium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.sharedTextOrNoop(FolioSharedKeys.bookTitle(book.id))
                )
                val statusPart = if (book.status != BookStatus.UNREAD && book.status != BookStatus.READING)
                    " · ${book.toCardData().statusLabel}" else ""
                // §5.1 caption appended only when a projection exists.
                val pacePart = finishEstimate?.let { " · $it" } ?: ""
                Text(
                    "${book.displayAuthor} · ${book.progressPercent}%$statusPart$pacePart",
                    style = FolioTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            BookItemMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                onDetails = onClick,
                onSelect = onLongClick,
                onDelete = { onDeleteBook(book) },
            )
        }
        com.folio.reader.ui.components.FolioRule(
            modifier = Modifier.padding(start = startGutter, end = FolioTokens.gutter)
        )
    }
}
