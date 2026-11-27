package com.folio.reader.settings

import kotlin.test.*

class SettingsSearchIndexTest {
    @Test fun materialWorkbenchLeadsToThemesAndAllBackgroundsLeadToAnimations() {
        for (name in listOf("optical materials", "crystal", "opal", "jade", "glass tint", "glass dye")) {
            assertEquals(FolioSettingsCategory.THEMES, searchSettings(name).first().route)
        }
        for (name in listOf("prismatic", "caustics", "interference", "eclipse")) {
            assertEquals(FolioSettingsCategory.ANIMATIONS, searchSettings(name).first().route)
        }
    }
    @Test fun newBackgroundsAreDiscoverableByTheirNames() {
        for (name in listOf("window shadows", "fluted glass", "embossed paper", "chladni patterns")) {
            assertEquals(FolioSettingsCategory.ANIMATIONS, searchSettings(name).first().route)
        }
    }
    @Test fun searchFindsActionsByIntentAndRequiresEveryWord() {
        assertEquals(FolioSettingsCategory.DISCOVER, searchSettings("hide discover").first().route)
        assertEquals(FolioSettingsCategory.TRANSPARENCY, searchSettings("reader opacity").first().route)
        assertEquals(FolioSettingsCategory.TEXT_AND_PAGE, searchSettings("font weight").first().route)
        assertEquals(searchSettings("font weight"), searchSettings("font-weight"))
        assertEquals(FolioSettingsCategory.TRANSPARENCY, searchSettings("reduced motion").first().route)
        assertEquals("@extensions", searchSettings("install extension").first().route)
        assertEquals("@revisit", searchSettings("due now").first().route)
        assertEquals(FolioSettingsCategory.READING_SURFACES, searchSettings("widget privacy").first().route)
        assertEquals(FolioSettingsCategory.ANIMATIONS, searchSettings("background animation").first().route)
        assertEquals(FolioSettingsCategory.TRANSPARENCY, searchSettings("transparency").first().route)
        assertTrue(searchSettings("thisdoesnotexist").isEmpty())
        assertTrue(searchSettings("font thisdoesnotexist").isEmpty())
    }

    @Test fun comicsIsDisplayedAndMangaRemainsSearchable() {
        val comicRoutes = settingsSearchEntries.filter { it.section == "Comics" }.map { it.route }.toSet()
        assertTrue(FolioSettingsCategory.MANGA in comicRoutes)
        assertEquals(comicRoutes, searchSettings("manga").filter { it.section == "Comics" }.map { it.route }.toSet())
        for (term in listOf("comic", "comics", "manga")) {
            assertEquals("@quotes", searchSettings("$term notes").first().route)
            assertEquals("@extensions", searchSettings("$term sources").first().route)
            assertEquals("@downloads", searchSettings("$term downloads").first().route)
            assertEquals("Comic updates", searchSettings("$term updates").first().title)
        }
    }

    @Test fun emptySearchOffersUsefulDestinationsAndInputIsCaseAndAccentInsensitive() {
        assertEquals(8, searchSettings("   ").size)
        assertEquals(listOf("@quotes", "@revisit", "@tags"), searchSettings("").take(3).map { it.route })
        assertEquals(searchSettings("themes"), searchSettings("  THÉMES  "))
        assertEquals(settingsSearchEntries.size, settingsSearchEntries.map { it.route }.distinct().size)
        assertTrue(settingsSearchEntries.any { it.route == FolioSettingsCategory.DISCOVER })
        assertTrue(searchSettings("rating").isEmpty())
    }
}
