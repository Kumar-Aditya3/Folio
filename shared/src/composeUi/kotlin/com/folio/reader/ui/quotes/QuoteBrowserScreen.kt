package com.folio.reader.ui.quotes

import com.folio.reader.ui.components.*
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.folio.reader.model.Tag
import com.folio.reader.ui.components.EmptyState
import com.folio.reader.ui.components.FolioHeaderState
import com.folio.reader.ui.components.FolioMenu
import com.folio.reader.ui.components.FolioTopBar
import com.folio.reader.ui.components.LoadingPlaceholder
import com.folio.reader.ui.components.folioBackdropSource
import com.folio.reader.ui.components.folioVeil
import com.folio.reader.ui.components.rememberFolioHeaderState
import com.folio.reader.ui.components.folioPageWash
import com.folio.reader.ui.theme.FolioShapes
import com.folio.reader.ui.theme.FolioTheme
import com.folio.reader.ui.theme.FolioSurfaceOpacity
import com.folio.reader.ui.theme.FolioTokens
import com.folio.reader.ui.theme.folioBarTopInset
import com.folio.reader.ui.theme.MotionKey
import com.folio.reader.ui.theme.rememberMotionAnimation

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuoteBrowserScreen(
    onBack: () -> Unit,
    onQuoteClick: (QuoteDisplayItem) -> Unit,
    onMangaNoteClick: (MangaQuoteItem) -> Unit = {},
    viewModel: QuoteBrowserViewModel,
    onOpenRelated: ((RelatedPassage) -> Unit)? = null,
) {
    var chooseSequence by remember { mutableStateOf(false) }
    var viewMode by rememberSaveable { mutableStateOf(QuoteBrowserViewModel.ViewMode.LIST) }
    var filter by remember { mutableStateOf(QuoteBrowserViewModel.FilterState()) }
    var searchExpanded by remember { mutableStateOf(false) }
    var bookDropdownExpanded by remember { mutableStateOf(false) }
    var tagDropdownExpanded by remember { mutableStateOf(false) }
    var actionsExpanded by remember { mutableStateOf(false) }
    var actionsAnchor by remember { mutableStateOf<Rect?>(null) }
    val focusRequester = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    // §16 the in-window overlay layer: each menu pane is placed from its trigger's bounds in
    // window coordinates, so the chip the reader tapped is what the pane hangs off. See FolioMenu.
    var bookMenuAnchor by remember { mutableStateOf<Rect?>(null) }
    var tagMenuAnchor by remember { mutableStateOf<Rect?>(null) }
    var tagEditorFor by remember { mutableStateOf<QuoteDisplayItem?>(null) }
    val allTags = remember { mutableStateOf<List<Tag>>(emptyList()) }

    val relatedSource by viewModel.relatedSource.collectAsState()
    val relatedState by viewModel.relatedState.collectAsState()

    LaunchedEffect(Unit) {
        allTags.value = viewModel.allTags()
    }

    // Cancel the view model's scope when the hub leaves composition, so its shared data flows and
    // edit coroutines don't outlive the screen.
    androidx.compose.runtime.DisposableEffect(viewModel) {
        onDispose { viewModel.close() }
    }

    val quotesLoading by viewModel.loading.collectAsState(initial = true)
    val displayFlow = remember(viewModel, filter) { viewModel.filteredDisplayItems(filter) }
    val displayItems by displayFlow.collectAsState(initial = emptyList())
    if (chooseSequence) com.folio.reader.experience.QuoteSequencePicker(displayItems) { chooseSequence = false }
    // null = the manga-notes flow has not emitted yet (loading); an empty list is a real
    // "no manga notes". Kept distinct so a slow manga source cannot force a false empty state.
    val mangaFlow = remember(viewModel, filter) { viewModel.mangaItems(filter) }
    val mangaItems by mangaFlow.collectAsState(initial = null)
    val hasFilters = filter.bookId != null || filter.tagIds.isNotEmpty() || filter.searchQuery.isNotBlank()
    val closeSearch: () -> Unit = {
        searchExpanded = false
        filter = filter.copy(searchQuery = "")
        focus.clearFocus()
        keyboard?.hide()
    }
    LaunchedEffect(searchExpanded) {
        if (searchExpanded) {
            androidx.compose.runtime.withFrameNanos { }
            focusRequester.requestFocus()
        }
    }
    val back: () -> Unit = {
        when {
            relatedSource != null -> viewModel.closeRelated()
            searchExpanded -> closeSearch()
            else -> onBack()
        }
    }
    FolioBackHandler(enabled = relatedSource != null || searchExpanded, onBack = back)

    // The app's own masthead, like every other screen.
    //
    // This screen was the one place that hand-rolled a bar: a bare Material TopAppBar
    // inside a `Column` *beside* the list, with a flat gradient painted behind it. So it
    // had no Folio mark, no fit-ladder title, no rail folding on scroll — and, because a
    // stacked bar has nothing but the page's own field behind it, no glass to read either.
    // See LocalFolioTopInset. FolioTopBar now supplies all of that, and it answers the
    // "Top bar" preference through the same topBarFill every other masthead uses.
    val headerState = rememberFolioHeaderState()
    // The chip rail's real height is what the list's top padding must clear; measured
    // rather than predicted, since the search field and the chip row differ.
    var railPx by remember { mutableStateOf(0) }
    val topInset = folioBarTopInset(with(LocalDensity.current) { railPx.toDp() })

    val onFindRelated: ((QuoteDisplayItem) -> Unit)? =
        if (viewModel.canFindRelated) ({ item -> viewModel.findRelatedFor(item) }) else null

    Box(modifier = Modifier.fillMaxSize()) {
        val manga = mangaItems.orEmpty()
        when {
            // Anything to show wins immediately, so quotes arriving before the manga
            // flow (or vice-versa) never flashes a spinner over real content.
            displayItems.isNotEmpty() || manga.isNotEmpty() -> when (viewMode) {
                QuoteBrowserViewModel.ViewMode.GRID -> QuoteGrid(
                    displayItems, manga, onQuoteClick, onMangaNoteClick, topInset, headerState,
                    onEditTags = { tagEditorFor = it },
                    onFindRelated = onFindRelated
                )
                QuoteBrowserViewModel.ViewMode.LIST -> QuoteList(
                    displayItems, manga, onQuoteClick, onMangaNoteClick, topInset, headerState,
                    onEditTags = { tagEditorFor = it },
                    onFindRelated = onFindRelated
                )
            }
            // Nothing yet AND a source is still loading: the honest "still loading",
            // not the old false "No quotes found".
            quotesLoading || mangaItems == null -> Box(
                modifier = Modifier.fillMaxSize().padding(top = topInset),
                contentAlignment = Alignment.Center
            ) {
                LoadingPlaceholder()
            }
            // Both sources have loaded and are genuinely empty.
            else -> Box(
                modifier = Modifier.fillMaxSize().padding(top = topInset),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    EmptyState(
                        icon = Icons.Outlined.FormatQuote,
                        headline = when {
                            !hasFilters -> "Nothing kept yet"
                            !filter.includesMangaNotes -> "No matching book passages"
                            else -> "No matching passages or notes"
                        },
                        body = if (hasFilters) "Try another search or clear the book and tag filters."
                            else "Book highlights and your manga notes appear here."
                    )
                    if (hasFilters) TextButton(onClick = { filter = QuoteBrowserViewModel.FilterState() }) {
                        Text("Clear filters")
                    }
                }
            }
        }

        // Anchored to the bottom of the hub so the reader keeps their place in the
        // quote list while comparing the source passage against its neighbours,
        // instead of the panel overlaying the top of the list.
        if (relatedSource != null) {
            RelatedPanel(
                state = relatedState,
                onClose = { viewModel.closeRelated() },
                modifier = Modifier.align(Alignment.BottomCenter),
                onOpen = onOpenRelated,
            )
        }

        // Last, so it is on top of the list that passes under its glass.
        FolioTopBar(
            title = "Quotes",
            // Pinned while search is open, the same contract Library and Extensions keep:
            // a field that folded away mid-query would hide the thing explaining why the
            // list is filtered.
            collapse = if (searchExpanded || hasFilters) 0f else headerState.collapse,
            modifier = Modifier.align(Alignment.TopCenter),
            navigationIcon = {
                IconButton(onClick = back) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            },
            actions = {
                IconButton(onClick = { if (searchExpanded) closeSearch() else searchExpanded = true }) {
                    Icon(if (searchExpanded) Icons.Filled.Close else Icons.Filled.Search,
                        contentDescription = if (searchExpanded) "Close search" else "Search passages and notes")
                }
                Box {
                    IconButton(onClick = { actionsExpanded = true },
                        modifier = Modifier.onGloballyPositioned { actionsAnchor = it.boundsInWindow() }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Passage actions")
                    }
                    FolioMenu(expanded = actionsExpanded, onDismissRequest = { actionsExpanded = false }, anchor = actionsAnchor) {
                        DropdownMenuItem(text = { Text("Export book passages") }, enabled = displayItems.isNotEmpty(),
                            onClick = { actionsExpanded = false; chooseSequence = true })
                    }
                }
            },
            rail = {
                Box(modifier = Modifier.onSizeChanged { railPx = it.height }) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (searchExpanded) {
                            com.folio.reader.ui.library.FolioSearchField(
                                query = filter.searchQuery,
                                onQueryChange = { filter = filter.copy(searchQuery = it) },
                                placeholder = "Search passages, notes, titles",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                                    .focusRequester(focusRequester),
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = viewMode == QuoteBrowserViewModel.ViewMode.GRID,
                                onClick = { viewMode = if (viewMode == QuoteBrowserViewModel.ViewMode.LIST)
                                    QuoteBrowserViewModel.ViewMode.GRID else QuoteBrowserViewModel.ViewMode.LIST },
                                label = { Text(if (viewMode == QuoteBrowserViewModel.ViewMode.LIST) "Compact" else "Reading") },
                                modifier = Modifier.semantics { stateDescription = if (viewMode == QuoteBrowserViewModel.ViewMode.LIST)
                                    "Compact view. Switch to reading view" else "Reading view. Switch to compact view" },
                            )
                            Box {
                                FilterChip(
                                    selected = filter.bookId != null,
                                    onClick = { bookDropdownExpanded = true },
                                    modifier = Modifier.onGloballyPositioned {
                                        bookMenuAnchor = it.boundsInWindow()
                                    },
                                    label = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.width(16.dp).height(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = filter.bookId?.let { id -> viewModel.allBooks().find { it.id == id }?.title }
                                                    ?: "All books",
                                                modifier = Modifier.widthIn(max = 180.dp),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                )
                                FolioMenu(
                                    expanded = bookDropdownExpanded,
                                    onDismissRequest = { bookDropdownExpanded = false },
                                    anchor = bookMenuAnchor,
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("All books") },
                                        onClick = {
                                            filter = filter.copy(bookId = null)
                                            bookDropdownExpanded = false
                                        }
                                    )
                                    viewModel.allBooks().forEach { book ->
                                        DropdownMenuItem(
                                            text = { Text(book.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                            onClick = {
                                                filter = filter.copy(bookId = book.id)
                                                bookDropdownExpanded = false
                                            }
                                        )
                                    }
                                }
                            }

                            Box {
                                FilterChip(
                                    selected = filter.tagIds.isNotEmpty(),
                                    onClick = { tagDropdownExpanded = true },
                                    modifier = Modifier.onGloballyPositioned {
                                        tagMenuAnchor = it.boundsInWindow()
                                    },
                                    label = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.AutoMirrored.Filled.Label, contentDescription = null, modifier = Modifier.width(16.dp).height(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = if (filter.tagIds.isEmpty()) "All tags"
                                                else "${filter.tagIds.size} tag${if (filter.tagIds.size > 1) "s" else ""}",
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                )
                                FolioMenu(
                                    expanded = tagDropdownExpanded,
                                    onDismissRequest = { tagDropdownExpanded = false },
                                    anchor = tagMenuAnchor,
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("All tags") },
                                        onClick = {
                                            filter = filter.copy(tagIds = emptySet())
                                            tagDropdownExpanded = false
                                        }
                                    )
                                    allTags.value.forEach { tag ->
                                        val selected = tag.id in filter.tagIds
                                        DropdownMenuItem(
                                            text = { Text(tag.name) },
                                            onClick = {
                                                filter = filter.copy(
                                                    tagIds = if (selected) filter.tagIds - tag.id else filter.tagIds + tag.id
                                                )
                                            },
                                            leadingIcon = {
                                                androidx.compose.material3.Checkbox(
                                                    checked = selected,
                                                    onCheckedChange = null
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        if (!filter.includesMangaNotes) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text("Book passages only. Book and tag filters hide manga notes.",
                                style = FolioTheme.typography.labelSmall, color = FolioTheme.colors.onSurfaceVariant,
                                modifier = Modifier.weight(1f))
                            TextButton(onClick = { filter = filter.copy(bookId = null, tagIds = emptySet()) }) { Text("Clear") }
                        }
                    }
                }
            }
        )
    }

    tagEditorFor?.let { editing ->
        com.folio.reader.ui.tags.TagPickerDialog(
            tags = allTags.value,
            assignedTagIds = editing.tags.map { it.id }.toSet(),
            onDismiss = { tagEditorFor = null },
            onSave = { selected ->
                editing.highlight?.id?.let { highlightId ->
                    viewModel.updateHighlightTags(highlightId, selected)
                }
                tagEditorFor = null
            },
        )
    }
}

@Composable
private fun QuoteGrid(
    items: List<QuoteDisplayItem>,
    mangaItems: List<MangaQuoteItem>,
    onQuoteClick: (QuoteDisplayItem) -> Unit,
    onMangaNoteClick: (MangaQuoteItem) -> Unit,
    topInset: androidx.compose.ui.unit.Dp,
    headerState: FolioHeaderState,
    onEditTags: (QuoteDisplayItem) -> Unit = {},
    onFindRelated: ((QuoteDisplayItem) -> Unit)? = null,
) {
    var expandedId by rememberSaveable { mutableStateOf<String?>(null) }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 380.dp),
        contentPadding = PaddingValues(
            start = FolioTokens.gutter,
            end = FolioTokens.gutter,
            top = topInset + FolioTokens.space3,
            bottom = FolioTokens.space3,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(headerState.nestedScrollConnection)
            .folioBackdropSource().folioPageWash()
    ) {
        if (items.isNotEmpty()) item(key = "book-passages-heading", span = { GridItemSpan(maxLineSpan) }) {
            FolioSectionHead(title = "Book passages", eyebrow = "${items.size} kept")
        }
        items(items, key = { "q:${it.quote.id}" }) { item ->
            QuoteCard(
                item = item, onQuoteClick = onQuoteClick, onEditTags = onEditTags,
                onFindRelated = onFindRelated,
                expanded = expandedId == item.quote.id,
                onExpand = { expandedId = if (expandedId == item.quote.id) null else item.quote.id },
            )
        }
        if (mangaItems.isNotEmpty()) item(key = "manga-notes-heading", span = { GridItemSpan(maxLineSpan) }) {
            FolioSectionHead(title = "Manga notes", eyebrow = "Your own words")
        }
        items(mangaItems, key = { "m:${it.note.id}" }) { item ->
            MangaQuoteCard(item = item, onClick = { onMangaNoteClick(item) })
        }
    }
}

@Composable
private fun QuoteList(
    items: List<QuoteDisplayItem>,
    mangaItems: List<MangaQuoteItem>,
    onQuoteClick: (QuoteDisplayItem) -> Unit,
    onMangaNoteClick: (MangaQuoteItem) -> Unit,
    topInset: androidx.compose.ui.unit.Dp,
    headerState: FolioHeaderState,
    onEditTags: (QuoteDisplayItem) -> Unit = {},
    onFindRelated: ((QuoteDisplayItem) -> Unit)? = null,
) {
    var expandedId by rememberSaveable { mutableStateOf<String?>(null) }
    LazyColumn(
        contentPadding = PaddingValues(
            start = FolioTokens.gutter,
            end = FolioTokens.gutter,
            top = topInset + FolioTokens.space3,
            bottom = FolioTokens.space3,
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(headerState.nestedScrollConnection)
            .folioBackdropSource().folioPageWash()
    ) {
        if (items.isNotEmpty()) item(key = "book-passages-heading") {
            FolioSectionHead(title = "Book passages", eyebrow = "${items.size} kept")
        }
        items(items, key = { "q:${it.quote.id}" }) { item ->
            QuoteCard(
                item = item, onQuoteClick = onQuoteClick, onEditTags = onEditTags,
                onFindRelated = onFindRelated,
                compact = true,
                expanded = expandedId == item.quote.id,
                onExpand = { expandedId = if (expandedId == item.quote.id) null else item.quote.id },
            )
        }
        if (mangaItems.isNotEmpty()) item(key = "manga-notes-heading") {
            FolioSectionHead(title = "Manga notes", eyebrow = "Your own words")
        }
        items(mangaItems, key = { "m:${it.note.id}" }) { item ->
            MangaQuoteCard(item = item, onClick = { onMangaNoteClick(item) }, compact = true)
        }
    }
}

/**
 * A saved passage on theme-relative paper. Its ink and leading rule follow the
 * current app palette; the stored highlighter colour remains a reader annotation.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun QuoteCard(
    item: QuoteDisplayItem,
    onQuoteClick: (QuoteDisplayItem) -> Unit,
    onEditTags: (QuoteDisplayItem) -> Unit = {},
    onFindRelated: ((QuoteDisplayItem) -> Unit)? = null,
    expanded: Boolean = false,
    onExpand: () -> Unit = {},
    compact: Boolean = false,
) {
    val accent = FolioTheme.colors.accentAnnotation
    val fade = rememberMotionAnimation<Float>(MotionKey.ReaderChromeToggle)
    FolioPaperSheet(accent = accent) {
        Text("\u201C${item.quote.text}\u201D",
            style = if (compact) FolioTheme.typography.quote.copy(fontSize = 16.sp, lineHeight = 23.sp) else FolioTheme.typography.quote,
            color = FolioTheme.colors.onSurface,
            maxLines = if (expanded) Int.MAX_VALUE else if (compact) 3 else 8, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().clickable(onClick = onExpand)
                .semantics { stateDescription = if (expanded) "Expanded passage and actions" else "Collapsed passage. Show full text and actions" })
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!compact) FolioCoverPlate(item.book.coverPath, item.book.title, item.book.displayAuthor,
                width = 28.dp, small = true, suppressFallbackText = true)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(listOf(item.book.title, item.book.displayAuthor).filter { it.isNotBlank() }.joinToString(" · "),
                    style = FolioTheme.typography.labelMedium, color = FolioTheme.colors.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                item.chapter?.title?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = FolioTheme.typography.labelSmall, color = FolioTheme.colors.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { onQuoteClick(item) }) { Text(item.openLabel) }
            TextButton(onClick = onExpand) { Text(if (expanded) "Less" else if (item.note != null) "Note & actions" else "More") }
        }
        AnimatedVisibility(expanded, enter = fadeIn(fade), exit = fadeOut(fade)) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item.note?.let {
                    FolioEyebrow("Your note", accent = accent)
                    Text(it.content, style = FolioTheme.typography.bodyMedium, color = FolioTheme.colors.onSurface)
                }
                if (item.tags.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    item.tags.forEach { TagChip(it) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (item.highlight != null) TextButton(onClick = { onEditTags(item) }) { Text("Edit tags") }
                    onFindRelated?.let { find -> TextButton(onClick = { find(item) }) { Text("Related passages") } }
                }
                com.folio.reader.experience.QuoteExperienceActions(item)
            }
        }
    }
}

@Composable
private fun TagChip(tag: Tag, compact: Boolean = false) {
    val color = tag.color?.let { androidx.compose.ui.graphics.Color(it) }
        ?: FolioTheme.colors.tertiaryContainer
    Surface(
        color = color.copy(alpha = 0.2f),
        shape = FolioShapes.chip
    ) {
        Text(
            text = tag.name,
            style = if (compact) FolioTheme.typography.labelSmall else FolioTheme.typography.labelMedium,
            color = FolioTheme.colors.onSurface,
            modifier = Modifier.padding(
                horizontal = if (compact) 4.dp else 8.dp,
                vertical = if (compact) 2.dp else 4.dp
            )
        )
    }
}

/**
 * The suggestions list.
 *
 * Anchored to the bottom of the hub rather than pushed as a new screen: the reader keeps
 * their place in the quote list, which is what makes comparing the source passage against
 * its neighbours possible at all.
 */
@Composable
private fun RelatedPanel(state: RelatedState, onClose: () -> Unit, modifier: Modifier = Modifier,
    onOpen: ((RelatedPassage) -> Unit)? = null) {
    // Glass over content, like every other over-content panel — a sheet rising
    // from the bottom, so its top corners are rounded. A pop-up: detached from the
    // opacity knobs and pinned to the highest opacity its own glass allows.
    val panelShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .folioVeil(panelShape, fillAlpha = FolioSurfaceOpacity.POPUP_GLASS)
            .padding(horizontal = FolioTokens.gutter, vertical = FolioTokens.space2)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Passages like this one",
                style = FolioTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = FolioTheme.colors.onSurface,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = "Close suggestions")
            }
        }

        when (state) {
            RelatedState.Idle -> Unit
            RelatedState.Loading -> Text(
                "Looking for passages with a similar meaning…",
                style = FolioTheme.typography.bodySmall,
                color = FolioTheme.colors.onSurfaceVariant
            )

            RelatedState.NotIndexed -> Text(
                "The semantic index is not built yet, so passages cannot be compared by " +
                    "meaning. Download the model in Settings, then index your library.",
                style = FolioTheme.typography.bodySmall,
                color = FolioTheme.colors.onSurfaceVariant
            )

            is RelatedState.Failed -> Text(
                state.message,
                style = FolioTheme.typography.bodySmall,
                color = FolioTheme.colors.error
            )

            is RelatedState.Ready -> if (state.passages.isEmpty()) {
                Text(
                    "No other passage in your library reads like this one yet.",
                    style = FolioTheme.typography.bodySmall,
                    color = FolioTheme.colors.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(state.passages) { passage -> RelatedPassageRow(passage, onOpen) }
                }
            }
        }
    }
}

@Composable
private fun RelatedPassageRow(passage: RelatedPassage, onOpen: ((RelatedPassage) -> Unit)? = null) {
    Column(modifier = Modifier.fillMaxWidth().then(if (onOpen == null) Modifier else
        Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button) { onOpen(passage) })
        .heightIn(min = 48.dp).padding(vertical = 4.dp)) {
        Text(
            text = "\u201C${passage.text}\u201D",
            style = FolioTheme.typography.bodySmall,
            color = FolioTheme.colors.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        if (onOpen != null) Text("Open chapter", style = FolioTheme.typography.labelSmall, color = FolioTheme.colors.primary)
        Text(
            text = listOfNotNull(passage.bookTitle, passage.chapterTitle)
                .filter { it.isNotBlank() }
                .joinToString(" · "),
            style = FolioTheme.typography.labelSmall,
            color = FolioTheme.colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
