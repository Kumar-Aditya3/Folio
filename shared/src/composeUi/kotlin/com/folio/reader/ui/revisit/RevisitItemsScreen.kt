package com.folio.reader.ui.revisit

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.folio.reader.manga.MangaChapter
import com.folio.reader.manga.MangaEntry
import com.folio.reader.manga.MangaNote
import com.folio.reader.model.Book
import com.folio.reader.model.Bookmark
import com.folio.reader.model.Chapter
import com.folio.reader.model.Highlight
import com.folio.reader.model.Note
import com.folio.reader.model.RevisitItem
import com.folio.reader.model.RevisitType
import com.folio.reader.ui.components.FolioPaperSheet
import com.folio.reader.ui.components.FolioRule
import com.folio.reader.ui.components.FolioSectionHead
import com.folio.reader.ui.components.FolioTopBar
import com.folio.reader.ui.components.LoadingPlaceholder
import com.folio.reader.ui.components.folioBackdropSource
import com.folio.reader.ui.components.folioPageWash
import com.folio.reader.ui.components.rememberFolioHeaderState
import com.folio.reader.ui.components.rememberLegibleAccent
import com.folio.reader.ui.theme.FolioTheme
import com.folio.reader.ui.theme.FolioTokens
import com.folio.reader.ui.theme.folioBarTopInset
import com.folio.reader.ui.theme.LocalMotion
import com.folio.reader.ui.theme.MotionKey
import com.folio.reader.ui.theme.rememberMotionAnimation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

data class RevisitDisplayItem(
    val revisitItem: RevisitItem,
    val book: Book?,
    val manga: MangaEntry? = null,
    val chapter: Chapter?,
    val sourceSnippet: String,
    val note: String?,
    val readerTarget: com.folio.reader.model.ReaderPassageTarget? = null,
    val locationLabel: String? = chapter?.title,
) {
    val openLabel: String get() = when {
        manga != null -> "Open series details"
        !readerTarget?.locator.isNullOrBlank() -> "Open saved passage"
        readerTarget?.spineIndex != null -> "Open chapter"
        else -> "Open reader"
    }
}

internal enum class RevisitResolutionStatus { Saving, Done, Failed }
internal data class RevisitResolution(
    val item: RevisitDisplayItem,
    val status: RevisitResolutionStatus,
    val error: String? = null,
)

class RevisitItemsViewModel(
    private val getUnresolvedRevisitItems: () -> kotlinx.coroutines.flow.Flow<List<RevisitItem>>,
    private val resolveRevisitItem: suspend (String) -> Unit,
    private val getBook: suspend (String) -> Book?,
    private val getChaptersForBook: suspend (String) -> List<Chapter>,
    private val getHighlight: suspend (String) -> Highlight?,
    private val getBookmark: suspend (String) -> Bookmark?,
    private val getNote: suspend (String) -> Note?,
    // Manga side (§11.5): revisit rows whose bookId is a mangaId resolve through these when non-null.
    private val getManga: (suspend (String) -> MangaEntry?)? = null,
    private val getMangaChapters: (suspend (String) -> List<MangaChapter>)? = null,
    private val getMangaNote: (suspend (String) -> MangaNote?)? = null
) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val _resolutions = MutableStateFlow<Map<String, RevisitResolution>>(emptyMap())
    internal val resolutions: StateFlow<Map<String, RevisitResolution>> = _resolutions

    fun unresolvedItems(filterType: RevisitType? = null): Flow<List<RevisitDisplayItem>> {
        return getUnresolvedRevisitItems()
            .map { items ->
                items.mapNotNull { item ->
                    val book = getBook(item.bookId)
                    val manga = if (book == null) getManga?.invoke(item.bookId) else null
                    if (book == null && manga == null) return@mapNotNull null
                    val chapters = if (book != null) getChaptersForBook(item.bookId) else emptyList()
                    val chapter = chapters.find { it.id == item.chapterId }
                    val mangaChapters = if (manga != null) getMangaChapters?.invoke(item.bookId).orEmpty() else emptyList()
                    var location = chapter?.title
                    var target = book?.let { com.folio.reader.model.ReaderPassageTarget(it.id, chapter?.spineIndex) }
                    val result = when (item.type) {
                        RevisitType.HIGHLIGHT -> {
                            val hl = getHighlight(item.sourceId)
                            if (book != null && hl != null) target = com.folio.reader.model.ReaderPassageTarget(book.id,
                                hl.spineIndex, hl.startLocator, hl.id)
                            Pair(hl?.selectedText.orEmpty(), hl?.noteId?.let { getNote(it)?.content } ?: item.note)
                        }
                        RevisitType.BOOKMARK -> {
                            if (book != null) {
                                val bm = getBookmark(item.sourceId)
                                if (bm != null) target = com.folio.reader.model.ReaderPassageTarget(book.id, bm.spineIndex, bm.locator)
                                Pair(bm?.label ?: chapter?.title ?: "Bookmark", item.note)
                            } else {
                                val mc = mangaChapters.find { it.id == item.sourceId }
                                location = mc?.name
                                Pair(mc?.name ?: "Bookmark", item.note)
                            }
                        }
                        RevisitType.NOTE -> {
                            if (book != null) {
                                val n = getNote(item.sourceId)
                                if (n != null) target = com.folio.reader.model.ReaderPassageTarget(book.id, n.spineIndex, n.locator)
                                Pair(n?.content.orEmpty(), item.note)
                            } else {
                                val mangaNote = getMangaNote?.invoke(item.sourceId)
                                location = listOfNotNull(
                                    mangaChapters.find { it.id == mangaNote?.chapterId }?.name,
                                    mangaNote?.let { "Page ${it.pageIndex + 1}" },
                                ).joinToString(" · ")
                                Pair(mangaNote?.content.orEmpty(), item.note)
                            }
                        }
                        RevisitType.CHAPTER -> {
                            val title = chapter?.title ?: mangaChapters.find {
                                it.id == item.sourceId || it.id == item.chapterId
                            }?.name
                            location = title
                            Pair(title ?: "Chapter", item.note)
                        }
                    }
                    val snippet = result.first
                    val note = result.second
                    RevisitDisplayItem(item, book, manga, chapter, snippet, note, target, location)
                }
            }
            .flowOn(Dispatchers.IO)
            .combine(_resolutions) { items, resolutions ->
                // Keep the same row after the repository removes it. Completion is visible
                // for this visit, rather than making the next marker jump under the finger.
                (items + resolutions.values.map { it.item })
                    .distinctBy { it.revisitItem.id }
                    .filter { filterType == null || it.revisitItem.type == filterType }
                    .sortedWith(compareByDescending<RevisitDisplayItem> { it.revisitItem.createdAt }
                        .thenBy { it.revisitItem.id })
            }
    }

    fun resolveItem(item: RevisitDisplayItem) {
        val itemId = item.revisitItem.id
        val existing = _resolutions.value[itemId]
        if (existing != null && existing.status != RevisitResolutionStatus.Failed) return
        _resolutions.update { it + (itemId to RevisitResolution(item, RevisitResolutionStatus.Saving)) }
        scope.launch {
            try {
                resolveRevisitItem(itemId)
                _resolutions.update { it + (itemId to RevisitResolution(item, RevisitResolutionStatus.Done)) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                _resolutions.update { it + (itemId to RevisitResolution(item, RevisitResolutionStatus.Failed,
                    failure.message ?: "Could not mark this item done. Try again.")) }
            }
        }
    }

    fun close() = scope.cancel()
}

private data class TypeBadge(
    val type: RevisitType,
    val label: String,
    val icon: ImageVector,
    val color: Color
)

// Each revisit type maps to one of the four palette-adaptive accent roles rather
// than a hardcoded hue. The accents are guaranteed legible on the surface, so the
// badge tint + icon read on any theme; the label is passed through
// rememberLegibleAccent so it stays readable on the low-alpha chip.
@Composable
private fun RevisitType.toBadge(): TypeBadge {
    val colors = FolioTheme.colors
    return when (this) {
        RevisitType.HIGHLIGHT -> TypeBadge(
            this, "Highlight", Icons.Filled.Highlight, colors.accentStreak
        )
        RevisitType.BOOKMARK -> TypeBadge(
            this, "Bookmark", Icons.Filled.Bookmark, colors.accentProgress
        )
        RevisitType.NOTE -> TypeBadge(
            this, "Note", Icons.AutoMirrored.Filled.Notes, colors.accentAnnotation
        )
        RevisitType.CHAPTER -> TypeBadge(
            this, "Chapter", Icons.AutoMirrored.Filled.MenuBook, colors.accentDiscovery
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RevisitItemsScreen(
    onBack: () -> Unit,
    onItemClick: (RevisitDisplayItem) -> Unit,
    viewModel: RevisitItemsViewModel
) {
    val environment = com.folio.reader.experience.LocalReadingEnvironment.current
    val scheduled = environment?.repository?.state?.collectAsState()?.value?.reviews.orEmpty()
    val resolutions by viewModel.resolutions.collectAsState()
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    val visible = com.folio.reader.ui.theme.LocalFolioWindowVisible.current
    LaunchedEffect(visible) {
        while (visible && isActive) {
            now = System.currentTimeMillis()
            delay(60_000)
        }
    }
    val openScheduled: (com.folio.reader.experience.ExportSource) -> Unit = { source -> environment?.perform {
        val book = books.getBook(source.bookId)
        val chapter = books.getChaptersForBook(source.bookId).firstOrNull { it.id == source.chapterId }
        onItemClick(RevisitDisplayItem(RevisitItem("scheduled-${source.id}", source.bookId, source.chapterId.orEmpty(),
            if (source.isPersonalNote) RevisitType.NOTE else RevisitType.HIGHLIGHT, source.id, deviceId = ""), book, chapter = chapter,
            sourceSnippet = source.text, note = source.note, readerTarget = com.folio.reader.model.ReaderPassageTarget(source.bookId, source.spineIndex, source.locator)))
    } }
    var filterType by remember { mutableStateOf<RevisitType?>(null) }
    // Build the flow once per filter, not per recomposition: collectAsState keys on the flow
    // instance, so an unremembered new instance would tear down and re-run the full per-item
    // resolution (getBook/getChapters/getHighlight/getBookmark/getNote…) on every recomposition.
    val itemsFlow = remember(viewModel, filterType) { viewModel.unresolvedItems(filterType) }
    // null = the revisit store has not emitted yet (loading); an empty list is the real
    // "nothing to revisit". Distinguishing them is what stops the false "All caught up!".
    val items by itemsFlow.collectAsState(initial = null)

    // Overlay the masthead rather than stacking it above the list.
    //
    // This screen is opened straight from the Settings hub, and it used to lay the bar
    // out *beside* its content in a `Scaffold(topBar = …)`. A bar arranged that way has
    // nothing behind it but the page's own flat field, and a veil over an unchanging
    // background is indistinguishable from that background — so the masthead read as
    // absent here while looking correct on every screen that overlays it. See
    // LocalFolioTopInset. It also never built a FolioHeaderState, so `collapse` was
    // pinned at 0 and the bar could never earn its scrolled glass either.
    val headerState = rememberFolioHeaderState()
    val topInset = folioBarTopInset()
    val rowFade = rememberMotionAnimation<Float>(MotionKey.ReaderChromeToggle)
    val rowPlacement = rememberMotionAnimation<androidx.compose.ui.unit.IntOffset>(MotionKey.ReaderChromeToggle)
    val reduced = LocalMotion.current.reduced

    Box(Modifier.fillMaxSize()) {
        val list = items
        LazyColumn(
            contentPadding = PaddingValues(
                start = FolioTokens.gutter,
                end = FolioTokens.gutter,
                top = topInset + FolioTokens.space3,
                bottom = FolioTokens.spaceMovement,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize().nestedScroll(headerState.nestedScrollConnection)
                .folioBackdropSource().folioPageWash(),
        ) {
            item(key = "scheduled-heading") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FolioSectionHead(title = "Scheduled reviews", eyebrow = "Book passages & notes")
                    val due = scheduled.count { it.dueAt <= now }
                    Text(if (scheduled.isEmpty()) "Use Review later on a saved passage to build a review queue."
                        else "$due due · ${scheduled.size - due} upcoming. Each review sets the next date.",
                        style = FolioTheme.typography.bodySmall, color = FolioTheme.colors.onSurfaceVariant)
                }
            }
            items(scheduled.sortedBy { it.dueAt }, key = { "review:${it.source.id}" }) { review ->
                ScheduledReviewRow(review, now, onOpen = { openScheduled(review.source) },
                    onReview = { action -> environment?.perform {
                        repository.review(review.source.id, action, System.currentTimeMillis())
                    } },
                    modifier = Modifier.animateItem(fadeInSpec = rowFade,
                        placementSpec = if (reduced) null else rowPlacement, fadeOutSpec = rowFade),
                )
            }
            item(key = "markers-heading") {
                Column(Modifier.padding(top = FolioTokens.space3), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FolioRule()
                    Spacer(Modifier.height(FolioTokens.space3))
                    FolioSectionHead(title = "Unresolved markers", eyebrow = "Books & manga")
                    Text("Places you marked to return to, without a schedule. Filters below apply only to these markers.",
                        style = FolioTheme.typography.bodySmall, color = FolioTheme.colors.onSurfaceVariant)
                    Text("Completed markers stay in place for this visit. Your saved passages are kept.",
                        style = FolioTheme.typography.labelSmall, color = FolioTheme.colors.onSurfaceVariant)
                }
            }
            item(key = "marker-filters") {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = filterType == null, onClick = { filterType = null }, label = { Text("All markers") })
                    RevisitType.entries.forEach { type ->
                        val badge = type.toBadge()
                        FilterChip(selected = filterType == type,
                            onClick = { filterType = if (filterType == type) null else type },
                            label = { Text(badge.label) })
                    }
                }
            }
            when {
                list == null -> item(key = "markers-loading") { LoadingPlaceholder() }
                list.isEmpty() -> item(key = "markers-empty") {
                    Text(if (filterType == null) "No unresolved markers. Mark a passage, note or chapter in the reader to return to it."
                        else "No unresolved ${filterType!!.toBadge().label.lowercase()} markers. Scheduled reviews are shown above.",
                        style = FolioTheme.typography.bodyMedium, color = FolioTheme.colors.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp))
                }
                else -> items(list, key = { "marker:${it.revisitItem.id}" }) { item ->
                    RevisitCard(item = item, resolution = resolutions[item.revisitItem.id],
                        onItemClick = { onItemClick(item) }, onResolve = { viewModel.resolveItem(item) },
                        modifier = Modifier.animateItem(fadeInSpec = rowFade,
                            placementSpec = if (reduced) null else rowPlacement, fadeOutSpec = rowFade))
                }
            }
        }

        // Last, so it is on top of the list that passes under its glass.
        FolioTopBar(
            title = "Revisit",
            collapse = headerState.collapse,
            modifier = Modifier.align(Alignment.TopCenter),
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }
        )
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ScheduledReviewRow(
    review: com.folio.reader.experience.ReviewSchedule,
    now: Long,
    onOpen: () -> Unit,
    onReview: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember(review.source.id) { mutableStateOf(false) }
    val source = review.source
    val due = if (review.dueAt <= now) "Due now" else "Next review: " +
        java.text.DateFormat.getDateInstance().format(java.util.Date(review.dueAt))
    FolioPaperSheet(modifier = modifier) {
        Text(due, style = FolioTheme.typography.labelMedium, color = FolioTheme.colors.onSurfaceVariant)
        if (source.isPersonalNote) Text("Personal note", style = FolioTheme.typography.labelSmall,
            color = FolioTheme.colors.onSurfaceVariant)
        Text(source.text, style = if (source.isPersonalNote) FolioTheme.typography.bodyLarge else FolioTheme.typography.quote,
            color = FolioTheme.colors.onSurface, maxLines = if (expanded) Int.MAX_VALUE else 4,
            overflow = TextOverflow.Ellipsis)
        Text(listOf(source.title, source.chapter).filter { it.isNotBlank() }.joinToString(" · "),
            style = FolioTheme.typography.bodySmall, color = FolioTheme.colors.onSurfaceVariant,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = onOpen) { Text(when {
                !source.locator.isNullOrBlank() -> "Open saved passage"
                source.spineIndex != null -> "Open chapter"
                else -> "Open reader"
            }) }
            TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Less" else "Review options") }
        }
        if (expanded) {
            Text("Remember extends the interval. Again restarts it; Tomorrow schedules the next day. Removing a review keeps the saved passage.",
                style = FolioTheme.typography.labelSmall, color = FolioTheme.colors.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("remember" to "Remember", "again" to "Again", "snooze" to "Tomorrow", "remove" to "Remove review")
                    .forEach { (action, label) -> TextButton(onClick = { onReview(action) }) { Text(label) } }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun RevisitCard(
    item: RevisitDisplayItem,
    resolution: RevisitResolution?,
    onItemClick: () -> Unit,
    onResolve: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val badge = item.revisitItem.type.toBadge()
    val done = resolution?.status == RevisitResolutionStatus.Done
    val saving = resolution?.status == RevisitResolutionStatus.Saving
    val reason = item.revisitItem.note?.takeIf { it.isNotBlank() }
        ?: "Marked to return to this ${badge.label.lowercase()}."
    Column(modifier.fillMaxWidth().semantics {
        stateDescription = when { done -> "Completed this visit"; saving -> "Saving completion"; else -> "Unresolved marker" }
    }.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(if (done) Icons.Filled.Check else badge.icon, contentDescription = null,
                tint = rememberLegibleAccent(badge.color), modifier = Modifier.width(16.dp).height(16.dp))
            Text(if (done) "${badge.label} · completed" else badge.label,
                style = FolioTheme.typography.labelMedium, color = FolioTheme.colors.onSurfaceVariant)
        }
        if (item.sourceSnippet.isNotBlank()) Text(item.sourceSnippet,
            style = FolioTheme.typography.bodyLarge,
            color = if (done) FolioTheme.colors.onSurfaceVariant else FolioTheme.colors.onSurface,
            maxLines = 4, overflow = TextOverflow.Ellipsis)
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("Why revisit", style = FolioTheme.typography.labelSmall, color = FolioTheme.colors.onSurfaceVariant)
            Text(reason, style = FolioTheme.typography.bodyMedium, color = FolioTheme.colors.onSurface,
                maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        item.note?.takeIf { it.isNotBlank() && it != reason && it != item.sourceSnippet }?.let {
            Text("Your note: $it", style = FolioTheme.typography.bodySmall,
                color = FolioTheme.colors.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        Text(listOfNotNull(item.book?.title ?: item.manga?.title, item.locationLabel)
            .filter { it.isNotBlank() }.joinToString(" · "),
            style = FolioTheme.typography.labelMedium, color = FolioTheme.colors.onSurfaceVariant,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        resolution?.error?.let { Text(it, style = FolioTheme.typography.bodySmall, color = FolioTheme.colors.error) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = onItemClick, modifier = Modifier.weight(1f)) { Text(item.openLabel) }
            TextButton(onClick = onResolve, enabled = !done && !saving, modifier = Modifier.width(112.dp)) {
                Text(when {
                    done -> "Done"
                    saving -> "Saving..."
                    resolution?.status == RevisitResolutionStatus.Failed -> "Retry"
                    else -> "Mark done"
                })
            }
        }
        FolioRule()
    }
}
