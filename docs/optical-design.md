# Optical design pass

The five optional visual experiments have been removed. The existing revolving Home shelf stays.

## Material and shape

All existing theme families remain available. Paper and reference surfaces use quieter chroma at their original lightness; chrome gets a restrained secondary dye. Primary actions retain their theme color. Existing contrast guards pair text with the resulting fills.

Rounded optical glass follows the theme's physical lamp position, including right-to-left layouts. Artwork controls use a clearer lens; ordinary controls use a stronger edge; reading and data panels use diffusion. Surfaces retain the existing opacity controls and glass capability fallbacks. The reading dock has a consistent 24dp silhouette and its arrow uses the inset corner radius.

Menus and anchored dialogs expand their material from the measured trigger into their final, clamped position. Their content is measured at its final size and fades in without scaling type. Closing returns the material toward its source. Reduced motion uses the existing short fade instead. Focus trapping, outside-tap dismissal, menu handoffs, keyboard handling, and scroll limits remain in the shared overlay host.

Library selection uses one persistent top bar; its action area adjusts width as the actions change.

## Cover density

Library → Books → Display and sort → Grid → Cover size changes the grid live. Small covers show three columns on an ordinary phone; roomy covers show two. Very narrow windows and larger text can use one column. Wide windows support up to eight. Titles and touch targets retain their normal sizes.

The choice is stored per device under `library.books.cover-size`; it does not change the reader font, collection, filters, or sorting. An asynchronous restore cannot replace a gesture already in progress.

## Navigation

Phones retain the existing fixed-target navigation ribbon. Sufficiently wide windows use a labeled glass rail. The breakpoint accounts for the remaining content width, font scale, and short landscape windows. Android uses its existing destinations and tab reselection behavior; desktop uses Library, Search, Statistics, and Settings. Readers keep the full window. The content has one composition slot across breakpoint changes.

## Backgrounds

Settings → Animations → Background animation now starts with four additional choices after Default and Plain. The same All themes / This theme only controls save them.

- **Window Shadows:** broad, slowly moving penumbras across a faint window frame.
- **Fluted Glass:** fixed vertical ribs with slowly traveling color and light.
- **Embossed Paper:** cached, static relief curves revealed by grazing light.
- **Chladni Patterns:** fine nodal grains change when a different Home book or book detail becomes active, then settle. There is no idle animation loop.

The four styles render on desktop and older supported Android versions as well. Speed, intensity, pattern size, reduced motion, window visibility, and full-screen field occlusion are honored. Their Settings previews are still. Dot Orbit remains the default.

## Practical limits

Native EPUB web content cannot be captured by the Compose glass registry. Reader controls keep the existing translucent fallback over those pages. Generic outlines use diffusion where the optical renderer requires rounded corners.

Validation and release details are recorded in `outputs/optical-design-release-verification.json` after the build and device check complete.

## Visibility correction (1.2.136)

The original four fields incorrectly used Field intensity as total motif opacity. At zero pigment they painted no pattern, and several preview textures had too little contrast even at full intensity. Intensity now controls color; the selected pattern retains neutral structural detail. Night faces use visible penumbras, flutes have defined light ribs, paper relief has paired edges with traveling illumination, and Chladni grains have a legible neutral base. Settings previews have a fixed still composition independent of the current field intensity and pattern-size preference.

The regression checks compare rendered pixels against the same unpatterned ground across every shipped theme, both after the room scrim and at preview size. They also check body-text contrast and prove that zero pigment still animates while reduced motion and hidden windows stop the clock. The original implementation failed both visibility checks.

## Continuous-motion redesign (1.2.137)

All four fields now move continuously at normal motion settings, and their Settings swatches are live. Window Shadows combines moving angled light bands and soft colored pools. Fluted Glass sends colored pools through separate glass lenses with traveling glints. Embossed Paper moves its fold geometry and shaded shoulders. Chladni uses unaligned particles projected toward continuously evolving nodal curves; it also responds to book changes.

The clock uses elapsed monotonic time, so delayed frames do not slow the animation to a crawl. Reduced motion, explicit zero speed, hidden windows and full reader occlusion still pause work. Colors and highlights stay in the body-ink contrast band. The artwork clips to its viewport, keeping previews out of adjacent text.

Motion checks compare real production artwork one second apart at phone and preview sizes, requiring at least four percent of pixels to change by six RGB levels. Runtime checks cover full-size fields and live previews, including Chladni, and verify pause behavior. Eight-second light and dark moving contact sheets are generated from the same artwork for visual review.

## Animation choice and liquid materials (1.2.138)

Background animation is the first section on the Animations page, with the active style named directly below its heading. The chooser and All themes / This theme only scope are visible without opening Fine-tune. The unrelated material preview above the Android page has been removed. Pace, reduced motion and the optional sliders remain below the chooser. No animation choices have been removed or reset.

The material styles retain their identities. Metaballs uses three sculpted forms with short smooth joins and a single palette pigment. Liquid Metal uses shallow satin folds and a continuous travelling studio reflection. Warp uses broader silk folds with less distortion. Smoke Ring uses a thinner, airier wreath. A rich swatch from the existing theme palette prevents complementary colors being mixed into grey; material reflections remain restrained. Android shader cards now preview the actual style instead of a generic color strip.

Validation includes native layout/selection checks at normal and large font sizes, saved-setting preservation, direct Skia compilation and rasterization of all twelve designed shader programs, opaque bounds, zero-presence behavior, palette chroma and one-second movement. Satin metal deliberately keeps part of its surface steady: its reflection must visibly change at least a quarter of the surface in a second, with the same minimum color delta used for the deforming fields. Six-second moving comparisons use the actual programs and the phone's palette and clock rates.
