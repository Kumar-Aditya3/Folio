package com.folio.reader.settings

import androidx.compose.runtime.Composable
import com.folio.reader.nav.FolioNavModelImpl
import com.folio.reader.ui.settings.GeneralSettingsPanel
import com.folio.reader.ui.theme.ThemePack

internal val androidAppearanceDefaults = ReaderSettings(
    appThemeId = ThemePack.PAPER_INK.lightAppPaletteId,
    themeId = ThemePack.PAPER_INK.lightReaderThemeId,
    minimalLiquidGlass = true,
    homeCoverTint = false,
    ambientColor = false,
    vibrancy = FOLIO_VIBRANCY_NEUTRAL,
    metallicSheen = .45f,
    readerChromeOpacity = 1f,
)

/**
 * Appearance destination: theme packs, typeface pairing, publisher fonts and
 * custom font import. The manga download location lives on the Backup & data
 * screen instead.
 */
@Composable
fun SettingsThemesScreen(navModel: FolioNavModelImpl, onBack: () -> Unit) {
    SettingsCategoryScaffold(title = "Themes", onBack = onBack, scrollBody = {
        GeneralSettingsPanel(
            settings = navModel.globalSettings,
            onSettingsChange = { navModel.updateSettings(it) },
            onImportFont = { navModel.callbacks.onImportFont() },
            featuredTheme = ThemePack.PAPER_INK,
        )
    })
}
