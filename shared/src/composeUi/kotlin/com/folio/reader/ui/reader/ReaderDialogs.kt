@file:OptIn(ExperimentalSharedTransitionApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.folio.reader.ui.reader

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.folio.reader.ui.components.FolioDialog
import com.folio.reader.ui.components.sharedTextOrNoop
import com.folio.reader.ui.theme.readerPanelVeilAlpha
import com.folio.reader.ui.theme.FolioTheme

/**
 * Glass composer for a highlight's note. A dismissed (not cancelled) dialog
 * keeps its unsaved draft — the caller owns that state via [onDismiss] vs
 * [onCancel].
 *
 * @param morphKey §17 shared-element key published by the annotations row this
 *        composer was opened from, so the passage appears to lift out of that
 *        row. Null when there is no row to pair with. The modifier is inert
 *        wherever no shared transition scope is present (desktop, reduce-motion),
 *        so passing it is always safe.
 */
@Composable
internal fun NoteComposerDialog(
    passage: String,
    noteContent: String,
    onNoteChange: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    onCancel: () -> Unit,
    morphKey: Any? = null,
    anchor: Rect? = null,
    autoFocus: Boolean = false,
    saving: Boolean = false,
    saveFailed: Boolean = false,
) {
    // The shared host owns focus, one-level dismissal and keyboard clearance.
    FolioDialog(
        expanded = true,
        onDismissRequest = { if (!saving) onDismiss() },
        title = "Note",
        // This editor belongs to the reader and follows its controls preference.
        fillAlpha = readerWorkspaceFill(FolioTheme.readerPanelVeilAlpha),
        readerMaterial = true,
        anchor = anchor,
    ) {
        ReaderNoteEditor(passage, noteContent, onNoteChange, onSave, onCancel, morphKey = morphKey,
            autoFocus = autoFocus, onRetain = onDismiss, saving = saving, saveFailed = saveFailed)
    }
}

@Composable
internal fun ReaderNoteEditor(passage: String, noteContent: String, onNoteChange: (String) -> Unit,
    onSave: () -> Unit, onCancel: () -> Unit, morphKey: Any? = null, embedded: Boolean = false,
    autoFocus: Boolean = false, onRetain: (() -> Unit)? = null, saving: Boolean = false, saveFailed: Boolean = false) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(autoFocus) { if (autoFocus) focus.requestFocus() }
    Column(if (embedded) Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)
        .padding(bottom = readerImeBottomPadding()) else Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (passage.isNotBlank()) {
                ReaderLocationLabel("SOURCE PASSAGE")
                Text(
                    text = "“${passage.take(200)}”",
                    style = FolioTheme.typography.quote.copy(fontSize = 14.sp, lineHeight = 20.sp),
                    color = FolioTheme.colors.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (morphKey != null) {
                        Modifier.sharedTextOrNoop(morphKey)
                    } else Modifier,
                )
            }
            OutlinedTextField(
                value = noteContent,
                onValueChange = onNoteChange,
                label = { Text("Your note") },
                enabled = !saving,
                minLines = 3,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth().focusRequester(focus)
            )
        }
        if (saveFailed) Text("Couldn't save your note. Your draft is still here.",
            modifier = Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
            style = FolioTheme.typography.bodySmall, color = FolioTheme.colors.error)
        if (onRetain != null) Text("Closing keeps this draft while you stay in the reader.",
            style = FolioTheme.typography.bodySmall, color = FolioTheme.colors.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp))
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = onCancel, enabled = !saving) { Text("Discard draft") }
            if (onRetain != null) TextButton(onClick = onRetain, enabled = !saving) { Text("Keep draft") }
            TextButton(
                onClick = onSave,
                enabled = noteContent.isNotBlank() && !saving
            ) { Text(if (saving) "Saving..." else if (saveFailed) "Retry" else "Save") }
        }
    }
}
