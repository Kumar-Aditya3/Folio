package com.folio.reader.database

import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.*

class BookFindTest {
    @Test fun literalFindEnumeratesNonOverlappingOccurrencesAndFoldsWhitespace() {
        val chapter = ChapterIndexEntry("chapter", 4, "A chapter", "Red\n fox, then RED\u00a0FOX; then red fox.")
        val hits = literalChapterMatches("book", chapter, "red   fox", 20)
        assertEquals(listOf(0, 1, 2), hits.map { it.findOccurrence })
        assertTrue(hits.all { it.bookId == "book" && it.spineIndex == 4 && it.findText == "red fox" })
        assertTrue(hits[1].context.contains("<<RED FOX>>"))
        assertEquals("q:2:red fox", readerFindTarget(hits[2].findText!!, hits[2].findOccurrence))
    }

    @Test fun punctuationIsLiteralAndSeparatedWordsAreNotPhraseMatches() {
        val chapter = ChapterIndexEntry("chapter", 0, "Chapter", "[a+b] means red agile fox, not a command.")
        assertEquals(1, literalChapterMatches("book", chapter, "[a+b]", 20).size)
        assertTrue(literalChapterMatches("book", chapter, "red fox", 20).isEmpty())
        assertTrue(literalChapterMatches("book", chapter, "a.*b", 20).isEmpty())
        assertTrue(literalChapterMatches("book", chapter, "  ", 20).isEmpty())
        assertEquals("q:1:a:b|c", readerFindTarget("a:b|c", 1))
    }

    @Test fun streamingFindIsBookScopedCappedAndReportsAnUnindexedBook() = runBlocking {
        val directory = kotlin.io.path.createTempDirectory("folio-find-").toFile()
        val db = Database(File(directory, "test.db").absolutePath)
        try {
            val repository = JdbcSearchRepository(db)
            repository.indexChapter("book", "one", 0, "One", "match ".repeat(BOOK_FIND_LIMIT + 1))
            repository.indexChapter("book", "two", 1, "Two", "not the requested text")
            repository.indexChapter("other", "one", 0, "Other", "match")
            val found = repository.findInBook("book", "match")
            assertEquals(BOOK_FIND_LIMIT, found.matches.size)
            assertTrue(found.truncated)
            assertEquals(2, found.indexedChapters, "The cap must not look like a partially indexed book")
            assertTrue(found.matches.all { it.bookId == "book" && it.chapterId == "one" })
            assertEquals(BOOK_FIND_LIMIT - 1, found.matches.last().findOccurrence)
            val empty = repository.findInBook("missing", "match")
            assertEquals(0, empty.indexedChapters)
            assertTrue(empty.matches.isEmpty())
            assertFalse(empty.truncated)
        } finally { db.close(); directory.deleteRecursively() }
    }
}
