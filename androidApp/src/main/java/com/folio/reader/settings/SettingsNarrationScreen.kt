package com.folio.reader.settings

import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.folio.reader.nav.FolioNavModelImpl
import com.folio.reader.narration.NarrationPanel

@Composable
fun SettingsNarrationScreen(navModel: FolioNavModelImpl, onBack: () -> Unit) {
    SettingsCategoryScaffold(title = "Narration", onBack = onBack, scrollBody = {
        NarrationPanel(navModel.graph.narration, position = null, modifier = Modifier.imePadding(), scrollable = false)
    })
}
