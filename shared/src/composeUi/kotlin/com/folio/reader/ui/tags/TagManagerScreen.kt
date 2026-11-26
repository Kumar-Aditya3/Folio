package com.folio.reader.ui.tags

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.folio.reader.model.Book
import com.folio.reader.model.Highlight
import com.folio.reader.model.Tag
import com.folio.reader.ui.components.EmptyState
import com.folio.reader.ui.components.FolioBackHandler
import com.folio.reader.ui.components.FolioEyebrow
import com.folio.reader.ui.components.FolioMenu
import com.folio.reader.ui.components.FolioRule
import com.folio.reader.ui.components.LoadingPlaceholder
import com.folio.reader.ui.components.FolioHeaderState
import com.folio.reader.ui.components.FolioTopBar
import com.folio.reader.ui.components.folioBackdropSource
import com.folio.reader.ui.components.rememberFolioHeaderState
import com.folio.reader.ui.components.folioPageWash
import com.folio.reader.ui.theme.FolioTheme
import com.folio.reader.ui.theme.FolioTokens
import com.folio.reader.ui.theme.folioBarTopInset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class TagCount(
    val tag: Tag,
    val bookCount: Int,
    val highlightCount: Int
)

data class TagDetailItem(
    val tag: Tag,
    val books: List<Book>,
    val highlights: List<HighlightWithBook>
)

data class HighlightWithBook(
    val highlight: Highlight,
    val book: Book
)

class TagManagerViewModel(
    private val getAllTags: suspend () -> List<Tag>,
    private val insertTag: suspend (Tag) -> Unit,
    private val updateTag: suspend (Tag) -> Unit,
    private val deleteTagById: suspend (String) -> Unit,
    private val getTagsForBook: suspend (String) -> List<Tag>,
    private val getTagsForHighlight: suspend (String) -> List<Tag>,
    private val getBooksForTag: suspend (tagId: String) -> List<Book>,
    private val getHighlightsForTag: suspend (tagId: String) -> List<Highlight>,
    private val getBook: suspend (String) -> Book?
) {
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)

    private val _tags = MutableStateFlow<List<TagCount>>(emptyList())
    private val _loading = MutableStateFlow(true)
    val loading: kotlinx.coroutines.flow.StateFlow<Boolean> = _loading

    init {
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            _tags.value = loadTags()
            _loading.value = false
        }
    }

    private suspend fun loadTags(): List<TagCount> {
        val tags = getAllTags()
        return tags.map { tag ->
            val books = getBooksForTag(tag.id)
            val highlights = getHighlightsForTag(tag.id)
            TagCount(tag, books.size, highlights.size)
        }
    }

    val tags: kotlinx.coroutines.flow.StateFlow<List<TagCount>> = _tags

    fun close() = scope.cancel()

    fun refresh() {
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            _tags.value = loadTags()
        }
    }

    suspend fun loadTagDetail(tagId: String): TagDetailItem? {
        val tag = getAllTags().find { it.id == tagId } ?: return null
        val books = getBooksForTag(tagId)
        val highlights = getHighlightsForTag(tagId).mapNotNull { hl ->
            val book = getBook(hl.bookId) ?: return@mapNotNull null
            HighlightWithBook(hl, book)
        }
        return TagDetailItem(tag, books, highlights)
    }

    fun createTag(name: String, color: Int?, onDone: () -> Unit = {}) {
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val newTag = Tag(
                id = java.util.UUID.randomUUID().toString(),
                name = name.trim(),
                color = color
            )
            insertTag(newTag)
            refresh()
            onDone()
        }
    }

    fun editTag(tag: Tag, newName: String, color: Int?, onDone: () -> Unit = {}) {
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            // Name and colour are one editor transaction, not racing writes of the old tag.
            updateTag(tag.copy(name = newName.trim(), color = color))
            refresh()
            onDone()
        }
    }

    fun changeTagColor(tag: Tag, newColor: Int?, onDone: () -> Unit = {}) {
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            updateTag(tag.copy(color = newColor))
            refresh()
            onDone()
        }
    }

    fun deleteTag(tagId: String, onDone: () -> Unit = {}) {
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            // Calls the repo lambda; a bare deleteTag(tagId) would recurse into this function.
            deleteTagById(tagId)
            refresh()
            onDone()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagManagerScreen(
    onBack: () -> Unit,
    onHighlightClick: (Highlight, Book) -> Unit,
    onBookClick: (Book) -> Unit,
    viewModel: TagManagerViewModel
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    fun notify(message: String) {
        scope.launch { snackbarHostState.showSnackbar(message) }
    }
    val tags by viewModel.tags.collectAsState()
    val loading by viewModel.loading.collectAsState()
    var selectedTagId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedTagDetail by remember { mutableStateOf<TagDetailItem?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf<Tag?>(null) }
    var showDeleteDialog by remember { mutableStateOf<Tag?>(null) }
    var showColorPickerFor by remember { mutableStateOf<Tag?>(null) }

    DisposableEffect(viewModel) { onDispose { viewModel.close() } }
    val closeDetail: () -> Unit = { selectedTagId = null; selectedTagDetail = null }
    FolioBackHandler(enabled = selectedTagId != null, onBack = closeDetail)

    androidx.compose.runtime.LaunchedEffect(selectedTagId, tags) {
        if (selectedTagDetail?.tag?.id != selectedTagId) selectedTagDetail = null
        selectedTagId?.let { id ->
            selectedTagDetail = withContext(kotlinx.coroutines.Dispatchers.IO) { viewModel.loadTagDetail(id) }
            if (selectedTagDetail == null) selectedTagId = null
        }
    }

    // Overlay the masthead rather than stacking it above the content.
    //
    // Tags is opened straight from the Settings hub. It used to lay its bar out *beside*
    // the list in a `Scaffold(topBar = …)`, which leaves nothing behind the bar but the
    // page's own flat field — and glass over an unchanging background is indistinguish-
    // able from that background, so the masthead read as absent here while looking
    // correct on every screen that overlays it. See LocalFolioTopInset. It also never
    // built a FolioHeaderState, so `collapse` sat at 0 and the bar could never earn its
    // scrolled glass either.
    val headerState = rememberFolioHeaderState()
    val tagListState = rememberLazyListState()
    androidx.compose.runtime.LaunchedEffect(selectedTagId) { headerState.reset() }
    val topInset = folioBarTopInset()

    Box(Modifier.fillMaxSize()) {
        when {
            loading || (selectedTagId != null && selectedTagDetail == null) -> Box(
                Modifier.fillMaxSize().padding(top = topInset), contentAlignment = Alignment.Center,
            ) { LoadingPlaceholder() }
            selectedTagDetail != null -> TagDetailView(
                detail = selectedTagDetail!!,
                topInset = topInset,
                headerState = headerState,
                onHighlightClick = onHighlightClick,
                onBookClick = onBookClick
            )
            else -> TagListView(
                tags = tags,
                listState = tagListState,
                topInset = topInset,
                headerState = headerState,
                onTagClick = { tagCount ->
                    selectedTagId = tagCount.tag.id
                },
                onTagLongClick = { tagCount ->
                    showColorPickerFor = tagCount.tag
                },
                onEditClick = { tagCount -> showEditDialog = tagCount.tag },
                onDeleteClick = { tagCount -> showDeleteDialog = tagCount.tag }
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )

        // Last, so it is on top of the list that passes under its glass.
        val detail = selectedTagDetail
        FolioTopBar(
            title = if (selectedTagId != null) "Tag index" else "Tags",
            collapse = headerState.collapse,
            modifier = Modifier.align(Alignment.TopCenter),
            navigationIcon = {
                IconButton(onClick = if (selectedTagId != null) closeDetail else onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = if (selectedTagId != null) "Back to tags" else "Back")
                }
            },
            actions = {
                if (detail == null) {
                    IconButton(onClick = { showCreateDialog = true }) {
                        Icon(Icons.Filled.Add, contentDescription = "Create tag")
                    }
                } else {
                    val tag = detail.tag
                    IconButton(onClick = { showColorPickerFor = tag },
                        modifier = Modifier.semantics { contentDescription = "Change tag color" }) {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .background(
                                    tag.color?.let { Color(it) } ?: FolioTheme.colors.accentAnnotation,
                                    CircleShape
                                )
                        )
                    }
                    IconButton(onClick = { showEditDialog = tag }) {
                        Icon(Icons.Filled.Edit, contentDescription = "Edit label")
                    }
                    IconButton(onClick = { showDeleteDialog = tag }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete")
                    }
                }
            }
        )
    }

    if (showCreateDialog) {
        TagEditDialog(
            title = "Create Tag",
            initialName = "",
            initialColor = TagPresetColors.random(),
            onConfirm = { name, color ->
                viewModel.createTag(name, color) { notify("Tag \"${name.trim()}\" created") }
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false }
        )
    }

    showEditDialog?.let { tag ->
        TagEditDialog(
            title = "Edit Tag",
            initialName = tag.name,
            initialColor = tag.color,
            onConfirm = { name, color ->
                viewModel.editTag(tag, name, color) { notify("Tag updated") }
                showEditDialog = null
            },
            onDismiss = { showEditDialog = null }
        )
    }

    showDeleteDialog?.let { tag ->
        DeleteTagDialog(
            tag = tag,
            onConfirm = {
                viewModel.deleteTag(tag.id) { notify("Tag \"${tag.name}\" deleted") }
                showDeleteDialog = null
                if (selectedTagId == tag.id) {
                    selectedTagId = null
                    selectedTagDetail = null
                }
            },
            onDismiss = { showDeleteDialog = null }
        )
    }

    showColorPickerFor?.let { tag ->
        ColorPickerDialog(
            currentColor = tag.color,
            onColorSelected = { color ->
                viewModel.changeTagColor(tag, color)
                showColorPickerFor = null
            },
            onDismiss = { showColorPickerFor = null }
        )
    }
}

@Composable
private fun TagListView(
    tags: List<TagCount>,
    listState: LazyListState,
    topInset: Dp,
    headerState: FolioHeaderState,
    onTagClick: (TagCount) -> Unit,
    onTagLongClick: (TagCount) -> Unit,
    onEditClick: (TagCount) -> Unit,
    onDeleteClick: (TagCount) -> Unit
) {
    val groups = remember(tags) {
        tags.sortedWith(compareBy<TagCount> { it.tag.name.lowercase() }.thenBy { it.tag.id })
            .groupBy { it.tag.name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "#" }
    }
    if (tags.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize().padding(top = topInset),
            contentAlignment = Alignment.Center
        ) {
            EmptyState(
                icon = Icons.AutoMirrored.Outlined.Label,
                headline = "No tags yet",
                body = "Tap + to create your first tag"
            )
        }
    } else {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = FolioTokens.gutter,
                end = FolioTokens.gutter,
                top = topInset + FolioTokens.space3,
                bottom = FolioTokens.space3,
            ),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(headerState.nestedScrollConnection)
                .folioBackdropSource().folioPageWash()
        ) {
            item(key = "tag-scope") {
                Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FolioEyebrow("Books & highlights")
                    Text("An index of your labels. Manga assignments are managed in series details and are not counted here.",
                        style = FolioTheme.typography.bodySmall, color = FolioTheme.colors.onSurfaceVariant)
                }
            }
            groups.forEach { (letter, entries) ->
                item(key = "tag-letter:$letter") {
                    FolioEyebrow(letter, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
                }
                items(entries, key = { "tag:${it.tag.id}" }) { tagCount ->
                    TagListItem(
                        tagCount = tagCount,
                        onClick = { onTagClick(tagCount) },
                        onLongClick = { onTagLongClick(tagCount) },
                        onEditClick = { onEditClick(tagCount) },
                        onDeleteClick = { onDeleteClick(tagCount) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TagListItem(
    tagCount: TagCount,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val tag = tagCount.tag
    // §12.3: an uncoloured tag falls back to the annotation hue — tags are
    // reader labels, kin to highlights, so they share accentAnnotation.
    val tagColor = tag.color?.let { Color(it) } ?: FolioTheme.colors.accentAnnotation
    var menuOpen by remember { mutableStateOf(false) }
    var anchor by remember { mutableStateOf<Rect?>(null) }
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(12.dp).background(tagColor, CircleShape)
                .border(1.dp, FolioTheme.colors.outline.copy(alpha = .4f), CircleShape))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(tag.name, style = FolioTheme.typography.titleMedium,
                    color = FolioTheme.colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    "${tagCount.bookCount} book${if (tagCount.bookCount != 1) "s" else ""} · " +
                        "${tagCount.highlightCount} highlight${if (tagCount.highlightCount != 1) "s" else ""}",
                    style = FolioTheme.typography.bodySmall,
                    color = FolioTheme.colors.onSurfaceVariant
                )
            }
            Box {
                IconButton(onClick = { menuOpen = true },
                    modifier = Modifier.onGloballyPositioned { anchor = it.boundsInWindow() }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Actions for ${tag.name}")
                }
                FolioMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, anchor = anchor) {
                    DropdownMenuItem(text = { Text("Edit label") }, onClick = { menuOpen = false; onEditClick() })
                    DropdownMenuItem(text = { Text("Change color") }, onClick = { menuOpen = false; onLongClick() })
                    DropdownMenuItem(text = { Text("Delete tag") }, onClick = { menuOpen = false; onDeleteClick() })
                }
            }
        }
        FolioRule()
    }
}
