package com.folio.reader.surfaces

import android.content.Context
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.folio.reader.MainActivity
import com.folio.reader.nav.FolioNavArgs
import com.folio.reader.nav.FolioRoutes
import com.folio.reader.settings.FolioSettingsCategory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class WidgetLaunchTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private var setupCompleted: Boolean? = null

    @Before fun skipSetup() {
        val prefs = context.getSharedPreferences("folio_setup", Context.MODE_PRIVATE)
        setupCompleted = if (prefs.contains("completed")) prefs.getBoolean("completed", false) else null
        prefs.edit().putBoolean("completed", true).commit()
    }

    @After fun restoreSetup() {
        val edit = context.getSharedPreferences("folio_setup", Context.MODE_PRIVATE).edit()
        setupCompleted?.let { edit.putBoolean("completed", it) } ?: edit.remove("completed")
        edit.commit()
    }

    @Test fun dailyRhythmLaunchWaitsForNavigationAtStartup() {
        ActivityScenario.launch<MainActivity>(ReadingSurfaceIntents.intent(context, "stats")).use { scenario ->
            scenario.awaitRoute(FolioRoutes.STATS)
            scenario.recreate()
            scenario.awaitRoute(FolioRoutes.STATS)
        }
    }

    @Test fun deletedContinueReadingItemFallsBackToLibraryAtStartup() {
        ActivityScenario.launch<MainActivity>(
            ReadingSurfaceIntents.intent(context, "book", "missing-widget-book")
        ).use { scenario -> scenario.awaitRoute(FolioRoutes.LIBRARY) }
    }

    @Test fun narrationSetupLaunchKeepsLibraryUnderneath() {
        ActivityScenario.launch<MainActivity>(ReadingSurfaceIntents.intent(context, "narration")).use { scenario ->
            scenario.awaitRoute(FolioRoutes.SETTINGS)
            scenario.onActivity {
                assertEquals(FolioSettingsCategory.NARRATION,
                    it.navModel.navController!!.currentBackStackEntry!!.arguments!!.getString(FolioNavArgs.CATEGORY))
            }
            scenario.onActivity { it.navModel.navController!!.popBackStack() }
            scenario.awaitRoute(FolioRoutes.LIBRARY)
        }
    }

    @Test fun repeatedWidgetTapsReuseTheOpenActivity() {
        ActivityScenario.launch<MainActivity>(ReadingSurfaceIntents.intent(context)).use { scenario ->
            scenario.awaitRoute(FolioRoutes.HOME)
            var original: MainActivity? = null
            scenario.onActivity { original = it }
            repeat(2) {
                ReadingSurfaceIntents.pending(context, "stats").send()
                scenario.awaitRoute(FolioRoutes.STATS)
                ReadingSurfaceIntents.pending(context, "home").send()
                scenario.awaitRoute(FolioRoutes.HOME)
            }
            scenario.onActivity { assertSame(original, it) }
        }
    }

    private fun ActivityScenario<MainActivity>.awaitRoute(expected: String) {
        compose.waitUntil(timeoutMillis = 15_000) {
            var ready = false
            onActivity { activity ->
                assertFalse(activity.isFinishing)
                ready = runCatching {
                    activity.navModel.navController?.currentDestination?.route == expected
                }.getOrDefault(false)
            }
            ready
        }
    }
}
