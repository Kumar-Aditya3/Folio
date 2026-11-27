package com.folio.reader.ui.quotes

import com.folio.reader.ui.components.*
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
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
import com.folio.reader.ui.components.FolioMenu
import com.folio.reader.ui.components.FolioTopBar
import com.folio.reader.ui.components.LoadingPlaceholder
import com.folio.reader.ui.components.folioBackdropSource
import com.folio.reader.ui.components.folioVeil
import com.folio.reader.ui.components.folioPageWash
import com.folio.reader.ui.theme.FolioShapes
import com.folio.reader.ui.theme.FolioTheme
import com.folio.reader.ui.theme.FolioSurfaceOpacity
import com.folio.reader.ui.theme.FolioTokens
import com.folio.reader.ui.theme.folioBarTopInset
import kotlinx.coroutines.flow.drop

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun QuoteBrowserScreen(
    onBack: () -> Unit,
    onQuoteClick: (QuoteDisplayItem) -> Unit,
    onMangaNoteClick: (MangaQuoteItem) -> Unit = {},
    viewModel: QuoteBrowserViewModel,
    onOpenRelated: ((RelatedPassage) -> Unit)? = null,
    onOpenMangaPage: ((MangaQuoteItem) -> Unit)? = null,
) {
    var chooseSequence by remember { mutableStateOf(false) }
    var viewMode by rememberSaveable { mutableStateOf(QuoteBrowserViewModel.ViewMode.GRID) }
    var mangaTab by rememberSaveable { mutableStateOf(false) }
    var bookId by rememberSaveable { mutableStateOf<String?>(null) }
    var tagIds by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var passagesQuery by rememberSaveable { mutableStateOf("") }
    var mangaQuery by rememberSaveable { mutableStateOf("") }
    val query = if (mangaTab) mangaQuery else passagesQuery
    fun setQuery(value: String) { if (mangaTab) mangaQuery = value else passagesQuery = value }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var requestSearchFocus by remember { mutableStateOf(false) }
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

    LaunchedEffect(viewModel, mangaTab) {
        if (!mangaTab) allTags.value = viewModel.allTags()
    }

    // Cancel the view model's scope when the hub leaves composition, so its shared data flows and
    // edit coroutines don't outlive the screen.
    androidx.compose.runtime.DisposableEffect(viewModel) {
        onDispose { viewModel.close() }
    }

    val rawPassages = if (mangaTab) null else viewModel.passages.collectAsState().value
    val rawManga = if (mangaTab) viewModel.mangaNotes.collectAsState().value else null
    val books = remember(rawPassages) { rawPassages.orEmpty().map { it.book }.distinctBy { it.id }.sortedBy { it.displayTitle.lowercase() } }
    val filter = remember(bookId, tagIds, passagesQuery) { QuoteBrowserViewModel.FilterState(bookId, tagIds.toSet(), passagesQuery) }
    val displayItems = remember(viewModel, filter, rawPassages) { viewModel.filterPassages(rawPassages.orEmpty(), filter) }
    val mangaItems = remember(viewModel, mangaQuery, rawManga) { viewModel.filterMangaNotes(rawManga.orEmpty(), mangaQuery) }
    if (chooseSequence) com.folio.reader.experience.QuoteSequencePicker(displayItems) { chooseSequence = false }
    val hasFilters = query.isNotBlank() || (!mangaTab && (bookId != null || tagIds.isNotEmpty()))
    val passagesGrid = rememberLazyGridState()
    val mangaGrid = rememberLazyGridState()
    val passageFilters by rememberUpdatedState(filter)
    LaunchedEffect(passagesGrid) { snapshotFlow { passageFilters }.drop(1).collect { passagesGrid.requestScrollToItem(0) } }
    LaunchedEffect(mangaGrid) { snapshotFlow { mangaQuery }.drop(1).collect { mangaGrid.requestScrollToItem(0) } }
    val closeSearch: () -> Unit = {
        searchExpanded = false
        passagesQuery = ""
        mangaQuery = ""
        focus.clearFocus()
        keyboard?.hide()
    }
    LaunchedEffect(searchExpanded) {
        if (searchExpanded && requestSearchFocus) {
            androidx.compose.runtime.withFrameNanos { }
            focusRequester.requestFocus()
            requestSearchFocus = false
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

    // Keep source tabs visible and clear the measured rail, including at large font sizes.
    var railPx by remember { mutableStateOf(0) }
    val topInset = folioBarTopInset(with(LocalDensity.current) { railPx.toDp() })

    val onFindRelated: ((QuoteDisplayItem) -> Unit)? =
        if (viewModel.canFindRelated) ({ item -> viewModel.findRelatedFor(item) }) else null

    val openMangaNote: (MangaQuoteItem) -> Unit = { item ->
        focus.clearFocus()
        keyboard?.hide()
        if (onOpenMangaPage != null && item.canOpenPage) onOpenMangaPage(item) else onMangaNoteClick(item)
    }
    Box(modifier = Modifier.fillMaxSize().then(if (searchExpanded) Modifier.imePadding() else Modifier)) {
        when {
            displayItems.isNotEmpty() || mangaItems.isNotEmpty() -> androidx.compose.runtime.key(mangaTab) {
                QuoteGrid(displayItems, mangaItems, { item -> focus.clearFocus(); keyboard?.hide(); onQuoteClick(item) },
                    openMangaNote, topInset,
                    gridState = if (mangaTab) mangaGrid else passagesGrid,
                    compact = viewMode == QuoteBrowserViewModel.ViewMode.LIST,
                    hasMangaPageRoute = onOpenMangaPage != null,
                    onEditTags = { tagEditorFor = it }, onFindRelated = onFindRelated)
            }
            (if (mangaTab) rawManga == null else rawPassages == null) -> Box(
                modifier = Modifier.fillMaxSize().padding(top = topInset),
                contentAlignment = Alignment.Center
            ) {
                LoadingPlaceholder()
            }
            else -> Box(
                modifier = Modifier.fillMaxSize().padding(top = topInset),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    EmptyState(
                        icon = Icons.Outlined.FormatQuote,
                        headline = when {
                            mangaTab && hasFilters -> "No matching comic notes"
                            mangaTab -> "No comic notes yet"
                            hasFilters -> "No matching passages"
                            else -> "No saved passages yet"
                        },
                        body = when {
                            hasFilters -> "Try another search or clear the filters."
                            mangaTab -> "Add a note from a comic page to see it here."
                            else -> "Highlight or keep a passage in a book to see it here."
                        }
                    )
                    if (hasFilters) TextButton(onClick = {
                        setQuery("")
                        if (!mangaTab) { bookId = null; tagIds = arrayListOf() }
                    }) {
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
            title = "Saved passages",
            modifier = Modifier.align(Alignment.TopCenter),
            navigationIcon = {
                IconButton(onClick = back) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            },
            actions = {
                IconButton(onClick = {
                    if (searchExpanded) closeSearch() else {
                        requestSearchFocus = true
                        searchExpanded = true
                    }
                }) {
                    Icon(if (searchExpanded) Icons.Filled.Close else Icons.Filled.Search,
                        contentDescription = if (searchExpanded) "Close search" else if (mangaTab) "Search comic notes" else "Search passages")
                }
                Box {
                    IconButton(onClick = { actionsExpanded = true },
                        modifier = Modifier.onGloballyPositioned { actionsAnchor = it.boundsInWindow() }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = if (mangaTab) "Comic note actions" else "Passage actions")
                    }
                    FolioMenu(expanded = actionsExpanded, onDismissRequest = { actionsExpanded = false }, anchor = actionsAnchor) {
                        DropdownMenuItem(text = { Text(if (viewMode == QuoteBrowserViewModel.ViewMode.LIST) "Reading view" else "Compact view") },
                            onClick = {
                                actionsExpanded = false
                                viewMode = if (viewMode == QuoteBrowserViewModel.ViewMode.LIST)
                                    QuoteBrowserViewModel.ViewMode.GRID else QuoteBrowserViewModel.ViewMode.LIST
                            })
                        if (!mangaTab) DropdownMenuItem(text = { Text("Export book passages") }, enabled = displayItems.isNotEmpty(),
                            onClick = { actionsExpanded = false; chooseSequence = true })
                    }
                }
            },
            rail = {
                Box(modifier = Modifier.onSizeChanged { railPx = it.height }) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterChip(selected = !mangaTab, onClick = { mangaTab = false }, label = { Text("Passages") },
                                modifier = Modifier.heightIn(min = 48.dp))
                            FilterChip(selected = mangaTab, onClick = {
                                mangaTab = true
                                viewModel.closeRelated()
                            }, label = { Text("Comic notes") }, modifier = Modifier.heightIn(min = 48.dp))
                        }
                        if (searchExpanded) {
                            com.folio.reader.ui.library.FolioSearchField(
                                query = query,
                                onQueryChange = ::setQuery,
                                placeholder = if (mangaTab) "Search comic notes and titles" else "Search passages and titles",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                                    .focusRequester(focusRequester),
                            )
                        }
                        if (!mangaTab) FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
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
                                                 text = filter.bookId?.let { id -> books.find { it.id == id }?.displayTitle ?: "Selected book" }
                                                    ?: "All books",
                                                modifier = Modifier.widthIn(max = 180.dp),
                                                maxLines = 2,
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
                                            bookId = null
                                            bookDropdownExpanded = false
                                        }
                                    )
                                    books.forEach { book ->
                                        DropdownMenuItem(
                                            text = { Text(book.displayTitle) },
                                            onClick = {
                                                bookId = book.id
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
                                            tagIds = arrayListOf()
                                            tagDropdownExpanded = false
                                        }
                                    )
                                    allTags.value.forEach { tag ->
                                        val selected = tag.id in filter.tagIds
                                        DropdownMenuItem(
                                            text = { Text(tag.name) },
                                            onClick = {
                                                tagIds = ArrayList(if (selected) tagIds - tag.id else tagIds + tag.id)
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
    gridState: LazyGridState,
    compact: Boolean,
    hasMangaPageRoute: Boolean,
    onEditTags: (QuoteDisplayItem) -> Unit = {},
    onFindRelated: ((QuoteDisplayItem) -> Unit)? = null,
) {
    var expandedId by rememberSaveable { mutableStateOf<String?>(null) }
    LazyVerticalGrid(
        state = gridState,
        columns = if (compact) GridCells.Fixed(1) else GridCells.Adaptive(minSize = 380.dp),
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
            .folioBackdropSource().folioPageWash()
    ) {
        items(items, key = { "q:${it.quote.id}" }) { item ->
            QuoteCard(
                item = item, onQuoteClick = onQuoteClick, onEditTags = onEditTags,
                onFindRelated = onFindRelated, compact = compact,
                expanded = expandedId == item.quote.id,
                onExpand = { expandedId = if (expandedId == item.quote.id) null else item.quote.id },
            )
        }
        items(mangaItems, key = { "m:${it.note.id}" }) { item ->
            MangaQuoteCard(item = item, onClick = { onMangaNoteClick(item) }, compact = compact,
                opensPage = hasMangaPageRoute && item.canOpenPage)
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
    FolioPaperSheet(accent = accent) {
        Text("\u201C${item.quote.text}\u201D",
            style = if (compact) FolioTheme.typography.quote.copy(fontSize = 16.sp, lineHeight = 23.sp) else FolioTheme.typography.quote,
            color = FolioTheme.colors.onSurface,
            maxLines = if (expanded) Int.MAX_VALUE else if (compact) 3 else 8, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().clickable(onClick = onExpand)
                .semantics { stateDescription = if (expanded) "Expanded passage and actions" else "Collapsed passage. Show full text and actions" })
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(item.book.displayTitle, style = FolioTheme.typography.labelLarge, color = FolioTheme.colors.onSurface)
            Text(listOfNotNull(item.book.displayAuthor, item.chapter?.title).filter { it.isNotBlank() }.joinToString(" \u00B7 "),
                style = FolioTheme.typography.bodySmall, color = FolioTheme.colors.onSurfaceVariant)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { onQuoteClick(item) }) { Text(item.openLabel) }
            TextButton(onClick = onExpand) { Text(if (expanded) "Show less" else "Full passage & actions") }
        }
        if (expanded) {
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
