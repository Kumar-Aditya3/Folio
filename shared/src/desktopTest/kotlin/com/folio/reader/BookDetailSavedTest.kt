package com.folio.reader

import com.folio.reader.model.Bookmark
import com.folio.reader.model.Highlight
import com.folio.reader.model.Note
import com.folio.reader.ui.book.bookSavedEntries
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BookDetailSavedTest {
    private val savedAt = Instant.parse("2026-11-09T12:00:00Z")
    private val highlight = Highlight(
        id = "highlight", bookId = "book", chapterId = "chapter", spineIndex = 3,
        startLocator = "start-cfi", endLocator = "end-cfi", selectedText = "An actual saved passage.",
        noteId = "linked-note", createdAt = savedAt, deviceId = "test",
    )

    @Test
    fun savedItemsKeepFullTextAndExactTargets() {
        val noteText = "A long personal note. ".repeat(50)
        val note = Note("linked-note", "book", null, null, null, noteText,
            updatedAt = savedAt, deviceId = "test")
        val bookmark = Bookmark("bookmark", "book", "chapter", 5, "bookmark-cfi", "Return here",
            createdAt = savedAt, deviceId = "test")
        val entries = bookSavedEntries(listOf(highlight), listOf(bookmark), listOf(note)).associateBy { it.key }

        assertEquals(highlight.selectedText, entries.getValue("highlight:highlight").text)
        assertEquals(highlight.startLocator, entries.getValue("highlight:highlight").target.locator)
        assertEquals(highlight.id, entries.getValue("highlight:highlight").target.highlightId)
        assertEquals(bookmark.locator, entries.getValue("bookmark:bookmark").target.locator)
        assertEquals(noteText, entries.getValue("note:linked-note").text)
        assertEquals(highlight.startLocator, entries.getValue("note:linked-note").target.locator)
        assertEquals(highlight.spineIndex, entries.getValue("note:linked-note").target.spineIndex)
        assertEquals("Open passage", entries.getValue("note:linked-note").openLabel)
    }

    @Test
    fun unanchoredBookNoteDoesNotPromisePassageNavigation() {
        val note = Note("note", "book", null, null, null, "A thought about the whole book", deviceId = "test")
        val entry = bookSavedEntries(emptyList(), emptyList(), listOf(note)).single()
        assertNull(entry.openLabel)
        assertNull(entry.target.spineIndex)
        assertNull(entry.target.locator)
    }

    @Test
    fun chapterOnlyNoteIsLabelledAsChapterNotPassage() {
        val note = Note("note", "book", "chapter", 2, null, "Chapter note", deviceId = "test")
        assertEquals("Open chapter", bookSavedEntries(emptyList(), emptyList(), listOf(note)).single().openLabel)
    }

    @Test
    fun blankHighlightAnchorKeepsTheNotesOwnLocation() {
        val note = Note("linked-note", "book", "note-chapter", 6, "note-cfi", "Anchored note", deviceId = "test")
        val entries = bookSavedEntries(listOf(highlight.copy(startLocator = "")), emptyList(), listOf(note))
        val savedNote = entries.single { it.kind == "Note" }
        assertEquals(6, savedNote.target.spineIndex)
        assertEquals("note-cfi", savedNote.target.locator)
        assertNull(savedNote.target.highlightId)
        assertEquals("Open passage", savedNote.openLabel)
        assertEquals("Open chapter", entries.single { it.kind == "Highlight" }.openLabel)
    }

    @Test
    fun deletedRecordsAreNotSurfaced() {
        val note = Note("note", "book", null, null, null, "Deleted note", deviceId = "test", isDeleted = true)
        val bookmark = Bookmark("bookmark", "book", "chapter", 1, "cfi", deviceId = "test", isDeleted = true)
        assertTrue(bookSavedEntries(listOf(highlight.copy(isDeleted = true)), listOf(bookmark), listOf(note)).isEmpty())
    }
}
