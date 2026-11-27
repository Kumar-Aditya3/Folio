package com.folio.reader.nav

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.folio.reader.manga.MangaEntry
import com.folio.reader.manga.mangaId
import com.folio.reader.ui.components.FolioTopBar
import com.folio.reader.ui.components.FolioLogoMark
import com.folio.reader.ui.components.rememberCoverAccent
import com.folio.reader.ui.components.rememberCoverLight
import com.folio.reader.ui.components.rememberFolioHeaderState
import com.folio.reader.ui.components.folioBackdropSource
import com.folio.reader.ui.components.folioPageWash
import com.folio.reader.ui.home.HomeScreen
import com.folio.reader.ui.library.LibraryMode
import com.folio.reader.ui.library.LibraryScreen
import com.folio.reader.ui.library.DocumentLibraryViewModel
import com.folio.reader.ui.library.LibraryViewModel
import com.folio.reader.ui.statistics.StatisticsTabContent
import com.folio.reader.ui.theme.FolioAmbientSource
import com.folio.reader.ui.theme.FolioCoverLightSource
import com.folio.reader.ui.theme.FolioSection
import com.folio.reader.ui.theme.FolioTheme
import com.folio.reader.ui.theme.folioBarTopInset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * §5.4: Home is a purpose-built surface — daily goal ring, continue reading,
 * because-you-finished, this week — not a mirror of the books library.
 */
@Composable
fun HomeRoute(navModel: FolioNavModelImpl) {
    val graph = navModel.graph
    val navController = navModel.navController ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // §13.9 hero collapse: Home reports the fraction continuously, plus the hero title.
    // The masthead brings the book's title in beside the mark across the same
    // scroll — so the card does not dissolve into a bar that is still saying something
    // else. The fraction stays offset-derived, as §13.9 requires, but it is *stored* in
    // the same state the other mastheads use: that is what lets Home's bar come back
    // collapsed along with the page it belongs to. Home keeps its own 160dp range for the
    // title migration; its glass is the shared masthead's, identical to every other
    // screen's, so the 160dp range cannot make Home's bar a different bar.
    val heroHeader = rememberFolioHeaderState(range = 160.dp)
    var heroTitle by remember { mutableStateOf<String?>(null) }
    // Overlay: the page runs to the top of the window and the masthead floats over
    // it, so the hero genuinely passes behind the glass as it collapses into the bar.
    Box(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.align(Alignment.TopCenter).zIndex(1f)) {
            val fraction = heroHeader.collapse
            FolioTopBar(
                title = "Home",
                collapse = fraction,
                bottomRule = false,
                navigationIcon = {
                    FolioLogoMark(Modifier.size(32.dp))
                },
                titleContent = {
                    Box {
                        val migrated = heroTitle
                        if (migrated != null) {
                            Text(
                                text = migrated,
                                style = MaterialTheme.typography.titleMedium,
                                color = FolioTheme.colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.graphicsLayer {
                                    alpha = ((fraction - 0.4f) / 0.6f).coerceIn(0f, 1f)
                                },
                            )
                        }
                    }
                },
            )
        }
        // Publish Home's masthead bottom so a tab-morph cover flight originating on Home (its hero
        // sits right under the bar) is clipped below the masthead like the Library side is —
        // otherwise the clip would be a no-op here and the hero's outline would cross the bar.
        androidx.compose.runtime.CompositionLocalProvider(
            com.folio.reader.ui.theme.LocalFolioTopInset provides folioBarTopInset(),
        ) {
        Box(modifier = Modifier.fillMaxSize().folioBackdropSource().folioPageWash()) {
            // One view model for the app's lifetime, with its state kept hot
            // from app start (FolioNavModelImpl.homeState) — the skeleton used
            // to re-run on every visit because the route rebuilt the VM.
            val state by navModel.homeState.collectAsState()
            val hasDocuments by remember(graph) {
                graph.documentRepository.observeDocuments()
                    .map { it.isNotEmpty() }.distinctUntilChanged().catch { emit(false) }
            }.collectAsState(initial = null)
            val waitingForInventory = !state.hasBooks && !state.hasManga && state.readingNow.isEmpty() && hasDocuments == null
            HomeScreen(
                state = if (waitingForInventory) state.copy(loaded = false) else state,
                topInset = folioBarTopInset(),
                hasLibraryTab = true,
                hasDocuments = hasDocuments == true,
                onStartBook = { navController.navigate(FolioDestination.reader(it, spine = 0, fractionMille = 0)) { launchSingleTop = true } },
                onOpenBook = { navController.navigate(FolioDestination.reader(it)) { launchSingleTop = true } },
                onOpenReview = { navController.navigate(FolioDestination.reader(it)) },
                onOpenBookDetail = { id ->
                    navModel.libraryBooks.value.firstOrNull { it.id == id }?.let(com.folio.reader.ui.book.BookHandoff::offer)
                    navController.navigate(FolioDestination.bookDetail(id)) { launchSingleTop = true }
                },
                onImportClick = { navModel.callbacks.onImportContent() },
                onOpenStats = { navController.goToTopLevelTab(FolioRoutes.STATS) },
                onOpenDocuments = {
                    navModel.libraryMode = LibraryMode.DOCUMENTS
                    navModel.libraryModeLoaded = true
                    navController.goToTopLevelTab(FolioRoutes.LIBRARY)
                },
                onOpenExclusions = {
                    navController.navigate(FolioDestination.settings(com.folio.reader.settings.FolioSettingsCategory.STATS))
                },
                mangaBackend = graph.mangaBackend,
                onOpenMangaDetail = { navController.navigate(FolioDestination.mangaDetail(it)) },
                onOpenMangaReader = { mangaId, chapterId ->
                    scope.launch {
                        val chapter = withContext(Dispatchers.IO) {
                            runCatching { graph.mangaChapterRepository.getChapter(chapterId) }.getOrNull()
                        }
                        if (navController.currentDestination?.route == FolioRoutes.HOME) {
                            navController.navigate(if (chapter?.mangaId == mangaId) {
                                FolioDestination.mangaReader(mangaId, chapter.id)
                            } else {
                                FolioDestination.mangaDetail(mangaId)
                            })
                        }
                    }
                },
                onOpenSourceWeb = { url ->
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    }
                },
                onOpenDiscover = { item ->
                    // Persist for the detail screen without adding to the library —
                    // the browse screen's ensureEntry contract, minimal form.
                    scope.launch(Dispatchers.IO) {
                        val id = graph.mangaRepository.findBySourceUrl(item.sourceId, item.url)?.id
                            ?: mangaId(item.sourceId, item.url).also { newId ->
                                graph.mangaRepository.upsert(
                                    MangaEntry(
                                        id = newId,
                                        sourceId = item.sourceId,
                                        sourceName = item.sourceName,
                                        url = item.url,
                                        title = item.title,
                                        thumbnailUrl = item.thumbnailUrl,
                                        sourceMemo = item.sourceMemo,
                                        inLibrary = false
                                    )
                                )
                            }
                        kotlinx.coroutines.withContext(Dispatchers.Main) {
                            navController.navigate(FolioDestination.mangaDetail(id))
                        }
                    }
                },
                onHeroCollapse = { collapsed, title, _ ->
                    heroHeader.setProgress(collapsed)
                    heroTitle = title
                }
            )
        }
        }
    }
}

@Composable
fun LibraryRoute(
    navModel: FolioNavModelImpl,
    onOpenReader: (String) -> Unit,
    onOpenReaderAt: (com.folio.reader.ui.search.BookHit) -> Unit,
    onOpenDocument: (String) -> Unit,
    onOpenBookDetail: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTags: () -> Unit,
    onOpenQuotes: () -> Unit,
    onOpenRevisit: () -> Unit,
    onOpenMangaBrowse: () -> Unit,
    onOpenMangaExtensions: () -> Unit,
    onOpenMangaHistory: () -> Unit,
    onOpenMangaDetail: (String) -> Unit,
    onOpenMangaDownloads: () -> Unit,
    onOpenMangaSource: (Long, String) -> Unit
) {
    val graph = navModel.graph
    val callbacks = navModel.callbacks
    val activity = navModel.activity
    val removalScope = rememberCoroutineScope()
    var mangaRemovalIds by remember { mutableStateOf<Set<String>?>(null) }
    var deleteMangaDownloads by remember { mutableStateOf(false) }
    var clearMangaSelectionAfterRemoval by remember { mutableStateOf(false) }
    var sharedViewLoaded by remember(navModel) { mutableStateOf(false) }

    // Persist the selected Library mode across launches (same raw key as pre-nav).
    LaunchedEffect(Unit) {
        runCatching {
            if (!navModel.libraryModeLoaded) {
                val raw = graph.settingsRepository.getRaw("library.mode")
                // A direct destination can choose a shelf while the settings read is suspended.
                if (!navModel.libraryModeLoaded) {
                    LibraryMode.entries.firstOrNull { it.name == raw }?.let { navModel.libraryMode = it }
                }
            }
            val viewIdx = graph.settingsRepository.getRaw("library.viewMode")?.toIntOrNull()
            if (viewIdx != null && viewIdx in LibraryViewModel.ViewMode.entries.indices) {
                navModel.sharedViewIndex = viewIdx
            }
        }
        navModel.libraryModeLoaded = true
        sharedViewLoaded = true
    }
    LaunchedEffect(navModel.libraryMode, navModel.libraryModeLoaded) {
        if (navModel.libraryModeLoaded) {
            runCatching { graph.settingsRepository.setRaw("library.mode", navModel.libraryMode.name) }
        }
    }
    LaunchedEffect(navModel.sharedViewIndex, sharedViewLoaded) {
        if (sharedViewLoaded) {
            runCatching { graph.settingsRepository.setRaw("library.viewMode", navModel.sharedViewIndex.toString()) }
        }
    }

    // The room is lit by the shelf, not by whatever tab was visited last.
    LibraryAmbientSource(navModel)

    // The Library host carries three shelves; each claims its own hue so Books,
    // Documents and Manga don't read as the same screen in a different list.
    val librarySectionAccent = when (navModel.libraryMode) {
        LibraryMode.BOOKS -> FolioTheme.colors.primary
        LibraryMode.DOCUMENTS -> FolioTheme.colors.tertiary
        LibraryMode.MANGA -> FolioTheme.colors.secondary
    }
    FolioSection(librarySectionAccent) {
    LibraryScreen(
        onBookClick = { onOpenReader(it.id) },
        onBookDetailClick = { onOpenBookDetail(it.id) },
        onImportClick = { callbacks.onImportContent() },
        documentLibraryViewModel = navModel.documentLibraryVM,
        onDocumentImportClick = { callbacks.onImportContent() },
        onDocumentOpen = { onOpenDocument(it.id) },
        onDocumentDelete = { document ->
            activity.appScope.launch(Dispatchers.IO) {
                val result = graph.documentDeletionService.delete(document.id)
                if (!result.filesDeleted) {
                    activity.importStatus =
                        "Document removed; some local files could not be deleted"
                }
            }
        },
        // One search contract for every shelf: the icon toggles the mode's rail
        // search, which keeps the Books/Manga/Documents switch on screen.
        onSearchClick = {
            when (navModel.libraryMode) {
                LibraryMode.BOOKS -> navModel.bookSearchActive = !navModel.bookSearchActive
                LibraryMode.DOCUMENTS -> navModel.documentSearchActive = !navModel.documentSearchActive
                LibraryMode.MANGA -> navModel.mangaSearchActive = !navModel.mangaSearchActive
            }
        },
        bookSearchActive = navModel.bookSearchActive,
        onBookSearchActiveChange = { navModel.bookSearchActive = it },
        bookSearchController = navModel.bookSearchController,
        onOpenBookHit = onOpenReaderAt,
        documentSearchActive = navModel.documentSearchActive,
        onDocumentSearchActiveChange = { navModel.documentSearchActive = it },
        onSettingsClick = onOpenSettings,
        showSettingsAction = false,
        onTagManagerClick = onOpenTags,
        onQuoteBrowserClick = onOpenQuotes,
        onRevisitClick = onOpenRevisit,
        onShareBooks = { callbacks.onShareBooks(it) },
        onShareDocuments = { callbacks.onShareDocuments(it) },
        onDeleteBooks = { ids ->
            activity.appScope.launch(Dispatchers.IO) {
                ids.forEach { id ->
                    kotlinx.coroutines.withContext(Dispatchers.Main) { graph.narration.forgetBook(id) }
                    runCatching { graph.bookRepository.deleteBook(id) }
                    runCatching { graph.platform.fileSystem.deleteBookFiles(id) }
                }
            }
        },
        onSetBookStatus = { ids, status ->
            activity.appScope.launch(Dispatchers.IO) {
                ids.forEach { id -> runCatching { graph.bookRepository.setBookStatus(id, status) } }
            }
        },
        viewModel = navModel.libraryVM,
        // The shelf's seed for its opening frame, kept hot since app start. See
        // LibraryScreen.knownBooks — without this the grid composes in the middle
        // of the Home→Library morph.
        knownBooks = navModel.libraryBooks,
        syncState = navModel.collectSyncState(),
        onSyncNow = { graph.syncEngine?.triggerSync(immediate = true) },
        libraryMode = navModel.libraryMode,
        onLibraryModeChange = {
            navModel.libraryMode = it
            navModel.libraryModeLoaded = true
        },
        mangaLibraryViewModel = navModel.mangaLibVM,
        mangaExtensionsAvailable = graph.mangaBackend.supportsExtensions,
        onMangaBrowseClick = onOpenMangaBrowse,
        onMangaExtensionsClick = onOpenMangaExtensions,
        onMangaHistoryClick = onOpenMangaHistory,
        onMangaBackupImport = { callbacks.onImportMangaBackup() },
        onMangaBackupExport = { callbacks.onExportMangaBackup() },
        booksViewMode = LibraryViewModel.ViewMode.entries[navModel.sharedViewIndex],
        onBooksViewModeChange = { navModel.sharedViewIndex = it.ordinal },
        preserveFeaturedBookDuringSelection = true,
        mangaViewMode = com.folio.reader.ui.manga.MangaViewMode.entries[navModel.sharedViewIndex],
        onMangaViewModeChange = { navModel.sharedViewIndex = it.ordinal },
        onMangaSearchClick = { navModel.mangaSearchActive = !navModel.mangaSearchActive },
        mangaSearchActive = navModel.mangaSearchActive,
        onMangaSearchActiveChange = { navModel.mangaSearchActive = it },
        mangaSourcesAvailable = navModel.mangaBrowseVM != null,
        onOpenMangaDownloads = onOpenMangaDownloads,
        onMangaImportClick = { callbacks.onImportMangaChoice() },
        onRemoveSelectedManga = { ids ->
            mangaRemovalIds = ids
            deleteMangaDownloads = false
            clearMangaSelectionAfterRemoval = true
        },
        mangaContent = {
            com.folio.reader.ui.manga.MangaLibraryScreen(
                viewModel = navModel.mangaLibVM,
                backend = graph.mangaBackend,
                supportsExtensions = graph.mangaBackend.supportsExtensions,
                onOpenManga = { id -> onOpenMangaDetail(id) },
                onOpenBrowse = onOpenMangaBrowse,
                onOpenExtensions = onOpenMangaExtensions,
                onOpenSource = { source, q -> onOpenMangaSource(source.id, q) },
                viewMode = com.folio.reader.ui.manga.MangaViewMode.entries[navModel.sharedViewIndex],
                onViewModeChange = { navModel.sharedViewIndex = it.ordinal },
                searchActive = navModel.mangaSearchActive,
                onSearchActiveChange = { navModel.mangaSearchActive = it },
                browseViewModel = navModel.mangaBrowseVM,
                onImportLocal = { callbacks.onImportMangaChoice() },
                onRemoveManga = { id ->
                    mangaRemovalIds = setOf(id)
                    deleteMangaDownloads = false
                    clearMangaSelectionAfterRemoval = false
                },
            )
        }
    )
    }

    mangaRemovalIds?.let { ids ->
        // §16 P5: the app's own in-window pane rather than Material's `AlertDialog` (see FolioDialog).
        com.folio.reader.ui.components.FolioDialog(
            expanded = true,
            onDismissRequest = {
                mangaRemovalIds = null
                deleteMangaDownloads = false
                clearMangaSelectionAfterRemoval = false
            },
            title = "Remove comic?",
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        deleteMangaDownloads = !deleteMangaDownloads
                    }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = deleteMangaDownloads,
                    onCheckedChange = { deleteMangaDownloads = it },
                )
                Text("Also delete downloaded chapters")
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = {
                        mangaRemovalIds = null
                        deleteMangaDownloads = false
                        clearMangaSelectionAfterRemoval = false
                    },
                ) {
                    Text("Cancel")
                }
                Spacer(Modifier.width(8.dp))
                TextButton(
                    onClick = {
                        val deleteDownloads = deleteMangaDownloads
                        val clearSelection = clearMangaSelectionAfterRemoval
                        mangaRemovalIds = null
                        deleteMangaDownloads = false
                        clearMangaSelectionAfterRemoval = false
                        if (clearSelection) {
                            navModel.mangaLibVM.clearSelection()
                        }
                        removalScope.launch(Dispatchers.IO) {
                            navModel.removeMangaFromLibrary(ids, deleteDownloads)
                        }
                    },
                ) {
                    Text("Remove")
                }
            }
        }
    }
}

/**
 * The Library lights the room from its own reading-now entry: the first in-progress
 * book, else the first cover on the shelf, else the palette's own light.
 *
 * It reads [FolioNavModelImpl.libraryBooks], the eagerly-shared shelf flow already
 * passed below as the shelf's opening-frame seed, so a further collector is free
 * where re-deriving the shelf would be a second database pass for a tint. That seed
 * carries no filter, so a filtered shelf can light the room with a book it is not
 * showing. Both samples are keyed by cover path, which the featured row paid for.
 */
@Composable
private fun LibraryAmbientSource(navModel: FolioNavModelImpl) {
    val shelf by navModel.libraryBooks.collectAsState()
    val anchor = remember(shelf) {
        shelf.firstOrNull { it.normalizedProgress > 0.0 && it.normalizedProgress < 0.99 } ?: shelf.firstOrNull()
    }
    val lit = navModel.globalSettings.ambientColor && anchor != null
    FolioAmbientSource(if (lit) rememberCoverAccent(anchor?.coverPath, FolioTheme.colors.accentProgress) else null)
    FolioCoverLightSource(if (lit) rememberCoverLight(anchor?.coverPath) else null)
}

@Composable
fun StatsRoute(
    navModel: FolioNavModelImpl,
    onOpenBookDetail: (String) -> Unit,
) {
    val mangaStatsRepository = remember(navModel.graph.database) {
        com.folio.reader.database.JdbcMangaStatisticsRepository(navModel.graph.database)
    }
    val navController = navModel.navController ?: return
    // Same scroll-linked masthead as Library and Home: the charts dissolve into the
    // bar's glass instead of sliding under a fixed slab.
    val headerState = com.folio.reader.ui.components.rememberFolioHeaderState()
    // StatisticsTabContent is embeddable and supplies no top bar of its own; the
    // Android host provides one (with the status-bar band) like the other tabs.
    // The screen paints nothing of its own: the app's `folioField` ground plane
    // shows through, so Stats sits in the same environment as every other tab.
    //
    // Overlay, not a row: the charts run to the top of the window and the masthead
    // floats over them, which is the only way its glass has something behind it.
    Box(modifier = Modifier.fillMaxSize()) {
        androidx.compose.runtime.CompositionLocalProvider(
            com.folio.reader.ui.theme.LocalFolioTopInset provides
                com.folio.reader.ui.theme.folioBarTopInset()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(headerState.nestedScrollConnection)
                    .folioBackdropSource().folioPageWash()
            ) {
                // The room is the anchor's, on every tab: the shell re-declares the
                // standing colour on each route change, and Stats declaring its own
                // (the year's #1 book) is exactly the shade the user reported —
                // Home, More and Library share the anchor tint and this did not.
                StatisticsTabContent(
                    viewModel = navModel.statisticsVM,
                    onBookClick = onOpenBookDetail,
                    mangaBackend = navModel.graph.mangaBackend,
                    onMangaClick = { navController.navigate(FolioDestination.mangaDetail(it)) },
                    settingsRepository = navModel.graph.settingsRepository,
                    initialGoalMinutes = navModel.globalSettings.dailyGoalMinutes,
                    mangaStatsRepo = mangaStatsRepository,
                    onOpenExclusions = {
                        navController.navigate(FolioDestination.settings(com.folio.reader.settings.FolioSettingsCategory.STATS))
                    },
                    onOpenLibrary = { navController.goToTopLevelTab(FolioRoutes.LIBRARY) },
                    onOpenQuote = { q ->
                        navController.navigate(
                            FolioDestination.reader(q.bookId, q.spineIndex, null, q.highlightId)
                        )
                    },
                )
            }
        }
        FolioTopBar(
            title = "Stats",
            collapse = headerState.collapse,
            modifier = Modifier.align(androidx.compose.ui.Alignment.TopCenter),
        )
    }
}

/**
 * §3.5: More is the hub of grouped rows into settings categories and library
 * tools. Chips no longer switch settings categories — rows navigate.
 */
@Composable
fun MoreRoute(
    navModel: FolioNavModelImpl,
    onOpenSettings: (String) -> Unit,
    onOpenTags: () -> Unit,
    onOpenQuotes: () -> Unit,
    onOpenRevisit: () -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenHistory: () -> Unit
) {
    com.folio.reader.settings.SettingsHubScreen(
        onOpenSettings = onOpenSettings,
        onOpenTags = onOpenTags,
        onOpenQuotes = onOpenQuotes,
        onOpenRevisit = onOpenRevisit,
        onOpenExtensions = onOpenExtensions,
        onOpenDownloads = onOpenDownloads,
        onOpenHistory = onOpenHistory
    )
}

@Composable
fun SettingsRoute(navModel: FolioNavModelImpl, category: String, onBack: () -> Unit) {
    when (category) {
        com.folio.reader.settings.FolioSettingsCategory.DISCOVER ->
            com.folio.reader.settings.SettingsDiscoverScreen(navModel, onBack)

        com.folio.reader.settings.FolioSettingsCategory.DEFAULTS ->
            com.folio.reader.settings.SettingsReaderDefaultsScreen(navModel, onBack)

        // Dedicated document settings — the typography, page and page theme a
        // PDF/Word/HTML document opens with, kept separate from the book defaults.
        com.folio.reader.settings.FolioSettingsCategory.DOCUMENTS ->
            com.folio.reader.settings.SettingsDocumentsScreen(navModel, onBack)

        // §14.2: one merged screen; the pre-merge categories (typography,
        // layout, formatting) keep resolving to it for old deep links.
        com.folio.reader.settings.FolioSettingsCategory.TEXT_AND_PAGE,
        com.folio.reader.settings.FolioSettingsCategory.TYPOGRAPHY,
        com.folio.reader.settings.FolioSettingsCategory.LAYOUT,
        com.folio.reader.settings.FolioSettingsCategory.FORMATTING ->
            com.folio.reader.settings.SettingsTextPageScreen(navModel, onBack)

        com.folio.reader.settings.FolioSettingsCategory.READING ->
            com.folio.reader.settings.SettingsReadingScreen(navModel, onBack)
        com.folio.reader.settings.FolioSettingsCategory.NARRATION ->
            com.folio.reader.settings.SettingsNarrationScreen(navModel, onBack)

        com.folio.reader.settings.FolioSettingsCategory.THEMES ->
            com.folio.reader.settings.SettingsThemesScreen(navModel, onBack)

        com.folio.reader.settings.FolioSettingsCategory.CUSTOM_THEME ->
            com.folio.reader.settings.SettingsCustomThemeScreen(navModel, onBack)

        com.folio.reader.settings.FolioSettingsCategory.ANIMATIONS ->
            com.folio.reader.settings.SettingsAnimationsScreen(navModel, onBack)

        com.folio.reader.settings.FolioSettingsCategory.TRANSPARENCY ->
            com.folio.reader.settings.SettingsTransparencyScreen(navModel, onBack)

        com.folio.reader.settings.FolioSettingsCategory.CLOUD_SYNC ->
            com.folio.reader.settings.SettingsCloudSyncScreen(navModel, onBack)

        com.folio.reader.settings.FolioSettingsCategory.ADVANCED ->
            com.folio.reader.settings.SettingsAdvancedScreen(navModel, onBack)

        com.folio.reader.settings.FolioSettingsCategory.STATS ->
            com.folio.reader.settings.SettingsStatsScreen(navModel, onBack)

        com.folio.reader.settings.FolioSettingsCategory.MANGA ->
            com.folio.reader.settings.SettingsMangaScreen(navModel, onBack)

        com.folio.reader.settings.FolioSettingsCategory.READING_SURFACES ->
            com.folio.reader.settings.SettingsReadingSurfacesScreen(navModel, onBack)

        com.folio.reader.settings.FolioSettingsCategory.LIBRARY_SCAN ->
            com.folio.reader.settings.SettingsLibraryScanScreen(navModel, onBack)

        com.folio.reader.settings.FolioSettingsCategory.SEMANTIC_SEARCH ->
            com.folio.reader.settings.SettingsSemanticSearchScreen(navModel, onBack)

        com.folio.reader.settings.FolioSettingsCategory.STORAGE ->
            com.folio.reader.settings.SettingsStorageScreen(navModel, onBack)

        // Unknown/legacy categories (e.g. deep links from older builds) land
        // on the hub instead of a dead end.
        else -> MoreRoute(
            navModel,
            onOpenSettings = { navModel.navController?.navigate(FolioDestination.settings(it)) },
            onOpenTags = { navModel.navController?.navigate(FolioRoutes.TAGS) },
            onOpenQuotes = { navModel.navController?.navigate(FolioRoutes.QUOTES) },
            onOpenRevisit = { navModel.navController?.navigate(FolioRoutes.REVISIT) },
            onOpenExtensions = { navModel.navController?.navigate(FolioRoutes.EXTENSIONS) },
            onOpenDownloads = { navModel.navController?.navigate(FolioRoutes.MANGA_DOWNLOADS) },
            onOpenHistory = { navModel.navController?.navigate(FolioRoutes.MANGA_HISTORY) }
        )
    }
}
