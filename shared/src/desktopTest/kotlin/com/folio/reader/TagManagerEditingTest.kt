package com.folio.reader

import com.folio.reader.model.Tag
import com.folio.reader.ui.tags.TagManagerViewModel
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TagManagerEditingTest {
    @Test
    fun savingNameAndColorUsesOneWriteAndRefreshesTheDetail() = runBlocking {
        val original = Tag("tag", "Old label", 0xFFFF0000.toInt())
        val stored = AtomicReference(original)
        val writes = AtomicInteger()
        val saved = CompletableDeferred<Unit>()
        val vm = TagManagerViewModel(
            getAllTags = { listOf(stored.get()) },
            insertTag = {},
            updateTag = { writes.incrementAndGet(); stored.set(it) },
            deleteTagById = {},
            getTagsForBook = { emptyList() },
            getTagsForHighlight = { emptyList() },
            getBooksForTag = { emptyList() },
            getHighlightsForTag = { emptyList() },
            getBook = { null },
        )
        try {
            withTimeout(5_000) { vm.loading.first { !it } }
            vm.editTag(original, "  New label  ", null) { saved.complete(Unit) }
            withTimeout(5_000) { saved.await() }
            val tag = withTimeout(5_000) { vm.tags.first { it.singleOrNull()?.tag?.name == "New label" } }.single().tag
            assertEquals(1, writes.get())
            assertEquals("tag", tag.id)
            assertNull(tag.color, "Clearing the color must not be overwritten by a stale rename")
            assertEquals(tag, vm.loadTagDetail("tag")?.tag)
        } finally { vm.close() }
    }
}
