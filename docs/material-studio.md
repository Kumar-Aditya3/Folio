# Optical materials

Settings → Themes starts with one **Optical materials** switch. It defaults off. Enabling it reveals the appearance workbench and applies glass and control refinements. Disabling it preserves its adjustments and restores the previous material, shape and control behavior. Theme colors and the selected animation are independent of this switch.

Glass settings are one serializable app-level `MaterialPreferences` value, outside per-book snapshots. Theme pack IDs, custom palettes, opacity values, reader page themes and motion preferences are retained. Serializer-driven global diff/merge and backups include the value. On upgrade, an active 1.2.139 background selection moves once into the normal `fieldOverrides` setting. Explicit My animation and per-theme overrides are preserved; subsequent material edits cannot override animation choices.

## Coverage

| Proposed improvement | Implementation |
| --- | --- |
| Color in glass thickness | Beer-style bounded edge absorption; largely clear center; pigment concentrated at the silhouette, independently controlled by Glass tint and Depth |
| Spatial cover illumination | Four corner colors and a detail estimate sampled from the existing decoded cover grid; visible covers register measured bounds; nearby panes interpolate local samples with distance falloff |
| Independent material qualities | Crystal, Smoked and Opal finishes coordinate diffusion, depth, displacement, reflection and edge treatment; separate Glass tint, Glass clarity and Depth sliders |
| Glass dye | Theme color, Jade, Plum, Brass and Blue; Glass tint changes added material tint only, without changing the theme palette or animation colors |
| Readable adaptive glass | Existing Haze Regular adaptation plus a bounded neutral veil responding to nearby artwork detail; no per-frame GPU readback |
| Firm touch response | Smaller press displacement and a controlled return for glass/action controls; less refractive deformation; no spring overshoot added |
| Continuous curves and nesting | Superellipse shoulders on diffused data panels and reader instruments; optical controls retain the renderer's matching rounded lens contour; inset corner radii remain concentric |
| Material continuity | Library search expands from its measured button into a full-size editable field; menu expansion retains its measured trigger; navigation indicator movement uses restrained timing |
| Chapter lens | Existing real chapter/passage preview gains an optical instrument treatment, position meter and bounded horizontal tracking; the actual preview provider, seek-on-release and return location behavior are preserved |
| Four background studies | Prismatic Light, Glass Caustics, Interference Arcs and Eclipse; first-class choices in Settings → Animations with the existing global/per-theme scopes, live previews and native rendering on both platforms |
| Coordinated lighting | New edge catches, shadows and backgrounds use the existing theme lamp; spatial cover light colors nearby surfaces; independent travelling rim decoration parks while the system is active |
| Appearance workbench | Home, Library and Reader scenes using production backgrounds/materials, a scrolling sample library, real expanding search, chapter lens, sample-cover change and a local light/dark preview |

## Rendering and boundaries

The workbench owns a separate backdrop and light registry. Sample changes and its light/dark button never change saved theme choices. Reader preview paper uses the actual reader theme. Printed covers retain their original silhouettes.

Cover registrations are removed when their composable leaves the scene or the switch turns off. Position updates are read while drawing. Artwork pixels are sampled once through the existing decoded-cover cache; material sampling considers only the three nearest influential covers. Native EPUB pages remain outside the Compose capture registry, and reader glass never borrows unrelated app-room sources.

The current optical backend accepts rounded-rectangle contours. Those lenses keep matching rounded geometry, while diffused panels use continuous superellipse paths for both clipping and edge paint. This avoids claiming a superellipse lens while displacing content along a different boundary.

New fields use elapsed monotonic time, clip to their viewport, preserve an opaque contrast-guarded ground, and honor field intensity, scale and speed. Reduced motion, zero speed, hidden windows and full-screen reader occlusion park their clocks. Every animation now resolves through the same chooser and storage; Themes contains no background selector or runtime override. Glass tint and dye do not affect the field palette. The navigation capsule and wide rail omit the decorative colored absorption rim and tinted edge shadow, retaining the normal glass and selected destination treatment.

Control ownership, migration and pixel checks are recorded in `outputs/material-controls-release-verification.json` after the final checks and release build.
