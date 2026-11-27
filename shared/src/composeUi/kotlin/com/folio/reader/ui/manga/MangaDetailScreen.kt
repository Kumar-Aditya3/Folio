@file:OptIn(ExperimentalSharedTransitionApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.folio.reader.ui.manga

import com.folio.reader.ui.components.*
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.folio.reader.manga.MangaBackend
import com.folio.reader.manga.MangaChapter
import com.folio.reader.manga.MangaDownloadStatus
import com.folio.reader.manga.MangaEntry
import com.folio.reader.manga.MangaStatus
import com.folio.reader.ui.components.FolioChip
import com.folio.reader.ui.components.FolioSharedKeys
import com.folio.reader.ui.components.sharedElementOrNoop
import com.folio.reader.ui.components.sharedTextOrNoop
import com.folio.reader.ui.components.FolioRowListSkeleton
import com.folio.reader.ui.components.FolioTopBar
import com.folio.reader.ui.components.folioBackdropSource
import com.folio.reader.ui.components.folioSunken
import com.folio.reader.ui.components.glassPanel
import com.folio.reader.ui.components.folioPageWash
import com.folio.reader.ui.components.folioPanel
import com.folio.reader.ui.components.folioTypeGround
import com.folio.reader.ui.components.folioVeil
import com.folio.reader.ui.theme.FolioTheme
import com.folio.reader.ui.theme.FolioTokens
import com.folio.reader.ui.theme.folioBarTopInset
import com.folio.reader.ui.theme.FolioShapes
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import com.folio.reader.ui.theme.MotionKey
import com.folio.reader.ui.theme.rememberMotionAnimation

@Composable
fun MangaDetailScreen(
    viewModel: MangaDetailViewModel,
    backend: MangaBackend,
    downloadsAvailable: Boolean,
    onRead: (MangaEntry, MangaChapter) -> Unit,
    onBack: () -> Unit,
    onRemoveFromLibrary: ((MangaEntry) -> Unit)? = null,
    recordHistoryOnOpen: Boolean = true,
    onOpenSource: ((Long) -> Unit)? = null,
) {
    val manga by viewModel.manga.collectAsState()
    LaunchedEffect(manga?.id) { manga?.let { com.folio.reader.ui.theme.FolioFieldScene.select("manga:${it.id}") } }
    val chapters by viewModel.chapters.collectAsState()
    val sessions by viewModel.sessions.collectAsState()
    val reReads by viewModel.reReads.collectAsState()
    val refreshing by viewModel.refreshing.collectAsState()
    val error by viewModel.error.collectAsState()
    val sortAscending by viewModel.sortAscending.collectAsState()
    val chapterFilter by viewModel.chapterFilter.collectAsState()
    val chapterSelectionMode by viewModel.chapterSelectionMode.collectAsState()
    val selectedChapterIds by viewModel.selectedChapterIds.collectAsState()
    val downloadStates by viewModel.downloadStates.collectAsState()
    val refreshNotice by viewModel.refreshNotice.collectAsState()
    var refreshNoticeVisible by remember { mutableStateOf(false) }
    LaunchedEffect(refreshNotice) {
        if (refreshNotice != null) {
            refreshNoticeVisible = true
            kotlinx.coroutines.delay(2700)
            refreshNoticeVisible = false
            viewModel.refreshNotice.value = null
        }
    }
    val scope = rememberCoroutineScope()
    val allCategories by viewModel.allCategories.collectAsState()
    val myCategoryIds by viewModel.myCategoryIds.collectAsState()
    var categoryPickerOpen by remember { mutableStateOf(false) }
    var categoryPrompt by remember { mutableStateOf(false) }
    val tags by viewModel.tags.collectAsState()
    val allTags by viewModel.allTags.collectAsState()
    var tagPickerOpen by remember { mutableStateOf(false) }
    var showAbout by rememberSaveable { mutableStateOf(false) }
    var confirmRemoval by remember { mutableStateOf(false) }
    var offlineRemoval by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pendingCancellation by remember { mutableStateOf<Set<String>>(emptySet()) }

    val displayChapters = remember(chapters, sortAscending, chapterFilter, downloadStates) {
        val matching = if (chapterFilter == ChapterFilter.DOWNLOADED) chapters.filter {
            it.hasOfflineCopy(downloadStates[it.id])
        } else viewModel.applyFilter(chapters)
        val filtered = matching.sortedWith(STORY_ORDER)
        if (sortAscending) filtered else filtered.reversed()
    }

    val m = manga
    if (m == null) {
        com.folio.reader.ui.components.LoadingPlaceholder(modifier = Modifier.fillMaxSize())
        return
    }

    // The chapter list reports its scroll to the masthead, which gains its glass and
    // takes the manga's title as the identity block below scrolls out of sight — the
    // same migration Home's hero makes into its bar.
    val headerState = com.folio.reader.ui.components.rememberFolioHeaderState()

    val topInset = folioBarTopInset()
    // Resume sits in the action stack with the other series-level buttons, and hands
    // itself to the masthead as it slides under it. The handoff is driven by where the
    // inline button actually is — not by the bar's collapse fraction, which finishes
    // after 56dp of scroll while the button is still mid-page — so the two copies
    // cross-fade exactly at the bar's edge and resuming is never absent from the screen.
    //
    // Held in a float state read only inside layout/draw lambdas: reading it in
    // composition would recompose the whole bar on every scroll frame.
    val density = LocalDensity.current
    val barBottomPx = with(density) { topInset.toPx() }
    val handoffPx = with(density) { 56.dp.toPx() }
    val resumeLiftPx = with(density) { 12.dp.toPx() }
    val resumeTopPx = remember { mutableFloatStateOf(Float.MAX_VALUE) }
    val resumeMorph: () -> Float = {
        val gap = resumeTopPx.floatValue - barBottomPx
        ((handoffPx - gap) / handoffPx).coerceIn(0f, 1f)
    }
    val continueLabel = remember(chapters) {
        when {
            chapters.isNotEmpty() && chapters.all { it.read } -> "Read again"
            chapters.any { it.read || it.lastPageRead > 0 } -> "Continue"
            else -> "Start"
        }
    }
    val hasUnread = remember(chapters) { chapters.any { !it.read } }
    val pendingDownloadIds = remember(downloadStates) {
        downloadStates.values.filter { it.status != MangaDownloadStatus.DOWNLOADED }.mapTo(mutableSetOf()) { it.id }
    }
    val activeDownloads = pendingDownloadIds.size
    val selectedShown = displayChapters.filter { it.id in selectedChapterIds }
    val selectedShownIds = selectedShown.mapTo(mutableSetOf()) { it.id }
    val selectedOfflineIds = selectedShown.filter { it.hasOfflineCopy(downloadStates[it.id]) }.mapTo(mutableSetOf()) { it.id }
    val manageDownloads = downloadsAvailable && !m.isLocal
    val launchContinue: () -> Unit = {
        scope.launch {
            val target = viewModel.nextChapterToRead()
            if (target != null) {
                if (recordHistoryOnOpen) viewModel.recordHistory(target.id)
                onRead(m, target)
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        // Back clears the chapter selection instead of popping the screen —
        // same rule the three library shelves follow.
        com.folio.reader.ui.components.FolioBackHandler(
            enabled = chapterSelectionMode
        ) { viewModel.clearChapterSelection() }
        if (chapterSelectionMode) {
            // Chapter selection swaps the regular chrome for bulk actions in the same
            // bar — no extra block, no layout shift below.
            FolioTopBar(
                title = "${selectedShownIds.size} of ${displayChapters.size} selected",
                modifier = Modifier.align(Alignment.TopCenter).zIndex(1f),
                navigationIcon = {
                    IconButton(onClick = { viewModel.clearChapterSelection() }) {
                        Icon(Icons.Filled.Close, contentDescription = "Clear selection")
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.selectShownChapters(displayChapters) }, enabled = displayChapters.isNotEmpty()) {
                        Icon(Icons.Filled.SelectAll, contentDescription = "Select all ${displayChapters.size} shown chapters")
                    }
                    Box {
                        var bulkOpen by remember { mutableStateOf(false) }
                        IconButton(onClick = { bulkOpen = true }, enabled = selectedShownIds.isNotEmpty()) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "Selected chapter actions")
                        }
                        FolioMenu(bulkOpen, { bulkOpen = false }) {
                            DropdownMenuItem(text = { Text("Mark selected as read") },
                                onClick = { bulkOpen = false; viewModel.bulkMarkRead(true, selectedShownIds) })
                            DropdownMenuItem(text = { Text("Mark selected as unread") },
                                onClick = { bulkOpen = false; viewModel.bulkMarkRead(false, selectedShownIds) })
                            if (manageDownloads) {
                                DropdownMenuItem(text = { Text("Download selected chapters") },
                                    onClick = { bulkOpen = false; viewModel.bulkDownload(selectedShownIds) })
                                DropdownMenuItem(text = { Text("Remove offline files (${selectedOfflineIds.size})") },
                                    enabled = selectedOfflineIds.isNotEmpty(),
                                    onClick = { bulkOpen = false; offlineRemoval = selectedOfflineIds })
                            }
                        }
                    }
                },
            )
        } else {
            FolioTopBar(
                // The title/author/status block below already carries the identity; a top-bar
                // title just repeats it — until that block scrolls away, at which point the
                // title migrates up here.
                title = "",
                modifier = Modifier.align(Alignment.TopCenter).zIndex(1f),
                collapse = headerState.collapse,
                titleContent = {
                    Text(
                        text = m.title,
                        style = FolioTheme.typography.titleMedium,
                        color = FolioTheme.colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.graphicsLayer {
                            alpha = ((headerState.collapse - 0.35f) / 0.65f).coerceIn(0f, 1f)
                        },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    // Resume unfurls into the bar as the inline copy slides under it: the
                    // slot's width tracks the handoff so the title yields room instead of a
                    // button appearing on top of it. Clipped horizontally and scaled rather
                    // than translated, so nothing spills past the slot mid-morph.
                    Box(
                        modifier = Modifier
                            .clipToBounds()
                            .layout { measurable, constraints ->
                                val placeable = measurable.measure(constraints)
                                val width = (placeable.width * resumeMorph()).roundToInt()
                                layout(width, placeable.height) {
                                    placeable.placeRelative(width - placeable.width, 0)
                                }
                            }
                            .graphicsLayer {
                                val f = resumeMorph()
                                alpha = f
                                val scale = 0.92f + 0.08f * f
                                scaleX = scale
                                scaleY = scale
                            },
                    ) {
                        ResumeReadingButton(
                            label = continueLabel,
                            enabled = chapters.isNotEmpty(),
                            // Only the copy the user can actually see responds, so the
                            // collapsed slot can never take a tap meant for the title.
                            onClick = { if (resumeMorph() > 0.5f) launchContinue() },
                        )
                    }
                    Box {
                        var moreOpen by remember { mutableStateOf(false) }
                        IconButton(onClick = { moreOpen = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "More")
                        }
                        com.folio.reader.ui.components.FolioMenu(expanded = moreOpen, onDismissRequest = { moreOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(if (refreshing) "Refreshing…" else "Refresh chapters") },
                                leadingIcon = {
                                    if (refreshing) {
                                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(Icons.Filled.Refresh, contentDescription = null)
                                    }
                                },
                                onClick = { moreOpen = false; viewModel.refresh() },
                            )
                            if (m.inLibrary) {
                                DropdownMenuItem(
                                    text = { Text("Manage categories") },
                                    onClick = { moreOpen = false; categoryPickerOpen = true },
                                )
                                DropdownMenuItem(
                                    text = { Text("Manage tags") },
                                    onClick = { moreOpen = false; tagPickerOpen = true },
                                )
                                DropdownMenuItem(
                                    text = { Text("Remove from library") },
                                    onClick = {
                                        moreOpen = false
                                        if (onRemoveFromLibrary != null) onRemoveFromLibrary(m) else confirmRemoval = true
                                    },
                                )
                            }
                            if (downloadsAvailable && !m.isLocal) {
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Download all unread chapters") },
                                    enabled = hasUnread,
                                    leadingIcon = { Icon(Icons.Filled.Download, null) },
                                    onClick = { moreOpen = false; viewModel.downloadUnread() },
                                )
                                if (activeDownloads > 0) DropdownMenuItem(
                                    text = { Text("Cancel series downloads ($activeDownloads)") },
                                    leadingIcon = { Icon(Icons.Filled.Close, null) },
                                    onClick = { moreOpen = false; pendingCancellation = pendingDownloadIds },
                                )
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Mark all as read") },
                                leadingIcon = { Icon(Icons.Filled.CheckCircle, contentDescription = null) },
                                onClick = { moreOpen = false; viewModel.markAllRead(true) },
                            )
                            DropdownMenuItem(
                                text = { Text("Mark all as unread") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null) },
                                onClick = { moreOpen = false; viewModel.markAllRead(false) },
                            )
                        }
                    }
                },
            )
        }

        if (confirmRemoval) {
            ConfirmDialog(
                title = "Remove from library?",
                message = "Remove '${m.title}' from your library? Downloaded chapters and reading progress will be kept.",
                confirmText = "Remove",
                destructive = true,
                onConfirm = { viewModel.toggleInLibrary() },
                onDismiss = { confirmRemoval = false },
            )
        }

        if (offlineRemoval.isNotEmpty()) {
            val confirmedIds = offlineRemoval
            val count = confirmedIds.size
            ConfirmDialog(
                title = "Remove offline files?",
                message = "Remove the downloaded files for $count ${if (count == 1) "chapter" else "chapters"} from this device? Reading progress, bookmarks, and notes will be kept.",
                confirmText = "Remove files",
                destructive = true,
                onConfirm = { viewModel.deleteDownloads(confirmedIds) },
                onDismiss = { offlineRemoval = emptySet() },
            )
        }

        if (pendingCancellation.isNotEmpty()) {
            val ids = pendingCancellation
            ConfirmDialog(
                title = if (ids.size == 1) "Remove download from queue?" else "Remove ${ids.size} downloads from queue?",
                message = "Partially downloaded files will be removed. Completed downloads and reading progress will be kept.",
                confirmText = "Remove from queue",
                destructive = true,
                onConfirm = { viewModel.cancelDownloads(ids) },
                onDismiss = { pendingCancellation = emptySet() },
            )
        }

        if (categoryPickerOpen) {
            CategoryPickerDialog(
                categories = allCategories,
                initialSelected = myCategoryIds,
                onCreate = { name -> viewModel.createCategory(name) },
                onApply = { viewModel.setCategories(it) },
                onDismiss = { categoryPickerOpen = false },
            )
        }

        // Adding is staged until the shelf selection is confirmed.
        if (categoryPrompt) {
            CategoryPickerDialog(
                categories = allCategories,
                initialSelected = allCategories.takeIf { it.isNotEmpty() }?.let { categories ->
                    setOf((categories.firstOrNull { it.id == com.folio.reader.manga.MangaCategory.MAIN_ID }
                        ?: categories.first()).id)
                },
                onCreate = { name -> viewModel.createCategory(name) },
                onApply = { viewModel.setCategories(it, addToLibrary = true) },
                onDismiss = { categoryPrompt = false },
                title = "Add to library",
            )
        }

        if (tagPickerOpen) {
            com.folio.reader.ui.tags.TagPickerDialog(
                tags = allTags,
                assignedTagIds = tags.mapTo(mutableSetOf()) { it.id },
                onDismiss = { tagPickerOpen = false },
                onSave = { ids ->
                    viewModel.updateMangaTags(ids)
                    tagPickerOpen = false
                },
            )
        }

        val swapSpec = rememberMotionAnimation<Float>(MotionKey.MangaContentSwap)
        androidx.compose.animation.AnimatedVisibility(
            visible = refreshNoticeVisible && refreshNotice != null,
            enter = fadeIn(swapSpec),
            exit = fadeOut(swapSpec),
            modifier = Modifier.align(Alignment.TopCenter).zIndex(1f).fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.TopCenter,
            ) {
                Text(
                    text = refreshNotice.orEmpty(),
                    style = FolioTheme.typography.labelLarge,
                    color = FolioTheme.colors.onSurface,
                    modifier = Modifier
                        .padding(top = topInset + FolioTokens.space2)
                        .glassPanel(RoundedCornerShape(FolioTokens.radiusChip))
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }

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
            item(key = "title-scene") {
                FolioArtworkScene(FolioArtwork("manga:${m.id}", m.coverPath, m.sourceId, m.thumbnailUrl),
                    Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(vertical = FolioTokens.space3),
                        verticalArrangement = Arrangement.spacedBy(FolioTokens.space3)) {
                        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val coverWidth = (maxWidth * .28f).coerceAtMost(96.dp)
                            val cover: @Composable () -> Unit = {
                                MangaCoverPlate(backend, m.sourceId, m.thumbnailUrl, m.coverPath,
                                    width = coverWidth, haloStrength = .08f,
                                    modifier = Modifier.sharedElementOrNoop(FolioSharedKeys.mangaCover(m.id),
                                        placeholderSize = SharedTransitionScope.PlaceholderSize.ContentSize)
                                        .clickable(enabled = chapters.isNotEmpty(),
                                            onClickLabel = "$continueLabel reading", onClick = launchContinue))
                            }
                            val identity: @Composable () -> Unit = {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    MangaSourceLink(m.sourceName, m.sourceId, onOpenSource)
                                    Text(m.title, style = FolioTheme.typography.titleLarge,
                                        color = FolioTheme.colors.onSurface,
                                        modifier = Modifier.sharedTextOrNoop(FolioSharedKeys.mangaTitle(m.id)))
                                    listOfNotNull(m.author, m.artist).distinct().take(1).forEach {
                                        Text(it, style = FolioTheme.typography.bodyMedium,
                                            color = FolioTheme.colors.onSurfaceVariant)
                                    }
                                    if (m.inLibrary) Text("In library", style = FolioTheme.typography.labelMedium,
                                        color = FolioTheme.colors.primary)
                                }
                            }
                            if (maxWidth < 260.dp || androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.5f)
                                Column(verticalArrangement = Arrangement.spacedBy(FolioTokens.space3)) { cover(); identity() }
                            else Row(horizontalArrangement = Arrangement.spacedBy(FolioTokens.space3),
                                verticalAlignment = Alignment.CenterVertically) {
                                cover(); Box(Modifier.weight(1f)) { identity() }
                            }
                        }
                    ResumeReadingButton(
                        label = if (continueLabel == "Read again") continueLabel else "$continueLabel reading",
                        subtitle = "${chapters.count { !it.read }} unread · ${chapters.size} chapters",
                        progress = if (chapters.isEmpty()) 0f else chapters.count { it.read }.toFloat() / chapters.size,
                        enabled = chapters.isNotEmpty(),
                        onClick = { if (resumeMorph() < 0.5f) launchContinue() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned { resumeTopPx.floatValue = it.positionInWindow().y }
                            .graphicsLayer {
                                val f = resumeMorph()
                                alpha = 1f - f
                                translationY = -resumeLiftPx * f
                            },
                    )
                    }
                }
            }

            item(key = "series-options") {
                androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(FolioTokens.space1)) {
                    TextButton(onClick = { showAbout = !showAbout }) {
                        Text(if (showAbout) "Hide about" else "About this series")
                        Icon(if (showAbout) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null)
                    }
                    if (!m.inLibrary) TextButton(onClick = { categoryPrompt = true }) {
                        Icon(Icons.Filled.LibraryAdd, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add to library")
                    }
                }
            }

            error?.let { message ->
                item {
                    Text(message, color = FolioTheme.colors.error, style = FolioTheme.typography.bodyMedium)
                }
                item {
                    MangaChallengePrompt(sourceId = manga?.sourceId)
                }
            }

            if (showAbout) {
                item(key = "publication") {
                    Column(Modifier.fillMaxWidth().folioReference().padding(FolioTokens.space3),
                        verticalArrangement = Arrangement.spacedBy(FolioTokens.space1)) {
                        Text("Publication: " + when (m.status) {
                            MangaStatus.ONGOING -> "Ongoing"
                            MangaStatus.COMPLETED -> "Completed"
                            MangaStatus.LICENSED -> "Licensed"
                            MangaStatus.PUBLISHING_FINISHED -> "Publishing finished"
                            MangaStatus.CANCELLED -> "Cancelled"
                            MangaStatus.ON_HIATUS -> "On hiatus"
                            MangaStatus.UNKNOWN -> "Not provided"
                        }, style = FolioTheme.typography.bodyMedium, color = FolioTheme.colors.onSurface)
                        m.author?.takeIf { it.isNotBlank() }?.let {
                            Text("Author: $it", style = FolioTheme.typography.bodySmall, color = FolioTheme.colors.onSurfaceVariant)
                        }
                        m.artist?.takeIf { it.isNotBlank() }?.let {
                            Text("Artist: $it", style = FolioTheme.typography.bodySmall, color = FolioTheme.colors.onSurfaceVariant)
                        }
                    }
                }
                if (m.inLibrary) item(key = "organization") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(FolioTokens.space1)) {
                        items(allCategories.filter { it.id in myCategoryIds.orEmpty() }, key = { "c:${it.id}" }) { category ->
                            FolioChip(true, { categoryPickerOpen = true }, category.name)
                        }
                        item { FolioChip(false, { categoryPickerOpen = true }, "Categories") }
                        items(tags, key = { "t:${it.id}" }) { tag -> FolioChip(true, { tagPickerOpen = true }, tag.name) }
                        item { FolioChip(false, { tagPickerOpen = true }, "Tags") }
                    }
                }
                if (m.genres.isNotEmpty()) {
                    item(key = "genres") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(m.genres) { genre ->
                                Box(Modifier.background(FolioTheme.colors.surfaceVariant, RoundedCornerShape(FolioTokens.radiusChip))
                                    .padding(horizontal = 10.dp, vertical = 4.dp)) {
                                    Text(genre, style = FolioTheme.typography.labelMedium, color = FolioTheme.colors.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }

                if (!m.description.isNullOrBlank()) {
                    item(key = "description") {
                        var expanded by remember { mutableStateOf(false) }
                        var hasOverflow by remember { mutableStateOf(false) }
                        Column(Modifier.fillMaxWidth().folioPanel(FolioShapes.inset).padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(FolioTokens.space1)) {
                            Text("Description", style = FolioTheme.typography.titleSmall, color = FolioTheme.colors.onSurface)
                            Text(
                                m.description!!,
                                style = FolioTheme.typography.bodyMedium,
                                color = FolioTheme.colors.onSurfaceVariant,
                                maxLines = if (expanded) Int.MAX_VALUE else 4,
                                overflow = TextOverflow.Ellipsis,
                                onTextLayout = { if (!expanded) hasOverflow = it.hasVisualOverflow },
                            )
                            if (expanded || hasOverflow) TextButton(onClick = { expanded = !expanded }) {
                                Text(if (expanded) "Show less" else "Show more")
                            }
                        }
                    }
                }

                if (chapters.isNotEmpty()) {
                    item(key = "progress") {
                        val readCount = chapters.count { it.read }
                        val progress = readCount.toFloat() / chapters.size
                        FolioSectionCard(title = "Your progress", accent = FolioTheme.colors.accentProgress) {
                            Text("$readCount of ${chapters.size} chapters read (${(progress * 100).toInt()}%)",
                                style = FolioTheme.typography.bodyMedium, color = FolioTheme.colors.onSurface)
                            Spacer(Modifier.height(6.dp))
                            FolioProgressBar(progress = progress, color = FolioTheme.colors.primary)
                        }
                    }
                }

                item(key = "reading") {
                    val readCounts = remember(chapters) {
                        val zone = kotlinx.datetime.TimeZone.currentSystemDefault()
                        val weekAgo = kotlinx.datetime.Clock.System.now()
                            .toLocalDateTime(zone).date.minus(kotlinx.datetime.DatePeriod(days = 7))
                        val read = chapters.count { it.read }
                        val readThisWeek = chapters.count { it.read && it.updatedAt.toLocalDateTime(zone).date >= weekAgo }
                        read to readThisWeek
                    }
                    MangaReadingSection(
                        sessions = sessions,
                        chaptersRead = readCounts.first,
                        chaptersReadThisWeek = readCounts.second,
                        reReads = reReads,
                    )
                }
            }

            item(key = "chapter-controls") {
                Column(Modifier.fillMaxWidth().folioTypeGround().padding(vertical = FolioTokens.space1)) {
                    FolioEyebrow(if (chapterFilter == ChapterFilter.ALL) "${chapters.size} chapters"
                        else "${displayChapters.size} of ${chapters.size} chapters")
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            var filtersOpen by remember { mutableStateOf(false) }
                            TextButton(onClick = { filtersOpen = true }) {
                                Icon(Icons.Filled.FilterList, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(chapterFilter.label)
                            }
                            FolioMenu(filtersOpen, { filtersOpen = false }) {
                                ChapterFilter.entries.forEach { filter ->
                                    DropdownMenuItem(
                                        text = { Text(filter.label) },
                                        leadingIcon = { if (chapterFilter == filter) Icon(Icons.Filled.Check, null) },
                                        onClick = { filtersOpen = false; viewModel.setChapterFilter(filter) },
                                    )
                                }
                            }
                        }
                        TextButton(onClick = { viewModel.toggleSort() }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.AutoMirrored.Filled.Sort, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (sortAscending) "First to last" else "Last to first")
                        }
                    }
                    Text(
                        if (m.isLocal) "Imported on this device"
                        else "${chapters.count { it.hasOfflineCopy(downloadStates[it.id]) }} chapters downloaded" +
                            if (activeDownloads > 0) " / $activeDownloads in this series' queue" else "",
                        style = FolioTheme.typography.bodySmall,
                        color = FolioTheme.colors.onSurfaceVariant,
                    )
                }
            }

            if (displayChapters.isEmpty() && chapters.isNotEmpty()) item(key = "filtered-empty") {
                Column(Modifier.fillMaxWidth().folioReference().padding(FolioTokens.space3)) {
                    Text("No chapters match this filter. Continue still follows your reading order.",
                        style = FolioTheme.typography.bodyMedium, color = FolioTheme.colors.onSurfaceVariant)
                    TextButton(onClick = { viewModel.setChapterFilter(ChapterFilter.ALL) }) { Text("Show all chapters") }
                }
            } else if (chapters.isEmpty() && !refreshing && error == null) item(key = "chapters-empty") {
                Text("No chapters available from this source yet.", style = FolioTheme.typography.bodyMedium,
                    color = FolioTheme.colors.onSurfaceVariant)
            }

            if (chapters.isEmpty() && refreshing) {
                item {
                    // Opening a manga from a source: the chapter list is the page, so
                    // stand rows in at their real height. The list then fills in rather
                    // than replacing a spinner with content and jumping the scroll.
                    FolioRowListSkeleton(rows = 6)
                }
            }

            items(displayChapters, key = { it.id }) { chapter ->
                ChapterRow(
                    chapter = chapter,
                    download = downloadStates[chapter.id],
                    downloadsAvailable = manageDownloads,
                    selected = chapter.id in selectedChapterIds,
                    inSelectionMode = chapterSelectionMode,
                    onRead = {
                        if (chapterSelectionMode) viewModel.toggleChapterSelection(chapter.id)
                        else {
                            if (recordHistoryOnOpen) viewModel.recordHistory(chapter.id)
                            onRead(m, chapter)
                        }
                    },
                    onLongClick = { viewModel.toggleChapterSelection(chapter.id) },
                    onToggleRead = { viewModel.toggleRead(chapter) },
                    onMarkPrevious = { viewModel.markPreviousAsRead(chapter) },
                    onToggleBookmark = { viewModel.toggleBookmark(chapter) },
                    onDownload = { viewModel.download(chapter) },
                    onRetryDownload = { viewModel.retryDownload(chapter) },
                    onCancelDownload = { downloadStates[chapter.id]?.let { pendingCancellation = setOf(it.id) } },
                    onDeleteDownload = { offlineRemoval = setOf(chapter.id) },
                )
            }
        }
    }
}

@Composable
private fun ResumeReadingButton(
    label: String,
    enabled: Boolean,
    subtitle: String = "",
    progress: Float? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (progress == null) Button(onClick = onClick, enabled = enabled, modifier = modifier,
        contentPadding = PaddingValues(horizontal = 12.dp)) {
        Icon(Icons.Filled.PlayArrow, null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp)); Text(label, maxLines = 1)
    } else FolioActionDock(label, subtitle, onClick, modifier, progress = progress,
        enabled = enabled, accent = FolioTheme.colors.accentDiscovery)
}

@Composable
internal fun MangaSourceLink(sourceName: String, sourceId: Long, onOpenSource: ((Long) -> Unit)?) {
    val sourceLabel = mangaSourceLabel(sourceId, sourceName)
    FolioEyebrow(sourceLabel, accent = FolioTheme.colors.accentDiscovery,
        modifier = Modifier.clickable(enabled = onOpenSource != null,
            onClickLabel = "Browse $sourceLabel") { onOpenSource?.invoke(sourceId) }
            .padding(vertical = 8.dp))
}
