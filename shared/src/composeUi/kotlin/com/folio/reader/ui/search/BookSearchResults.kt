package com.folio.reader.ui.search

import com.folio.reader.ui.components.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.Alignment
import androidx.compose.material3.TextButton
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.folio.reader.model.Book
import com.folio.reader.ml.SearchMode
import com.folio.reader.ui.components.EmptyState
import com.folio.reader.ui.theme.FolioTheme
import com.folio.reader.ui.theme.FolioTokens
import com.folio.reader.ui.theme.LocalFolioBarInset
import com.folio.reader.ui.library.LocalLibraryCategoryReveal
import com.folio.reader.ui.library.libraryBodyStartGutter
import com.folio.reader.ui.theme.LocalFolioTopInset

/**
 * Search rows sit on the field, not on a plate of their own. `ListItem` otherwise
 * paints `ListItemDefaults.containerColor` = the palette `surface`, fully opaque, which
 * on a dark face laid a row of near-black bars over the animated ground — the same
 * "raw Material in a Folio screen" mismatch the menus had. Transparent lets the room
 * through and leaves the list's order to its type and its rules, which is how every
 * other list in the app is built. Precedent: TagManagerScreen's own list.
 */
private val searchRowColors: androidx.compose.material3.ListItemColors
    @Composable get() = ListItemDefaults.colors(containerColor = Color.Transparent)

/**
 * Renders FTS5 snippets: `<<term>>` becomes bold + accent instead of raw markers.
 */
@Composable
internal fun SnippetText(text: String, maxLines: Int, query: String = "") {
    // §12.3: a matched search term is a highlight on the text, so it borrows the
    // annotation/highlight hue rather than the app-wide primary.
    val highlight = FolioTheme.colors.accentAnnotation
    val annotated = remember(text, highlight, query) {
        buildAnnotatedString {
            var i = 0
            if (!text.contains("<<") && query.isNotBlank()) {
                val term = query.trim()
                while (i < text.length) {
                    val match = text.indexOf(term, i, ignoreCase = true)
                    if (match < 0) { append(text.substring(i)); break }
                    append(text.substring(i, match))
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = highlight)) {
                        append(text.substring(match, match + term.length))
                    }
                    i = match + term.length
                }
                return@buildAnnotatedString
            }
            while (i < text.length) {
                val open = text.indexOf("<<", i)
                if (open < 0) { append(text.substring(i)); break }
                append(text.substring(i, open))
                val close = text.indexOf(">>", open + 2)
                if (close < 0) { append(text.substring(open)); break }
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = highlight)) {
                    append(text.substring(open + 2, close))
                }
                i = close + 2
            }
        }
    }
    Text(annotated, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

/**
 * The search result list shared by the full-screen search (opened from the
 * reader) and the library rail search: title matches, inside-book hits,
 * annotation matches and the honest empty state, rendered identically wherever
 * results are shown so the two surfaces differ only in where the field lives.
 *
 * [onOpenTitle] receives title/author matches (they open the book's detail);
 * [onOpenHit] receives content and annotation hits (they open the reader at the
 * hit's spine).
 *
 * The library rail search floats this list under its masthead, so the first
 * rows pad by [LocalFolioTopInset] to clear the glass — without it the section
 * headers and opening hits sat behind the bar. The pushed search screen has no
 * floating bar, and the locals default to zero there.
 */
@Composable
fun BookSearchResultsList(
    query: String,
    scope: SearchScope,
    titleMatches: List<Book>,
    results: List<BookHit>,
    annotationResults: List<AnnotationHit>,
    onOpenTitle: (Book) -> Unit,
    onOpenHit: (BookHit) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    /** The semantic path answered but nothing cleared the relevance floor. */
    noStrongMatch: Boolean = false,
    /**
     * A search is in flight (debouncing, embedding, scanning, or fanning out over books).
     *
     * Suppresses the "No matches for …" line while it runs. Results are empty *before* a search
     * completes just as they are when it genuinely found nothing, and showing the empty sentence
     * during the in-flight window flashed "No matches" under the spinner on every keystroke. The
     * empty state is only honest once the work has finished and the results are still empty.
     */
    searching: Boolean = false,
    semanticUnavailable: Boolean = false,
    failure: String? = null,
    resultQuery: String = query,
    resultScope: SearchScope = scope,
    resultMode: SearchMode = SearchMode.FULL_TEXT,
    expandedKeyState: MutableState<String?>? = null,
) {
    val localExpandedKey = rememberSaveable(resultQuery, resultScope) { mutableStateOf<String?>(null) }
    var expandedKey by (expandedKeyState ?: localExpandedKey)
    val hasResults = titleMatches.isNotEmpty() || results.isNotEmpty() || annotationResults.isNotEmpty()
    val pending = searching || (query.isNotBlank() && (resultQuery != query || resultScope != scope))
    val gutter = FolioTokens.gutter
    val start = libraryBodyStartGutter(gutter)
    val notice = "Meaning search is unavailable. Showing Words results. Check the model and index in Settings."
    val message = bookSearchEmptyMessage(query, scope, pending, hasResults, noStrongMatch, failure, resultMode)
    if (LocalLibraryCategoryReveal.current != null && !hasResults) {
        Column(modifier.fillMaxSize().padding(bottom = LocalFolioBarInset.current)) {
            if (!pending && semanticUnavailable) {
                Text(notice, Modifier.padding(start = start, end = gutter).padding(vertical = 12.dp),
                    style = FolioTheme.typography.bodySmall, color = FolioTheme.colors.onSurfaceVariant)
            }
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                if (message != null) {
                    EmptyState(icon = Icons.Filled.Search, headline = message.first, body = message.second)
                } else {
                    Text("Searching ${scope.label.lowercase()}...", Modifier.padding(horizontal = gutter),
                        style = FolioTheme.typography.bodySmall, color = FolioTheme.colors.onSurfaceVariant)
                }
            }
        }
        return
    }
    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(
            top = LocalFolioTopInset.current,
            bottom = LocalFolioBarInset.current,
        ),
    ) {
        if (pending) {
            item(key = "search:working") {
                Text(
                    if (hasResults) "Showing ${resultScope.label.lowercase()} for \"$resultQuery\". " +
                        "Updating results..."
                    else "Searching ${scope.label.lowercase()}...",
                    Modifier.padding(start = start, end = gutter, top = 12.dp, bottom = 12.dp),
                    style = FolioTheme.typography.bodySmall, color = FolioTheme.colors.onSurfaceVariant,
                )
            }
        }
        if (!pending && semanticUnavailable) {
            item(key = "search:unavailable") {
                Text(notice,
                    Modifier.padding(start = start, end = gutter, top = 12.dp, bottom = 12.dp),
                    style = FolioTheme.typography.bodySmall, color = FolioTheme.colors.onSurfaceVariant)
            }
        }
        // Sections follow the scope chips' own order — Titles, Content, Highlights, Notes,
        // Bookmarks — so the list reads top-to-bottom in the same sequence as the row of
        // chips above it, and the first section under the field is the scope the reader is
        // actually in.
        //
        // The order is *derived* from `SearchScope.entries` rather than hardcoded as
        // Titles → Content → annotations. The hardcoded version had two problems: an
        // annotation scope could never sort before the content section no matter which chip
        // was selected, and adding a scope to the enum would silently leave it out here. A
        // lookup keyed on the enum cannot drift from the chips.
        //
        // Within the annotation section the entries are ordered by the scope the hit came
        // from, for the same reason: a list mixing highlights and notes should group in the
        // chips' order rather than in whatever order the per-book fan-out happened to append.
        SearchScope.entries.forEach { section ->
            when (section) {
                SearchScope.TITLES -> if (titleMatches.isNotEmpty()) {
                    item(key = "head:titles") {
                        Text(
                            "Titles & authors",
                            style = FolioTheme.typography.titleSmall,
                            color = FolioTheme.colors.secondary,
                            modifier = Modifier.padding(start = start, end = gutter).padding(vertical = FolioTokens.space3)
                        )
                    }
                    items(titleMatches, key = { "title:${it.id}" }) { book ->
                        SearchSourceRow(book, onClick = { onOpenTitle(book) })

                    }
                }

                SearchScope.CONTENT -> if (results.isNotEmpty()) {
                    item(key = "head:content") {
                        Text(
                            "Book passages",
                            style = FolioTheme.typography.titleSmall,
                            color = FolioTheme.colors.secondary,
                            modifier = Modifier.padding(start = start, end = gutter).padding(vertical = FolioTokens.space3)
                        )
                    }
                    items(results, key = { "hit:${it.book.id}:${it.chapterId ?: it.spineIndex}:${it.sourceId.orEmpty()}" }) { hit ->
                        val key = "hit:${hit.book.id}:${hit.chapterId ?: hit.spineIndex}:${hit.sourceId.orEmpty()}"
                        SearchPassage(hit.book, hit.chapterTitle, hit.context, expandedKey == key,
                            onExpand = { expandedKey = if (expandedKey == key) null else key },
                            onOpen = { onOpenHit(hit) }, actionLabel = hit.actionLabel, query = resultQuery)

                    }
                }

                else -> {
                    // Highlights / Notes / Bookmarks — the annotation scopes, each its own
                    // section in chip order.
                    val sectionHits = annotationResults.filter { it.scope == section }
                    if (sectionHits.isNotEmpty()) {
                        item(key = "head:${section.name}") {
                            Text(
                                "${section.label} matches",
                                style = FolioTheme.typography.titleSmall,
                                color = FolioTheme.colors.secondary,
                                modifier = Modifier.padding(start = start, end = gutter).padding(vertical = FolioTokens.space3)
                            )
                        }
                        items(
                            sectionHits,
                            key = { "${it.scope}:${it.book.id}:${it.sourceId ?: "${it.spineIndex}:${it.snippet.hashCode()}"}" }
                        ) { hit ->
                            val key = "${hit.scope}:${hit.book.id}:${hit.sourceId ?: "${hit.spineIndex}:${hit.snippet.hashCode()}"}"
                            val target = hit.asBookHit()
                            SearchPassage(hit.book, "${hit.title} - ${hit.spineIndex?.let { "Chapter ${it + 1}" } ?: "Whole-book note"}", hit.snippet, expandedKey == key,
                                onExpand = { expandedKey = if (expandedKey == key) null else key },
                                onOpen = { onOpenHit(target) }, actionLabel = target.actionLabel, query = resultQuery)

                        }
                    }
                }
            }
        }
        if (message != null) {
            item(key = "head:empty") {
                EmptyState(
                    icon = Icons.Filled.Search,
                    headline = message.first,
                    body = message.second,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        item(key = "tail") { Spacer(Modifier.height(24.dp)) }
    }
}

internal fun bookSearchEmptyMessage(
    query: String, scope: SearchScope, searching: Boolean, hasResults: Boolean,
    noStrongMatch: Boolean, failure: String?, mode: SearchMode,
): Pair<String, String>? = when {
    searching || hasResults -> null
    query.isBlank() -> "Search ${scope.label.lowercase()}" to
        "Type to search this scope. Book passages, saved highlights, notes and bookmarks have separate scopes."
    failure != null -> "Search could not finish" to failure
    noStrongMatch -> (if (mode == SearchMode.HYBRID) "No word or close meaning matches" else "No close meaning matches") to
        "Try a different phrase, or choose Words to look for word prefixes."
    else -> "No word matches for \"$query\"" to "Nothing in ${scope.label.lowercase()} matches. Try another word or scope."
}

@Composable
private fun SearchSourceRow(book: Book, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick)
        .padding(start = libraryBodyStartGutter(FolioTokens.gutter), end = FolioTokens.gutter)
        .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        FolioCoverPlate(book.coverPath, book.title, book.displayAuthor, width = 42.dp, small = true, suppressFallbackText = true)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(book.title, style = FolioTheme.typography.titleSmall,
                color = FolioTheme.colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(book.displayAuthor, style = FolioTheme.typography.bodySmall,
                color = FolioTheme.colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun SearchPassage(book: Book, chapter: String, snippet: String, expanded: Boolean,
    onExpand: () -> Unit, onOpen: () -> Unit, actionLabel: String = "Open chapter", query: String = "") {
    val accent = FolioTheme.colors.accentAnnotation
    FolioPaperSheet(Modifier.padding(start = libraryBodyStartGutter(FolioTokens.gutter), end = FolioTokens.gutter)
        .padding(vertical = 6.dp), accent, layered = false) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onExpand),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FolioCoverPlate(book.coverPath, book.title, book.displayAuthor, width = 32.dp, small = true, suppressFallbackText = true)
            Column(Modifier.weight(1f)) {
                Text(book.title, style = FolioTheme.typography.titleSmall, color = FolioTheme.colors.onSurface,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(chapter, style = FolioTheme.typography.labelSmall, color = FolioTheme.colors.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Box(Modifier.fillMaxWidth().clickable(onClick = onExpand)
            .semantics { stateDescription = if (expanded) "Expanded passage" else "Collapsed passage" }) {
            SnippetText(snippet, maxLines = if (expanded) Int.MAX_VALUE else 3, query = query)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onExpand) { Text(if (expanded) "Less preview" else "Preview") }
            TextButton(onClick = onOpen, modifier = Modifier.semantics {
                contentDescription = "$actionLabel in ${book.title}"
            }) { Text(actionLabel) }
        }
    }
}
