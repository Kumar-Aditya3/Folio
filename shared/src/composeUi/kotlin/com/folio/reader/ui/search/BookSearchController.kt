package com.folio.reader.ui.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.folio.reader.database.BookmarkRepository
import com.folio.reader.database.HighlightRepository
import com.folio.reader.database.NoteRepository
import com.folio.reader.database.SearchRepository
import com.folio.reader.ml.SearchMode
import com.folio.reader.ml.SemanticHit
import com.folio.reader.ml.SemanticSearchRepository
import com.folio.reader.model.Book
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/** One book-search pass over the library, split into the sections the list renders. */
internal data class BookSearchOutcome(
    val titleMatches: List<Book>,
    val results: List<BookHit>,
    val annotationResults: List<AnnotationHit>,
)

internal fun filterBookMetadata(books: List<Book>, query: String): List<Book> {
    val term = query.trim()
    if (term.isEmpty()) return books
    return books.filter { book ->
        book.title.contains(term, ignoreCase = true) || book.displayAuthor.contains(term, ignoreCase = true)
    }
}

/**
 * The book-search execution shared by the full-screen search (opened from the
 * reader) and the library rail search: the same scopes, the same per-section
 * caps, one implementation. A search fans out across every book, so callers
 * debounce before calling this, not inside it.
 */
internal suspend fun executeBookSearch(
    query: String,
    scope: SearchScope,
    books: List<Book>,
    contentBookId: String?,
    searchRepository: SearchRepository,
    highlightRepository: HighlightRepository,
    noteRepository: NoteRepository,
    bookmarkRepository: BookmarkRepository,
): BookSearchOutcome {
    return when (scope) {
        SearchScope.TITLES -> BookSearchOutcome(
            titleMatches = filterBookMetadata(books, query),
            results = emptyList(),
            annotationResults = emptyList(),
        )

        SearchScope.CONTENT -> {
            val hits = mutableListOf<BookHit>()
            val scopeBooks = contentBookId?.let { id -> books.filter { it.id == id } } ?: books
            for (book in scopeBooks) {
                // Cooperative cancellation. `searchJob.cancel()` on the previous query only
                // stops this loop at a suspension point, so a fast typist's abandoned
                // fan-outs would otherwise keep running to completion *inside* the database
                // connection mutex — delaying the search they actually want, and doing it
                // once per keystroke. `ensureActive()` turns the cancel into an immediate
                // exit at the top of each book.
                coroutineContext.ensureActive()
                val chapterHits = searchRepository.searchInBook(book.id, query).first()
                for (hit in chapterHits.take(5)) {
                    hits.add(BookHit(book, hit.spineIndex, hit.title, hit.context, chapterId = hit.chapterId))
                }
            }
            BookSearchOutcome(emptyList(), hits, emptyList())
        }

        else -> {
            val hits = mutableListOf<AnnotationHit>()
            for (book in books) {
                coroutineContext.ensureActive()
                when (scope) {
                    SearchScope.HIGHLIGHTS -> {
                        highlightRepository.getHighlightsForBook(book.id).first()
                            .filter { !it.isDeleted && it.selectedText.contains(query, ignoreCase = true) }
                            .take(5)
                            .forEach { h ->
                                hits.add(AnnotationHit(scope, book, "Highlight", h.selectedText, h.spineIndex,
                                    sourceId = h.id, chapterId = h.chapterId, locator = h.startLocator, highlightId = h.id))
                            }
                    }

                    SearchScope.NOTES -> {
                        noteRepository.getNotesForBook(book.id).first()
                            .filter { !it.isDeleted && it.content.contains(query, ignoreCase = true) }
                            .take(5)
                            .forEach { n ->
                                hits.add(AnnotationHit(scope, book, "Note", n.content, n.spineIndex,
                                    sourceId = n.id, chapterId = n.chapterId, locator = n.locator))
                            }
                    }

                    SearchScope.BOOKMARKS -> {
                        bookmarkRepository.getBookmarksForBook(book.id).first()
                            .filter { !it.isDeleted && it.label?.contains(query, true) == true }
                            .take(5)
                            .forEach { b ->
                                hits.add(AnnotationHit(scope, book, "Bookmark", b.label.orEmpty(), b.spineIndex,
                                    sourceId = b.id, chapterId = b.chapterId, locator = b.locator))
                            }
                    }

                    else -> Unit
                }
            }
            BookSearchOutcome(emptyList(), emptyList(), hits)
        }
    }
}

/**
 * State holder for the library rail's books search: the field's text, the
 * active scope and the last outcome, kept outside composition so navigating to
 * a result and back restores the search exactly as it was left. The full-screen
 * reader search keeps its own [SearchUiState]; both run the same
 * [executeBookSearch].
 */
class BookSearchController(
    private val searchRepository: SearchRepository,
    private val highlightRepository: HighlightRepository,
    private val noteRepository: NoteRepository,
    private val bookmarkRepository: BookmarkRepository,
    /**
     * Null on a build with no embedding model. The rail search then behaves exactly as it did
     * before semantic search existed, and the mode chips are not offered — the same contract
     * the full-screen search honours, so the two surfaces agree about what this build can do.
     */
    private val semanticSearchRepository: SemanticSearchRepository? = null,
    val state: SearchUiState = SearchUiState(),
) {
    var query by state.queryState
    var scope by state.scopeState
    var contentBookId by state.contentBookIdState
    var results by state.resultsState
    var annotationResults by state.annotationResultsState
    var titleMatches by state.titleMatchesState
    var searchJob by state.searchJobState
    var resultQuery by state.resultQueryState
    var resultScope by state.resultScopeState
    var resultMode by state.resultModeState
    var resultBookId by state.resultBookIdState
    var failure by state.failureState
    private var request = 0

    /**
     * Retrieval strategy, the same three the full-screen search offers.
     *
     * Lives here rather than in the screen so the library rail and the reader's search share
     * one value: the reader picks "Meaning" on one surface and finds it already selected on
     * the other, instead of each surface having its own opinion about how to search.
     *
     * [SearchMode.HYBRID] is the default for the same reason it is in `SearchUiState`.
     */
    var mode by state.modeState

    /** True when a semantic mode ran and nothing cleared the relevance floor. See the floor. */
    var noStrongMatch by state.noStrongMatchState

    /** True when semantics were requested but could not run — no model, or nothing indexed. */
    var semanticUnavailable by state.semanticUnavailableState

    /** True while a semantic query is embedding + scanning (or warming the index on first use). */
    var searching by state.searchingState

    /** True when this build can offer the Meaning/Best modes at all. */
    val semanticAvailable: Boolean get() = semanticSearchRepository != null

    /** Stop abandoned work while retaining the query and results for back navigation. */
    fun cancelSearch() {
        request++
        searchJob?.cancel()
        searchJob = null
        searching = false
    }

    /** Drops the in-memory index when the rail closes, freeing the ~60 MB it holds. */
    suspend fun release() {
        semanticSearchRepository?.release()
    }

    /**
     * Closes the cached embedder session without dropping the index.
     *
     * Called when the search rail closes. The index stays resident (it is small and its reload
     * from SQLite is what made a reopen slow), but the embedder is 40-60 MB of native memory that
     * must not linger in the background — so this is the right thing to release on close, not the
     * whole index.
     */
    suspend fun releaseEmbedder() {
        semanticSearchRepository?.releaseEmbedder()
    }

    /**
     * Runs the same search the full-screen surface runs, in the same mode.
     *
     * The semantic path is deliberately restricted to [SearchScope.CONTENT] and to the same
     * two modes the screen allows: titles, highlights, notes and bookmarks are exact-match
     * lookups over short strings an embedding adds nothing to, and offering "Meaning" over a
     * list of titles would promise something the index cannot deliver.
     */
    fun runSearch(q: String, activeScope: SearchScope, books: List<Book>, coroutineScope: CoroutineScope) {
        query = q
        scope = activeScope
        val currentRequest = ++request
        searchJob?.cancel()
        failure = null
        if (q.isBlank()) {
            results = emptyList()
            titleMatches = emptyList()
            annotationResults = emptyList()
            noStrongMatch = false
            semanticUnavailable = false
            searching = false
            resultQuery = ""
            state.expandedKeyState.value = null
            return
        }
        // Captured at launch rather than read inside: the reader can change the mode while a
        // search is in flight, and the result that lands must be the one for the mode that
        // was asked for.
        val activeMode = mode
        val activeBookId = contentBookId
        // Debounce is work too. Never flash an empty answer under a query that has not run.
        searching = true
        searchJob = coroutineScope.launch {
            try {
                if (activeScope != SearchScope.TITLES) delay(250)
                val outcome = withContext(Dispatchers.Default) {
                    val repository = semanticSearchRepository
                    val semanticRequested = activeScope == SearchScope.CONTENT && activeMode != SearchMode.FULL_TEXT
                    if (repository != null && semanticRequested) {
                        try {
                            if (repository.canAnswer()) {
                                val hits = repository.search(q, activeMode, activeBookId, failOnUnavailable = true)
                                return@withContext RailSearchOutcome(hits = hits, semanticAnswered = hits.isEmpty())
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            // Preserve useful Words results, but never call a failed embedding a weak match.
                        }
                    }
                    RailSearchOutcome(
                        exactOutcome = executeBookSearch(q.trim(), activeScope, books, activeBookId,
                            searchRepository, highlightRepository, noteRepository, bookmarkRepository),
                        semanticUnavailable = semanticRequested,
                    )
                }
                coroutineContext.ensureActive()
                if (currentRequest != request) return@launch
                if (resultQuery != q || resultScope != activeScope || resultMode != activeMode || resultBookId != activeBookId) {
                    state.expandedKeyState.value = null
                    state.listState.requestScrollToItem(0)
                }
                resultQuery = q
                resultScope = activeScope
                resultMode = activeMode
                resultBookId = activeBookId
                semanticUnavailable = outcome.semanticUnavailable
                noStrongMatch = outcome.semanticAnswered
                val exact = outcome.exactOutcome
                titleMatches = exact?.titleMatches.orEmpty()
                annotationResults = exact?.annotationResults.orEmpty()
                results = outcome.hits?.mapNotNull { hit ->
                    books.firstOrNull { it.id == hit.bookId }?.let { book ->
                        BookHit(book, hit.spineIndex, hit.title.ifBlank { "Chapter ${hit.spineIndex + 1}" }, hit.snippet,
                            startFraction = if (hit.chunkId != null) hit.chapterFraction else -1f,
                            chapterId = hit.chapterId, sourceId = hit.chunkId)
                    }
                } ?: exact?.results.orEmpty()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (currentRequest == request) {
                    results = emptyList()
                    annotationResults = emptyList()
                    titleMatches = emptyList()
                    resultQuery = q
                    resultScope = activeScope
                    noStrongMatch = false
                    semanticUnavailable = false
                    failure = "Search could not finish. Try the query again."
                }
            } finally {
                if (currentRequest == request) searching = false
            }
        }
    }
}

/** What one rail search pass concluded. Mirrors the full-screen search's own outcome type. */
private data class RailSearchOutcome(
    /** Non-null when semantic hits were returned. */
    val hits: List<SemanticHit>? = null,
    /** True when the index ran and nothing cleared the relevance floor. */
    val semanticAnswered: Boolean = false,
    /** The exact-search result, when the semantic path could not run. */
    val exactOutcome: BookSearchOutcome? = null,
    val semanticUnavailable: Boolean = false,
)

/** A search interaction owns its work; merely opening it does not initialize the ML stack. */
@Composable
internal fun BookSearchSession(controller: BookSearchController?, active: Boolean) {
    LaunchedEffect(controller, active) {
        if (controller == null || !active) return@LaunchedEffect
        try {
            awaitCancellation()
        } finally {
            controller.cancelSearch()
            // Structured cleanup survives disposal, but native session teardown stays off Main.
            withContext(NonCancellable) { controller.releaseEmbedder() }
        }
    }
}
