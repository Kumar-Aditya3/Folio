package com.folio.reader.settings

import java.text.Normalizer

internal data class SettingsSearchEntry(
    val route: String,
    val title: String,
    val section: String,
    val summary: String,
    val keywords: String,
)

// This is also the More table of contents: browsing and searching use the same labels and routes.
internal val settingsSearchEntries = listOf(
    SettingsSearchEntry("@quotes", "Saved passages", "Saved work", "Book highlights and comic notes", "quotes annotations saved passages manga comics page notes export highlighted text"),
    SettingsSearchEntry("@revisit", "Revisit", "Saved work", "Reviews you scheduled and automatic kept markers", "revisit review later due now coming up tomorrow reminders bookmarks notes return"),
    SettingsSearchEntry("@tags", "Tags", "Saved work", "Labels for books and highlights", "tag labels library collections categories organise organize"),
    SettingsSearchEntry(FolioSettingsCategory.NARRATION, "Narration", "Reading", "Download an offline English voice and listen", "tts text to speech audiobook audio voice narration listen download phonon sleep timer speed follow text"),
    SettingsSearchEntry(FolioSettingsCategory.DEFAULTS, "Reader defaults", "Reading", "How a new book or comic opens", "default book manga comics reader mode rtl ltr webtoon page opening start"),
    SettingsSearchEntry(FolioSettingsCategory.TEXT_AND_PAGE, "Text & page", "Reading", "Typeface, measure, alignment, hyphenation", "font fonts size weight line paragraph spacing margins layout scroll paginated formatting original hybrid normalized justify serif"),
    SettingsSearchEntry(FolioSettingsCategory.READING, "Reader behavior", "Reading", "Chapter title, progress, clock, brightness", "reader controls navigation gestures screen brightness keep awake chapter progress clock eye protection editorial"),
    SettingsSearchEntry(FolioSettingsCategory.DOCUMENTS, "Documents", "Reading", "How PDFs and Word files are shown", "pdf word docx html txt document reader text page default"),
    SettingsSearchEntry(FolioSettingsCategory.THEMES, "Themes", "Appearance", "Theme packs, optical materials and typefaces", "colors colours dark light palette typeface font pairing appearance classic charcoal paper ember forest midnight ocean abyss editorial crimson blush vaporwave acid rave synthwave porcelain cobalt linen copper reading desk home hero revolving optical materials material studio workbench crystal ink smoked brass opal jade plum blue refraction diffusion clarity shapes reflections chapter lens glass dye tint depth finish"),
    SettingsSearchEntry(FolioSettingsCategory.TRANSPARENCY, "Materials & motion", "Appearance", "Matte, controls-only glass, full glass and reduced motion", "transparency opacity transparent translucent off glass material reader panels metallic sheen vividness vibrancy blur widget widgets home screen wallpaper calm"),
    SettingsSearchEntry(FolioSettingsCategory.ANIMATIONS, "Background & animation", "Appearance", "Choose a background or fine-tune motion", "animations speed field movement accessibility window shadows fluted glass embossed paper chladni patterns prismatic light glass caustics interference arcs eclipse"),
    SettingsSearchEntry(FolioSettingsCategory.CUSTOM_THEME, "Custom theme", "Appearance", "Author your own palette and gradient", "custom colours colors palette gradient background"),
    SettingsSearchEntry(FolioSettingsCategory.READING_SURFACES, "Widgets & notifications", "On this device", "Home-screen widgets, hide titles and covers, and reading reminders", "widget widgets notification notifications reminder daily goal home screen continue reading rhythm privacy discreet hidden book cover title art no wallpaper blur"),
    SettingsSearchEntry(FolioSettingsCategory.STATS, "Exclusions", "Library tools", "Keep titles and their passages out of Stats, and titles out of Home", "stats statistics exclude excluded hidden hide manga comics books source extension category recommendations"),
    SettingsSearchEntry(FolioSettingsCategory.LIBRARY_SCAN, "Library scanning", "Library tools", "Import ebooks and documents automatically", "scan folder device import automatic files storage ebook epub pdf docx"),
    SettingsSearchEntry(FolioSettingsCategory.SEMANTIC_SEARCH, "Semantic search", "Library tools", "Find passages by meaning, on this device", "semantic search model index download echoes ai offline meaning"),
    SettingsSearchEntry(FolioSettingsCategory.DISCOVER, "Discover", "Comics", "Based on your reading, selected extensions, or hidden", "manga home recommendations creators genres sources extensions whitelist allowlist choose hide disable remove selected"),
    SettingsSearchEntry(FolioSettingsCategory.MANGA, "Comic updates", "Comics", "Background chapter checks and chapter alerts", "manga notifications updates background check schedule chapters digest"),
    SettingsSearchEntry("@extensions", "Extensions", "Comics", "Browse and manage comic sources", "manga extension source install uninstall repository repos trust browse"),
    SettingsSearchEntry("@downloads", "Downloads", "Comics", "Downloaded chapters and storage", "manga downloads offline queue chapters files cache"),
    SettingsSearchEntry("@history", "History", "Comics", "Recently read chapters", "history recent manga chapters reading"),
    SettingsSearchEntry(FolioSettingsCategory.CLOUD_SYNC, "Cloud sync", "Sync & backup", "Firebase project and sync preferences", "cloud sync firebase account credentials devices project login"),
    SettingsSearchEntry(FolioSettingsCategory.ADVANCED, "Backup & data", "Sync & backup", "Backups, annotation export, storage", "backup restore export import annotations data reset"),
    SettingsSearchEntry(FolioSettingsCategory.STORAGE, "Storage", "Sync & backup", "What's using space, by category", "disk space cache size storage download files"),
    SettingsSearchEntry("@sable", "Between chapters", "Optional", "Open Sable for a game or a journal break", "sable mascot companion game games reading nook journal leaderboard"),
)

private val marks = Regex("\\p{M}+")
private val separators = Regex("[^\\p{L}\\p{N}]+")
private fun String.searchForm(): String = Normalizer.normalize(lowercase(), Normalizer.Form.NFD)
    .replace(marks, "").replace(separators, " ").trim()

/** Every word must match; a name or action phrase outranks an incidental prefix. */
internal fun searchSettings(query: String): List<SettingsSearchEntry> {
    val phrase = query.searchForm()
    if (phrase.isEmpty()) return settingsSearchEntries.take(8)
    val tokens = phrase.split(' ')
    return settingsSearchEntries.mapIndexedNotNull { index, entry ->
        val title = entry.title.searchForm()
        val summary = entry.summary.searchForm()
        val keywords = entry.keywords.searchForm()
        val titleWords = title.split(' ')
        val summaryWords = summary.split(' ')
        val otherWords = (entry.section.searchForm() + " " + keywords).split(' ')
        val weights = tokens.map { token ->
            when {
                token in titleWords -> 12
                titleWords.any { it.startsWith(token) } -> 8
                token in summaryWords -> 5
                token in otherWords -> 3
                summaryWords.any { it.startsWith(token) } -> 2
                otherWords.any { it.startsWith(token) } -> 1
                else -> 0
            }
        }
        val phraseBonus = when {
            title == phrase -> 24
            " $phrase " in " $title " -> 12
            " $phrase " in " $summary " -> 6
            " $phrase " in " $keywords " -> 3
            else -> 0
        }
        if (0 in weights) null else Triple(entry, weights.sum() + phraseBonus, index)
    }.sortedWith(compareByDescending<Triple<SettingsSearchEntry, Int, Int>> { it.second }.thenBy { it.third })
        .map { it.first }
}
