package com.folio.reader.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.folio.reader.ui.components.FolioActionButton
import com.folio.reader.ui.components.FolioBackHandler
import com.folio.reader.ui.components.FolioEyebrow
import com.folio.reader.ui.components.FolioLogoMark
import com.folio.reader.ui.components.FolioRule
import com.folio.reader.ui.components.folioPaper
import com.folio.reader.ui.settings.SettingsLivePreview
import com.folio.reader.ui.theme.AppPalette
import com.folio.reader.ui.theme.FolioFieldOccluder
import com.folio.reader.ui.theme.FolioShapes
import com.folio.reader.ui.theme.FolioTheme
import com.folio.reader.ui.theme.ThemePack

@Composable
internal fun FirstRunSetup(
    settings: ReaderSettings,
    state: FirstRunState,
    onSettingsChange: (ReaderSettings) -> Unit,
    onAddContent: () -> Unit,
    onBrowseManga: () -> Unit,
    importing: Boolean = false,
) {
    FolioFieldOccluder()
    val preview = state.step == FirstRunStep.Appearance
    FolioBackHandler(preview) { state.showPreview(false) }
    Box(
        Modifier.fillMaxSize().background(FolioTheme.colors.background).systemBarsPadding().padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        key(state.step) {
            Column(
                Modifier.widthIn(max = 520.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(vertical = 16.dp).folioPaper(layered = true).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FolioLogoMark(Modifier.size(28.dp))
                    FolioEyebrow(if (preview) "Appearance" else "Your reading room")
                }
                Text(
                    if (preview) "Preview a page" else "Welcome to Folio",
                    Modifier.semantics { heading() },
                    style = FolioTheme.typography.headlineMedium,
                    color = FolioTheme.colors.onSurface,
                )
                if (preview) {
                    FirstRunAppearance(settings, onSettingsChange)
                    FolioActionButton({ state.showPreview(false) }, Modifier.fillMaxWidth()) { Text("Back to welcome") }
                } else {
                    SetupDescription("Bring a book or document from your device, or find comics to read.")
                    FolioRule()
                    FolioActionButton(onAddContent, Modifier.fillMaxWidth(), enabled = !importing) {
                        Text("Add a book or document")
                    }
                    TextButton(onBrowseManga, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !importing) {
                        Text("Browse comics")
                    }
                    FolioRule()
                    TextButton({ state.showPreview(true) }, Modifier.fillMaxWidth(), enabled = !importing) {
                        Text("Preview a page")
                    }
                    TextButton(state::finish, Modifier.fillMaxWidth(), enabled = !importing) {
                        Text("Not now")
                    }
                }
            }
        }
    }
}

@Composable
private fun FirstRunAppearance(settings: ReaderSettings, onSettingsChange: (ReaderSettings) -> Unit) {
    val palette = AppPalette.byId(settings.appThemeId)
    val dark = settings.customAppTheme?.isDark ?: palette.isDark
    val family = ThemePack.forPalette(palette) ?: ThemePack.ALL.first()
    fun apply(pack: ThemePack, useDark: Boolean) = onSettingsChange(settings.copy(
        appThemeId = pack.appPaletteId(useDark),
        themeId = pack.readerThemeId(useDark),
        customTheme = null,
        customAppTheme = null,
    ))

    SettingsLivePreview(settings, compact = true)
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(false to "Light", true to "Dark").forEach { (value, label) ->
            SetupChoice(label, value == dark, { apply(family, value) }, Modifier.weight(1f))
        }
    }
    Text("Theme family", style = FolioTheme.typography.titleSmall, color = FolioTheme.colors.onSurface)
    Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        (listOf(ThemePack.PAPER_INK, family) + ThemePack.ALL).distinct().take(4).forEach { pack ->
            SetupChoice(pack.name(dark), pack == family, { apply(pack, dark) }, detail = pack.material)
        }
    }
    SetupDescription("You can change the app and reading page separately later in Settings.")
}

@Composable
private fun SetupDescription(text: String) {
    Text(text, style = FolioTheme.typography.bodyMedium, color = FolioTheme.colors.onSurfaceVariant)
}

@Composable
private fun SetupChoice(title: String, selected: Boolean, onClick: () -> Unit,
    modifier: Modifier = Modifier, detail: String? = null) {
    Row(modifier.fillMaxWidth().background(FolioTheme.colors.primary.copy(alpha = if (selected) .08f else .025f), FolioShapes.inset)
        .selectable(selected, role = Role.RadioButton, onClick = onClick)
        .heightIn(min = 48.dp).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, null)
        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = FolioTheme.typography.titleSmall, color = FolioTheme.colors.onSurface)
            detail?.let { SetupDescription(it) }
        }
    }
}
