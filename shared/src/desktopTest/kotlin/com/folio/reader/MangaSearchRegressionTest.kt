package com.folio.reader

import com.folio.reader.manga.*
import com.folio.reader.ui.manga.*
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.*

class MangaSearchRegressionTest {
    private val duplicate = MangaBrowseItem("/Manga/Kakegurui_Midari", "Kakegurui Midari")
    private val alias = duplicate.copy(title = "Alternate title")
    private val other = MangaBrowseItem("/other", "Kakegurui")
    private val source = MangaSourceInfo(71, "Test", "en")

    @Test fun duplicateSourceEntriesAreRemovedForSearchAndBrowse() {
        for (query in listOf("", "Kakegurui")) {
            val ranked = MangaSearchRanker.rank(listOf(duplicate, duplicate, alias, other), query)
            assertEquals(2, ranked.size)
            assertEquals(2, ranked.map { it.url }.toSet().size)
            assertEquals(duplicate, ranked.first { it.url == duplicate.url })
        }
        // Different series may have the same title and must remain separate results.
        assertEquals(2, MangaSearchRanker.rank(listOf(duplicate, duplicate.copy(url = "/different")), "").size)
    }

    @Test fun globalSearchPublishesOnlyUniqueSeriesPerSource() = runBlocking {
        val backend = object : MangaBackend by MangaReaderProgressTest.FakeBackend(emptyMap()) {
            override fun observeSources() = MutableStateFlow(listOf(source))
            override suspend fun fetchBrowse(sourceId: Long, page: Int, mode: BrowseMode, query: String,
                filters: List<MangaFilter>?) = MangaBrowsePage(listOf(duplicate, duplicate, alias, other), false)
        }
        val vm = BrowseViewModel(backend, MangaReaderProgressTest.FakeMangaRepo())
        try {
            vm.globalSearch("Kakegurui")
            val rows = withTimeout(3_000) { vm.globalResults.first { it.isNotEmpty() && it.none { row -> row.loading } } }
            assertEquals(setOf(duplicate.url, other.url), rows.single().items.map { it.url }.toSet())
            assertEquals(2, rows.single().items.size)
        } finally { vm.scope.cancel() }
    }

    @Test fun paginationRemovesOverlapsAndAdvancesPastDuplicateOnlyPages() = runBlocking {
        val backend = object : MangaBackend by MangaReaderProgressTest.FakeBackend(emptyMap()) {
            override suspend fun fetchBrowse(sourceId: Long, page: Int, mode: BrowseMode, query: String,
                filters: List<MangaFilter>?) = MangaBrowsePage(
                    if (page < 3) listOf(duplicate, duplicate, alias) else listOf(alias, other, other), page < 3)
        }
        val vm = SourceBrowseViewModel(backend, source, MangaReaderProgressTest.FakeMangaRepo(),
            MangaReaderProgressTest.FakeCategoryRepo())
        try {
            withTimeout(3_000) { vm.state.first { !it.loading && it.items.isNotEmpty() } }
            assertEquals(listOf(duplicate), vm.state.value.items)
            vm.loadNextPage()
            withTimeout(3_000) { vm.state.first { it.page == 2 && !it.loadingNext } }
            assertEquals(listOf(duplicate), vm.state.value.items)
            vm.loadNextPage()
            withTimeout(3_000) { vm.state.first { it.page == 3 && !it.loadingNext } }
            assertEquals(listOf(duplicate, other), vm.state.value.items)
            assertFalse(vm.state.value.hasNextPage)
        } finally { vm.scope.cancel() }
    }

    @Test fun typingDoesNotReplaceSubmittedSourceQuery() {
        val vm = MangaLibraryViewModel(MangaReaderProgressTest.FakeBackend(emptyMap()),
            MangaReaderProgressTest.FakeMangaRepo(), MangaReaderProgressTest.FakeCategoryRepo(),
            MangaReaderProgressTest.FakeChapterRepo(), MangaReaderProgressTest.FakeSettingsRepo())
        try {
            vm.query.value = "  Kakegurui  "
            assertEquals("", vm.sourceSearchQuery.value)
            vm.submitSourceSearch()
            assertEquals("Kakegurui", vm.sourceSearchQuery.value)
            vm.query.value = "One Piece"
            assertEquals("Kakegurui", vm.sourceSearchQuery.value)
            vm.submitSourceSearch()
            assertEquals("One Piece", vm.sourceSearchQuery.value)
        } finally { vm.scope.cancel() }
    }
}
