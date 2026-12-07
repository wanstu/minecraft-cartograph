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

## Second slice: floating popovers

- Restyled layer, view, display and context menu using V5 shared surface, header, row hover and theme tokens. Existing panel content and data contracts retained; native editors and mapbook not yet redesigned.
- View panel initial placement follows the new right-side entry. Layer panel height is bounded even for extremely small windows. Tool menu wheel input is consumed, and middle-button events no longer interrupt active left-button input or release panel capture.
- DADM unavailable (repeated tool errors); used isolated EADM worktree based on 6a351b6, not the deployment worktree. NeoForge offline compileJava/jar passed twice, including final input changes. Ten existing targeted core tests passed before the final adapter-only change. Full 116-test suite and native client visual/mouse QA still pending.
- No official deployment or save changes. Preserve RC2. Next: real client validation, finish shared UI and screen layout, then markers/categories.

## Third slice: shared native editor controls

- Migrated shared native buttons, annotation editor surface, text input chrome, marker and region list surfaces to V5 theme tokens. Retained native focus/narration and editor persistence/receipt logic. Added a header close action; save/cancel behavior retained. Mapbook uses shared buttons but its main layout remains UI-08 work.
- Updated stale adapter probes for the V5 layout and current layer panel API. Both executable adapter probes pass using Java 21: 24 panel size/scale/drag combinations (zero fractional drag failures), category filtering/all/none and narrow scrolling. Production compileJava/jar and compileTestJava passed. No real client visual or keyboard/mouse verification yet; full core regression still pending.
- DADM still unreachable. Continued on EADM isolated branch, no official pack or save changes. Next: visual/interaction QA and marker icon library/custom categories.

## Fourth slice: UI-03 marker icon library

- Implemented the prototype's 41 marker icons in six searchable presentation groups, preserving six legacy marker IDs. The 56-symbol shared raster atlas is regenerated; both map and mapbook editors share a picker with color preview, group filter, localized names, paging, confirmation/cancel and draft-only changes. Grouping in the picker is independent from persisted marker categories.
- Existing markers remain readable by V5. Older binaries cannot read files containing new icon IDs; do not roll back against a modified marker file without backup. No formal deployment or real save changes.
- Core checks passed: 56 distinct anti-aliased atlas masks, 41 icon mapping/roundtrip/search, existing marker CRUD/corruption tests; bundled mask regeneration passed. Native client visual and input verification, arbitrary marker colors and custom category management remain pending. DADM unavailable; EADM isolated worktree retained.

## Fifth slice: UI-03 category and color implementation

- Added per-dimension UUID-backed custom marker categories (64 maximum), category create/rename/delete with atomic migration of active and trash markers, revision validation and legacy V1/V2 marker file reads. New files with custom categories use V3.
- Connected world/mapbook marker editors, manager filtering, category management and layer visibility. Added RGB hex input and swatches. Custom visibility preferences use a new V3 representation when required.
- Full rebuild (compileJava, compileTestJava, jar) passed. Targeted marker store, category store, icon, mapbook, preferences and WorldIO tests passed; both existing adapter input probes passed before the final minor adjustments. Latest category and preference probes also report PASS. Full core suite result not confirmed. Native client visual and keyboard/mouse QA remain outstanding. Review cross-dimension filter retention, manager narrow layout, category selection interaction, reserved General display label and V3 rollback before acceptance.
- DADM unavailable; isolated EADM branch, no official deployment or save changes.

## Sixth slice: UI-03 interaction and preference refinement

- Replaced cyclic category selection with a searchable paged picker shared by map marker editor, atlas editor, manager filter, and deletion migration. Migration picker excludes the category pending deletion; category manager supports clearing an edit draft and blocks input during durable mutations. General now displays as Unclassified in both locales. Compact category rows, color grid and icon grid placement adjusted.
- Removed destructive per-dimension pruning of custom visibility preferences. Client history is UUID keyed, bounded to 1024 overrides (oldest evicted at capacity); explicitly deleted categories forget only their own override. V1/V2/V3 preferences remain readable, V4 written only above 255 overrides. Mapbook cached annotation plan observes the visibility revision, not just the built-in mask.
- NeoForge compileJava/compileTestJava/jar passed. Seven core targeted mains passed, including 300/1024 override persistence and invalidation checks, 800 existing preference round trips; two adapter probes passed, including 24 layout/input combinations. Full core suite and actual game visual/keyboard QA remain unconfirmed. Very narrow layouts below the supported logical 320x180 minimum are not covered. No deployment or official save modification. Next: UI-04 region workflow, retain UI-01–03 native visual QA in acceptance checklist.

## Seventh slice: UI-04 region vertex editing

- Region drafts now support seeded outlines, drag-to-move existing vertices, right-click insertion on existing edges, selected vertex removal, and bounded per-edit undo (128 snapshots). Drag preview is transient; releasing commits one draft operation. Creation retains right-click append and left-drag map panning. Existing rectangle conversion uses inclusive bounds; rectangles at the positive world edge that cannot be expressed as a valid polygon are rejected without modifying the original.
- Added Edit vertices and Redraw boundary separately in region editor, shared RGB picker, selected vertex indication, themed draft controls, Delete and Ctrl+Z shortcuts. In-progress drafts remain flat; original region outline/label hidden during editing, metadata retained, cancellation does not persist changes. Existing name-only default and storage format unchanged.
- Build compileJava/compileTestJava/jar passed; ten targeted core tests passed, including 96 rotated/zoomed vertex/edge hit cases and 16 four-control layouts. Native game visual/input QA and full core suite still outstanding. Remaining UI-04: direct region contextual actions and manager refinement. UI-05 dynamic 2D/2.5D rendering is separate work. DADM connection failed; isolated EADM only; no official save or pack changes.

## Eighth slice: UI-04 region context and manager

- Right-click a visible region footprint to edit, locate/fit its extent, or copy its name. Overlap resolves by smallest containing area with deterministic UUID tie-break; flat view works without terrain observations, tilted view requires a rendered terrain hit or marker position. Hidden region layers do not produce context targets. Frozen targets are revalidated against the active snapshot, busy stores suppress edit. Existing marker and new-region actions preserved.
- Region manager searches localized names and descriptions, supports original/name/area ordering, shows area/vertex count/bounds and description in tooltip, retains active/trash semantics. Locate fits the bounding extent within camera zoom limits. No region storage changes.
- Java compilation and JAR succeeded; ten targeted tests passed, including 44,352 context/editor geometry cases, Unicode search, ordering, overlap selection and previous draft/marker/book tests. Native client visual/input acceptance and full regression remain pending. UI-04 implementation ready for acceptance, next UI-05 spatial annotations. DADM remains unavailable; EADM isolated branch only. No official deployment or save changes.

## Ninth slice: UI-05 spatial annotation foundation

- Shared presentation-only annotation motion derives a continuous lift from tilt, with Auto, Flat, Floating and Simple modes. The 220ms transition can reverse without a jump, be disabled, and is overridden to flat during region drafting. Added persistent display-panel controls with V1–V4 preference reads and V5 writes only for nondefault annotation settings.
- World map markers now transition between flat glyphs and elevated decorated icons with anchor shadows and tethers. Hit bounds follow the displayed icon; stored world position and existing occlusion state are unchanged. Region names use the same lift and fade, tether to their projected anchor, preserve collision avoidance and existing observed-height policy. Structure symbols and atlas annotation rendering are unchanged. Region outlines retain the previous independent border toggle and flat-view rendering; terrain-projected fill and tilted boundary treatment remain to be implemented. Camera preset transitions and separate camera animation setting remain pending.
- compileJava, compileTestJava and jar succeeded. Nine targeted tests passed including all four modes across 61 tilt values, animation interruption and preference persistence, existing 800 preference round trips, layout/input, visibility and region regressions. Native game visuals, performance and full-suite regression are not yet confirmed. DADM connection failed; EADM isolated worktree only. No official save or pack changes.

## Tenth slice: UI-05 camera presets and flat region ink

- Recovered previous uncommitted changes after EADM reconnect. Camera preset interpolation uses a 220ms smoothstep around the world pivot and shortest yaw arc; user gestures interrupt it. Zoom-limit correction no longer cancels the preset. Separate camera animation preference, V6 only when disabled; legacy preferences remain readable. Added localization.
- Region fills use cached exact concave polygon triangulation, a single bounded triangle batch in flat view, and translucent draft preview. The existing region-border toggle controls stored fill; names-only default preserved. Invalid drafts display outline only; Simple mode omits fill. Tilted terrain borders continue to use existing RegionDrape (no reimplementation).
- NeoForge compileJava/compileTestJava/jar succeeded; nine core targeted mains passed, including 576 camera transition cases, 38 triangulations, 800 preference round trips, existing gesture and draft checks. Actual OpenGL visuals and transition frame time still require native-client validation. Tilted region area fill remains outstanding, along with full regression and UI-06 onward. No official deployment/save changes. DADM unavailable, EADM isolated worktree recovered.

## Eleventh slice: UI-05 terrain-conforming region fill

- Added bounded exact clipping of triangulated region footprints to rendered terrain grid cells. Samples use the existing observed surface anchor policy; unknown cells and finer unverified patches remain holes. Concavities, negative coordinates, partial viewport clipping and legacy inclusive rectangles are preserved.
- Tilted region fill is now part of the existing depth-tested region-border pass, with a cached GPU triangle buffer, translucent ink, depth bias and independent outline buffer. Existing layer controls and names-only default are retained; Simple mode skips fill. At most 8192 candidate cells and 32768 output triangles per plan. An over-budget region's fill is omitted as a whole, while the outline remains and later small regions can still fit the budget. This is a bounded visual fallback, not a change to geographic storage or coverage.
- NeoForge compileJava/compileTestJava/jar succeeded; nine targeted core tests passed (terrain fill, flat fill, drape, camera, annotation motion, draft editing, occlusion, preferences, polygon storage). Native visual quality and frame timing have not been measured; large regions can fall back to outlines in tilted mode. UI-05 implementation can proceed to native acceptance, next UI-06 teleport. DADM still unavailable; EADM isolated worktree, no official save or pack modifications.

## Twelfth slice: UI-06 teleport foundation

- Restored V3.1 owner/operator permission rule through the integrated server, with alive/non-spectator, same-dimension, world bounds and safe landing checks. Unlike V3.1 this implementation deliberately does not force chunk loading or generation. Surface mode finds the real supported landing near the heightmap; exact mode requires the requested XYZ to be safe. Currently only already loaded target chunks and their collision margin are accepted. Remote server and previously generated but unloaded target support remain pending.
- Added teleport confirmation editor, map and marker context actions, saved marker editor entry and manual coordinate tool in floating menu. Coordinates are editable; surface/XYZ mode, localized server result and failure feedback, cancellation before confirmation. Success closes map. Existing map, annotation and storage behavior retained.
- NeoForge compileJava/compileTestJava/jar succeeded; seven targeted tests passed, including permission/dimension/bounds, safe landing policy, context gating, 48,384 context layouts and HUD regression. Actual player movement, collision, server denial and confirmation flow still require isolated game testing. DADM unavailable; EADM isolated worktree only. No official save or pack modifications.

## Thirteenth slice: UI-06 unloaded generated chunks and multiplayer transport

- Teleport is no longer tied to an integrated single-player server. Added NeoForge serverbound request and clientbound result payloads with request correlation; dedicated multiplayer servers can enforce the same server-side permission policy. The server derives the actual player and current dimension, rechecks authorization and bounds at execution time, and rejects duplicate in-flight requests per player.
- For each target/collision-footprint chunk, an already loaded LevelChunk is used directly. For an unloaded chunk, the server asynchronously reads its saved region NBT and requires persisted `minecraft:full` status before using vanilla's FULL chunk loader. Missing or partial chunks return NOT_GENERATED; no call is made to the generation path for absent/partial data. The standard UNKNOWN load ticket expires after one tick. A small 1–4 chunk footprint is checked so player collision at chunk borders is not sampled against missing terrain.
- Surface landing now uses the maximum of the no-leaves and world-surface heightmaps plus a bounded downward safety scan; exact XYZ remains explicit and must pass the same support/headroom/hazard/collision checks. Added a localized explanation when no previously generated target exists.
- NeoForge main compilation and JAR build succeeded; 12 core regression mains passed, including teleport policy/footprint, HUD, context, icons, camera, region surface fill, preferences, mapbook, custom categories, markers and world IO. Both existing adapter input probes also passed. A standalone protocol runtime test could not be bootstrapped outside the NeoForge launch environment; payload code compiles, but remote connection and persisted-chunk loading still require an isolated in-game server test. DADM unavailable; no official pack or save modified.

## Fourteenth slice: UI-07 render quality foundation

- Four editable presets (High, Balanced, Smooth, Low) and all 11 geographic precision levels, with the agreed 44 default percentages. Independent cell reset, current-preset reset, reset all, draft/cancel and atomic save/apply; editable integer range 25–200%. V7 client preferences only for nondefault quality, V1–V6 remain readable.
- World map terrain render resolution uses a separate depth-capable texture target, scaling actual framebuffer dimensions with the current LOD's selected percentage. Geographic page plan, camera, picking, source data, collection and coverage remain unchanged; map labels/HUD render natively. Bound the extra target to 16,777,216 pixels and hardware texture limits, reuse it on equal sizes, release it when leaving map/editor or session, and bypass foreign framebuffers. Allocation failure falls back to native resolution. Diagnostics expose actual render dimensions. Atlas mapbook renderer unchanged.
- Forced NeoForge compilation, test compilation, jar, 8 targeted core mains and both existing input probes passed. Quality test verifies 44 defaults and independent values, V7 persistence, legacy defaults, 200 target sizes and invariant geographic plan. Actual framebuffer visuals, mod/shader compatibility, performance measurements and auto-recommendation remain pending; no native-client acceptance claimed. Prior teleport commit dd69231 retained. DADM unavailable; EADM isolated worktree only; no formal deployment or save changes. Next UI-07 real-frame performance benchmark with user-edited presets and automatic recommendation, then UI-08 mapbook.

## Fifteenth slice: UI-07 actual map-render comparison and recommendation

- Added optional performance detection from the quality editor. Uses a private snapshot of all user-edited preset values; compares four presets at the current geographic LOD and fixed map camera/window, 8 warmup frames and 20 measured frames per preset. Samples synchronize GPU completion around the actual terrain and symbol/label rendering pass, excluding page preparation and the UI; this measures map draw workload, not total game FPS. Coverage counts must be nonzero and stable; instability restarts a stage. Abort after 30 seconds, on resize/camera changes, on resolution fallback, or Escape. No permanent preference writes during detection.
- Results show median/P90 milliseconds and actual requested percentages. Recommend highest percentage whose measured P90 is at most 12 ms; if none meets that provisional budget, recommend fastest measured P90 with warning. Recommendation changes the editor draft only, and requires explicit save/apply. This is a current-scene/precision estimate, not a benchmark of every LOD or all possible worlds. Native GPU measurements and visual acceptance remain outstanding.
- NeoForge compileJava, compileTestJava and jar succeeded; 9 targeted core mains and both existing adapter input probes passed. Benchmark unit test covers custom preset order, warmup, tail statistics, recommendation, instability, fallback, timeout and cancellation. DADM unavailable; EADM isolated worktree; prior results retained. Next UI-08 mapbook UI, then full isolated game acceptance including framebuffer and actual GPU performance, teleport and all new interactions. No official deployment/save changes.

## Sixteenth slice: UI-08 atlas reader and geographic index

- Recovered all previous uncommitted atlas edits after EADM reconnect. Reader uses V5 theme chrome and navigation, clickable page-number index with 25 cells in geographic order, locked-page status, per-page survey/color progress, direct jumps restricted to purchased pages, resource cards and close button. Marker hit boxes are cleared on page changes and removal; held book validated before navigation or annotation edits.
- Existing physical atlas binding, page order and aperture, ink/pigment/glow ledgers, compass, upgrades, owner configuration and server-side annotation actions retained. No gameplay or geographic data format changes.
- NeoForge compileJava/compileTestJava/jar succeeded; nine core regression mains passed including 11,346 reader layouts, 875 index layouts, 25-page coverage, marker/region annotations, ink, glow, pigment, resource rules and quality benchmark. Real game rendering, book index interaction, and comprehensive V5 acceptance remain pending. DADM unavailable; EADM isolated branch only. No formal deployment or save changes.

## UI-09 core regression checkpoint 1

Candidate source commit ac59ec1, built NeoForge production JAR, all core test sources compiled against it. The standard verify-v4-core.sh selection contains 128 executable *Test.java mains. On EADM, executed the first 40 sorted by full source path (ActiveChunkSchedulerTest through MapBookInkTest), split into two batches of 20: 40 passed, 0 failed. Remaining 88 standard suites have not yet been run in this comprehensive pass (some passed earlier targeted runs). Resume at sorted offset 40, using the same JAR and compiled tests; standard scale arguments are 16 64 for ScaleTest and 1 1 64 unique for ShardScaleTest. No live Minecraft world was launched. UI-08 code is committed and pushed; native game acceptance, performance checks and candidate delivery remain pending.

## UI-09 core regression checkpoint 2 — complete

All 128 standard executable core suites have now passed against the ac59ec1 production JAR (SHA-256 58e69027817622268cb2db466d1f038d170cbfb38bd61410e5f62cbc9261a4eb). Batch 3: 22/22; batch 4 initially 21/22; batch 5: 22/22; batch 6: 22/22. The sole failing assertion was a stale V2 format expectation in MarkerCategoryTest: set-all-hidden now persists the custom-category default in V3. Corrected the test to assert V3 semantics and added a separate real V2 builtin-only filter roundtrip. Recompiled and reran that suite successfully. No production behavior modified in this pass. Final result 128/128, zero remaining failures. Standard scale-test arguments used; these are regression fixtures, not maximum-scale benchmarks. Native game acceptance is separate; existing QA probes require a disposable BenchWorld copy and launcher. DADM unavailable; EADM isolated environment. No live player save or formal pack modified.

## UI-09 native-client acceptance harness prepared

- Added QA-only `scripts/qa/v5/V5AcceptanceQa.java`, Gradle init task, preparation script and guarded launch script. The hook is compiled separately and injected only into a disposable instrumented copy of the candidate JAR. Verified the normal production JAR contains zero `V5AcceptanceQa.class` entries while the QA JAR contains exactly one.
- Prepared `D:\\games\\hmcl\\cartograph-v5-ui-qa` as a separate full-pack copy from the pre-existing disposable `cartograph-dev8-runtime-qa` fixture. Copied its `cartograph-dev8-probe` save to `cartograph-v5-acceptance` (37 region files); 37 non-Cartograph mod JARs are hard-linked read-only, V3.1 Cartograph is omitted, V4 candidate is separately copied and instrumented. No source instance, original test save, formal pack, or player save was modified.
- Automated in-game stages are ready: map open/terrain readiness, actual non-native render target, display panel to quality editor, four-preset GPU benchmark and results/recommendation, map pan/zoom, server-validated surface teleport, atlas 25-position index with purchased-page gating and direct jump, marker/region manager screens, screenshots. Manual physical Ctrl+drag and multiplayer tests remain separate.
- Verified production compileJava/compileTestJava/JAR, separate QA hook compile, both existing panel probes (24 panel input/layout scale combinations and actual marker-category layer input) all pass. PowerShell prepare/launch scripts parse successfully. The launch guard was exercised and correctly refused to start a second client because an existing Minecraft singleplayer process was running (PID 12880 at the time); no game process was stopped or interacted with.
- Current blocker: wait until the existing Minecraft client is closed, then run `scripts/qa/v5/run-v5-acceptance.ps1`. Inspect the generated `v5-*.png` screenshots and QA log. After native acceptance, still run physical Ctrl+left-drag/focus checks, multiplayer/dedicated-server permission tests, matched full-pack GPU baseline, fix any findings, then build and deploy a candidate. No formal deployment yet.
