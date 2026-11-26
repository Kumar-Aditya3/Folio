# Floating navigation glass ribbon

The app navigation uses a continuous optical glass surface with a shallow crown
over the current destination. The crown and an engraved bookmark wash travel
together; all four labeled touch targets stay in place. The default footprint
remains 54dp tall. Its body starts 8dp below the crown, giving the ribbon a lighter
silhouette without reducing the touch area.

`FolioNavigationCapsule` retains its existing public interface. The Android shell
still owns routing, reselect actions, haptics, system and keyboard insets, and the
short blur suppression when entering another screen. The shell measures the bar
so larger text also increases the scrolling clearance and narration offset.

The ribbon uses a single existing Haze optical pass. The optical engine supports
rounded envelopes; the ribbon clips that envelope to its moving outline, and
paints the crown edge and translucent bookmark locally. It does not add another
blurred selection pill. `folioVeil` accepts an optional optical envelope for this
control, with unchanged defaults for all existing callers.

App-bar transparency, solid mode, device capability, minimal in-flow glass,
metallic sheen, and reduced motion retain their existing meanings. Reduced motion
settles the crown immediately. Without a current destination, the ribbon has no
crown or selected wash. The geometric outline and wash mirror in RTL.

Keyboard focus has an explicit ink outline. Every tab remains selectable with its
full label and selection semantics. At text sizes above 150%, two lines are
reserved for labels so long names stay readable on narrow screens. Decorative
glass carries no input handlers.

Verification is covered by `NavigationRibbonTest`, the existing `ThemeChromeTest`,
and material regression tests. Native previews are generated under
`shared/build/visual-review/navigation-ribbon/` by the ribbon test suite.

The implementation passed 39 targeted checks across navigation, element colors,
data glass, reader sheets, and opacity mapping. After the large-text adjustment,
the nine navigation checks passed again. Review generated 38 native previews,
covering all four selections in four theme faces with glass enabled and disabled,
plus enlarged text in both layout directions. The Android debug build and APK
signature verification passed. The initial review used native previews. The signed
ARM64 release 1.2.133 (187) was subsequently installed on the connected Oppo through
ADB with an in-place update. Package flags confirmed a non-debuggable release,
launch succeeded, and the new navigation was reviewed in a device screenshot.
