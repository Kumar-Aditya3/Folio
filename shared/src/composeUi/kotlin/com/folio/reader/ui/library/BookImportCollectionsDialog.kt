package com.folio.reader.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.folio.reader.importer.IncomingContentResult
import com.folio.reader.importer.IncomingFileResult
import com.folio.reader.importer.isAlreadyInLibrary
import com.folio.reader.importer.isNewImport
import com.folio.reader.ui.components.FolioActionButton
import com.folio.reader.ui.components.FolioDialog
import com.folio.reader.ui.components.FolioRule
import com.folio.reader.ui.components.folioPaper
import com.folio.reader.model.Collection
import com.folio.reader.ui.theme.FolioTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun ContentImportReceiptDialog(
    files: List<IncomingFileResult>,
    restoredProgress: Boolean,
    onOpen: (IncomingContentResult) -> Unit,
    onOrganize: (() -> Unit)?,
    onDone: () -> Unit,
) {
    val groups = remember(files) {
        listOf(
            "Added" to files.filter { it.result.isNewImport },
            "Already in library" to files.filter { it.result.isAlreadyInLibrary },
            "Could not add" to files.filter { !it.result.isNewImport && !it.result.isAlreadyInLibrary },
        ).filter { (_, rows) -> rows.isNotEmpty() }
    }
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false,
            usePlatformDefaultWidth = false),
    ) {
        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
            Column(
                Modifier.widthIn(max = 500.dp).fillMaxWidth().heightIn(max = 620.dp).folioPaper()
                    .semantics { paneTitle = "Import results" }.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Import results", Modifier.semantics { heading() },
                    style = FolioTheme.typography.headlineSmall, color = FolioTheme.colors.onSurface)
                if (restoredProgress) {
                    Text("Reading progress restored from cloud.", style = FolioTheme.typography.bodySmall,
                        color = FolioTheme.colors.onSurfaceVariant)
                }
                LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                    groups.forEach { (label, rows) ->
                        item {
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(label, Modifier.semantics { heading() }.weight(1f),
                                    style = FolioTheme.typography.titleSmall, color = FolioTheme.colors.onSurface)
                                Text(rows.size.toString(), style = FolioTheme.typography.labelMedium,
                                    color = FolioTheme.colors.onSurfaceVariant)
                            }
                        }
                        items(rows) { file ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(file.filename, style = FolioTheme.typography.bodyMedium,
                                        color = FolioTheme.colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    val detail = file.failureReason ?: file.libraryTitle?.takeUnless { it == file.filename }
                                    detail?.let {
                                        Text(it, style = FolioTheme.typography.bodySmall,
                                            color = FolioTheme.colors.onSurfaceVariant)
                                    }
                                }
                                if (file.libraryTitle != null) {
                                    TextButton({ onOpen(file.result) }, Modifier.heightIn(min = 48.dp)
                                        .semantics { contentDescription = "Open ${file.filename}" }) { Text("Open") }
                                }
                            }
                        }
                    }
                }
                FolioRule()
                if (onOrganize != null) {
                    TextButton(onOrganize, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Add books to collections") }
                }
                FolioActionButton(onDone, Modifier.fillMaxWidth()) { Text("Done") }
            }
        }
    }
}

/** Optional shelf picker for books the current import actually added. */
@Composable
fun BookImportCollectionsDialog(
    bookCount: Int,
    collections: List<Collection>,
    onCreate: suspend (String) -> String?,
    onSave: suspend (Set<String>) -> Unit,
    onDismiss: () -> Unit,
    addOnly: Boolean = false,
) {
    LibraryAssignmentDialog(
        title = if (addOnly) "Add to collections" else "Choose book collections",
        choices = collections.map { it.id to it.name },
        initialSelected = collections.firstOrNull { !addOnly && it.id == Collection.MAIN_ID }
            ?.let { setOf(it.id) } ?: emptySet(),
        kind = "collection",
        description = when {
            addOnly && bookCount == 1 -> "Add the new book to collections without removing any existing memberships."
            addOnly -> "Add $bookCount new books to collections without removing any existing memberships."
            bookCount == 1 -> "One book was added to Books. Choose its collections."
            else -> "$bookCount books were added to Books. Choose their collections."
        },
        onCreate = onCreate,
        onConfirm = onSave,
        onDismiss = onDismiss,
        addOnly = addOnly,
    )
}

/** A picker session owns its draft and closes only after the assignment succeeds. */
@Composable
internal fun LibraryAssignmentDialog(
    title: String,
    choices: List<Pair<String, String>>,
    initialSelected: Set<String>?,
    kind: String,
    onCreate: suspend (String) -> String?,
    onConfirm: suspend (Set<String>) -> Unit,
    onDismiss: () -> Unit,
    description: String? = null,
    addOnly: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf(initialSelected ?: emptySet()) }
    var initialized by remember { mutableStateOf(initialSelected != null) }
    var newName by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val busy = saving || creating

    // A delayed initial read may fill the draft once, but live shelf updates must not reset it.
    LaunchedEffect(initialSelected) {
        if (!initialized && initialSelected != null) {
            selected = initialSelected
            initialized = true
        }
    }

    FolioDialog(
        expanded = true,
        onDismissRequest = { if (!saving && !creating) onDismiss() },
        title = title,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            description?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = FolioTheme.colors.onSurfaceVariant,
                )
            }
            if (!initialized || choices.isEmpty()) {
                Text(
                    if (!initialized) "Loading current shelves..." else "No shelves yet. Create one below.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = FolioTheme.colors.onSurfaceVariant,
                )
            }
            LazyColumn(
                modifier = Modifier.heightIn(max = 300.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(choices, key = { it.first }) { (id, name) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = initialized && !busy) {
                                selected = if (id in selected) selected - id else selected + id
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = id in selected,
                            onCheckedChange = { checked ->
                                selected = if (checked) selected + id else selected - id
                            },
                            enabled = initialized && !busy,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = FolioTheme.colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("New $kind") },
                    singleLine = true,
                    enabled = initialized && !busy,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = {
                        if (!saving && !creating && newName.trim().isNotEmpty()) {
                            val name = newName.trim()
                            creating = true
                            error = null
                            scope.launch {
                                try {
                                    val id = requireNotNull(onCreate(name)) { "Could not create $kind." }
                                    selected = selected + id
                                    newName = ""
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    error = e.message ?: "Could not create $kind."
                                } finally {
                                    creating = false
                                }
                            }
                        }
                    },
                    enabled = initialized && !busy && newName.trim().isNotEmpty(),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Create $kind")
                }
            }
            if (initialized && selected.isEmpty() && !addOnly) {
                Text(
                    "With none selected, the default shelf is used.",
                    style = MaterialTheme.typography.bodySmall,
                    color = FolioTheme.colors.onSurfaceVariant,
                )
            }
            error?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") }
            Spacer(Modifier.width(8.dp))
            TextButton(
                enabled = initialized && !busy && (!addOnly || selected.isNotEmpty()),
                onClick = {
                    if (initialized && !saving && !creating && (!addOnly || selected.isNotEmpty())) {
                        saving = true
                        error = null
                        scope.launch {
                            try {
                                onConfirm(selected)
                                onDismiss()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                error = e.message ?: "Could not save shelves. Try again."
                            } finally {
                                saving = false
                            }
                        }
                    }
                },
            ) {
                Text(if (saving) "Saving..." else if (addOnly) "Add" else "Confirm")
            }
        }
    }
}
