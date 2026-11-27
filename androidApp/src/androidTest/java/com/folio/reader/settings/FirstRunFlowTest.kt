package com.folio.reader.settings

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.folio.reader.ui.theme.AppPalette
import com.folio.reader.ui.theme.FolioTheme
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.UUID

class FirstRunFlowTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferenceName = "first_run_test_${UUID.randomUUID()}"

    @After fun clearPreferences() {
        context.getSharedPreferences(preferenceName, 0).edit().clear().commit()
    }

    @Test fun cancelledPickerAndOptionalPreviewLeaveBothAcquisitionActionsAvailable() {
        val state = FirstRunState(context, preferenceName, freshInstallation = true)
        var pickRequests = 0
        var browseRequests = 0
        compose.setContent {
            FolioTheme.AppTheme(palette = AppPalette.WARM) {
                if (state.pending) FirstRunSetup(ReaderSettings(), state, {},
                    onAddContent = { pickRequests++ },
                    onBrowseManga = { browseRequests++; state.finish() })
                else Text("Setup complete")
            }
        }
        compose.onNodeWithContentDescription("Folio").assertIsDisplayed()
        compose.onNodeWithText("Add a book or document").performClick()
        compose.runOnIdle {
            assertEquals(1, pickRequests)
            assertEquals(0, browseRequests)
            assertTrue(state.pending)
        }
        compose.onNodeWithText("Browse comics").assertIsDisplayed()
        compose.onNodeWithText("Preview a page").performScrollTo().performClick()
        compose.onNodeWithText("Add a book or document").assertDoesNotExist()
        compose.onNodeWithText("Back to welcome").performScrollTo().performClick()
        compose.onNodeWithText("Add a book or document").assertIsDisplayed()
        compose.onNodeWithText("Browse comics").performClick()
        compose.runOnIdle { assertEquals(1, browseRequests) }
        compose.onNodeWithText("Setup complete").assertIsDisplayed()
        assertFalse(FirstRunState(context, preferenceName, freshInstallation = true).pending)
    }

    @Test fun lightAndDarkChoicesApplyToBothTheAppAndTheReadingPage() {
        var selected = ReaderSettings()
        val state = FirstRunState(context, preferenceName, freshInstallation = true).apply { showPreview(true) }
        compose.setContent {
            var settings by remember { mutableStateOf(selected) }
            FolioTheme.AppTheme(palette = AppPalette.byId(settings.appThemeId)) {
                FirstRunSetup(settings, state, { settings = it; selected = it }, {}, {})
            }
        }
        compose.onNodeWithText("Dark", substring = false).performClick()
        compose.runOnIdle {
            assertEquals("dark", selected.appThemeId)
            assertEquals("charcoal", selected.themeId)
        }
        compose.onNodeWithText("Light", substring = false).performClick()
        compose.runOnIdle {
            assertEquals("light", selected.appThemeId)
            assertEquals("classic", selected.themeId)
        }
    }

    @Test fun legacyFeatureStepResumesAtWelcomeAndNotNowSkipsWithoutAcquisition() {
        context.getSharedPreferences(preferenceName, 0).edit().putBoolean("started", true)
            .putInt("step", 4).commit()
        val state = FirstRunState(context, preferenceName, freshInstallation = false)
        assertTrue(state.pending)
        compose.setContent {
            FolioTheme.AppTheme(palette = AppPalette.WARM) {
                if (state.pending) FirstRunSetup(ReaderSettings(), state, {},
                    { error("Skip must not launch the picker") }, { error("Skip must not launch Browse") })
                else Text("Setup complete")
            }
        }
        compose.onNodeWithText("Welcome to Folio").assertIsDisplayed()
        compose.onNodeWithText("Not now").performScrollTo().performClick()
        compose.onNodeWithText("Setup complete").assertIsDisplayed()
    }
}
