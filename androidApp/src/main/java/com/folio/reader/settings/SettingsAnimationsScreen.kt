package com.folio.reader.settings

import androidx.compose.runtime.Composable
import com.folio.reader.nav.FolioNavModelImpl
import com.folio.reader.ui.settings.AnimationsSettingsPanel

@Composable
fun SettingsAnimationsScreen(navModel: FolioNavModelImpl, onBack: () -> Unit) {
    SettingsCategoryScaffold(title = "Background & animation", onBack = onBack, scrollBody = {
        AnimationsSettingsPanel(
            settings = navModel.globalSettings,
            onSettingsChange = navModel::updateSettings,
            showMotionPolicy = false,
        )
    })
}
