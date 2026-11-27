package com.folio.reader.ui.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import com.folio.reader.ui.components.FolioMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.folio.reader.ml.SearchMode
import com.folio.reader.model.Book
import com.folio.reader.model.BookStatus
import com.folio.reader.model.Document
import com.folio.reader.model.DocumentCategory
import com.folio.reader.model.DocumentFormat
import com.folio.reader.model.Collection as FolioCollection
import com.folio.reader.model.Series
import com.folio.reader.ui.components.folioBackdropSource
import com.folio.reader.ui.components.LocalFolioScrollVelocity
import com.folio.reader.ui.components.folioFadeSwap
import com.folio.reader.ui.components.folioSizeTransformEligible
import com.folio.reader.ui.components.folioSwapSizeTransform
import com.folio.reader.ui.components.FolioSharedElementsSuppressed
import com.folio.reader.ui.components.rememberSwapInFlight
import com.folio.reader.ui.components.folioPageWash
import com.folio.reader.ui.manga.MangaLibraryRail
import com.folio.reader.ui.manga.MangaDownloadsChip
import com.folio.reader.ui.manga.MangaLibraryUpdateNotice
import com.folio.reader.ui.search.BookHit
import com.folio.reader.ui.search.BookSearchController
import com.folio.reader.ui.search.BookSearchResultsList
import com.folio.reader.ui.search.SearchScope
import com.folio.reader.ui.search.filterBookMetadata
import com.folio.reader.ui.theme.FolioShapes
import com.folio.reader.ui.theme.FolioTheme
import com.folio.reader.ui.theme.FolioTokens
import com.folio.reader.ui.theme.LocalFolioAndroidAppearance
import com.folio.reader.ui.theme.LocalFolioBarInset
import com.folio.reader.ui.theme.LocalFolioTopInset
import com.folio.reader.ui.theme.elements
import com.folio.reader.ui.theme.folioBarTopInset
import com.folio.reader.ui.theme.rememberMotionEnabled
import kotlinx.coroutines.launch

/** Top-level library category. Names are persisted, so existing values must remain stable. */
enum class LibraryMode { BOOKS, DOCUMENTS, MANGA }

internal val libraryModeDisplayOrder = listOf(
    LibraryMode.BOOKS,
    LibraryMode.MANGA,
    LibraryMode.DOCUMENTS
)

internal fun libraryModeDisplayIndex(mode: LibraryMode): Int =
    libraryModeDisplayOrder.indexOf(mode).coerceAtLeast(0)

internal fun libraryModeAtDisplayIndex(index: Int): LibraryMode =
    libraryModeDisplayOrder.getOrElse(index) { LibraryMode.BOOKS }

internal fun libraryTitleMatches(
    shelf: List<Book>?,
    allBooks: List<Book>,
    query: String,
    acrossLibrary: Boolean,
): List<Book>? = (if (acrossLibrary && query.isNotBlank()) allBooks else shelf)
    ?.let { filterBookMetadata(it, query) }

fun libraryModeFromPersistedName(name: String?): LibraryMode =
    LibraryMode.entries.firstOrNull { it.name == name } ?: LibraryMode.BOOKS

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onBookClick: (Book) -> Unit,
    onBookDetailClick: (Book) -> Unit,
    onImportClick: () -> Unit,
    /** Toggles the current shelf's rail search (books and documents; manga uses [onMangaSearchClick]). */
    onSearchClick: () -> Unit,
    onSettingsClick: () -> Unit,
    showSettingsAction: Boolean = true,
    onTagManagerClick: () -> Unit = {},
    onQuoteBrowserClick: () -> Unit = {},
    onRevisitClick: () -> Unit = {},
    onDeleteBooks: (Set<String>) -> Unit = {},
    onShareBooks: (Set<String>) -> Unit = {},
    onSetBookStatus: (Set<String>, BookStatus) -> Unit = { _, _ -> },
    viewModel: LibraryViewModel,
    /**
     * The unfiltered library, collected by the host for the app's whole lifetime
     * (`FolioNavModelImpl.libraryBooks`). Read for two things: the rail's books
     * search, and — more importantly — the value the shelf's own flow *seeds*
     * from, so the opening frame of a visit already shows the real shelf instead
     * of the skeleton. See [libraryShelfSeed] for why that matters and
     * `libraryBooks` for what it costs when it is missing.
     *
     * Deliberately a `StateFlow` and not a bare `Flow`: the seed has to be
     * correct on the destination's *first* composition, and `collectAsState`
     * cannot hand over a value until the frame after that — which is one frame
     * of skeleton inside the morph all over again, the exact thing this exists
     * to remove. The current value is read synchronously; the `collectAsState`
     * below only drives later updates.
     *
     * Null on hosts that do not hoist it (desktop, tests): the screen then falls
     * back to its own cold read and behaves exactly as it did before.
     */
    knownBooks: kotlinx.coroutines.flow.StateFlow<List<Book>>? = null,
    syncState: com.folio.reader.sync.SyncState? = null,
    onSyncNow: () -> Unit = {},
    libraryMode: LibraryMode = LibraryMode.BOOKS,
    onLibraryModeChange: (LibraryMode) -> Unit = {},
    booksViewMode: LibraryViewModel.ViewMode = LibraryViewModel.ViewMode.GRID,
    onBooksViewModeChange: (LibraryViewModel.ViewMode) -> Unit = {},
    preserveFeaturedBookDuringSelection: Boolean = false,
    documentLibraryViewModel: DocumentLibraryViewModel? = null,
    onDocumentImportClick: () -> Unit = {},
    onDocumentOpen: (Document) -> Unit = {},
    onDocumentDelete: (Document) -> Unit = {},
    onShareDocuments: (Set<String>) -> Unit = {},
    mangaContent: (@Composable () -> Unit)? = null,
    mangaExtensionsAvailable: Boolean = false,
    onMangaBrowseClick: () -> Unit = {},
    onMangaExtensionsClick: () -> Unit = {},
    onMangaHistoryClick: () -> Unit = {},
    onMangaImportClick: () -> Unit = {},
    onMangaSearchClick: () -> Unit = {},
    onMangaBackupImport: () -> Unit = {},
    onMangaBackupExport: () -> Unit = {},
    mangaViewMode: com.folio.reader.ui.manga.MangaViewMode = com.folio.reader.ui.manga.MangaViewMode.GRID,
    onMangaViewModeChange: (com.folio.reader.ui.manga.MangaViewMode) -> Unit = {},
    mangaLibraryViewModel: com.folio.reader.ui.manga.MangaLibraryViewModel? = null,
    onRemoveSelectedManga: ((Set<String>) -> Unit)? = null,
    onOpenStats: (() -> Unit)? = null,
    /** Books rail search: the field lives on the rail and never removes the mode switch. */
    bookSearchActive: Boolean = false,
    onBookSearchActiveChange: (Boolean) -> Unit = {},
    bookSearchController: BookSearchController? = null,
    onOpenBookHit: (BookHit) -> Unit = {},
    /** Documents rail search: same pattern as books, backed by the document query flow. */
    documentSearchActive: Boolean = false,
    onDocumentSearchActiveChange: (Boolean) -> Unit = {},
    /** Manga rail search + chrome, hosted here for the same reason as the other two. */
    mangaSearchActive: Boolean = false,
    onMangaSearchActiveChange: (Boolean) -> Unit = {},
    mangaSourcesAvailable: Boolean = false,
    onOpenMangaDownloads: () -> Unit = {},
) {
    val windowVisible = com.folio.reader.ui.theme.LocalFolioWindowVisible.current
    androidx.compose.runtime.DisposableEffect(viewModel, windowVisible) {
        val lease = if (windowVisible) viewModel.keepVisible() else null
        onDispose { lease?.close() }
    }
    var sortBy by remember { mutableStateOf(LibraryViewModel.SortBy.LAST_OPENED) }
    var sortAscending by remember { mutableStateOf(false) }
    var filter by rememberSaveable(stateSaver = FilterStateSaver) { mutableStateOf(LibraryViewModel.FilterState()) }
    var searchTitlesAcrossLibrary by rememberSaveable { mutableStateOf(false) }
    // Selection lives in the view model so the host's system-back handler can
    // clear it instead of falling through and exiting the app.
    val selectedBooks by viewModel.selectedBookIds.collectAsState()
    val coverSize by viewModel.coverSize.collectAsState()
    val isSelectionMode by viewModel.isSelectionMode.collectAsState()
    // Collection shelves: the manga/documents category row, over collections.
    // The selection is hoisted in the view model, so it survives navigation and
    // is remembered per device across launches.
    val shelfCollections by viewModel.collections.collectAsState()
    val selectedCollectionId by viewModel.selectedCollectionId.collectAsState()
    var manageCollectionsOpen by remember { mutableStateOf(false) }
    val bulkPickerBookIds by viewModel.bulkPickerBookIds.collectAsState()
    var overflowOpen by remember { mutableStateOf(false) }
    var mangaOverflowOpen by remember { mutableStateOf(false) }
    // View mode, sort and (manga) shelf filters live in their own "Display" menu.
    // They used to share the overflow with Tags, Revisit, Browse sources, history
    // and both backup routes, which made a twenty-item menu that ran the height of
    // the screen — the manga one especially.
    var displayOpen by remember { mutableStateOf(false) }
    var mangaDisplayOpen by remember { mutableStateOf(false) }
    var bookDeletionRequest by remember { mutableStateOf<Pair<Set<String>, String>?>(null) }
    var bookSelectionActionsOpen by remember { mutableStateOf(false) }
    var documentToDelete by remember { mutableStateOf<Document?>(null) }
    var documentPicker by remember { mutableStateOf<Pair<Document, Set<String>>?>(null) }
    var manageDocumentCategories by remember { mutableStateOf(false) }
    val documentCategories by remember(documentLibraryViewModel) {
        documentLibraryViewModel?.categories
            ?: kotlinx.coroutines.flow.MutableStateFlow<List<DocumentCategory>>(emptyList())
    }.collectAsState(initial = emptyList())
    val selectedDocumentCategory by remember(documentLibraryViewModel) {
        documentLibraryViewModel?.selectedCategoryId
            ?: kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    }.collectAsState(initial = null)
    val selectedDocumentIds by remember(documentLibraryViewModel) {
        documentLibraryViewModel?.selectedIds
            ?: kotlinx.coroutines.flow.MutableStateFlow<Set<String>>(emptySet())
    }.collectAsState(initial = emptySet())
    val documentSelectionActive by remember(documentLibraryViewModel) {
        documentLibraryViewModel?.isSelectionMode
            ?: kotlinx.coroutines.flow.MutableStateFlow(false)
    }.collectAsState(initial = false)
    val documentBulkInitial by remember(documentLibraryViewModel) {
        documentLibraryViewModel?.bulkPickerInitial
            ?: kotlinx.coroutines.flow.MutableStateFlow<Set<String>?>(null)
    }.collectAsState(initial = null)
    val documentScope = rememberCoroutineScope()

    val mangaSelActive by remember {
        mangaLibraryViewModel?.isSelectionMode ?: kotlinx.coroutines.flow.MutableStateFlow(false)
    }.collectAsState(initial = false)
    val mangaSelIds by remember {
        mangaLibraryViewModel?.selectedIds ?: kotlinx.coroutines.flow.MutableStateFlow(emptySet())
    }.collectAsState(initial = emptySet<String>())
    val mangaActiveFilters by remember {
        mangaLibraryViewModel?.activeFilters
            ?: kotlinx.coroutines.flow.MutableStateFlow<Set<com.folio.reader.ui.manga.MangaLibFilter>>(emptySet())
    }.collectAsState(initial = emptySet<com.folio.reader.ui.manga.MangaLibFilter>())

    bookDeletionRequest?.let { (ids, title) ->
        com.folio.reader.ui.components.ConfirmDialog(
            title = if (ids.size == 1) "Delete book?" else "Delete ${ids.size} books?",
            message = if (title.isNotBlank()) "Delete '$title' and its local files? This cannot be undone here."
                else "Delete these ${ids.size} book entries and their local files? This is not just removing them from this collection.",
            confirmText = if (ids.size == 1) "Delete book" else "Delete ${ids.size} books",
            destructive = true,
            onConfirm = {
                bookDeletionRequest = null
                onDeleteBooks(ids)
                viewModel.clearSelection()
            },
            onDismiss = { bookDeletionRequest = null }
        )
    }
    if (manageCollectionsOpen) {
        val manageScope = rememberCoroutineScope()
        BookCollectionManagerDialog(
            collections = shelfCollections,
            onCreate = { name -> manageScope.launch { viewModel.createCollection(name) } },
            onRename = { id, name -> viewModel.renameCollection(id, name) },
            onDelete = { id -> viewModel.deleteCollection(id) },
            onDismiss = { manageCollectionsOpen = false }
        )
    }
    if (documentToDelete != null) {
        com.folio.reader.ui.components.ConfirmDialog(
            title = "Delete document",
            message = "Delete '${documentToDelete?.title}' and its local files?",
            confirmText = "Delete",
            destructive = true,
            onConfirm = {
                documentToDelete?.let(onDocumentDelete)
                documentToDelete = null
            },
            onDismiss = { documentToDelete = null }
        )
    }
    if (manageDocumentCategories) {
        DocumentCategoryManagerDialog(
            categories = documentCategories,
            onCreate = { name -> documentScope.launch { documentLibraryViewModel?.createCategory(name) } },
            onRename = { id, name -> documentLibraryViewModel?.renameCategory(id, name) },
            onDelete = { id -> documentLibraryViewModel?.deleteCategory(id) },
            onDismiss = { manageDocumentCategories = false }
        )
    }
    documentPicker?.let { (document, initial) ->
        DocumentCategoryPickerDialog(
            categories = documentCategories,
            initialSelected = initial,
            onCreate = { name -> documentLibraryViewModel?.createCategory(name) },
            onApply = { documentLibraryViewModel?.setCategoriesFor(document.id, it) },
            onDismiss = { documentPicker = null }
        )
    }
    documentBulkInitial?.let { initial ->
        DocumentCategoryPickerDialog(
            categories = documentCategories,
            initialSelected = initial,
            onCreate = { name -> documentLibraryViewModel?.createCategory(name) },
            onApply = { documentLibraryViewModel?.applyBulkCategories(it) },
            onDismiss = { documentLibraryViewModel?.closeBulkPicker() }
        )
    }

    // `remember`ed for the same reason as the shelf flows below: `allSeries()`
    // builds a *new* flow per call, and a flow whose identity changes on every
    // recomposition makes `collectAsState` tear down and resubscribe — a fresh
    // database read each time this screen recomposes.
    val allSeriesFlow = remember(viewModel) { viewModel.allSeries() }
    val allSeries by allSeriesFlow.collectAsState(initial = emptyList())
    bulkPickerBookIds?.let { ids ->
        BookCollectionPickerDialog(
            collections = shelfCollections,
            bookCount = ids.size,
            onCreate = { name -> viewModel.createCollection(name) },
            onApply = { viewModel.applyBulkCollections(it) },
            onDismiss = { viewModel.closeBulkPicker() }
        )
    }
    // The whole library, unfiltered: the rail's books search fans out over every
    // book, not just the ones the status/series chips are currently showing.
    //
    // The fallback is `remember`ed rather than called inline because
    // `allBooks()` returns a *new* flow per call: a flow rebuilt on every
    // recomposition makes `collectAsState` tear down and re-subscribe each time,
    // which is a fresh database read per recomposition of this screen.
    val knownBooksFlow: kotlinx.coroutines.flow.Flow<List<Book>> =
        knownBooks ?: remember(viewModel) { viewModel.allBooks() }
    val allBooks by knownBooksFlow.collectAsState(initial = knownBooks?.value.orEmpty())
    val railScope = rememberCoroutineScope()
    // §5.1: pace captions keyed by book id. Empty unless the host supplied a
    // session repository, so callers that don't want the extra read pay nothing.
    val finishEstimates by remember(viewModel) { viewModel.finishEstimates() }
        .collectAsState(initial = emptyMap())

    // `null` means "the shelf has not been measured yet" and is what the loading
    // branch keys off. It must not be the *initial* value on a warm entry — see
    // libraryShelfSeed, which is where the reasoning and the tests live.
    //
    // Sampled from the hoisted flow's *current* value rather than from
    // `allBooks` above: this is the argument to `collectAsState`, which reads it
    // once at subscription time, and it has to be right on the destination's
    // first frame. `allBooks` cannot be — `collectAsState` only delivers a
    // flow's value on the frame *after* the first composition, so seeding from
    // it would put one frame of skeleton inside the morph. See
    // [libraryShelfSeedFrom], which is where the reasoning and the tests live.
    //
    // Restricted to the shelf that has already settled: the seed used to be the whole
    // unfiltered library, which the `shelfReady` gate below was trusted to hide. Seeding
    // the actual shelf means the opening frame cannot be another collection's books.
    val booksInitial: List<Book>? = remember(knownBooks) {
        libraryShelfSeedFrom(knownBooks, viewModel.settledShelfIds())
    }
    // Keyed on the shelf's own inputs so the flow is only rebuilt when the shelf
    // actually changes, for the same reason as `knownBooksFlow` above.
    val shelfState = LibraryViewModel.LibraryState(
        viewMode = booksViewMode,
        sortBy = sortBy,
        sortAscending = sortAscending,
        filter = filter,
        selectedBookIds = selectedBooks,
        isSelectionMode = isSelectionMode
    )
    val shelfFlow = remember(viewModel, shelfState) { viewModel.filteredBooks(shelfState) }
    val books by shelfFlow.collectAsState(initial = booksInitial)
    // Gates the books shelf on a fresh start: the remembered collection is restored
    // from a suspend settings read, so until it lands the shelf would paint the
    // unfiltered library and then snap to the remembered collection — the "category
    // bleed". Retained across warm re-entry, so it only holds the skeleton on the
    // genuine cold read. See LibraryViewModel.shelfReady.
    val shelfReady by viewModel.shelfReady.collectAsState()

    val documentState by remember(documentLibraryViewModel) {
        documentLibraryViewModel?.state ?: kotlinx.coroutines.flow.MutableStateFlow(DocumentLibraryState())
    }.collectAsState()
    val mangaMode = libraryMode == LibraryMode.MANGA
    val documentMode = libraryMode == LibraryMode.DOCUMENTS
    val bookSearchVisible = !mangaMode && !documentMode && bookSearchActive
    val searchPinned = when (libraryMode) {
        LibraryMode.BOOKS -> bookSearchActive
        LibraryMode.MANGA -> mangaSearchActive
        LibraryMode.DOCUMENTS -> documentSearchActive
    }
    val showFormatSwitch = mangaContent != null || documentLibraryViewModel != null
    val androidShelf = showFormatSwitch && LocalFolioAndroidAppearance.current
    var categoriesExpanded by rememberSaveable { mutableStateOf(false) }
    val activeCategory = if (!androidShelf) null else when (libraryMode) {
        LibraryMode.BOOKS -> shelfCollections.firstOrNull { it.id == selectedCollectionId }?.name
        LibraryMode.DOCUMENTS -> documentCategories.firstOrNull { it.id == selectedDocumentCategory }?.name
        LibraryMode.MANGA -> mangaLibraryViewModel?.let { model ->
            val categories by model.categories.collectAsState()
            val id by model.selectedCategoryId.collectAsState()
            categories.firstOrNull { it.id == id }?.name
        }
    }
    var shelfToolsOpen by remember(libraryMode) { mutableStateOf(false) }
    val closeDocumentSearch = {
        documentLibraryViewModel?.setQuery("")
        onDocumentSearchActiveChange(false)
    }

    // System back clears a bulk selection before it can do anything else. The
    // handlers are claimed here — inside the screen that shows the selection
    // bar — because the host-level handler only sees a back the nav stack
    // could not consume first, and a hold-selected shelf must never leak a
    // back press into navigation.
    com.folio.reader.ui.components.FolioBackHandler(
        enabled = !mangaMode && !documentMode && isSelectionMode
    ) { viewModel.clearSelection() }
    com.folio.reader.ui.components.FolioBackHandler(
        enabled = documentMode && documentSelectionActive
    ) { documentLibraryViewModel?.clearSelection() }
    com.folio.reader.ui.components.FolioBackHandler(
        enabled = mangaMode && mangaSelActive
    ) { mangaLibraryViewModel?.clearSelection() }
    // A back gesture with a search rail open closes the rail and returns to the shelf,
    // rather than navigating away from the Library. Claimed here — in the screen that
    // shows the rail — because the host's back walk evaluates `navController.popBackStack()`
    // before its own search-close branch, so a back reaching the host pops the Library
    // destination first. The most-recently-composed handler wins, so intercepting here
    // keeps the gesture from ever falling through to that pop. One per mode, matching the
    // mode whose rail is open.
    com.folio.reader.ui.components.FolioBackHandler(
        enabled = bookSearchVisible
    ) { onBookSearchActiveChange(false) }
    com.folio.reader.ui.components.FolioBackHandler(
        enabled = documentMode && documentSearchActive
    ) { closeDocumentSearch() }
    com.folio.reader.ui.components.FolioBackHandler(
        enabled = mangaMode && mangaSearchActive
    ) { onMangaSearchActiveChange(false) }

    // Opening a title filter must not load vectors or start an inference session.
    com.folio.reader.ui.search.BookSearchSession(bookSearchController, bookSearchVisible)
    LaunchedEffect(bookSearchVisible, allBooks.isNotEmpty()) {
        val controller = bookSearchController ?: return@LaunchedEffect
        if (bookSearchVisible && allBooks.isNotEmpty() && controller.scope != SearchScope.TITLES &&
            controller.query.isNotBlank() && !controller.searching &&
            (controller.query != controller.resultQuery || controller.scope != controller.resultScope)) {
            controller.runSearch(controller.query, controller.scope, allBooks, railScope)
        }
    }
    val headerState = com.folio.reader.ui.components.rememberFolioHeaderState()
    LaunchedEffect(searchPinned) { headerState.reset() }
    // A green tick with a red "1" on it was the loudest object in the bar and said
    // nothing a reader can act on. The badge now appears only when sync actually
    // wants attention.
    val syncNeedsAttention = syncState != null && syncState.isConfigured && (
        syncState.isSyncing ||
            syncState.lastError != null ||
            syncState.quotaLimited ||
            (syncState.pendingUploadCount + syncState.pendingDownloadCount) > 0
        )

    val railPxByMode = remember { mutableStateMapOf<LibraryMode, Int>() }
    val searchRailPxByMode = remember { mutableStateMapOf<LibraryMode, Int>() }
    var formatRailPx by remember { mutableStateOf(0) }
    var lastRailPx by rememberSaveable { mutableStateOf(0) }
    val railContent: (@Composable () -> Unit)? = when (libraryMode) {
        LibraryMode.MANGA -> mangaLibraryViewModel?.let { mangaVm -> ({
            Column {
                MangaLibraryRail(
                    viewModel = mangaVm,
                    searchActive = mangaSearchActive,
                    onSearchActiveChange = onMangaSearchActiveChange,
                    sourcesAvailable = mangaSourcesAvailable,
                    onOpenDownloads = onOpenMangaDownloads,
                    leading = null,
                    showUpdateNotice = !androidShelf,
                    verticalCategories = androidShelf,
                )
                if (mangaSearchActive) {
                    val searchScope by mangaVm.searchScope.collectAsState()
                    val categories by mangaVm.categories.collectAsState()
                    val categoryId by mangaVm.selectedCategoryId.collectAsState()
                    val filters by mangaVm.activeFilters.collectAsState()
                    val shelf = categories.firstOrNull { it.id == categoryId }?.name ?: "Current category"
                    val summary = if (searchScope == com.folio.reader.ui.manga.MangaSearchScope.SOURCES)
                        "Installed sources in the selected languages. Library categories and filters do not apply."
                    else "Titles in $shelf" + if (filters.isEmpty()) "." else ". Filters: ${filters.joinToString { it.label }}."
                    Text(
                        summary,
                        Modifier.padding(horizontal = FolioTokens.gutter, vertical = 4.dp),
                        style = FolioTheme.typography.bodySmall, color = FolioTheme.colors.onSurfaceVariant,
                    )
                }
            }
        }) }
        LibraryMode.DOCUMENTS -> ({
            AnimatedContent(
                    targetState = documentSearchActive && documentLibraryViewModel != null,
                    transitionSpec = {
                        (fadeIn(tween(FolioTokens.motionFast.toInt())) +
                            expandVertically(expandFrom = Alignment.Top)) togetherWith
                            (fadeOut(tween(FolioTokens.motionFast.toInt())) +
                                shrinkVertically(shrinkTowards = Alignment.Top))
                    },
                    label = "documentsRail",
                ) { search ->
                if (search && documentLibraryViewModel != null) {
                    LibrarySearchRail(
                        query = documentState.query,
                        onQueryChange = { documentLibraryViewModel?.setQuery(it) },
                        placeholder = "Search document metadata",
                        scopeSummary = "Title, filename, author, description and file type in " +
                            (documentCategories.firstOrNull { it.id == selectedDocumentCategory }?.name ?: "the current category") +
                            (documentState.formatFilter?.let { ". Format: ${it.name}" } ?: "") + ". Not document text.",
                        onClose = closeDocumentSearch,
                    )
                } else {
                    com.folio.reader.ui.components.FolioCategoryRail(
                        categories = documentCategories.map { com.folio.reader.ui.components.FolioCategoryChip(
                            it.id, it.name, it.id != DocumentCategory.MAIN_ID || documentCategories.size > 1,
                        ) },
                        selectedId = selectedDocumentCategory,
                        onSelect = { documentLibraryViewModel?.selectCategory(it) },
                        onReorder = { documentLibraryViewModel?.reorderCategories(it) },
                        onRename = { id, name -> documentLibraryViewModel?.renameCategory(id, name) },
                        onDelete = { documentLibraryViewModel?.deleteCategory(it) },
                        onEdit = { manageDocumentCategories = true },
                        vertical = androidShelf,
                    )
                }
            }
        })
        LibraryMode.BOOKS -> ({
            val controller = bookSearchController
            AnimatedContent(
                    targetState = bookSearchActive && controller != null,
                    transitionSpec = {
                        (fadeIn(tween(FolioTokens.motionFast.toInt())) +
                            expandVertically(expandFrom = Alignment.Top)) togetherWith
                            (fadeOut(tween(FolioTokens.motionFast.toInt())) +
                                shrinkVertically(shrinkTowards = Alignment.Top))
                    },
                    label = "booksRail",
                ) { search ->
                if (search && controller != null) {
                    Column(Modifier.fillMaxWidth()) {
                        val titleBooks = if (searchTitlesAcrossLibrary) allBooks else books.orEmpty()
                        LibrarySearchRail(
                            query = controller.query,
                            onQueryChange = { q ->
                                controller.runSearch(q, controller.scope,
                                    if (controller.scope == SearchScope.TITLES) titleBooks else allBooks, railScope)
                            },
                            placeholder = "Search ${controller.scope.label.lowercase()}",
                             scopeSummary = com.folio.reader.ui.search.bookSearchScopeDescription(
                                controller.scope,
                                shelfCollections.firstOrNull { it.id == selectedCollectionId }?.name ?: "Current shelf",
                                buildList {
                                    addAll(filter.statuses.map { it.name.lowercase().replace('_', ' ') })
                                    filter.author?.let { add("author: $it") }
                                    if (filter.seriesId != null) add("series")
                                    if (filter.tagId != null) add("tag")
                                    if (filter.progressMin > 0 || filter.progressMax < 100) add("progress ${filter.progressMin}-${filter.progressMax}%")
                                    if (filter.dateAddedAfter != null || filter.dateAddedBefore != null) add("date added")
                                    if (filter.lastReadAfter != null || filter.lastReadBefore != null) add("last read")
                                    if (filter.completionDateAfter != null || filter.completionDateBefore != null) add("completion date")
                                },
                                titlesAcrossLibrary = searchTitlesAcrossLibrary,
                             ),
                            onClose = { onBookSearchActiveChange(false) },
                            scopeOptions = listOf("Titles & authors / This shelf", "Titles & authors / All books") +
                                SearchScope.entries.drop(1).map { it.label },
                            scopeSelected = if (controller.scope == SearchScope.TITLES) {
                                if (searchTitlesAcrossLibrary) 1 else 0
                            } else controller.scope.ordinal + 1,
                            onScopeSelect = { index ->
                                val scope = SearchScope.entries[(index - 1).coerceAtLeast(0)]
                                if (scope == SearchScope.TITLES) searchTitlesAcrossLibrary = index == 1
                                controller.runSearch(
                                    controller.query,
                                    scope,
                                    if (scope == SearchScope.TITLES && !searchTitlesAcrossLibrary) books.orEmpty() else allBooks,
                                    railScope,
                                )
                            },
                        )
                        // Retrieval mode, exactly as the reader's search screen offers it: the
                        // same three chips, under the same two conditions — Content scope only,
                        // and only on a build that can do semantics at all.
                        //
                        // Content-only is not a simplification, it is the same rule the other
                        // surface has and for the same reason: Titles/Highlights/Notes/Bookmarks
                        // are exact-match lookups over short strings, so an embedding adds
                        // nothing, and showing "Meaning" over a title list would promise
                        // something the index cannot deliver. Semantics *are* meaningful here
                        // because this is the field that searches inside books — the library
                        // rail is the road most readers take to content search, and until now
                        // it led to a search that had no mode at all.
                        if (controller.scope == SearchScope.CONTENT && controller.semanticAvailable) {
                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                    horizontal = FolioTokens.gutter,
                                    vertical = 2.dp,
                                ),
                            ) {
                                items(SearchMode.entries.toList(), key = { "railmode:${it.name}" }) { m ->
                                    com.folio.reader.ui.components.FolioChip(
                                        selected = controller.mode == m,
                                        onClick = {
                                            controller.mode = m
                                            controller.runSearch(
                                                controller.query,
                                                controller.scope,
                                                allBooks,
                                                railScope,
                                            )
                                        },
                                        label = m.label,
                                    )
                                }
                            }
                        }
                        if (controller.scope == SearchScope.CONTENT) Text(
                            text = if (!controller.semanticAvailable || controller.mode == SearchMode.FULL_TEXT)
                                "Word prefixes in chapter text, not an exact phrase."
                            else if (controller.mode == SearchMode.SEMANTIC) "Related meaning in indexed book passages."
                            else "Word matches and related meaning, combined.",
                            modifier = Modifier.padding(horizontal = FolioTokens.gutter, vertical = 2.dp),
                            style = FolioTheme.typography.bodySmall, color = FolioTheme.colors.onSurfaceVariant,
                        )
                    }
                } else {
                    LibraryFilterChips(
                        filter = filter,
                        allSeries = allSeries,
                        onFilterChange = { filter = it },
                        collections = shelfCollections,
                        selectedCollectionId = selectedCollectionId,
                        onSelectCollection = { viewModel.selectCollection(it) },
                        onEditCollections = { manageCollectionsOpen = true },
                        onReorderCollections = { viewModel.reorderCollections(it) },
                        onRenameCollection = { id, name -> viewModel.renameCollection(id, name) },
                        onDeleteCollection = { viewModel.deleteCollection(it) },
                        verticalCategories = androidShelf,
                    )
                }
            }
        })
    }

    val shelfDensity = LocalDensity.current
    val mastheadInset = folioBarTopInset()
    val shelfInset: @Composable (LibraryMode) -> Dp = { mode ->
        val searchHeight = searchRailPxByMode[mode].takeIf { searchPinned && mode == libraryMode }
        val railHeight = searchHeight ?: railPxByMode[mode] ?: lastRailPx
        val controlsHeight = with(shelfDensity) { railHeight.toDp() }
        val formatHeight = if (showFormatSwitch) with(shelfDensity) { formatRailPx.toDp() }.coerceAtLeast(48.dp) else 0.dp
        folioBarTopInset(formatHeight + controlsHeight)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val overflowInMast = androidShelf && maxWidth >= 358.dp + 130.dp * (shelfDensity.fontScale - 1f).coerceAtLeast(0f)
        val sidebarWidth = libraryCategoryWidth(maxWidth)
        val selectionActive = documentMode && documentSelectionActive || mangaMode && mangaSelActive ||
            !mangaMode && !documentMode && isSelectionMode
        LaunchedEffect(searchPinned, selectionActive) { if (searchPinned || selectionActive) shelfToolsOpen = false }
        val barTitle = when {
            documentMode && documentSelectionActive -> "${selectedDocumentIds.size} selected"
            mangaMode && mangaSelActive -> "${mangaSelIds.size} selected"
            !mangaMode && !documentMode && isSelectionMode -> "${selectedBooks.size} selected"
            else -> "Library"
        }
        val clearSelection: @Composable () -> Unit = {
            IconButton(onClick = {
                when {
                    documentMode -> documentLibraryViewModel?.clearSelection()
                    mangaMode -> mangaLibraryViewModel?.clearSelection()
                    else -> viewModel.clearSelection()
                }
            }) { Icon(Icons.Filled.Close, contentDescription = "Clear selection") }
        }
        val quickActions: @Composable () -> Unit = {
            IconButton(onClick = {
                when (libraryMode) {
                    LibraryMode.MANGA -> onMangaSearchClick()
                    LibraryMode.DOCUMENTS -> if (documentSearchActive) closeDocumentSearch() else onSearchClick()
                    LibraryMode.BOOKS -> onSearchClick()
                }
            }) { Icon(Icons.Filled.Search, contentDescription = "Search") }
            IconButton(onClick = {
                when (libraryMode) {
                    LibraryMode.BOOKS -> onImportClick()
                    LibraryMode.DOCUMENTS -> onDocumentImportClick()
                    LibraryMode.MANGA -> onMangaImportClick()
                }
            }) { Icon(Icons.Filled.Add, contentDescription = "Import") }
        }
        val selectionActions: @Composable () -> Unit = {
                when {
                    documentMode && documentSelectionActive -> {
                        IconButton(onClick = {
                            onShareDocuments(selectedDocumentIds)
                            documentLibraryViewModel?.clearSelection()
                        }) {
                            Icon(Icons.Filled.Share, contentDescription = "Share files")
                        }
                        IconButton(onClick = { documentLibraryViewModel?.requestBulkCategories() }) {
                            Icon(Icons.AutoMirrored.Filled.Label, contentDescription = "Set categories")
                        }

                    }
                    mangaMode && mangaSelActive -> {
                        IconButton(onClick = { mangaLibraryViewModel?.requestBulkCategories() }) {
                            Icon(Icons.AutoMirrored.Filled.Label, contentDescription = "Set categories")
                        }
                        IconButton(onClick = { mangaLibraryViewModel?.markSelectedRead(true) }) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = "Mark read")
                        }
                        IconButton(onClick = { mangaLibraryViewModel?.markSelectedRead(false) }) {
                            Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = "Mark unread")
                        }
                        IconButton(onClick = {
                            onRemoveSelectedManga?.invoke(mangaSelIds)
                                ?: mangaLibraryViewModel?.removeSelected()
                        }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Remove from library", tint = FolioTheme.colors.error)
                        }

                    }
                    !mangaMode && !documentMode && isSelectionMode -> {
                        // Add to collections first: it is the reason selection
                        // exists on a shelf — the same Label action the manga and
                        // document selection bars lead with.
                        IconButton(onClick = { viewModel.requestBulkCollections() }) {
                            Icon(Icons.AutoMirrored.Filled.Label, contentDescription = "Add to collections")
                        }
                        IconButton(onClick = {
                            onShareBooks(selectedBooks)
                            viewModel.clearSelection()
                        }) {
                            Icon(Icons.Filled.Share, contentDescription = "Share files")
                        }
                        Box {
                            IconButton(onClick = { bookSelectionActionsOpen = true }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "Selected book actions")
                            }
                            com.folio.reader.ui.components.FolioMenu(
                                expanded = bookSelectionActionsOpen,
                                onDismissRequest = { bookSelectionActionsOpen = false },
                            ) {
                                FolioMenuItem(text = { Text("Mark as reading") }, onClick = {
                                    bookSelectionActionsOpen = false
                                    onSetBookStatus(selectedBooks, BookStatus.READING)
                                    viewModel.clearSelection()
                                })
                                FolioMenuItem(text = { Text("Mark as finished") }, onClick = {
                                    bookSelectionActionsOpen = false
                                    onSetBookStatus(selectedBooks, BookStatus.FINISHED)
                                    viewModel.clearSelection()
                                })
                                FolioMenuItem(text = { Text("Delete books and files", color = FolioTheme.colors.error) }, onClick = {
                                    bookSelectionActionsOpen = false
                                    if (selectedBooks.isNotEmpty()) bookDeletionRequest = selectedBooks.toSet() to ""
                                })
                            }
                        }

                    }
                    else -> Unit
                }
        }
        val syncAction: @Composable () -> Unit = {
            if (syncState != null && syncNeedsAttention) {
                com.folio.reader.ui.components.SyncStatusBadge(syncState = syncState, onClick = onSyncNow)
            }
        }
        val displayAction: @Composable (Boolean) -> Unit = { labelled ->
                     Box {
                         val open = {
                             when (libraryMode) {
                                 LibraryMode.BOOKS, LibraryMode.DOCUMENTS -> displayOpen = true
                                 LibraryMode.MANGA -> mangaDisplayOpen = true
                             }
                         }
                         if (labelled) TextButton(onClick = open) {
                             Icon(Icons.Filled.Tune, null, Modifier.size(18.dp))
                             Spacer(Modifier.width(8.dp))
                             Text(if (libraryMode == LibraryMode.BOOKS) "Display and sort" else "Display, sort and filters")
                         } else IconButton(onClick = open) {
                            Icon(Icons.Filled.Tune, contentDescription = "Display and sort")
                        }
                        when (libraryMode) {
                            LibraryMode.MANGA -> {
                            com.folio.reader.ui.components.FolioMenu(expanded = mangaDisplayOpen, onDismissRequest = { mangaDisplayOpen = false }) {
                                com.folio.reader.ui.components.FolioMenuLabel("View")
                                ViewModeRow(
                                    selected = mangaViewMode.ordinal,
                                    onSelect = { index ->
                                        onMangaViewModeChange(com.folio.reader.ui.manga.MangaViewMode.entries[index])
                                    },
                                )
                                com.folio.reader.ui.components.FolioMenuLabel("Sort")
                                com.folio.reader.ui.manga.MangaSortBy.entries.forEach { o ->
                                    val active = mangaLibraryViewModel?.sortBy?.value == o
                                    FolioMenuItem(
                                        text = {
                                            Text(o.label, color = if (active) FolioTheme.colors.primary else FolioTheme.colors.onSurface)
                                        },
                                        leadingIcon = { ViewCheck(active) },
                                        onClick = {
                                            mangaDisplayOpen = false
                                            mangaLibraryViewModel?.sortBy?.value = o
                                        },
                                    )
                                }
                                com.folio.reader.ui.components.FolioMenuLabel("Filter")
                                com.folio.reader.ui.manga.MangaLibFilter.entries.forEach { f ->
                                    val active = f in mangaActiveFilters
                                    FolioMenuItem(
                                        text = {
                                            Text(f.label, color = if (active) FolioTheme.colors.primary else FolioTheme.colors.onSurface)
                                        },
                                        leadingIcon = { ViewCheck(active) },
                                        // Menu stays open so several filters can be combined in one go.
                                        onClick = { mangaLibraryViewModel?.toggleFilter(f) },
                                    )
                                }
                            }
                            }
                            LibraryMode.DOCUMENTS -> {
                                com.folio.reader.ui.components.FolioMenu(
                                    expanded = displayOpen,
                                    onDismissRequest = { displayOpen = false },
                                ) {
                                    com.folio.reader.ui.components.FolioMenuLabel("View")
                                    ViewModeRow(
                                        selected = documentState.viewMode.ordinal,
                                        optionCount = DocumentViewMode.entries.size,
                                        onSelect = { index -> documentLibraryViewModel?.setViewMode(DocumentViewMode.entries[index]) },
                                    )
                                    com.folio.reader.ui.components.FolioMenuLabel("Sort")
                                    DocumentSortBy.entries.forEach { option ->
                                        val active = option == documentState.sortBy
                                        FolioMenuItem(
                                            text = { Text(option.label, color = if (active) FolioTheme.colors.primary else FolioTheme.colors.onSurface) },
                                            leadingIcon = { ViewCheck(active) },
                                            onClick = { displayOpen = false; documentLibraryViewModel?.setSort(option) },
                                        )
                                    }
                                    HorizontalDivider()
                                    com.folio.reader.ui.components.FolioMenuLabel("Format")
                                    FolioMenuItem(
                                        text = {
                                            Text(
                                                "All formats",
                                                color = if (documentState.formatFilter == null) FolioTheme.colors.primary else FolioTheme.colors.onSurface
                                            )
                                        },
                                        leadingIcon = { ViewCheck(documentState.formatFilter == null) },
                                        onClick = { documentLibraryViewModel?.setFormatFilter(null) }
                                    )
                                    DocumentFormat.entries.forEach { format ->
                                        val active = format == documentState.formatFilter
                                        FolioMenuItem(
                                            text = { Text(format.name, color = if (active) FolioTheme.colors.primary else FolioTheme.colors.onSurface) },
                                            leadingIcon = { ViewCheck(active) },
                                            onClick = { documentLibraryViewModel?.setFormatFilter(format) }
                                        )
                                    }
                                    HorizontalDivider()
                                    FolioMenuItem(
                                        text = { Text(if (documentState.sortAscending) "Ascending" else "Descending") },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = if (documentState.sortAscending) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                                                contentDescription = null,
                                                tint = FolioTheme.colors.primary,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        },
                                        onClick = { displayOpen = false; documentLibraryViewModel?.toggleSortDirection() },
                                    )
                                }
                            }
                            LibraryMode.BOOKS -> {
                            com.folio.reader.ui.components.FolioMenu(expanded = displayOpen, onDismissRequest = { displayOpen = false }) {
                                val bookFriendlyNames = linkedMapOf(
                                    LibraryViewModel.SortBy.LAST_OPENED to "Recently opened",
                                    LibraryViewModel.SortBy.DATE_ADDED to "Date added",
                                    LibraryViewModel.SortBy.TITLE to "Title",
                                    LibraryViewModel.SortBy.AUTHOR to "Author",
                                    LibraryViewModel.SortBy.PROGRESS to "Progress",
                                    LibraryViewModel.SortBy.READING_TIME to "Length",
                                    LibraryViewModel.SortBy.COMPLETION_DATE to "Completion date",
                                    LibraryViewModel.SortBy.FILE_SIZE to "File size",
                                )
                                com.folio.reader.ui.components.FolioMenuLabel("View")
                                ViewModeRow(
                                    selected = booksViewMode.ordinal,
                                    onSelect = { index ->
                                        onBooksViewModeChange(LibraryViewModel.ViewMode.entries[index])
                                    },
                                )
                                if (booksViewMode == LibraryViewModel.ViewMode.GRID) {
                                    HorizontalDivider()
                                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                                        Text("Cover size", style = FolioTheme.typography.labelMedium)
                                        androidx.compose.material3.Slider(
                                            value = coverSize, onValueChange = viewModel::setCoverSize,
                                            onValueChangeFinished = viewModel::saveCoverSize,
                                            valueRange = 88f..176f,
                                            modifier = Modifier.semantics { contentDescription = "Library cover size" },
                                        )
                                        Text("Smaller covers show more titles. Text keeps its size.",
                                            style = FolioTheme.typography.bodySmall, color = FolioTheme.colors.onSurfaceVariant)
                                    }
                                }
                                com.folio.reader.ui.components.FolioMenuLabel("Sort")
                                bookFriendlyNames.forEach { (option, label) ->
                                    FolioMenuItem(
                                        text = {
                                            Text(
                                                label,
                                                color = if (option == sortBy) FolioTheme.colors.primary else FolioTheme.colors.onSurface,
                                            )
                                        },
                                        leadingIcon = { ViewCheck(option == sortBy) },
                                        onClick = { displayOpen = false; sortBy = option },
                                    )
                                }
                                HorizontalDivider()
                                FolioMenuItem(
                                    text = { Text(if (sortAscending) "Ascending" else "Descending") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (sortAscending) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                                            contentDescription = null,
                                            tint = FolioTheme.colors.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    },
                                    onClick = { displayOpen = false; sortAscending = !sortAscending },
                                )
                            }
                        }
                    }
                    }
        }
        val overflowAction: @Composable () -> Unit = {
                     Box {
                         if (!documentMode || showSettingsAction) {
                             IconButton(onClick = {
                                 if (mangaMode) mangaOverflowOpen = true else overflowOpen = true
                             }) {
                                 Icon(Icons.Filled.MoreVert, contentDescription = "More")
                             }
                          } else if (!androidShelf) {
                            Spacer(Modifier.width(48.dp))
                        }
                        if (mangaMode) {
                            com.folio.reader.ui.components.FolioMenu(expanded = mangaOverflowOpen, onDismissRequest = { mangaOverflowOpen = false }) {
                                FolioMenuItem(
                                    text = { Text("Browse sources") },
                                    onClick = { mangaOverflowOpen = false; onMangaBrowseClick() },
                                )
                                // Downloads live on the manga rail (with a live queue
                                // count) — the overflow item was redundant.
                                FolioMenuItem(
                                    text = { Text("Reading history") },
                                    onClick = { mangaOverflowOpen = false; onMangaHistoryClick() },
                                )
                                FolioMenuItem(
                                    text = { Text("Check for new chapters") },
                                    onClick = { mangaOverflowOpen = false; mangaLibraryViewModel?.updateLibrary() },
                                )
                                if (mangaExtensionsAvailable) {
                                    FolioMenuItem(
                                        text = { Text("Extensions") },
                                        onClick = { mangaOverflowOpen = false; onMangaExtensionsClick() },
                                    )
                                }
                                HorizontalDivider()
                                FolioMenuItem(
                                    text = { Text("Import backup") },
                                    onClick = { mangaOverflowOpen = false; onMangaBackupImport() },
                                )
                                FolioMenuItem(
                                    text = { Text("Export backup") },
                                    onClick = { mangaOverflowOpen = false; onMangaBackupExport() },
                                )
                                if (showSettingsAction) {
                                    HorizontalDivider()
                                    FolioMenuItem(
                                        text = { Text("Settings") },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Filled.Settings,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        },
                                        onClick = { mangaOverflowOpen = false; onSettingsClick() },
                                    )
                                }
                            }
                        } else if (documentMode) {
                            com.folio.reader.ui.components.FolioMenu(expanded = overflowOpen, onDismissRequest = { overflowOpen = false }) {
                                if (showSettingsAction) {
                                    FolioMenuItem(
                                        text = { Text("Settings") },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Filled.Settings,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        },
                                        onClick = { overflowOpen = false; onSettingsClick() },
                                    )
                                }
                            }
                        } else {
                            com.folio.reader.ui.components.FolioMenu(expanded = overflowOpen, onDismissRequest = { overflowOpen = false }) {
                                FolioMenuItem(
                                    text = { Text("Tags") },
                                    onClick = { overflowOpen = false; onTagManagerClick() }
                                )
                                FolioMenuItem(
                                    text = { Text("Revisit Items") },
                                    onClick = { overflowOpen = false; onRevisitClick() }
                                )
                                FolioMenuItem(
                                    text = { Text("Quotes") },
                                    onClick = { overflowOpen = false; onQuoteBrowserClick() }
                                )
                                // Desktop reaches Stats from here; the Android host has
                                // it in the nav capsule and passes null.
                                if (onOpenStats != null) {
                                    HorizontalDivider()
                                    FolioMenuItem(
                                        text = { Text("Stats") },
                                        onClick = { overflowOpen = false; onOpenStats() }
                                    )
                                }
                                if (showSettingsAction) {
                                    HorizontalDivider()
                                    FolioMenuItem(
                                        text = { Text("Settings") },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Filled.Settings,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        },
                                        onClick = { overflowOpen = false; onSettingsClick() },
                                    )
                                }
                            }
                        }
                     }
        }
        val publishRailHeight = Modifier.onSizeChanged { size ->
            if (searchPinned) searchRailPxByMode[libraryMode] = size.height
            else {
                railPxByMode[libraryMode] = size.height
                lastRailPx = size.height
            }
        }
        com.folio.reader.ui.components.FolioTopBar(
            title = barTitle,
            collapse = if (showFormatSwitch || searchPinned) 0f else headerState.collapse,
            modifier = Modifier.align(Alignment.TopCenter).zIndex(3f).then(
                 if (androidShelf) Modifier.semantics { paneTitle = "Library" } else Modifier
            ),
            navigationIcon = if (selectionActive) clearSelection else null,
            actions = {
                if (selectionActive) {
                     if (!androidShelf) selectionActions()
                } else {
                     if (!androidShelf) syncAction()
                    quickActions()
                     if (!androidShelf) displayAction(false)
                     if (!androidShelf || overflowInMast) overflowAction()
                }
            },
             rail = if (androidShelf) null else ({
                Column {
                    if (showFormatSwitch) {
                        LibraryModeSwitch(libraryMode, onLibraryModeChange, Modifier.onSizeChanged { formatRailPx = it.height }
                            .padding(horizontal = FolioTokens.gutter))
                    }
                    Box(publishRailHeight) { railContent?.invoke() }
                }
            }),
        )
        if (androidShelf && shelfToolsOpen && !selectionActive && !searchPinned) {
            com.folio.reader.ui.components.FolioDialog(true, { shelfToolsOpen = false }, title = "Shelf tools") {
                if (!documentMode && (!mangaMode || mangaLibraryViewModel != null)) {
                    Row(Modifier.padding(horizontal = FolioTokens.gutter)) {
                        if (mangaMode) mangaLibraryViewModel?.let { MangaDownloadsChip(it, onOpenMangaDownloads) }
                        else FilterDropdown(filter, allSeries, onFilterChange = { filter = it })
                    }
                    HorizontalDivider(Modifier.padding(horizontal = FolioTokens.gutter, vertical = 6.dp))
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = FolioTokens.gutter),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { displayAction(true) }
                    syncAction()
                    if (!overflowInMast) overflowAction()
                }
            }
        }

        // A short dissolve between the shelves. The hard cut read as a jump, and the
        // slide + scale + SizeTransform the §17 pass put in its place read worse: the
        // chrome above the shelf is *shared*, so a swap has to leave the page exactly
        // where it is. A slide uncovers a bare band at the page edge, a scale softens
        // every cover and glyph for the whole cross, and SizeTransform measures the
        // incoming grid against an interpolated width, which changes its column count
        // and then snaps it back — the "layout changes for a split second" report.
        // Scroll and selection ride the saveable state holder, so each shelf returns
        // exactly where it was; only the dissolve is animated.
        val shelfStateHolder = rememberSaveableStateHolder()
        val bookGridScroll = rememberSaveable(selectedCollectionId, saver = LazyGridState.Saver) { LazyGridState() }
        val swapMotion = rememberMotionEnabled()
        // SizeTransform is opt-in per swap and gated on the two shelves' item
        // counts: the re-column failure above is a function of how many rows the
        // incoming grid has to measure, so a swap between two small shelves
        // (a handful of documents, a couple of manga) gets the smoothness and a
        // swap involving a full shelf keeps the plain dissolve. maxOf because it
        // is the taller side that decides the row count.
        val shelfItemCount = maxOf(
            books?.size ?: 0,
            documentState.items.size,
        )
        val shelfContent: @Composable (Modifier) -> Unit =
            { modifier ->
                AnimatedContent(
                    targetState = libraryMode,
                    modifier = modifier,
                    transitionSpec = {
                        folioFadeSwap(
                            swapMotion,
                            sizeTransform = folioSwapSizeTransform()
                                .takeIf { !androidShelf && folioSizeTransformEligible(shelfItemCount) },
                        )
                    },
                    label = "shelf swap",
                ) { mode ->
                    CompositionLocalProvider(LocalFolioTopInset provides if (androidShelf) 0.dp else shelfInset(mode)) {
                        // Only ever render the shelf whose mode matches the *current* selection.
                        // AnimatedContent keeps the outgoing mode composed and visible through the
                        // cross-fade, while the masthead rail switches to the new mode immediately —
                        // so without this guard the new mode's rail is painted over the previous
                        // mode's grid (e.g. a manga shelf under the Books collection row, briefly
                        // exposing another tab's — possibly private — collection). Blanking the
                        // outgoing child closes that leak; the incoming shelf still fades in.
                        if (mode != libraryMode) {
                            Box(Modifier.fillMaxSize())
                        } else when (mode) {
                            LibraryMode.MANGA -> shelfStateHolder.SaveableStateProvider("manga") {
                                mangaContent?.invoke()
                            }
                            LibraryMode.DOCUMENTS -> shelfStateHolder.SaveableStateProvider("documents") {
                                DocumentLibraryContent(
                                    state = documentState,
                                    categoryId = selectedDocumentCategory,
                                    selectedIds = selectedDocumentIds,
                                    isSelectionMode = documentSelectionActive,
                                    onImport = onDocumentImportClick,
                                    onOpen = onDocumentOpen,
                                    onDelete = { documentToDelete = it },
                                    onCategories = { document ->
                                        documentScope.launch {
                                            val initial = documentLibraryViewModel
                                                ?.categoriesFor(document.id)
                                                ?: emptySet()
                                            documentPicker = document to initial
                                        }
                                    },
                                    onToggleSelection = {
                                        documentLibraryViewModel?.toggleSelection(it)
                                    },
                                    onShare = { onShareDocuments(setOf(it.id)) },
                                    onRetry = { documentLibraryViewModel?.retry() },
                                    onClearFilters = {
                                        documentLibraryViewModel?.setQuery("")
                                        documentLibraryViewModel?.setFormatFilter(null)
                                    },
                                )
                             }
                             LibraryMode.BOOKS -> shelfStateHolder.SaveableStateProvider("books") {
                                 val controller = bookSearchController
                                 if (bookSearchVisible && controller != null && controller.scope != SearchScope.TITLES) {
                                     val searchInset = LocalFolioTopInset.current
                                     Box(Modifier.fillMaxSize()) {
                                         BookSearchResultsList(
                                             query = controller.query,
                                             scope = controller.scope,
                                             titleMatches = controller.titleMatches,
                                             results = controller.results,
                                             annotationResults = controller.annotationResults,
                                             noStrongMatch = controller.noStrongMatch,
                                             searching = controller.searching,
                                             semanticUnavailable = controller.semanticUnavailable,
                                             failure = controller.failure,
                                             resultQuery = controller.resultQuery,
                                             resultScope = controller.resultScope,
                                             resultMode = controller.resultMode,
                                             listState = controller.state.listState,
                                             expandedKeyState = controller.state.expandedKeyState,
                                             onOpenTitle = onBookDetailClick,
                                             onOpenHit = onOpenBookHit,
                                             modifier = Modifier.fillMaxSize(),
                                         )
                                         if (controller.searching) {
                                             androidx.compose.material3.LinearProgressIndicator(
                                                 modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter).padding(top = searchInset),
                                                 color = FolioTheme.colors.accentProgress,
                                                 trackColor = FolioTheme.colors.accentProgress.copy(alpha = 0.18f),
                                             )
                                         }
                                     }
                                 } else {
                                     val queryText = if (bookSearchVisible) controller?.query?.trim().orEmpty() else ""
                                     val searchingAllTitles = queryText.isNotEmpty() && searchTitlesAcrossLibrary
                                     // Don't present a stale shelf's titles while its membership is resolving.
                                     val shelf = books.takeIf { shelfReady || isSelectionMode }
                                     val displayed = remember(shelf, allBooks, queryText, searchingAllTitles) {
                                         libraryTitleMatches(shelf, allBooks, queryText, searchingAllTitles)
                                     }
                                     if (displayed != null && displayed.isEmpty() && queryText.isNotEmpty()) {
                                         Box(Modifier.fillMaxSize().padding(top = LocalFolioTopInset.current,
                                             bottom = LocalFolioBarInset.current), contentAlignment = Alignment.Center) {
                                             com.folio.reader.ui.components.EmptyState(
                                                 icon = Icons.Filled.Search,
                                                 headline = "No titles or authors for \"$queryText\"",
                                                 body = if (searchingAllTitles) "No match across all books. Try another title or author."
                                                     else "No match on this shelf with its current filters.",
                                                 action = if (searchingAllTitles) null else ({
                                                     Button(onClick = {
                                                         searchTitlesAcrossLibrary = true
                                                         controller?.runSearch(queryText, SearchScope.TITLES, allBooks, railScope)
                                                     }) { Text("Search all books") }
                                                 }),
                                             )
                                         }
                                     } else {
                                         LibraryContent(
                                             books = displayed,
                                             libraryEmpty = allBooks.isEmpty(),
                                             viewMode = booksViewMode,
                                              coverSize = coverSize,
                                              bookGridScroll = bookGridScroll,
                                             selectedBooks = selectedBooks,
                                             isSelectionMode = isSelectionMode,
                                             preserveFeaturedDuringSelection = preserveFeaturedBookDuringSelection,
                                             finishEstimates = finishEstimates,
                                             onBookClick = {
                                                 if (isSelectionMode) viewModel.toggleSelection(it.id)
                                                 else onBookDetailClick(it)
                                             },
                                             onBookLongClick = { viewModel.toggleSelection(it.id) },
                                             onDeleteBook = { bookDeletionRequest = setOf(it.id) to it.title },
                                             onImportClick = onImportClick,
                                             onClearFilters = if (filter.hasFilters()) ({ filter = LibraryViewModel.FilterState() }) else null,
                                         )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        CompositionLocalProvider(LocalFolioScrollVelocity provides if (androidShelf) null else headerState.velocity) {
            Box(
                Modifier.fillMaxSize()
                    .then(if (androidShelf) Modifier else Modifier.nestedScroll(headerState.nestedScrollConnection))
                    .folioBackdropSource().folioPageWash(),
            ) {
                if (androidShelf) {
                    val toolsAvailable = !searchPinned && !selectionActive
                    val categoriesAvailable = toolsAvailable && when (libraryMode) {
                        LibraryMode.BOOKS -> true
                        LibraryMode.MANGA -> mangaLibraryViewModel != null
                        LibraryMode.DOCUMENTS -> documentLibraryViewModel != null
                    }
                    val categoriesVisible = categoriesAvailable && categoriesExpanded
                    Column(Modifier.fillMaxSize().padding(top = mastheadInset)) {
                        Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            ShelfCategoryToggle(activeCategory, categoriesVisible, categoriesAvailable) {
                                categoriesExpanded = !categoriesExpanded
                            }
                            Box(Modifier.weight(1f)) {
                                ShelfFormatTabs(libraryMode, enabled = !selectionActive, onSelect = onLibraryModeChange)
                            }
                            if (toolsAvailable) {
                                val highlighted = syncNeedsAttention || when (libraryMode) {
                                    LibraryMode.BOOKS -> filter.hasFilters()
                                    LibraryMode.MANGA -> mangaActiveFilters.isNotEmpty()
                                    LibraryMode.DOCUMENTS -> documentState.formatFilter != null
                                }
                                val elements = FolioTheme.elements
                                IconButton(onClick = { shelfToolsOpen = true }, modifier = Modifier.size(ShelfControlTarget)) {
                                    Icon(Icons.Filled.Tune, "Shelf tools", Modifier.size(19.dp),
                                        tint = if (highlighted) elements.actionInk else elements.mutedInk)
                                }
                            } else Spacer(Modifier.width(ShelfControlTarget))
                        }
                        when {
                            selectionActive -> Row(
                                Modifier.fillMaxWidth().heightIn(min = ShelfControlTarget).padding(end = 10.dp),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically,
                            ) { selectionActions() }
                            searchPinned -> railContent?.invoke()
                            mangaMode && mangaLibraryViewModel != null -> MangaLibraryUpdateNotice(mangaLibraryViewModel)
                        }
                        LibraryCategoryViewport(categoriesVisible, sidebarWidth,
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            categories = {
                                if (categoriesAvailable) shelfStateHolder.SaveableStateProvider("categories-${libraryMode.name}") {
                                    railContent?.invoke()
                                }
                            }, content = shelfContent)
                    }
                } else {
                    shelfContent(Modifier)
                }
            }
        }
    }
}

/**
 * The books collection editor — the same manage dialog the manga and documents
 * shelves open from their rail's Edit chip: create inline, rename in place,
 * delete (Main only while another collection exists, so the library never
 * loses its last shelf).
 */
@Composable
private fun BookCollectionManagerDialog(
    collections: List<FolioCollection>,
    onCreate: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var newCollection by remember { mutableStateOf("") }
    // §16 P5: the app's own in-window pane rather than Material's `AlertDialog` (see FolioDialog).
    com.folio.reader.ui.components.FolioDialog(
        expanded = true,
        onDismissRequest = onDismiss,
        title = "Collections",
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = newCollection,
                        onValueChange = { newCollection = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("New collection") },
                        singleLine = true
                    )
                    TextButton(
                        onClick = {
                            val name = newCollection.trim()
                            if (name.isNotEmpty()) {
                                onCreate(name)
                                newCollection = ""
                            }
                        },
                        enabled = newCollection.isNotBlank()
                    ) {
                        Text("Add")
                    }
                }
                androidx.compose.foundation.lazy.LazyColumn(
                    modifier = Modifier.heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(collections, key = { it.id }) { collection ->
                        BookCollectionRow(
                            collection = collection,
                            canDelete = collection.id != FolioCollection.MAIN_ID || collections.size > 1,
                            onRename = { onRename(collection.id, it) },
                            onDelete = { onDelete(collection.id) }
                        )
                    }
                }
            }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    }
}

@Composable
private fun BookCollectionRow(
    collection: FolioCollection,
    canDelete: Boolean,
    onRename: (String) -> Unit,
    onDelete: () -> Unit
) {
    var editing by remember(collection.id) { mutableStateOf(false) }
    var name by remember(collection.id, collection.name) { mutableStateOf(collection.name) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (editing) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                modifier = Modifier.weight(1f),
                singleLine = true
            )
            TextButton(
                onClick = {
                    if (name.isNotBlank()) onRename(name.trim())
                    editing = false
                }
            ) {
                Text("Save")
            }
        } else {
            Text(
                collection.name,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            TextButton(onClick = { editing = true }) {
                Text("Rename")
            }
            IconButton(onClick = onDelete, enabled = canDelete) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = if (canDelete) {
                        "Remove"
                    } else {
                        "Create another collection before removing this one"
                    }
                )
            }
        }
    }
}

@Composable
private fun DocumentCategoryManagerDialog(
    categories: List<DocumentCategory>,
    onCreate: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var newCategory by remember { mutableStateOf("") }
    // §16 P5: the app's own in-window pane rather than Material's `AlertDialog` (see FolioDialog).
    com.folio.reader.ui.components.FolioDialog(
        expanded = true,
        onDismissRequest = onDismiss,
        title = "Categories",
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = newCategory,
                        onValueChange = { newCategory = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("New category") },
                        singleLine = true
                    )
                    TextButton(
                        onClick = {
                            val name = newCategory.trim()
                            if (name.isNotEmpty()) {
                                onCreate(name)
                                newCategory = ""
                            }
                        },
                        enabled = newCategory.isNotBlank()
                    ) {
                        Text("Add")
                    }
                }
                androidx.compose.foundation.lazy.LazyColumn(
                    modifier = Modifier.heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(categories, key = { it.id }) { category ->
                        DocumentCategoryRow(
                            category = category,
                            canDelete = category.id != DocumentCategory.MAIN_ID || categories.size > 1,
                            onRename = { onRename(category.id, it) },
                            onDelete = { onDelete(category.id) }
                        )
                    }
                }
            }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    }
}

@Composable
private fun DocumentCategoryRow(
    category: DocumentCategory,
    canDelete: Boolean,
    onRename: (String) -> Unit,
    onDelete: () -> Unit
) {
    var editing by remember(category.id) { mutableStateOf(false) }
    var name by remember(category.id, category.name) { mutableStateOf(category.name) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (editing) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                modifier = Modifier.weight(1f),
                singleLine = true
            )
            TextButton(
                onClick = {
                    if (name.isNotBlank()) onRename(name.trim())
                    editing = false
                }
            ) {
                Text("Save")
            }
        } else {
            Text(
                category.name,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            TextButton(onClick = { editing = true }) {
                Text("Rename")
            }
            IconButton(onClick = onDelete, enabled = canDelete) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = if (canDelete) {
                        "Remove"
                    } else {
                        "Create another category before removing this one"
                    }
                )
            }
        }
    }
}

@Composable
internal fun DocumentCategoryPickerDialog(
    categories: List<DocumentCategory>,
    initialSelected: Set<String>,
    onCreate: suspend (String) -> String?,
    onApply: suspend (Set<String>) -> Unit,
    onDismiss: () -> Unit
) {
    LibraryAssignmentDialog(
        title = "Categories",
        choices = categories.map { it.id to it.name },
        initialSelected = initialSelected,
        kind = "category",
        onCreate = onCreate,
        onConfirm = onApply,
        onDismiss = onDismiss,
    )
}

/**
 * Bulk collections for the selected books, saved on confirmation.
 */
@Composable
internal fun BookCollectionPickerDialog(
    collections: List<FolioCollection>,
    bookCount: Int,
    onCreate: suspend (String) -> String?,
    onApply: suspend (Set<String>) -> Unit,
    onDismiss: () -> Unit
) {
    LibraryAssignmentDialog(
        title = "Add to collections",
        choices = collections.map { it.id to it.name },
        initialSelected = emptySet(),
        kind = "collection",
        onCreate = onCreate,
        onConfirm = onApply,
        onDismiss = onDismiss,
        description = if (bookCount == 1) "Add this book to the selected collections. It stays on its current shelves."
            else "Add $bookCount books to the selected collections. They stay on their current shelves.",
        addOnly = true,
    )
}

@Composable
private fun DocumentLibraryContent(
    state: DocumentLibraryState,
    categoryId: String?,
    selectedIds: Set<String>,
    isSelectionMode: Boolean,
    onImport: () -> Unit,
    onOpen: (Document) -> Unit,
    onDelete: (Document) -> Unit,
    onCategories: (Document) -> Unit,
    onToggleSelection: (String) -> Unit,
    onShare: (Document) -> Unit,
    onRetry: () -> Unit,
    onClearFilters: () -> Unit,
) {
    // Retain only this search/category's last successful view, never another shelf's files.
    var retainedItems by remember(state.query, state.formatFilter, categoryId) {
        mutableStateOf(emptyList<DocumentLibraryItem>())
    }
    androidx.compose.runtime.SideEffect {
        if (!state.isLoading && state.errorMessage == null) retainedItems = state.items
    }
    val visibleItems = if (state.errorMessage != null) retainedItems else state.items
    val filtered = state.query.isNotBlank() || state.formatFilter != null
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when {
            visibleItems.isEmpty() && (state.isLoading || state.isImporting) -> com.folio.reader.ui.components.LoadingPlaceholder(Modifier.fillMaxSize())
            visibleItems.isEmpty() && state.errorMessage != null -> com.folio.reader.ui.components.EmptyState(
                icon = Icons.Outlined.ErrorOutline,
                headline = "Couldn't load documents",
                body = state.errorMessage,
                action = { Button(onClick = onRetry) { Text("Retry") } },
            )
            visibleItems.isEmpty() -> com.folio.reader.ui.components.EmptyState(
                icon = Icons.AutoMirrored.Outlined.MenuBook,
                headline = if (filtered) "No matching documents" else "No documents in category",
                body = if (filtered) "Clear the search or format filter, or choose another category."
                    else "Import a document or choose another category.",
                action = {
                    Button(onClick = if (filtered) onClearFilters else onImport) {
                        Text(if (filtered) "Clear filters" else "Import a document")
                    }
                },
            )
            else -> when (state.viewMode) {
                DocumentViewMode.GRID -> DocumentGrid(
                    items = visibleItems,
                    selectedIds = selectedIds,
                    isSelectionMode = isSelectionMode,
                    onOpen = onOpen,
                    onDelete = onDelete,
                    onCategories = onCategories,
                    onToggleSelection = onToggleSelection,
                    onShare = onShare,
                )
                DocumentViewMode.LIST -> DocumentList(
                    items = visibleItems,
                    selectedIds = selectedIds,
                    isSelectionMode = isSelectionMode,
                    onOpen = onOpen,
                    onDelete = onDelete,
                    onCategories = onCategories,
                    onToggleSelection = onToggleSelection,
                    onShare = onShare,
                )
            }
        }
        if (visibleItems.isNotEmpty() && (state.errorMessage != null || state.isImporting)) {
            com.folio.reader.ui.components.FolioPaperSheet(
                modifier = Modifier.align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .padding(bottom = LocalFolioBarInset.current),
            ) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(state.errorMessage ?: "Importing documents; your library is still available.",
                        modifier = Modifier.weight(1f), style = FolioTheme.typography.bodySmall,
                        color = FolioTheme.colors.onSurface, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    if (state.errorMessage != null) TextButton(onClick = onRetry) { Text("Retry") }
                }
            }
        }
    }
}

@Composable
private fun LibraryContent(
    books: List<Book>?,
    libraryEmpty: Boolean,
    viewMode: LibraryViewModel.ViewMode,
    coverSize: Float,
    bookGridScroll: LazyGridState,
    selectedBooks: Set<String>,
    isSelectionMode: Boolean,
    preserveFeaturedDuringSelection: Boolean,
    finishEstimates: Map<String, String>,
    onBookClick: (Book) -> Unit,
    onBookLongClick: (Book) -> Unit,
    onDeleteBook: (Book) -> Unit,
    onImportClick: () -> Unit,
    onClearFilters: (() -> Unit)?,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        com.folio.reader.tumble.SableArrivalNotice()
        // Skeleton→content is a motion-gated Crossfade keyed on the load state
        // (books == null) alone, so the aligned skeleton dissolves into the shelf
        // once the read lands — and only then, since keying on the list itself
        // would re-cross the whole grid on every sort or filter.
        val motion = rememberMotionEnabled()
        Crossfade(
            targetState = books == null,
            animationSpec = if (motion) tween(FolioTokens.motionStandard.toInt()) else snap(),
            label = "library skeleton",
        ) { loading ->
            if (loading) {
                // The shelf is measured, not spun for. See LibrarySkeleton: a lone
                // spinner on an empty page is what the tab cross-fade carries in, and
                // the page then appears all at once when the read lands.
                LibrarySkeleton(modifier = Modifier.fillMaxSize(), coverSize = coverSize)
            } else if (books == null || books.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(top = LocalFolioTopInset.current,
                        bottom = LocalFolioBarInset.current),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    if(libraryEmpty) com.folio.reader.tumble.SableBookPresence("", "",Modifier.widthIn(max=480.dp).padding(horizontal=24.dp))
                    com.folio.reader.ui.components.EmptyState(
                        icon = Icons.AutoMirrored.Outlined.MenuBook,
                        headline = when {
                            libraryEmpty -> "No books in library"
                            onClearFilters != null -> "No books match these filters"
                            else -> "No books in this collection"
                        },
                        body = when {
                            libraryEmpty -> "Import your first EPUB to get started"
                            onClearFilters != null -> "Clear the filters or choose another collection."
                            else -> "Add books here or choose another collection"
                        },
                        action = when {
                            libraryEmpty -> ({ Button(onClick = onImportClick) { Text("Import EPUB") } })
                            onClearFilters != null -> ({ Button(onClick = onClearFilters) { Text("Clear filters") } })
                            else -> null
                        },
                    )
                }
            } else {
                // Grid↔List↔Compact dissolves as one surface reconfiguring rather than a
                // hard cut between two different lazy layouts. The cover morph is
                // suspended for the length of the cross: while it runs, the outgoing
                // grid and the incoming list are composed together and each holds this
                // book's cover key, and two live copies of one key in one scope is the
                // case the shared-transition registry cannot resolve.
                //
                // A SizeTransform is safe here in a way it is not for the shelf swap: both
                // sides render the identical book list, so the row count cannot change
                // and the incoming layout never re-columns. Only a short shelf qualifies —
                // see folioSizeTransformEligible.
                val swapMotion = rememberMotionEnabled()
                val swapInFlight = rememberSwapInFlight(viewMode)
                AnimatedContent(
                    targetState = viewMode,
                    transitionSpec = {
                        folioFadeSwap(
                            swapMotion,
                            sizeTransform = folioSwapSizeTransform()
                                .takeIf { folioSizeTransformEligible(books.size) },
                        )
                    },
                    label = "view mode swap",
                ) { mode ->
                    FolioSharedElementsSuppressed(swapInFlight) {
                        when (mode) {
                            LibraryViewModel.ViewMode.GRID -> BookGrid(
                                books = books,
                                onBookClick = onBookClick,
                                onBookLongClick = onBookLongClick,
                                onDeleteBook = onDeleteBook,
                                selectedBooks = selectedBooks,
                                isSelectionMode = isSelectionMode,
                                finishEstimates = finishEstimates,
                                preserveFeaturedDuringSelection = preserveFeaturedDuringSelection,
                                coverSize = coverSize,
                                gridScroll = bookGridScroll,
                            )

                            LibraryViewModel.ViewMode.LIST -> BookList(
                                books,
                                onBookClick,
                                onBookLongClick,
                                onDeleteBook,
                                selectedBooks,
                                isSelectionMode,
                                finishEstimates
                            )

                            LibraryViewModel.ViewMode.COMPACT -> BookCompactList(
                                books,
                                onBookClick,
                                onBookLongClick,
                                onDeleteBook,
                                selectedBooks,
                                isSelectionMode,
                                finishEstimates
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Format tabs stay separate from whichever shelf controls are currently visible. */
@Composable
fun LibraryModeSwitch(
    mode: LibraryMode,
    onModeChange: (LibraryMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val elements = FolioTheme.elements
    val shape = FolioShapes.pill
    Row(modifier.widthIn(max = 520.dp).fillMaxWidth().selectableGroup()
        .background(elements.inset, shape).padding(horizontal = 3.dp)) {
        libraryModeDisplayOrder.forEach { option ->
            val selected = mode == option
            Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(shape)
                .background(if (selected) elements.selection else Color.Transparent)
                .selectable(selected = selected, role = Role.Tab, onClick = { if (!selected) onModeChange(option) })
                .padding(horizontal = 4.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center) {
                Text(
                    option.formatLabel,
                    textAlign = TextAlign.Center,
                    style = FolioTheme.typography.labelLarge,
                    color = if (selected) elements.onSelection else FolioTheme.colors.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

internal val LibraryMode.formatLabel: String
    get() = when (this) {
        LibraryMode.BOOKS -> "Books"
        LibraryMode.MANGA -> "Comics"
        LibraryMode.DOCUMENTS -> "Documents"
    }

/**
 * View mode as one row of three marks at the head of the Display menu, instead of
 * three menu items with tick icons. The choice is visual, so the control is too —
 * and it saves two thirds of the vertical space those items used.
 */
@Composable
private fun ViewModeRow(selected: Int, optionCount: Int = 3, onSelect: (Int) -> Unit) {
    val shape = com.folio.reader.ui.theme.FolioShapes.pill
    val icons = listOf(
        Icons.Filled.GridView,
        Icons.AutoMirrored.Filled.ViewList,
        Icons.Filled.ViewAgenda,
    )
    val labels = listOf("Grid view", "List view", "Compact view")
    Row(
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icons.take(optionCount).forEachIndexed { index, icon ->
            val active = index == selected
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(shape)
                    .background(
                        if (active) FolioTheme.colors.primary.copy(alpha = 0.18f) else Color.Transparent,
                        shape,
                    )
                    .clickable { onSelect(index) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = labels[index],
                    tint = if (active) FolioTheme.colors.primary else FolioTheme.colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun ViewCheck(active: Boolean) {
    if (active) {
        Icon(
            imageVector = androidx.compose.material.icons.Icons.Filled.Check,
            contentDescription = null,
            tint = FolioTheme.colors.primary,
            modifier = Modifier.size(18.dp),
        )
    } else {
        Spacer(modifier = Modifier.size(18.dp))
    }
}
