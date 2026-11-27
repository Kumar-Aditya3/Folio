package com.folio.reader.ui.manga

import com.folio.reader.ui.components.folioReference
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.HourglassEmpty
import com.folio.reader.ui.components.FolioMenuItem as DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folio.reader.manga.MangaChapter
import com.folio.reader.manga.MangaDownload
import com.folio.reader.manga.MangaDownloadStatus
import com.folio.reader.ui.components.ConfirmDialog
import com.folio.reader.ui.components.FolioTopBar
import com.folio.reader.ui.components.folioBackdropSource
import com.folio.reader.ui.components.folioVeil
import com.folio.reader.ui.components.glassPanel
import com.folio.reader.ui.components.rememberFolioHeaderState
import com.folio.reader.ui.components.folioPageWash
import com.folio.reader.ui.theme.FolioTheme
import com.folio.reader.ui.theme.FolioTokens
import com.folio.reader.ui.theme.folioBarTopInset

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
internal fun ChapterRow(
    chapter: MangaChapter,
    download: MangaDownload?,
    downloadsAvailable: Boolean,
    selected: Boolean,
    inSelectionMode: Boolean,
    onRead: () -> Unit,
    onLongClick: () -> Unit,
    onToggleRead: () -> Unit,
    onMarkPrevious: () -> Unit,
    onToggleBookmark: () -> Unit,
    onDownload: () -> Unit,
    onRetryDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onDeleteDownload: () -> Unit,
) {
    val colors = FolioTheme.colors
    var menuOpen by remember { mutableStateOf(false) }
    val status = download?.status
    val dlTotal = download?.totalPages ?: 0
    val dlDone = download?.downloadedPages ?: 0
    val isDownloaded = chapter.hasOfflineCopy(download)
    val failed = status == MangaDownloadStatus.ERROR
    val inFlight = status == MangaDownloadStatus.QUEUED || status == MangaDownloadStatus.DOWNLOADING
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onRead, onLongClick = onLongClick)
            .folioReference()
            .then(if (selected) Modifier.background(FolioTheme.colors.primaryContainer) else Modifier)
            .padding(horizontal = FolioTokens.space3, vertical = FolioTokens.space2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            // Read chapters recede as a whole line, not just as a weight change. Swapping
            // `onSurface` for `onSurfaceVariant` was the only cue, and in the palettes where
            // those two sit close together a read chapter was indistinguishable from an unread
            // one at list distance — the "read chapters aren't darkened enough" report. An alpha
            // step works on every face, including the monochrome ones, because it does not
            // depend on how far apart those two roles happen to be. The row keeps its plane and
            // its actions, so the list still lines up and nothing becomes untappable.
            val readDim = if (chapter.read) 0.62f else 1f
            Text(
                chapter.name,
                style = FolioTheme.typography.titleSmall,
                fontWeight = if (chapter.read) FontWeight.Normal else FontWeight.SemiBold,
                color = (if (chapter.read) colors.onSurfaceVariant else colors.onSurface)
                    .copy(alpha = readDim),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = listOfNotNull(
                chapter.scanlator?.takeIf { it.isNotBlank() },
                chapter.chapterNumber.takeIf { it > 0 }?.let { "Ch. ${formatChapterNumber(it)}" },
                if (!chapter.read && chapter.lastPageRead > 0)
                    if (chapter.totalPages > 0) "p.${chapter.lastPageRead + 1}/${chapter.totalPages}" else "p.${chapter.lastPageRead + 1}"
                else null,
                when (status) {
                    com.folio.reader.manga.MangaDownloadStatus.QUEUED -> "Queued"
                    com.folio.reader.manga.MangaDownloadStatus.DOWNLOADING ->
                        if (dlTotal > 0) "Downloading $dlDone/$dlTotal" else "Downloading"
                    com.folio.reader.manga.MangaDownloadStatus.ERROR ->
                        download?.error?.takeIf { it.isNotBlank() }?.let { "Download failed · $it" } ?: "Download failed"
                    else -> if (isDownloaded) "Downloaded" else null
                },
            ).joinToString(" • ")
            if (sub.isNotBlank()) {
                Text(
                    sub,
                    style = FolioTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant.copy(alpha = readDim),
                )
            }
            if (status == com.folio.reader.manga.MangaDownloadStatus.DOWNLOADING && dlTotal > 0) {
                LinearProgressIndicator(
                    progress = (dlDone.toFloat() / dlTotal).coerceIn(0f, 1f),
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).height(3.dp),
                )
            }
        }
        when {
            isDownloaded -> {
                Icon(
                    Icons.Filled.DownloadDone,
                    contentDescription = "Downloaded",
                    tint = colors.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
            }

            status == com.folio.reader.manga.MangaDownloadStatus.QUEUED -> {
                Icon(
                    Icons.Outlined.HourglassEmpty,
                    contentDescription = "Queued for download",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
            }

            else -> Unit
        }
        if (inSelectionMode) return@Row
        IconButton(onClick = onToggleBookmark) {
            Icon(
                imageVector = if (chapter.bookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                contentDescription = if (chapter.bookmarked) "Remove chapter bookmark" else "Bookmark chapter",
                tint = if (chapter.bookmarked) colors.primary else colors.onSurfaceVariant,
            )
        }
        if (downloadsAvailable) {
            if (failed) {
                IconButton(onClick = onRetryDownload) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Retry chapter download", tint = colors.error)
                }
            } else if (inFlight) {
                IconButton(onClick = onCancelDownload) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Cancel download",
                        tint = colors.onSurfaceVariant,
                    )
                }
            } else if (!isDownloaded) {
                IconButton(onClick = onDownload) {
                    Icon(Icons.Filled.Download, contentDescription = "Download", tint = colors.onSurfaceVariant)
                }
            }
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = "More", tint = colors.onSurfaceVariant)
            }
            com.folio.reader.ui.components.FolioMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(if (chapter.read) "Mark as unread" else "Mark as read") },
                    onClick = {
                        menuOpen = false
                        onToggleRead()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Mark previous as read") },
                    onClick = {
                        menuOpen = false
                        onMarkPrevious()
                    },
                )
                if ((inFlight || failed) && downloadsAvailable) {
                    DropdownMenuItem(
                        text = { Text(if (failed) "Remove failed download" else "Cancel download") },
                        onClick = {
                            menuOpen = false
                            onCancelDownload()
                        },
                    )
                }
                if (isDownloaded && downloadsAvailable) {
                    DropdownMenuItem(
                        text = { Text("Remove offline files") },
                        onClick = {
                            menuOpen = false
                            onDeleteDownload()
                        },
                    )
                }
            }
        }
    }
}

private fun formatChapterNumber(number: Float): String =
    if (number == number.toLong().toFloat()) number.toLong().toString() else number.toString()

@Composable
fun DownloadsScreen(
    viewModel: DownloadsViewModel,
    onBack: () -> Unit,
    onPickLocation: () -> Unit = {},
    onRead: ((MangaDownload) -> Unit)? = null,
) {
    val queue by viewModel.queue.collectAsState()
    val titles by viewModel.mangaTitles.collectAsState()
    val chapters by viewModel.chapters.collectAsState()
    val storageDescription by viewModel.storageDescription.collectAsState()
    var showStorage by remember { mutableStateOf(false) }
    var moreOpen by remember { mutableStateOf(false) }
    var pendingCancellation by remember { mutableStateOf<MangaDownload?>(null) }
    val finishedCount = queue.count { it.status == com.folio.reader.manga.MangaDownloadStatus.DOWNLOADED }
    val failedCount = queue.count { it.status == com.folio.reader.manga.MangaDownloadStatus.ERROR }
    val operationalQueue = remember(queue) {
        queue.sortedBy { download ->
            when (download.status) {
                com.folio.reader.manga.MangaDownloadStatus.DOWNLOADING -> 0
                com.folio.reader.manga.MangaDownloadStatus.QUEUED -> 1
                com.folio.reader.manga.MangaDownloadStatus.ERROR -> 2
                com.folio.reader.manga.MangaDownloadStatus.DOWNLOADED -> 3
            }
        }
    }

    val headerState = rememberFolioHeaderState()
    val topInset = folioBarTopInset()

    Box(Modifier.fillMaxSize()) {
        if (queue.isEmpty()) {
            // Non-scrolling, so it takes the masthead's room as an outer padding:
            // content padding on a Box that does not scroll buys nothing.
            //
            // Issue 4: deliberately *not* given a page wash. The empty state is one centred
            // line, the global room scrim already grounds it, and `folioPageWash` is now an
            // identity modifier anyway (see FOLIO_PAGE_WASH_STRENGTH) — stacking a second
            // screen-scale dim on the scrim is exactly the double-dimming it exists to avoid.
            Box(
                modifier = Modifier.fillMaxSize().padding(top = topInset),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(FolioTokens.gutter)) {
                    Text("No downloads in the queue", style = FolioTheme.typography.titleMedium, color = FolioTheme.colors.onSurface)
                    Text("Queue chapters from a series to read them offline.", style = FolioTheme.typography.bodyMedium,
                        color = FolioTheme.colors.onSurfaceVariant)
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(headerState.nestedScrollConnection)
                    .folioBackdropSource().folioPageWash(),
                contentPadding = PaddingValues(
                    start = FolioTokens.space3,
                    top = topInset + FolioTokens.space3,
                    end = FolioTokens.space3,
                    bottom = FolioTokens.spaceMovement + com.folio.reader.ui.theme.LocalFolioBarInset.current,
                ),
                verticalArrangement = Arrangement.spacedBy(FolioTokens.space2),
            ) {
                item(key = "queue-summary") {
                    Column(verticalArrangement = Arrangement.spacedBy(FolioTokens.space1)) {
                        com.folio.reader.ui.components.FolioEyebrow("All series")
                        Text(
                            "${queue.count { it.status == com.folio.reader.manga.MangaDownloadStatus.DOWNLOADING }} downloading / " +
                                "${queue.count { it.status == com.folio.reader.manga.MangaDownloadStatus.QUEUED }} queued / " +
                                "$failedCount failed",
                            style = FolioTheme.typography.bodyMedium, color = FolioTheme.colors.onSurface,
                        )
                        if (finishedCount + failedCount > 0) Text("$finishedCount completed. Clearing finished entries removes completed and failed rows, not downloaded chapters.",
                            style = FolioTheme.typography.bodySmall, color = FolioTheme.colors.onSurfaceVariant)
                    }
                }
                items(operationalQueue, key = { it.id }) { download ->
                    val chapter = chapters[download.chapterId]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .folioReference(RoundedCornerShape(FolioTokens.radiusControl))
                            .padding(FolioTokens.space3),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                titles[download.mangaId] ?: download.mangaId,
                                style = FolioTheme.typography.titleSmall,
                                color = FolioTheme.colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            chapter?.name?.takeIf { it.isNotBlank() }?.let { name ->
                                Text(
                                    name,
                                    style = FolioTheme.typography.bodySmall,
                                    color = FolioTheme.colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                when (download.status) {
                                    com.folio.reader.manga.MangaDownloadStatus.QUEUED -> "Queued"
                                    com.folio.reader.manga.MangaDownloadStatus.DOWNLOADING ->
                                        if (download.totalPages > 0) "Downloading ${download.downloadedPages}/${download.totalPages} pages"
                                        else "Preparing pages..."
                                    com.folio.reader.manga.MangaDownloadStatus.DOWNLOADED -> "Downloaded"
                                    com.folio.reader.manga.MangaDownloadStatus.ERROR ->
                                        download.error?.takeIf { it.isNotBlank() }?.let { "Failed · $it" } ?: "Failed"
                                },
                                style = FolioTheme.typography.bodySmall,
                                color = if (download.status == com.folio.reader.manga.MangaDownloadStatus.ERROR) {
                                    FolioTheme.colors.error
                                } else {
                                    FolioTheme.colors.onSurfaceVariant
                                },
                            )
                            if (download.status == com.folio.reader.manga.MangaDownloadStatus.DOWNLOADING &&
                                download.totalPages > 0
                            ) {
                                LinearProgressIndicator(
                                    progress = (download.downloadedPages.toFloat() / download.totalPages).coerceIn(0f, 1f),
                                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(3.dp),
                                )
                            }
                        }
                        if (download.status == com.folio.reader.manga.MangaDownloadStatus.ERROR) {
                            TextButton(onClick = { viewModel.retry(download.id) }) {
                                Text("Retry", style = FolioTheme.typography.labelMedium)
                            }
                        }
                        if (download.status != com.folio.reader.manga.MangaDownloadStatus.DOWNLOADED) {
                            IconButton(onClick = { pendingCancellation = download }) {
                                Icon(Icons.Filled.Close, contentDescription = "Cancel download of ${chapter?.name ?: "this chapter"}", tint = FolioTheme.colors.error)
                            }
                        } else if (onRead != null && chapter != null) {
                            val resume = !chapter.read && chapter.lastPageRead > 0
                            TextButton(onClick = { onRead(download) }) { Text(if (resume) "Resume" else "Read offline") }
                        }
                    }
                }
            }
        }

        FolioTopBar(
            title = "Downloads",
            collapse = headerState.collapse,
            modifier = Modifier.align(Alignment.TopCenter),
            bottomRule = false,
            navigationIcon = {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            },
            actions = {
                IconButton(onClick = { showStorage = true }) {
                    Icon(Icons.Filled.Folder, contentDescription = "Download storage location")
                }
                Box {
                    IconButton(onClick = { moreOpen = true }) { Icon(Icons.Filled.MoreVert, "Download queue actions") }
                    com.folio.reader.ui.components.FolioMenu(moreOpen, { moreOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Clear completed and failed (${finishedCount + failedCount})") },
                            enabled = finishedCount + failedCount > 0,
                            leadingIcon = { Icon(Icons.Filled.DeleteSweep, null) },
                            onClick = { moreOpen = false; viewModel.clearFinished() },
                        )
                    }
                }
            },
        )

        pendingCancellation?.let { download ->
            ConfirmDialog(
                title = "Remove download from queue?",
                message = "Partially downloaded files for this chapter will be removed. Reading progress will be kept.",
                confirmText = "Remove from queue",
                destructive = true,
                onConfirm = { viewModel.cancel(download.id) },
                onDismiss = { pendingCancellation = null },
            )
        }
    }

    if (showStorage) com.folio.reader.ui.components.FolioDialog(
        expanded = true, onDismissRequest = { showStorage = false }, title = "Download storage",
    ) {
        Text(storageDescription, style = FolioTheme.typography.bodyMedium, color = FolioTheme.colors.onSurface)
        Text("Used for downloaded chapters from all series.", style = FolioTheme.typography.bodySmall,
            color = FolioTheme.colors.onSurfaceVariant)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { showStorage = false }) { Text("Close") }
            TextButton(onClick = { showStorage = false; onPickLocation() }) { Text("Change location") }
        }
    }
}
