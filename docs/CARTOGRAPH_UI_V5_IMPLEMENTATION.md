# Cartograph UI V5 — implementation checkpoint

Baseline: `77f2938`, V4.6 RC2, branch `adm/cartograph-v46-ui-next`.
Design authority: `Cartograph_UI_高保真交互原型_v5.html` (532775 bytes, ChatGPT file library). The prototype was recovered and inspected; do not substitute the older preview/ HTML files.

## UI-01 / UI-02 first implementation slice

- Main map now uses the V5 floating HUD geometry: top-left tool menu, top-right exit, bottom-left readout, bottom-right camera and player location. Eight secondary actions are exposed only after opening the menu.
- Rendering, click hit tests, and map label exclusion share MapHudLayout. Existing constructor remains the legacy regression baseline.
- V5MapChrome maps the three prototype color schemes to native rendering. The main HUD uses native icon atlas and localized labels. Existing popovers and editors are not yet restyled.
- Ctrl + left press on the map captures orbit; ordinary left press captures pan. Middle button no longer has a map binding. Esc closes the tool menu before closing the screen. Region draft controls are positioned above the new bottom readout.
- No changes to geography, map capture, persistent storage, cache formats, terrain batching, network protocol or official save. No official pack deployment.

## Verification

- DADM: Java 21, offline NeoForge compileJava and jar successful.
- Targeted core tests passed: MapHudLayoutTest (264 legacy and 84 V5 size/menu cases, plus gestures), MapOrbitGestureTest, RegionDraftControlsTest, MapDisplaySettingsTest, MapContextLayoutTest, MapIconsTest, MapViewOptionsTest, MapUiThemePreferenceTest, MapUiPaletteTest, ContourLabelVisibilityTest.
- Existing full 116-test suite is preserved but not yet rerun on this checkpoint. No native client visual or real mouse/keyboard QA for this revision yet.
- Native layout is an initial implementation of the prototype, not a final visual acceptance candidate. The theme is currently only applied to new main HUD surfaces. The camera control still opens the existing view popover; further work should refine it into the V5 interaction design.

## Next steps

1. Validate main HUD on an isolated native game client, refine actual spacing, scaling, typography and popover placement against the V5 prototype; verify all input routes and narrow screen behavior.
2. Restyle shared controls and panels. Complete UI-01 and UI-02 only after actual game visual/input acceptance.
3. UI-03 through UI-10 as described in the handoff: marker icons and custom categories, region editor, dynamic spatial annotations, server-validated teleport, 44 configurable render preset values and load-based calibration, mapbook, full regression, candidate and deployment.
4. Keep V4.6 RC2 intact until acceptance. Never test against the user's official save.
