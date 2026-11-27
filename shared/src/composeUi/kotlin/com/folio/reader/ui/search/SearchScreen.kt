package com.folio.reader.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.folio.reader.database.BookmarkRepository
import com.folio.reader.database.HighlightRepository
import com.folio.reader.database.NoteRepository
import com.folio.reader.database.QuoteRepository
import com.folio.reader.database.SearchRepository
import com.folio.reader.ml.SearchMode
import com.folio.reader.ml.SemanticSearchRepository
import com.folio.reader.model.Book
import com.folio.reader.model.ReaderPassageTarget
import com.folio.reader.ui.components.FolioChip
import com.folio.reader.ui.components.FolioStatusBarBand
import com.folio.reader.ui.theme.FolioTheme
import com.folio.reader.ui.theme.FolioTokens

data class BookHit(
    val book: Book,
    val spineIndex: Int,
    val chapterTitle: String,
    val context: String,
    /** Approximate semantic location, never an exact word-match anchor. */
    val startFraction: Float = -1f,
    val chapterId: String? = null,
    val locator: String? = null,
    val highlightId: String? = null,
    val sourceId: String? = null,
) {
    val actionLabel: String get() = when {
        !locator.isNullOrBlank() || !highlightId.isNullOrBlank() -> "Open saved passage"
        startFraction >= 0f -> "Open near passage"
        spineIndex >= 0 -> "Open chapter"
        else -> "Open book"
    }

    fun passageTarget() = ReaderPassageTarget(book.id, spineIndex.takeIf { it >= 0 }, locator, highlightId)
}

enum class SearchScope(val label: String) {
    TITLES("Titles & authors"),
    CONTENT("Passages"),
    HIGHLIGHTS("Highlights"),
    NOTES("Notes"),
    BOOKMARKS("Bookmarks")
}

data class AnnotationHit(
    val scope: SearchScope,
    val book: Book,
    val title: String,
    val snippet: String,
    val spineIndex: Int?,
    val sourceId: String? = null,
    val chapterId: String? = null,
    val locator: String? = null,
    val highlightId: String? = null,
) {
    fun asBookHit() = BookHit(book, spineIndex ?: -1, scope.label, snippet,
        chapterId = chapterId, locator = locator, highlightId = highlightId, sourceId = sourceId)
}

/** Retained by the host, including the identity of the results still visible during debounce. */
class SearchUiState {
    val queryState = mutableStateOf("")
    val scopeState = mutableStateOf(SearchScope.TITLES)
    val contentBookIdState = mutableStateOf<String?>(null)
    val resultsState = mutableStateOf<List<BookHit>>(emptyList())
    val annotationResultsState = mutableStateOf<List<AnnotationHit>>(emptyList())
    val titleMatchesState = mutableStateOf<List<Book>>(emptyList())
    val searchJobState = mutableStateOf<kotlinx.coroutines.Job?>(null)
    val modeState = mutableStateOf(SearchMode.HYBRID)
    val semanticUnavailableState = mutableStateOf(false)
    val noStrongMatchState = mutableStateOf(false)
    val searchingState = mutableStateOf(false)
    val failureState = mutableStateOf<String?>(null)
    val resultQueryState = mutableStateOf("")
    val resultScopeState = mutableStateOf(SearchScope.TITLES)
    val resultModeState = mutableStateOf(SearchMode.HYBRID)
    val resultBookIdState = mutableStateOf<String?>(null)
    val expandedKeyState = mutableStateOf<String?>(null)
    val listState = LazyListState()

    fun resetForNewVisit() {
        searchJobState.value?.cancel()
        searchJobState.value = null
        queryState.value = ""
        scopeState.value = SearchScope.TITLES
        contentBookIdState.value = null
        resultsState.value = emptyList()
        annotationResultsState.value = emptyList()
        titleMatchesState.value = emptyList()
        semanticUnavailableState.value = false
        noStrongMatchState.value = false
        searchingState.value = false
        failureState.value = null
        resultQueryState.value = ""
        expandedKeyState.value = null
    }

    fun openInBook(bookId: String) {
        if (queryState.value.isNotBlank()) return
        scopeState.value = SearchScope.CONTENT
        contentBookIdState.value = bookId
    }
}

internal val SearchMode.explanation: String get() = when (this) {
    SearchMode.FULL_TEXT -> "Word prefixes in chapter text, not an exact phrase."
    SearchMode.SEMANTIC -> "Related meaning in indexed book passages."
    SearchMode.HYBRID -> "Word matches and related meaning, combined."
}

internal fun bookSearchScopeDescription(
    scope: SearchScope,
    shelf: String,
    filters: List<String>,
    titlesAcrossLibrary: Boolean = false,
): String {
    val filterLabel = if (filters.isEmpty()) "" else " Filters: ${filters.joinToString()}."
    return if (scope == SearchScope.TITLES && !titlesAcrossLibrary) "Titles & authors in $shelf.$filterLabel"
    else "${scope.label} across all books. Shelf: $shelf.$filterLabel Shelf and filters do not limit this search."
}

@Composable
fun SearchScreen(
    books: List<Book>,
    searchRepository: SearchRepository,
    highlightRepository: HighlightRepository,
    noteRepository: NoteRepository,
    bookmarkRepository: BookmarkRepository,
    quoteRepository: QuoteRepository,
    onBackPress: () -> Unit,
    onResultClick: (BookHit) -> Unit,
    uiState: SearchUiState = remember { SearchUiState() },
    semanticSearchRepository: SemanticSearchRepository? = null,
) {
    val controller = remember(uiState, searchRepository, semanticSearchRepository) {
        BookSearchController(searchRepository, highlightRepository, noteRepository,
            bookmarkRepository, semanticSearchRepository, uiState)
    }
    val coroutineScope = rememberCoroutineScope()
    BookSearchSession(controller, active = true)
    LaunchedEffect(controller, books.isNotEmpty()) {
        if (books.isNotEmpty() && controller.query.isNotBlank() && !controller.searching &&
            (controller.query != controller.resultQuery || controller.scope != controller.resultScope)) {
            controller.runSearch(controller.query, controller.scope, books, coroutineScope)
        }
    }
    fun search(query: String = controller.query, scope: SearchScope = controller.scope) =
        controller.runSearch(query, scope, books, coroutineScope)

    Column(Modifier.fillMaxSize()) {
        FolioStatusBarBand()
        Row(Modifier.fillMaxWidth().padding(horizontal = FolioTokens.gutter, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { controller.cancelSearch(); uiState.resetForNewVisit(); onBackPress() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close search")
            }
            OutlinedTextField(controller.query, { search(it) }, Modifier.weight(1f),
                placeholder = { Text("Search books") }, singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) })
        }
        LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = FolioTokens.gutter, vertical = 6.dp)) {
            items(SearchScope.entries, key = { it.name }) { scope ->
                FolioChip(controller.scope == scope, { search(scope = scope) }, scope.label)
            }
        }
        Text(
            if (controller.scope == SearchScope.CONTENT && controller.contentBookId != null)
                "Passages in ${books.firstOrNull { it.id == controller.contentBookId }?.title ?: "this book"}"
            else "${controller.scope.label} across all books. Shelf filters do not apply.",
            Modifier.padding(horizontal = FolioTokens.gutter, vertical = 4.dp),
            style = FolioTheme.typography.bodySmall, color = FolioTheme.colors.onSurfaceVariant,
        )
        if (controller.scope == SearchScope.CONTENT) {
            if (controller.semanticAvailable) {
                LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = FolioTokens.gutter, vertical = 4.dp)) {
                    items(SearchMode.entries, key = { it.name }) { mode ->
                        FolioChip(controller.mode == mode, { controller.mode = mode; search() }, mode.label)
                    }
                }
            }
            Text((if (controller.semanticAvailable) controller.mode else SearchMode.FULL_TEXT).explanation,
                Modifier.padding(horizontal = FolioTokens.gutter, vertical = 4.dp),
                style = FolioTheme.typography.bodySmall, color = FolioTheme.colors.onSurfaceVariant)
            LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = FolioTokens.gutter, vertical = 4.dp)) {
                item { FolioChip(controller.contentBookId == null,
                    { controller.contentBookId = null; search() }, "All books") }
                items(books, key = { it.id }) { book ->
                    FolioChip(controller.contentBookId == book.id,
                        { controller.contentBookId = book.id; search() }, book.title.take(32))
                }
            }
        }
        if (controller.searching) LinearProgressIndicator(Modifier.fillMaxWidth())
        BookSearchResultsList(
            query = controller.query, scope = controller.scope,
            titleMatches = controller.titleMatches, results = controller.results,
            annotationResults = controller.annotationResults,
            onOpenTitle = { onResultClick(BookHit(it, -1, "", "")) }, onOpenHit = onResultClick,
            modifier = Modifier.weight(1f).fillMaxWidth(), listState = uiState.listState,
            noStrongMatch = controller.noStrongMatch, searching = controller.searching,
            semanticUnavailable = controller.semanticUnavailable, failure = controller.failure,
            resultQuery = controller.resultQuery, resultScope = controller.resultScope,
            resultMode = controller.resultMode, expandedKeyState = uiState.expandedKeyState,
        )
    }
}
