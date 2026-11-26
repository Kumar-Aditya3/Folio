package com.folio.reader.database

const val BOOK_FIND_LIMIT = 500

data class BookFindResult(val matches: List<SearchResult>, val indexedChapters: Int, val truncated: Boolean = false)

private val findWhitespace = Regex("[\\s\\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF]+")

/** Whitespace is folded like rendered prose; punctuation and query syntax remain literal. */
fun normalizeFindText(text: String): String = text.replace(findWhitespace, " ").trim()

internal fun literalChapterMatches(bookId: String, chapter: ChapterIndexEntry, query: String, limit: Int): List<SearchResult> {
    val term = normalizeFindText(query)
    if (term.isEmpty() || limit <= 0) return emptyList()
    val text = normalizeFindText(chapter.content)
    val matches = mutableListOf<SearchResult>()
    var offset = 0
    while (matches.size < limit) {
        val match = text.indexOf(term, offset, ignoreCase = true)
        if (match < 0) break
        val start = (match - 100).coerceAtLeast(0)
        val end = (match + term.length + 180).coerceAtMost(text.length)
        val excerpt = buildString {
            if (start > 0) append("...")
            append(text.substring(start, match))
            append("<<").append(text.substring(match, match + term.length)).append(">>")
            append(text.substring(match + term.length, end))
            if (end < text.length) append("...")
        }
        matches.add(SearchResult(bookId, chapter.chapterId, chapter.spineIndex, chapter.title, excerpt,
            findText = term, findOccurrence = matches.size))
        offset = match + term.length
    }
    return matches
}

/** The HTML engines resolve this text against the actual chapter DOM, not an estimated fraction. */
fun readerFindTarget(text: String, occurrence: Int = 0): String = "q:${occurrence.coerceAtLeast(0)}:${normalizeFindText(text)}"
