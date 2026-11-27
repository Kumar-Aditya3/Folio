package com.folio.reader.ui.book

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.folio.reader.model.Book
import com.folio.reader.model.CloudState
import com.folio.reader.model.Collection
import com.folio.reader.model.Series
import com.folio.reader.model.Tag
import com.folio.reader.model.ReaderPassageTarget
import com.folio.reader.ui.components.FolioChip
import com.folio.reader.ui.components.EmptyState
import com.folio.reader.ui.components.FolioDialog
import com.folio.reader.ui.components.FolioEyebrow
import com.folio.reader.ui.components.FolioMenu
import com.folio.reader.ui.components.FolioMenuItem
import com.folio.reader.ui.components.FolioTopBar
import com.folio.reader.ui.components.LoadingPlaceholder
import com.folio.reader.ui.components.folioBackdropSource
import com.folio.reader.ui.components.folioPageWash
import com.folio.reader.ui.theme.FolioTheme
import com.folio.reader.ui.theme.FolioTokens
import com.folio.reader.ui.theme.LocalFolioBarInset
import com.folio.reader.ui.theme.folioBarTopInset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookDetailScreen(
    onBackPress: () -> Unit,
    onStartReading: () -> Unit,
    onEditClick: () -> Unit = {},
    onDeleteClick: (() -> Unit)? = null,
    onShareClick: (() -> Unit)? = null,
    onTagClick: ((Tag) -> Unit)? = null,
    onSeriesClick: ((Series) -> Unit)? = null,
    onCollectionClick: ((Collection) -> Unit)? = null,
    viewModel: BookDetailViewModel,
    onOpenPassage: ((ReaderPassageTarget) -> Unit)? = null,
    onOpenRelatedBook: ((Book) -> Unit)? = null,
) {
    DisposableEffect(viewModel) { onDispose { viewModel.close() } }
    // No `initial`: book is a StateFlow, so this resolves to the overload that reads
    // its current value on the first frame — the seeded book from the tapped cover,
    // when there is one — so the header (and the shared cover/title the morph flies
    // to) is composed before the enter transition starts.
    val book by viewModel.book.collectAsState()
    val loadError by viewModel.loadError.collectAsState()
    val managementReady by viewModel.managementReady.collectAsState()
    val savedPlace by viewModel.savedPlace.collectAsState()
    val readingEnvironment = com.folio.reader.experience.LocalReadingEnvironment.current
    val sessions by viewModel.sessions.collectAsState(initial = emptyList())
    val highlights by viewModel.highlights.collectAsState(initial = emptyList())
    val bookmarks by viewModel.bookmarks.collectAsState(initial = emptyList())
    val notes by viewModel.notes.collectAsState(initial = emptyList())
    val series by viewModel.series.collectAsState(initial = null)
    val collections by viewModel.collections.collectAsState(initial = emptyList())
    val tags by viewModel.tags.collectAsState(initial = emptyList())
    val availableTags by viewModel.availableTags.collectAsState(initial = emptyList())
    val availableSeries by viewModel.availableSeries.collectAsState(initial = emptyList())
    val availableCollections by viewModel.availableCollections.collectAsState(initial = emptyList())
    val tagSuggestions by viewModel.tagSuggestions.collectAsState(initial = TagSuggestionState.Idle)
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showMetadataEditor by remember { mutableStateOf(false) }
    var showTagPicker by remember { mutableStateOf(false) }
    var showActions by remember { mutableStateOf(false) }
    var relatedLink by remember { mutableStateOf<BookRelatedLink?>(null) }
    var selectedSection by rememberSaveable(book?.id) { mutableStateOf<Int?>(null) }
    val savedEntries = remember(highlights, bookmarks, notes) {
        bookSavedEntries(highlights, bookmarks, notes)
    }

    if (showTagPicker && managementReady) {
        com.folio.reader.ui.tags.TagPickerDialog(
            tags = availableTags,
            assignedTagIds = tags.mapTo(mutableSetOf()) { it.id },
            onDismiss = { showTagPicker = false },
            onSave = { ids ->
                viewModel.updateBookTags(ids)
                showTagPicker = false
            }
        )
    }

    book?.let { currentBook ->
        if (showMetadataEditor && managementReady) {
            BookMetadataEditorDialog(
                book = currentBook,
                assignedCollectionIds = collections.mapTo(mutableSetOf()) { it.id },
                series = availableSeries,
                collections = availableCollections,
                onDismiss = { showMetadataEditor = false },
                onSave = { title, subtitle, authors, publisher, language, isbn, description, seriesId, seriesNumber, collectionIds, newSeriesName, newCollectionName ->
                    viewModel.saveMetadata(
                        title, subtitle, authors, publisher, language, isbn, description,
                        seriesId, seriesNumber, collectionIds, newSeriesName, newCollectionName
                    )
                    showMetadataEditor = false
                }
            )
        }
    }

    if (showDeleteConfirm && book != null) {
        com.folio.reader.ui.components.ConfirmDialog(
            title = "Delete Book",
            message = "Are you sure you want to delete '${book?.title}'? This will remove the book and its local files.",
            confirmText = "Delete",
            destructive = true,
            onConfirm = { onDeleteClick?.invoke() },
            onDismiss = { showDeleteConfirm = false }
        )
    }

    // §13.9 masthead/overlay pattern, mirrored from HomeScreen: the page runs to the
    // very top of the window and the glass masthead floats *over* it, instead of the
    // old Scaffold that reserved a flat bar and left the artwork starting under it
    // (which read as "clipped from the top"). The field atmosphere painted at the app
    // root (MainActivity.folioField) shows through because nothing here paints an
    // opaque background — that is what makes this screen sit in the same environment
    // as Home/Library/Stats rather than on its own flat colour.
    val listState = rememberLazyListState()
    // The runway the masthead needs: status icons + bar row. Scrolling content pads
    // by this (below), so the hero genuinely passes behind the glass as it collapses.
    val topInset = folioBarTopInset()
    val density = LocalDensity.current
    // Collapse fraction, offset-derived exactly like Home's 160dp hero range: 0 at the
    // top (title lives in the hero, bar is bare) → 1 once the hero has scrolled a full
    // range away (title has migrated into the bar). Once the first item is gone the
    // hero is fully off-screen, so the fraction pins to 1.
    val collapse by remember(listState, density) {
        val rangePx = with(density) { 160.dp.toPx() }
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) {
                1f
            } else {
                (listState.firstVisibleItemScrollOffset / rangePx).coerceIn(0f, 1f)
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        val b = book
        if (b == null) {
            Box(
                modifier = Modifier.fillMaxSize().padding(top = topInset),
                contentAlignment = Alignment.Center
            ) {
                val error = loadError
                if (error == null) LoadingPlaceholder()
                else EmptyState(
                    icon = Icons.Outlined.ErrorOutline,
                    headline = "Book unavailable",
                    body = error,
                    action = { TextButton(onClick = onBackPress) { Text("Go back") } },
                )
            }
        } else {
            val section = selectedSection ?: if (b.hasReadingHistory()) 0 else 1
            val openBook = {
                if (!b.hasReadingHistory() && onOpenPassage != null) {
                    onOpenPassage(ReaderPassageTarget(b.id, spineIndex = 0, locator = "/0/f0"))
                } else onStartReading()
            }
            if (onOpenRelatedBook != null) relatedLink?.let { link ->
                RelatedBooksDialog(b.id, link, viewModel, onDismiss = { relatedLink = null }, onOpen = { related ->
                    relatedLink = null
                    onOpenRelatedBook(related)
                })
            }
            LazyColumn(
                state = listState,
                // The backdrop the floating glass bar refracts — without a declared
                // source the masthead has nothing to bend and reads as a flat tint.
                modifier = Modifier
                    .fillMaxSize()
                    .folioBackdropSource().folioPageWash(),
                // Start the content below the masthead (top) and clear of the floating
                // nav capsule (bottom), the same contract Library/Stats honour via
                // LocalFolioTopInset / LocalFolioBarInset.
                contentPadding = PaddingValues(
                    top = topInset,
                    bottom = FolioTokens.spaceMovement + LocalFolioBarInset.current,
                ),
            ) {
                item {
                    BookHeaderSection(
                        book = b,
                        wordsRead = sessions.sumOf { it.wordsRead },
                        onCoverClick = openBook,
                        // Drives the finish projection from the reader's measured pace
                        // rather than a fixed wpm — same source the library rows and
                        // Home use, so the three surfaces agree about this book.
                        sessions = sessions,
                        savedPlace = savedPlace,
                    )
                }

                item(key = "sections") {
                    LazyRow(
                        modifier = Modifier.selectableGroup(),
                        contentPadding = PaddingValues(horizontal = FolioTokens.gutter, vertical = FolioTokens.space2),
                        horizontalArrangement = Arrangement.spacedBy(FolioTokens.space1),
                    ) {
                        items(3) { index ->
                            FolioChip(
                                selected = section == index,
                                onClick = { selectedSection = index },
                                label = listOf("Reading", "About", "Saved")[index],
                                modifier = Modifier.semantics {
                                    selected = section == index
                                    role = Role.Tab
                                },
                            )
                        }
                    }
                }

                if (section == 0) {
                    item(key = "reading") {
                        Box(Modifier.padding(horizontal = FolioTokens.gutter, vertical = FolioTokens.space2)) {
                            if (sessions.isEmpty() && highlights.isEmpty()) {
                                Text(
                                    "No reading sessions recorded yet.",
                                    style = FolioTheme.typography.bodyMedium,
                                    color = FolioTheme.colors.onSurfaceVariant,
                                )
                            } else {
                                BookReadingSection(
                                    sessions = sessions,
                                    highlights = highlights,
                                    totalWords = b.totalWords,
                                    progress = b.normalizedProgress,
                                )
                            }
                        }
                    }
                    if (sessions.isNotEmpty()) item(key = "reading-totals") {
                        Column {
                            Spacer(Modifier.height(FolioTokens.spaceBeat))
                            StatsRow(
                                sessionsCount = sessions.size,
                                wordsRead = sessions.sumOf { it.wordsRead },
                            )
                        }
                    }
                }

                if (section == 1) {
                    item(key = "about") {
                        BookAboutSection(
                            book = b,
                            series = series,
                            collections = collections,
                            tags = tags,
                            onTagClick = if (onOpenRelatedBook == null) onTagClick else ({
                                relatedLink = BookRelatedLink(BookRelatedKind.TAG, it.id, it.name)
                            }),
                            onSeriesClick = if (onOpenRelatedBook == null) onSeriesClick else ({
                                relatedLink = BookRelatedLink(BookRelatedKind.SERIES, it.id, it.name)
                            }),
                            onCollectionClick = if (onOpenRelatedBook == null) onCollectionClick else ({
                                relatedLink = BookRelatedLink(BookRelatedKind.COLLECTION, it.id, it.name)
                            }),
                            onAddTags = if (managementReady) ({ showTagPicker = true }) else null,
                            onSuggestTags = if (viewModel.canSuggestTags) ({ viewModel.suggestTags() }) else null,
                        )
                    }
                    if (tagSuggestions.isVisible) {
                        item(key = "tag-suggestions") {
                            Box(Modifier.padding(horizontal = FolioTokens.gutter, vertical = FolioTokens.spaceBeat)) {
                                TagSuggestionPanel(
                                    state = tagSuggestions,
                                    onApply = viewModel::applySuggestion,
                                    onApplyConfident = viewModel::applyConfidentSuggestions,
                                    onDismiss = viewModel::dismissSuggestions,
                                )
                            }
                        }
                    }
                    if (b.cloudState != CloudState.LOCAL_ONLY) {
                        item(key = "sync") {
                            Column {
                                Spacer(Modifier.height(FolioTokens.spaceBeat))
                                CloudStatusSection(cloudState = b.cloudState)
                            }
                        }
                    }
                }

                if (section == 2) {
                    item(key = "saved-heading") {
                        Column(
                            Modifier.padding(horizontal = FolioTokens.gutter, vertical = FolioTokens.space2),
                            verticalArrangement = Arrangement.spacedBy(FolioTokens.space1),
                        ) {
                            FolioEyebrow("Saved in this book")
                            Text(
                                if (savedEntries.isEmpty()) "No saved passages or notes yet. Save them while reading to return here."
                                else "${highlights.size} highlights, ${bookmarks.size} bookmarks, ${notes.size} notes",
                                style = FolioTheme.typography.bodySmall,
                                color = FolioTheme.colors.onSurfaceVariant,
                            )
                        }
                    }
                    items(savedEntries, key = { it.key }) { entry ->
                        BookSavedRow(entry, onOpenPassage)
                    }
                }
            }
        }

        // The masthead floats above the page (zIndex) so the hero collapses *behind*
        // its glass. It carries the back affordance and the book's own actions, and —
        // mirroring Home's wordmark→title cross-fade — the book title fades up into the
        // bar across the same scroll that collapses the hero.
        Box(modifier = Modifier.align(Alignment.TopCenter).zIndex(1f)) {
            FolioTopBar(
                // Empty: the title is driven entirely by titleContent so it can be the
                // book's (scroll-revealed) name rather than a static screen label.
                title = "",
                collapse = collapse,
                navigationIcon = {
                    FloatingIconButton(onClick = onBackPress) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                titleContent = {
                    // The collapsing book title. It is weightless until the hero has
                    // mostly gone (fraction > 0.4), then fades in over the back third of
                    // the scroll — the same timing Home uses to migrate the hero title
                    // into its masthead, so the two screens feel like one app.
                    val title = book?.title
                    if (title != null) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            color = FolioTheme.colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.graphicsLayer {
                                alpha = ((collapse - 0.4f) / 0.6f).coerceIn(0f, 1f)
                            },
                        )
                    }
                },
                actions = {
                    if (b != null) Box {
                        FloatingIconButton(onClick = { showActions = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "Manage book")
                        }
                        FolioMenu(expanded = showActions, onDismissRequest = { showActions = false }) {
                            FolioMenuItem(text = { Text("Edit metadata") }, enabled = managementReady, onClick = {
                                showActions = false
                                showMetadataEditor = true
                                onEditClick()
                            })
                            FolioMenuItem(text = { Text("Manage tags") }, enabled = managementReady, onClick = {
                                showActions = false
                                showTagPicker = true
                            })
                            if (onShareClick != null) FolioMenuItem(text = { Text("Share EPUB") }, onClick = {
                                showActions = false
                                onShareClick()
                            })
                            if (readingEnvironment != null) FolioMenuItem(text = { Text("Export reading journal") }, onClick = {
                                showActions = false
                                readingEnvironment.perform { openJournal(b.id) }
                            })
                            if (onDeleteClick != null) FolioMenuItem(text = {
                                Text("Delete book", color = FolioTheme.colors.error)
                            }, onClick = {
                                showActions = false
                                showDeleteConfirm = true
                            })
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun RelatedBooksDialog(
    bookId: String,
    link: BookRelatedLink,
    viewModel: BookDetailViewModel,
    onDismiss: () -> Unit,
    onOpen: (Book) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var books by remember(link) { mutableStateOf<List<Book>?>(null) }
    var pending by remember(link) { mutableStateOf(false) }
    var notice by remember(link) { mutableStateOf<String?>(null) }
    LaunchedEffect(bookId, link) {
        try {
            books = viewModel.relatedBooks(bookId, link)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            notice = "Couldn't load related books."
        }
    }
    FolioDialog(expanded = true, onDismissRequest = onDismiss, title = link.name) {
        val matches = books
        val message = notice ?: if (matches?.isEmpty() == true) "No other books here." else null
        if (message != null) {
            Text(message, Modifier.padding(vertical = 12.dp), style = FolioTheme.typography.bodyMedium,
                color = FolioTheme.colors.onSurfaceVariant)
        }
        if (matches == null && message == null) LoadingPlaceholder()
        if (!matches.isNullOrEmpty()) LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
            items(matches, key = { it.id }) { related ->
                Column(Modifier.fillMaxWidth().clickable(enabled = !pending, role = Role.Button) {
                    pending = true
                    scope.launch {
                        try {
                            val resolved = viewModel.resolveRelatedBook(related.id, link)
                            if (resolved == null) {
                                books = books?.filterNot { it.id == related.id }
                                notice = "That book is no longer in this list."
                            } else onOpen(resolved)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            notice = "Couldn't open that book."
                        } finally {
                            pending = false
                        }
                    }
                }.padding(vertical = 12.dp)) {
                    Text(related.title, style = FolioTheme.typography.titleSmall, color = FolioTheme.colors.onSurface)
                    if (related.displayAuthor.isNotBlank()) Text(related.displayAuthor,
                        style = FolioTheme.typography.bodySmall, color = FolioTheme.colors.onSurfaceVariant)
                }
            }
        }
        TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text("Close") }
    }
}

/** Small glass disc control that sits on the artwork instead of in a toolbar. */
@Composable
private fun FloatingIconButton(
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(38.dp)
            .clip(CircleShape)
            .background(FolioTheme.colors.surface.copy(alpha = 0.42f))
            .border(1.dp, FolioTheme.colors.outline.copy(alpha = 0.35f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun CloudStatusSection(cloudState: CloudState) {
    val (label, color) = when (cloudState) {
        CloudState.SYNCED -> "Backed up to cloud" to FolioTheme.colors.primary
        CloudState.UPLOADING, CloudState.UPLOADING_PROGRESS -> "Uploading to cloud…" to FolioTheme.colors.secondary
        CloudState.DOWNLOADING, CloudState.DOWNLOADING_PROGRESS -> "Downloading from cloud…" to FolioTheme.colors.secondary
        CloudState.REMOTE_ONLY -> "Available in cloud (not on this device)" to FolioTheme.colors.secondary
        CloudState.LOCAL_ONLY -> "On this device only" to FolioTheme.colors.secondary
        CloudState.SYNC_ERROR -> "Cloud backup failed — try again" to FolioTheme.colors.error
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = FolioTokens.gutter),
        verticalArrangement = Arrangement.spacedBy(FolioTokens.space1)
    ) {
        // Editorial kicker, as on every other section of the app — labels the region
        // rather than titling a box.
        FolioEyebrow(text = "Sync", accent = color)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FolioTokens.space1)
        ) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = color
            )
        }
    }
}
