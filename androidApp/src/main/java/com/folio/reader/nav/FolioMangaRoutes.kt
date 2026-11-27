package com.folio.reader.nav

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.folio.reader.manga.MangaChapter
import com.folio.reader.manga.MangaEntry
import com.folio.reader.ui.manga.SourceBrowseViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun MangaBrowseRoute(
    navModel: FolioNavModelImpl,
    onBack: () -> Unit,
    onOpenSource: (Long, String) -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenManga: (String) -> Unit
) {
    com.folio.reader.ui.manga.MangaBrowseScreen(
        viewModel = navModel.mangaBrowseVM,
        onOpenSource = { source, query -> onOpenSource(source.id, query) },
        onOpenExtensions = onOpenExtensions,
        onOpenManga = { mangaId -> onOpenManga(mangaId) },
        onBack = onBack
    )
}

@Composable
fun MangaSourceBrowseRoute(
    navModel: FolioNavModelImpl,
    sourceId: Long,
    query: String,
    onBack: () -> Unit,
    onOpenManga: (String) -> Unit
) {
    val graph = navModel.graph
    val sources by remember { graph.mangaBackend.observeSources() }
        .collectAsState(initial = emptyList())
    val sourceInfo = sources.firstOrNull { it.id == sourceId }
    if (sourceInfo == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            androidx.compose.material3.CircularProgressIndicator()
        }
        return
    }
    LaunchedEffect(sourceId) { navModel.mangaBrowseVM.recordSourceVisit(sourceId) }
    // A new visit starts with its own query; Back restores that visit's grid.
    val owner = LocalLifecycleOwner.current as ViewModelStoreOwner
    val visit = remember(owner, sourceId, query) {
        val factory = viewModelFactory {
            initializer {
                MangaSourceVisit(SourceBrowseViewModel(
                    backend = graph.mangaBackend,
                    source = sourceInfo,
                    mangaRepo = graph.mangaRepository,
                    categoryRepo = graph.mangaCategoryRepository,
                    initialQuery = query.trim(),
                    onAddedToLibrary = { id -> graph.syncEngine?.adoptCloudProgressForManga(id) },
                ))
            }
        }
        ViewModelProvider(owner, factory)["$sourceId:$query", MangaSourceVisit::class.java]
    }
    com.folio.reader.ui.manga.SourceBrowseScreen(
        viewModel = visit.sourceBrowse,
        onOpenManga = { mangaId -> onOpenManga(mangaId) },
        onBack = onBack
    )
}

private class MangaSourceVisit(val sourceBrowse: SourceBrowseViewModel) : ViewModel() {
    override fun onCleared() { sourceBrowse.scope.cancel() }
}

@Composable
fun ExtensionsRoute(navModel: FolioNavModelImpl, onBack: () -> Unit) {
    val graph = navModel.graph
    com.folio.reader.ui.manga.ExtensionsScreen(
        viewModel = remember {
            com.folio.reader.ui.manga.BrowseViewModel(graph.mangaBackend, graph.mangaRepository)
        },
        onBack = onBack
    )
}

@Composable
fun MangaDownloadsRoute(navModel: FolioNavModelImpl, onBack: () -> Unit) {
    val graph = navModel.graph
    val activity = navModel.activity
    val downloadsVM = remember {
        com.folio.reader.ui.manga.DownloadsViewModel(
            downloadRepo = graph.mangaDownloadRepository,
            mangaRepo = graph.mangaRepository,
            chapterRepo = graph.mangaChapterRepository,
            downloadManager = graph.mangaDownloadManager
        )
    }
    DisposableEffect(downloadsVM) { onDispose { downloadsVM.scope.cancel() } }
    val readScope = rememberCoroutineScope()
    val pickDownloadsDir = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) activity.changeMangaDownloadsLocation(uri) {
            downloadsVM.refreshStorageDescription()
        }
    }
    com.folio.reader.ui.manga.DownloadsScreen(
        viewModel = downloadsVM,
        onBack = onBack,
        onPickLocation = { pickDownloadsDir.launch(null) },
        onRead = { download ->
            readScope.launch {
                if (!navModel.openMangaChapter(download.mangaId, download.chapterId)) {
                    navModel.navController?.navigate(FolioDestination.mangaDetail(download.mangaId))
                }
            }
        },
    )
}

@Composable
fun MangaHistoryRoute(navModel: FolioNavModelImpl, onBack: () -> Unit, onOpenManga: (String) -> Unit) {
    val graph = navModel.graph
    val readScope = rememberCoroutineScope()
    val resumeChapterIds by remember(graph) {
        graph.mangaHistoryRepository.observeRecent(Int.MAX_VALUE).map { entries ->
            entries.mapNotNull { row ->
                // observeRecent joins chapter names; null means the recorded chapter is gone.
                row.chapterId?.takeIf { row.chapterName != null }?.let { row.mangaId to it }
            }.toMap()
        }
    }.collectAsState(initial = emptyMap())
    com.folio.reader.ui.manga.MangaHistoryScreen(
        backend = graph.mangaBackend,
        historyRepo = graph.mangaHistoryRepository,
        onOpenManga = { entry -> onOpenManga(entry.mangaId) },
        onBack = onBack,
        resumeChapterIds = resumeChapterIds,
        onResumeChapter = { mangaId, chapterId ->
            readScope.launch {
                if (!navModel.openMangaChapter(mangaId, chapterId, resumeFinishedPosition = true)) onOpenManga(mangaId)
            }
        },
    )
}

private suspend fun FolioNavModelImpl.openMangaChapter(
    mangaId: String,
    chapterId: String,
    resumeFinishedPosition: Boolean = false,
): Boolean {
    val controller = navController ?: return false
    val chapter = graph.mangaChapterRepository.getChapter(chapterId)?.takeIf { it.mangaId == mangaId } ?: return false
    if (graph.mangaRepository.get(mangaId) == null) return false
    val page = chapter.lastPageRead.takeIf { resumeFinishedPosition && chapter.read && it >= 0 }
    controller.navigate(FolioDestination.mangaReader(mangaId, chapterId, page)) { launchSingleTop = true }
    return true
}

@Composable
fun MangaDetailRoute(
    navModel: FolioNavModelImpl,
    mangaId: String,
    onBack: () -> Unit,
    onRead: (String) -> Unit
) {
    val graph = navModel.graph
    val viewModel = navModel.mangaDetailViewModel(mangaId)
        .also { vm -> LaunchedEffect(mangaId) { vm.open(mangaId) } }
    val removalScope = rememberCoroutineScope()
    var showRemovalDialog by remember { mutableStateOf(false) }
    var deleteDownloads by remember { mutableStateOf(false) }

    com.folio.reader.ui.manga.MangaDetailScreen(
        viewModel = viewModel,
        backend = graph.mangaBackend,
        downloadsAvailable = graph.mangaBackend.supportsExtensions,
        onOpenSource = { sourceId ->
            navModel.navController?.navigate(FolioDestination.mangaSourceBrowse(sourceId, ""))
        },
        onRead = { _, chapter -> onRead(chapter.id) },
        onBack = onBack,
        recordHistoryOnOpen = false,
        onRemoveFromLibrary = {
            deleteDownloads = false
            showRemovalDialog = true
        },
    )

    if (showRemovalDialog) {
        // §16 P5: the app's own in-window pane rather than Material's `AlertDialog` (see FolioDialog).
        com.folio.reader.ui.components.FolioDialog(
            expanded = true,
            onDismissRequest = {
                showRemovalDialog = false
                deleteDownloads = false
            },
            title = "Remove comic?",
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { deleteDownloads = !deleteDownloads }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = deleteDownloads,
                    onCheckedChange = { deleteDownloads = it },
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
                        showRemovalDialog = false
                        deleteDownloads = false
                    },
                ) {
                    Text("Cancel")
                }
                Spacer(Modifier.width(8.dp))
                TextButton(
                    onClick = {
                        val shouldDeleteDownloads = deleteDownloads
                        showRemovalDialog = false
                        deleteDownloads = false
                        removalScope.launch(Dispatchers.IO) {
                            navModel.removeMangaFromLibrary(
                                setOf(mangaId),
                                shouldDeleteDownloads,
                            )
                            withContext(Dispatchers.Main) {
                                viewModel.reflectRemovedFromLibrary()
                            }
                        }
                    },
                ) {
                    Text("Remove")
                }
            }
        }
    }
}

@Composable
fun MangaReaderRoute(
    navModel: FolioNavModelImpl,
    mangaId: String,
    chapterId: String,
    onBack: () -> Unit,
    onNextChapter: (String) -> Unit,
    initialPage: Int? = null,
) {
    val graph = navModel.graph
    val lookup by produceState<Result<Pair<MangaEntry, MangaChapter>>?>(null, mangaId, chapterId) {
        value = null
        value = try {
            val manga = requireNotNull(graph.mangaRepository.get(mangaId)) { "This series is no longer available." }
            val chapter = requireNotNull(graph.mangaChapterRepository.getChapter(chapterId)?.takeIf { it.mangaId == mangaId }) {
                "This chapter is no longer available."
            }
            Result.success(manga to chapter)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
    }

    val result = lookup
    if (result == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            androidx.compose.material3.CircularProgressIndicator()
        }
        return
    }
    val target = result.getOrNull()
    if (target == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(result.exceptionOrNull()?.message ?: "Could not open this chapter.")
                TextButton(onClick = onBack) { Text("Go back") }
            }
        }
        return
    }
    val (m, c) = target

    com.folio.reader.ui.manga.MangaReaderScreen(
        viewModel = remember(c.id) {
            com.folio.reader.ui.manga.MangaReaderViewModel(
                backend = graph.mangaBackend,
                downloadManager = graph.mangaDownloadManager,
                chapterRepo = graph.mangaChapterRepository,
                mangaRepo = graph.mangaRepository,
                historyRepo = graph.mangaHistoryRepository,
                noteRepo = graph.mangaNoteRepository,
                settingsRepo = graph.settingsRepository,
                fileSystem = graph.platform.fileSystem,
                sessionRepo = graph.sessionRepository,
                cycleRepo = graph.readingCycleRepository,
                updateRepo = graph.mangaUpdateRepository
            )
        },
        manga = m,
        chapter = c,
        onOpenChapter = { onNextChapter(it.id) },
        onBack = onBack,
        initialPage = initialPage,
    )
}
