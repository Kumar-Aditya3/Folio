package com.folio.reader.settings

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.folio.reader.nav.FolioDestination
import com.folio.reader.nav.FolioNavModelImpl
import com.folio.reader.ui.settings.TransparencySettingsPanel

/**
 * Appearance destination for app chrome, reader controls and home-screen widgets.
 */
@Composable
fun SettingsTransparencyScreen(navModel: FolioNavModelImpl, onBack: () -> Unit) {
    SettingsCategoryScaffold(title = "Materials & motion", onBack = onBack, scrollBody = {
        TransparencySettingsPanel(
            settings = navModel.globalSettings,
            onSettingsChange = { navModel.updateSettings(it) },
            showWidgetControls = true,
        )
        TextButton(onClick = {
            navModel.navController?.navigate(FolioDestination.settings(FolioSettingsCategory.ANIMATIONS)) { launchSingleTop = true }
        }) { Text("Background & animation") }
    })
}
