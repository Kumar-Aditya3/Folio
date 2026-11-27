package com.folio.reader.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.folio.reader.ui.quotes.QuoteBrowserScreen
import com.folio.reader.ui.quotes.QuoteBrowserViewModel
import com.folio.reader.ui.revisit.RevisitItemsScreen
import com.folio.reader.ui.revisit.RevisitItemsViewModel
import com.folio.reader.ui.tags.TagManagerScreen
import com.folio.reader.ui.tags.TagManagerViewModel
import kotlinx.coroutines.flow.first

@Composable
fun TagsRoute(
    navModel: FolioNavModelImpl,
    onBack: () -> Unit,
    onOpenBookDetail: (String) -> Unit,
    onOpenReader: (com.folio.reader.model.ReaderPassageTarget) -> Unit
) {
    val graph = navModel.graph
    TagManagerScreen(
        onBack = onBack,
        onHighlightClick = { highlight, book -> onOpenReader(com.folio.reader.model.ReaderPassageTarget(book.id,
            highlight.spineIndex, highlight.startLocator, highlight.id)) },
        onBookClick = { book -> onOpenBookDetail(book.id) },
        viewModel = remember {
            TagManagerViewModel(
                getAllTags = { graph.tagRepository.getAllTags().first() },
                insertTag = { graph.tagRepository.insertTag(it) },
                updateTag = { graph.tagRepository.updateTag(it) },
                deleteTagById = { graph.tagRepository.deleteTag(it) },
                getTagsForBook = { graph.tagRepository.getTagsForBook(it) },
                getTagsForHighlight = { graph.tagRepository.getTagsForHighlight(it) },
                getBooksForTag = { graph.tagRepository.getBooksForTag(it) },
                getHighlightsForTag = { graph.tagRepository.getHighlightsForTag(it) },
                getBook = { graph.bookRepository.getBook(it) }
            )
        }
    )
}

@Composable
fun QuotesRoute(
    navModel: FolioNavModelImpl,
    onBack: () -> Unit,
    onOpenReader: (com.folio.reader.model.ReaderPassageTarget) -> Unit,
    onOpenMangaDetail: (String) -> Unit
) {
    val graph = navModel.graph
    // ML_PLAN Phase 5 #3: "more like this" needs the semantic index, which is optional (the
    // model is a download). The finder itself decides whether there is anything to search —
    // the hub only needs to know whether the capability exists at all.
    val relatedFinder = remember {
        com.folio.reader.ui.quotes.QuoteRelatedFinder(
            semanticSearch = graph.semanticSearchRepository,
            bookRepository = graph.bookRepository,
        )
    }
    QuoteBrowserScreen(
        onBack = onBack,
        onQuoteClick = { item -> onOpenReader(item.readerTarget) },
        onOpenRelated = { onOpenReader(com.folio.reader.model.ReaderPassageTarget(it.bookId, it.spineIndex)) },
        onMangaNoteClick = { item -> onOpenMangaDetail(item.mangaId) },
        onOpenMangaPage = { item ->
            navModel.navController?.navigate(FolioDestination.mangaReader(item.mangaId, item.note.chapterId, item.note.pageIndex))
        },
        viewModel = remember {
            QuoteBrowserViewModel(
                getAllQuotes = { graph.quoteRepository.getAllQuotes() },
                getBook = { graph.bookRepository.getBook(it) },
                getChaptersForBook = { graph.bookRepository.getChaptersForBook(it) },
                getHighlight = { graph.highlightRepository.getHighlight(it) },
                getNote = { graph.noteRepository.getNote(it) },
                getTagsForHighlight = { graph.tagRepository.getTagsForHighlight(it) },
                addTagToHighlight = { hl, tag -> graph.tagRepository.addTagToHighlight(hl, tag) },
                removeTagFromHighlight = { hl, tag -> graph.tagRepository.removeTagFromHighlight(hl, tag) },
                getAllBooks = { graph.bookRepository.getAllBooks() },
                getAllTags = { graph.tagRepository.getAllTags().first() },
                findRelated = { text, limit -> relatedFinder.related(text, limit) },
                observeAllMangaNotes = { graph.mangaNoteRepository.observeAllNotes() },
                getManga = { graph.mangaRepository.get(it) },
                getMangaChapters = { graph.mangaChapterRepository.getChapters(it) }
            )
        }
    )
}

@Composable
fun RevisitRoute(
    navModel: FolioNavModelImpl,
    onBack: () -> Unit,
    onOpenReader: (com.folio.reader.model.ReaderPassageTarget) -> Unit,
    onOpenMangaDetail: (String) -> Unit
) {
    val graph = navModel.graph
    RevisitItemsScreen(
        onBack = onBack,
        onItemClick = { item ->
            val manga = item.manga
            if (manga != null) onOpenMangaDetail(manga.id) else item.readerTarget?.let(onOpenReader)
        },
        onOpenMangaChapter = { item ->
            val manga = item.manga
            val chapterId = item.mangaChapterId
            if (manga != null && chapterId != null) {
                navModel.navController?.navigate(FolioDestination.mangaReader(manga.id, chapterId, item.mangaPageIndex))
            }
        },
        viewModel = remember {
            RevisitItemsViewModel(
                getUnresolvedRevisitItems = { graph.revisitRepository.getUnresolvedRevisitItems() },
                resolveRevisitItem = { graph.revisitRepository.resolveRevisitItem(it) },
                getBook = { graph.bookRepository.getBook(it) },
                getChaptersForBook = { graph.bookRepository.getChaptersForBook(it) },
                getHighlight = { graph.highlightRepository.getHighlight(it) },
                getBookmark = { graph.bookmarkRepository.getBookmark(it) },
                getNote = { graph.noteRepository.getNote(it) },
                getManga = { graph.mangaRepository.get(it) },
                getMangaChapters = { graph.mangaChapterRepository.getChapters(it) },
                getMangaNote = { graph.mangaNoteRepository.get(it) }
            )
        }
    )
}
