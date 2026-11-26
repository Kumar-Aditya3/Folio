package com.folio.reader.ui.library

import com.folio.reader.database.DocumentCategoryRepository
import com.folio.reader.database.DocumentRepository
import com.folio.reader.database.SettingsRepository
import com.folio.reader.model.Document
import com.folio.reader.model.DocumentCategory
import com.folio.reader.model.DocumentFormat
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class DocumentViewMode { GRID, LIST }

enum class DocumentSortBy(val label: String) {
    TITLE("Title"),
    LAST_OPENED("Last opened"),
    IMPORT_DATE("Import date"),
    SIZE("Size"),
    FORMAT("Format"),
    PROGRESS("Progress")
}

data class DocumentLibraryItem(
    val document: Document,
    val isLocalFileMissing: Boolean
)

data class DocumentLibraryState(
    val items: List<DocumentLibraryItem> = emptyList(),
    val query: String = "",
    val viewMode: DocumentViewMode = DocumentViewMode.GRID,
    val sortBy: DocumentSortBy = DocumentSortBy.LAST_OPENED,
    val sortAscending: Boolean = false,
    val formatFilter: DocumentFormat? = null,
    val isLoading: Boolean = true,
    val isImporting: Boolean = false,
    val errorMessage: String? = null
)

private data class DocumentDisplaySettings(
    val viewMode: DocumentViewMode,
    val sortBy: DocumentSortBy,
    val sortAscending: Boolean,
    val formatFilter: DocumentFormat?
)

private const val KEY_LIBRARY_CATEGORY = "document.library.category"
private const val KEY_LIBRARY_VIEW_MODE = "document.library.viewMode"
private const val KEY_LIBRARY_SORT = "document.library.sortBy"
private const val KEY_LIBRARY_SORT_ASCENDING = "document.library.sortAscending"
private const val KEY_LIBRARY_FORMAT_FILTER = "document.library.formatFilter"

/** Stored when the reader clears the format filter, so a cleared filter stays cleared. */
private const val NO_FORMAT_FILTER = "NONE"

class DocumentLibraryViewModel(
    private val repository: DocumentRepository,
    private val categoryRepository: DocumentCategoryRepository,
    private val settingsRepository: SettingsRepository,
    /**
     * `Dispatchers.Default`, matching [LibraryViewModel]'s scope and `mangaVmScope()`. Not Main:
     * the `state` combine stats every document's file and re-sorts the whole table, so on the UI
     * thread those microseconds land in the frame budget — and `LibraryScreen` collects this model
     * whatever shelf is showing, so a large documents shelf slowed the Books and Manga grids too.
     */
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val fileExists: (String) -> Boolean = { File(it).isFile }
) : AutoCloseable {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)

    val query = MutableStateFlow("")
    val viewMode = MutableStateFlow(DocumentViewMode.GRID)
    val sortBy = MutableStateFlow(DocumentSortBy.LAST_OPENED)
    val sortAscending = MutableStateFlow(false)
    val formatFilter = MutableStateFlow<DocumentFormat?>(null)
    val isImporting = MutableStateFlow(false)
    val selectedIds = MutableStateFlow<Set<String>>(emptySet())
    val isSelectionMode = MutableStateFlow(false)
    val selectedCategoryId = MutableStateFlow<String?>(null)
    val bulkPickerInitial = MutableStateFlow<Set<String>?>(null)
    val categories: StateFlow<List<DocumentCategory>> = categoryRepository.observeCategories()
        .stateIn(scope, SharingStarted.Eagerly, emptyList())
    private val reload = MutableStateFlow(0)

    /**
     * One serialized lane for every settings write this model makes (view mode, sort,
     * filter, and the selected category). A single consumer drains it in submission order
     * and awaits each write before the next, so the choice the reader lands on last is the
     * one stored last. The previous fire-and-forget `launch`-per-change raced on the scope's
     * dispatcher, letting an earlier value (e.g. LIST) commit after a later one (GRID) — the
     * "I put it on grid and it doesn't stay" report. `UNLIMITED` keeps [persistChoice]
     * non-suspending and lossless from the UI thread.
     */
    private val settingsWrites =
        kotlinx.coroutines.channels.Channel<Pair<String, String>>(kotlinx.coroutines.channels.Channel.UNLIMITED)

    private val categoryMembership: StateFlow<Set<String>?> = selectedCategoryId
        .flatMapLatest { id ->
            if (id == null) flowOf<Set<String>?>(null)
            else categoryRepository.observeDocumentIdsInCategory(id).map { it as Set<String>? }
        }
        .stateIn(scope, SharingStarted.Eagerly, null)

    // Debounce + de-dup the query so typing does not fire a SQL LIKE per keystroke; a blank query
    // (clearing search) still resolves immediately so the full library isn't delayed.
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    private val documents: Flow<Result<List<Document>>> =
        combine(query.debounce { if (it.isBlank()) 0L else 180L }.distinctUntilChanged(), reload) { value, _ -> value }
        .flatMapLatest { value ->
            val source = if (value.isBlank()) repository.observeDocuments()
                else repository.searchDocuments(value.trim())
            // Keep the reload/query lane alive after one failed subscription.
            source.map { Result.success(it) }.catch { emit(Result.failure(it)) }
        }

    private val filteredDocuments = combine(documents, categoryMembership) { result, membership ->
        result.map { source ->
            if (membership == null) source else source.filter { it.id in membership }
        }
    }

    private val displaySettings = combine(
        viewMode,
        sortBy,
        sortAscending,
        formatFilter
    ) { viewMode, sortBy, ascending, formatFilter ->
        DocumentDisplaySettings(viewMode, sortBy, ascending, formatFilter)
    }

    val state: StateFlow<DocumentLibraryState> = combine(
        filteredDocuments,
        query,
        displaySettings,
        isImporting
    ) { result, query, settings, importing ->
        result.fold(
            onSuccess = { source ->
                val matching = filterDocuments(source, query, settings.formatFilter)
                DocumentLibraryState(
                    items = sortDocuments(matching, settings.sortBy, settings.sortAscending).map { document ->
                        DocumentLibraryItem(
                            document = document,
                            isLocalFileMissing = document.localPath.isNullOrBlank() ||
                                !fileExists(document.localPath)
                        )
                    },
                    query = query,
                    viewMode = settings.viewMode,
                    sortBy = settings.sortBy,
                    sortAscending = settings.sortAscending,
                    formatFilter = settings.formatFilter,
                    isLoading = false,
                    isImporting = importing
                )
            },
            onFailure = { error ->
                DocumentLibraryState(
                    query = query,
                    viewMode = settings.viewMode,
                    sortBy = settings.sortBy,
                    sortAscending = settings.sortAscending,
                    formatFilter = settings.formatFilter,
                    isLoading = false,
                    isImporting = importing,
                    errorMessage = error.message ?: "Could not load documents"
                )
            }
        )
    }.stateIn(scope, SharingStarted.Eagerly, DocumentLibraryState())

    init {
        scope.launch {
            for ((key, value) in settingsWrites) {
                runCatching { settingsRepository.setRaw(key, value) }
                    .onFailure { println("⚠️ Document library settings write failed ($key): $it") }
            }
        }
        scope.launch {
            runCatching { categoryRepository.ensureSeeded() }
                .onFailure { println("⚠️ Document category seed failed: $it") }
        }
        scope.launch {
            categories.collect { list ->
                val current = selectedCategoryId.value
                if (list.none { it.id == current }) {
                    val remembered = if (current == null) settingsRepository.getRaw(KEY_LIBRARY_CATEGORY) else null
                    val target = list.firstOrNull { it.id == remembered }
                        ?: list.firstOrNull { it.id == DocumentCategory.MAIN_ID }
                        ?: list.firstOrNull()
                    target?.let { selectCategory(it.id) }
                }
            }
        }
        scope.launch {
            restoreChoice(KEY_LIBRARY_VIEW_MODE, viewMode) { name ->
                DocumentViewMode.entries.firstOrNull { it.name == name }
            }
            restoreChoice(KEY_LIBRARY_SORT, sortBy) { name ->
                DocumentSortBy.entries.firstOrNull { it.name == name }
            }
            restoreChoice(KEY_LIBRARY_SORT_ASCENDING, sortAscending) { it.toBooleanStrictOrNull() }
            restoreChoice(KEY_LIBRARY_FORMAT_FILTER, formatFilter) { name ->
                if (name == NO_FORMAT_FILTER) null
                else DocumentFormat.entries.firstOrNull { it.name == name }
            }
        }
    }

    fun selectCategory(categoryId: String) {
        selectedCategoryId.value = categoryId
        persistChoice(KEY_LIBRARY_CATEGORY, categoryId)
    }

    suspend fun createCategory(name: String): String? =
        categoryRepository.create(name).id

    fun renameCategory(id: String, name: String) {
        scope.launch { categoryRepository.rename(id, name) }
    }

    private val categoryOrderWrites = kotlinx.coroutines.channels.Channel<List<String>>(
        kotlinx.coroutines.channels.Channel.CONFLATED,
    ).also { writes -> scope.launch { for (ids in writes) categoryRepository.reorder(ids) } }

    fun reorderCategories(ids: List<String>) { categoryOrderWrites.trySend(ids.toList()) }

    fun deleteCategory(id: String) {
        scope.launch {
            if (categoryRepository.delete(id) && selectedCategoryId.value == id) {
                categoryRepository.defaultCategory()?.let { selectCategory(it.id) }
            }
        }
    }

    suspend fun categoriesFor(documentId: String): Set<String> =
        categoryRepository.categoriesFor(documentId)

    suspend fun setCategoriesFor(documentId: String, categoryIds: Set<String>) {
        val target = categoryIds.ifEmpty {
            setOf(requireNotNull(categoryRepository.defaultCategory()) { "No default category is available." }.id)
        }
        categoryRepository.assign(documentId, target)
    }

    private var bulkPickerDocumentIds: Set<String>? = null

    fun requestBulkCategories() {
        val ids = selectedIds.value
        if (ids.isEmpty()) return
        bulkPickerDocumentIds = ids
        scope.launch {
            val assignments = ids.map { categoryRepository.categoriesFor(it) }
            if (bulkPickerDocumentIds == ids) bulkPickerInitial.value = sharedCategoryIds(assignments)
        }
    }

    fun closeBulkPicker() {
        bulkPickerInitial.value = null
        bulkPickerDocumentIds = null
        // The picked documents have been re-categorised and may no longer be on the
        // current category; drop the selection so stale off-screen selections don't linger.
        clearSelection()
    }

    suspend fun applyBulkCategories(categoryIds: Set<String>) {
        val ids = checkNotNull(bulkPickerDocumentIds) { "No documents are selected." }
        val target = categoryIds.ifEmpty {
            setOf(requireNotNull(categoryRepository.defaultCategory()) { "No default category is available." }.id)
        }
        ids.forEach { categoryRepository.assign(it, target) }
    }

    fun toggleSelection(documentId: String) {
        val next = if (documentId in selectedIds.value) {
            selectedIds.value - documentId
        } else {
            selectedIds.value + documentId
        }
        selectedIds.value = next
        isSelectionMode.value = next.isNotEmpty()
    }

    fun clearSelection() {
        selectedIds.value = emptySet()
        isSelectionMode.value = false
    }

    fun setQuery(value: String) {
        query.value = value
    }

    fun setViewMode(value: DocumentViewMode) {
        viewMode.value = value
        persistChoice(KEY_LIBRARY_VIEW_MODE, value.name)
    }

    fun setSort(value: DocumentSortBy) {
        sortBy.value = value
        persistChoice(KEY_LIBRARY_SORT, value.name)
    }

    fun setSortAscending(value: Boolean) {
        sortAscending.value = value
        persistChoice(KEY_LIBRARY_SORT_ASCENDING, value.toString())
    }

    fun toggleSortDirection() {
        setSortAscending(!sortAscending.value)
    }

    fun setFormatFilter(value: DocumentFormat?) {
        formatFilter.value = value
        // Cleared has to be written, not skipped: otherwise the next launch restores the filter
        // this reader deliberately removed.
        persistChoice(KEY_LIBRARY_FORMAT_FILTER, value?.name ?: NO_FORMAT_FILTER)
    }

    fun setImporting(value: Boolean) {
        isImporting.value = value
    }

    fun retry() {
        reload.value += 1
    }

    suspend fun rename(document: Document, title: String) {
        val trimmed = title.trim()
        if (trimmed.isNotEmpty() && trimmed != document.title) {
            repository.upsertDocument(document.copy(title = trimmed))
        }
    }

    private fun persistChoice(key: String, value: String) {
        // Enqueue rather than launch: the single consumer in `init` writes these in order,
        // so the last choice made is the last one stored (see [settingsWrites]).
        settingsWrites.trySend(key to value)
    }

    /**
     * Restores one persisted choice without clobbering a tap that lands first: the flow is compared
     * against the value it held *before* the read, so a change the reader made while these were in
     * flight wins over the last launch's value. A string that does not parse leaves the field alone.
     */
    private suspend fun <T> restoreChoice(
        key: String,
        into: MutableStateFlow<T>,
        parse: (String) -> T?,
    ) {
        val before = into.value
        val raw = runCatching { settingsRepository.getRaw(key) }.getOrNull() ?: return
        parse(raw)?.let { into.compareAndSet(before, it) }
    }

    override fun close() {
        scope.cancel()
    }
}

internal fun sharedCategoryIds(assignments: List<Set<String>>): Set<String> =
    assignments.reduceOrNull { shared, categoryIds -> shared.intersect(categoryIds) } ?: emptySet()

internal fun filterDocuments(
    documents: List<Document>,
    query: String,
    formatFilter: DocumentFormat? = null
): List<Document> {
    val term = query.trim()
    return documents.filter { document ->
        (formatFilter == null || document.format == formatFilter) &&
            (term.isEmpty() ||
                document.title.contains(term, ignoreCase = true) ||
                document.originalFilename.contains(term, ignoreCase = true) ||
                document.author?.contains(term, ignoreCase = true) == true ||
                document.description?.contains(term, ignoreCase = true) == true ||
                document.format.name.contains(term, ignoreCase = true) ||
                document.mimeType.contains(term, ignoreCase = true))
    }
}

internal fun sortDocuments(
    documents: List<Document>,
    sortBy: DocumentSortBy,
    ascending: Boolean
): List<Document> {
    val comparator = when (sortBy) {
        DocumentSortBy.TITLE -> compareBy<Document> { it.title.lowercase() }
        DocumentSortBy.LAST_OPENED -> compareBy { it.lastOpenedAt?.toEpochMilliseconds() ?: Long.MIN_VALUE }
        DocumentSortBy.IMPORT_DATE -> compareBy { it.importedAt.toEpochMilliseconds() }
        DocumentSortBy.SIZE -> compareBy { it.byteSize }
        DocumentSortBy.FORMAT -> compareBy<Document> { it.format.name }.thenBy { it.title.lowercase() }
        DocumentSortBy.PROGRESS -> compareBy { it.normalizedProgress }
    }
    return documents.sortedWith(if (ascending) comparator else comparator.reversed())
}
