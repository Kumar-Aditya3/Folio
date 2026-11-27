package com.folio.reader.nav

import androidx.compose.runtime.Composable

/**
 * Provides the screen content composables for each navigation destination.
 * Implemented by the activity's nav model which wires real screens with their
 * view models and repositories (§3.2 FOLIO_IMPLEMENTATION_SPEC).
 */
interface FolioNavModel {
    val graph: com.folio.reader.AppGraph

    @Composable
    fun homeContent()

    @Composable
    fun libraryContent(
        onOpenReader: (String) -> Unit,
        onOpenReaderAt: (com.folio.reader.ui.search.BookHit) -> Unit,
        onOpenDocument: (String) -> Unit,
        onOpenBookDetail: (String) -> Unit,
        onOpenSearch: () -> Unit,
        onOpenSettings: () -> Unit,
        onOpenTags: () -> Unit,
        onOpenQuotes: () -> Unit,
        onOpenRevisit: () -> Unit,
        onOpenMangaBrowse: () -> Unit,
        onOpenMangaExtensions: () -> Unit,
        onOpenMangaHistory: () -> Unit,
        onOpenMangaDetail: (String) -> Unit,
        onOpenMangaDownloads: () -> Unit,
        onOpenMangaSource: (Long, String) -> Unit
    )

    @Composable
    fun statsContent(onOpenBookDetail: (String) -> Unit)

    @Composable
    fun moreContent(
        onOpenSettings: (String) -> Unit,
        onOpenTags: () -> Unit,
        onOpenQuotes: () -> Unit,
        onOpenRevisit: () -> Unit,
        onOpenExtensions: () -> Unit,
        onOpenDownloads: () -> Unit,
        onOpenHistory: () -> Unit
    )

    @Composable
    fun readerContent(
        bookId: String,
        targetSpineIndex: Int?,
        // No default value here on purpose: a default parameter on a @Composable *interface*
        // method makes the compiler synthesize a `readerContent$default` bridge whose ABI does
        // not line up with the override in FolioNavModelImpl, which throws AbstractMethodError at
        // runtime the moment the reader route composes (it still compiles cleanly). Every caller
        // passes this explicitly, so requiring it costs nothing.
        targetFraction: Float?,
        /** Highlight to scroll to once the book loads (Stats "kept passages" tap). Null = none.
         *  No default for the same @Composable-interface ABI reason as [targetFraction] above. */
        targetHighlightId: String?,
        targetLocator: String?,
        onBack: () -> Unit,
        onOpenSearch: () -> Unit,
        onOpenSettings: () -> Unit,
        /** Echoes deep-link: open another book's reader at a resonant passage. (bookId, spine, fraction) */
        onOpenEcho: (String, Int?, Float?) -> Unit
    )

    @Composable
    fun documentReaderContent(
        documentId: String,
        onBack: () -> Unit,
        /** Opens the dedicated document settings destination from the in-reader panel. */
        onOpenSettings: () -> Unit
    )

    @Composable
    fun bookDetailContent(
        bookId: String,
        onBack: () -> Unit,
        onStartReading: () -> Unit,
        onOpenTags: () -> Unit,
        onOpenPassage: (com.folio.reader.model.ReaderPassageTarget) -> Unit,
    )

    @Composable
    fun searchContent(
        onBack: () -> Unit,
        onOpenReader: (com.folio.reader.ui.search.BookHit) -> Unit,
        /** When set, the visit opens on this book's content instead of the whole library. */
        contentBookId: String? = null,
    )

    @Composable
    fun settingsContent(category: String, onBack: () -> Unit)

    @Composable
    fun tagsContent(onBack: () -> Unit, onOpenBookDetail: (String) -> Unit, onOpenReader: (com.folio.reader.model.ReaderPassageTarget) -> Unit)

    @Composable
    fun quotesContent(onBack: () -> Unit, onOpenReader: (com.folio.reader.model.ReaderPassageTarget) -> Unit, onOpenMangaDetail: (String) -> Unit)

    @Composable
    fun revisitContent(onBack: () -> Unit, onOpenReader: (com.folio.reader.model.ReaderPassageTarget) -> Unit, onOpenMangaDetail: (String) -> Unit)

    @Composable
    fun mangaDetailContent(mangaId: String, onBack: () -> Unit, onRead: (String) -> Unit)

    @Composable
    fun mangaReaderContent(
        mangaId: String,
        chapterId: String,
        onBack: () -> Unit,
        onNextChapter: (String) -> Unit,
        initialPage: Int? = null,
    )

    @Composable
    fun mangaSourceBrowseContent(sourceId: Long, query: String, onBack: () -> Unit, onOpenManga: (String) -> Unit)

    @Composable
    fun mangaBrowseContent(onBack: () -> Unit, onOpenSource: (Long, String) -> Unit, onOpenExtensions: () -> Unit, onOpenManga: (String) -> Unit)

    @Composable
    fun extensionsContent(onBack: () -> Unit)

    @Composable
    fun mangaDownloadsContent(onBack: () -> Unit)

    @Composable
    fun mangaHistoryContent(onBack: () -> Unit, onOpenManga: (String) -> Unit)
}

/**
 * Activity-level callbacks the nav layer cannot own (document pickers, dialogs,
 * sharing). Defaults are no-ops so routes stay shippable before wiring is done.
 */
interface FolioNavCallbacks {
    fun onImportContent() {}
    fun onImportEpubs() = onImportContent()
    fun onImportMangaArchives() {}
    fun onImportMangaFolder() {}
    fun onImportMangaChoice() {}
    fun onImportMangaBackup() {}
    fun onExportMangaBackup() {}
    fun onImportFont() {}
    fun onExportBackup() {}
    fun onImportBackup() {}
    fun onExportAnnotations(format: String) {}
    fun onPickMangaDownloadsLocation() {}
    fun onShareBooks(bookIds: Set<String>) {}
    fun onShareDocuments(documentIds: Set<String>) {}
    fun onShareEpub(bookId: String) {}
}
