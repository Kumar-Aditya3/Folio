# Manga catalog search fixes

Release: 1.2.132 (186).

The connected phone's November 13 crash buffer reported an IllegalArgumentException from Compose: the key `/Manga/Kakegurui_MidariKakegurui Midari` was already used. A source returned the same series more than once, and the horizontal all-source results rail used URL plus title as its item key.

Catalog results now remove duplicate URLs before ranking, including unfiltered source browsing. Paginated results remove overlaps with earlier pages while preserving the original result and advancing pagination even if a page contains only duplicates. Both catalog lists use the series URL as identity, matching persistence within each source. Distinct URLs with identical titles remain separate.

The library's All sources scope now submits through the visible Search button or keyboard Search action. The editable title and submitted title are separate, so typing does not launch remote fan-out or replace the current results. View all opens the submitted query. Clearing the title or closing search resets the submitted search; In library keeps instant local filtering.

The shared field dismisses its scope menu when typing, losing focus, or submitting. Submission hides the keyboard and clears field focus while retaining the title and results.

Regression coverage: duplicate source entries and alternate titles, distinct series sharing a title, global result publication, overlapping and duplicate-only pages, submitted-query isolation, and a rendered search-field interaction asserting one submission and focus dismissal without clearing the title.

Verification: all 11 targeted tests passed, including rendered dropdown dismissal on selection and typing. The signed release build succeeded and the arm64 release was installed with `adb install -r`. The connected phone reports version 1.2.132 (186). Results are recorded in `outputs/manga-search-verification.json`. Phone search interaction was not exercised.

## Source navigation and relevance follow-up

Release: 1.2.133 (187).

All-source sections now sort by whether they have results and by the strongest title-match score, with stable source-order ties and failed sections below successful empty sources. A stronger late answer rises with its source heading and its ranked series, rather than leaving the best matches below weaker sources.

The source name in manga details opens that source's in-app catalog on Android and desktop. Entering a source catalog records the visit, including navigation from library search and manga details. Browse Sources promotes the most recently browsed visible source into a Last browsed section above local and language-grouped sources, removes its duplicate from the remaining groups, and saves the source ID in app settings for restoration after restart. Existing source browsing view models retain the catalog's page, query, and scroll state when returning during the same session.

Follow-up verification: 12 targeted checks passed, including late-match ranking, source-visit restoration, and a rendered source-name tap. Desktop navigation compiled and the Android release build succeeded. The arm64 APK signature and 1.2.133 (187) metadata were verified. ADB reported no connected devices at installation time, so installation is pending reconnection. The signed APK is available at `releases/Folio-1.2.133-arm64-release.apk`.

After reconnection, ADB installation succeeded. The connected phone reports version 1.2.133 (187).
