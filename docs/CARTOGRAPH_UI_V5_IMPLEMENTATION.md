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

## UI-09 native-client smoke passed (2026-12-07)

- Rechecked process ownership: launch guard detected a running client, but the PID matched the isolated QA instance's process record. No user intervention or process termination was required. The QA client stopped normally after each run.
- First run reached real map rendering, 75% framebuffer (960x540 on 1280x720), four-preset benchmark, pan/zoom and integrated-server teleport. It failed at atlas entry because the QA harness attempted to use the item while the world map was still open (the real openMap method correctly refuses to open a second screen). Fixed the harness to close the map before using the book and wait for the rendered editor/reader before screenshots.
- Successful rerun (08:28:51–08:29:03 local log time): NVIDIA RTX 3050 Laptop GPU, 1280x720; native map visible; resolution PASS; all four real preset samples collected; recommendation UI opened and draft cancelled; pan/zoom PASS; surface teleport request/ack PASS at the player's current XZ (not proof of long-distance movement or unloaded target handling); 3-page atlas opened, 25 index positions, 3 selectable pages, locked fourth page, direct jump to page 3; marker/region manager entry PASS; terminal V5-QA PASS and QA process exited.
- Current 4-block LOD real map draw timings (median/P90 ms): HIGH 125% 4.795/6.279; BALANCED 100% 3.114/4.688; SMOOTH 75% 4.113/5.901; LOW 50% 3.520/6.189. Recommendation HIGH since its P90 is below 12 ms. Results are for this scene only; timings are not a game FPS comparison or a claim that resolution reductions necessarily improve every workload.
- Inspected five distinct native screenshots: map, quality editor, quality result, atlas reader and geographic index. Map is a limited snow-biome test fixture, not proof of whole-world coverage. Manager entry passed but the original harness grabbed both manager screenshots before a rendered frame, duplicating the previous index screenshot. Added separate six-tick render stages for manager evidence; requires next native run. Existing core 128/128 evidence unchanged. Formal pack and player saves untouched. DADM still unavailable.
- Remaining: distinct manager screenshot capture and full marker/region editing interaction, physical Ctrl-drag/tilt/focus, actual displacement and unloaded/denied teleport cases, dedicated-server compatibility, matched GPU baseline, final candidate packaging. No user action required at this checkpoint.

## UI-09 extended native annotation acceptance — PASS (2026-12-07)

- Expanded the QA-only native hook through stages 0–46: separate rendered manager screenshots, custom category create/rename/delete with migration, train icon search/selection, marker editor save/edit/delete, restore/purge through client state, four-point polygon drawing via right-clicks, actual vertex drag and save, region manager search, delete and state-driven restore/purge. Unique fixture names; all QA-created annotations were purged at successful completion. Some editor screens are constructed directly and restore/purge use client state rather than clicking every trash-list control; no claim of full physical input coverage.
- Improved atlas index visuals based on the preceding screenshot: unlocked pages have accent borders, selected page has a double outline, locked pages have a small rendered lock silhouette. No changes to page ownership or resource mechanics. Verified in the new native screenshot.
- Candidate JAR SHA256 A30EBB05E28C5B9E6B1BC4093FAF5C7E4141CBBBA4076AD542BD0208D0AAAB69; compileJava, compileTestJava, jar, compileV5AcceptanceQa passed; eight targeted core suites and two panel probes passed. Production JAR contains no QA class; isolated JAR has one. Previously completed 128 core regressions were for the preceding production JAR; this round reran the eight relevant suites after the small atlas styling change.
- Native isolated client PID 27608 (08:42:25–08:42:57 local log time) reached terminal V5-QA PASS; confirmed normal save/shutdown at 08:43:00 and no remaining QA process. Native resolution, benchmark, pan/zoom, same-location server teleport, atlas navigation and manager entries passed again. New ANNOTATION PASS and REGION PASS confirmed. Thirteen distinct screenshot hashes recorded in the QA directory; inspected atlas index, marker manager, region draft, region search screenshots. The test fixture has sparse snow-biome coverage; not a visual test of all terrain types. Region search footer still uses obsolete rectangle wording and should be corrected in final visual polish, as should search input styling consistency.
- Launch guard initially blocked a separate active singleplayer client PID 21164; a later check found zero active games and the isolated client was prepared/launched, another client started concurrently. No other process was killed or manipulated. DADM still unavailable; no user action needed for this successful run. Formal pack and player saves untouched.
- Remaining native acceptance: Ctrl+left-drag/tilt and 2.5D region rendering, distant/unloaded teleport and denied/dedicated-server cases, narrow window/other theme visuals, matched GPU baseline, final polish and candidate packaging. No formal deployment.


## UI-09A pointer lifecycle and camera acceptance continuation

- Fixed stale map/panel/region-vertex pointer capture on window focus loss, screen reinitialization and removal. Discard unfinished vertex drag previews rather than committing them on focus loss. Updated obsolete two-corner region hint in both languages.
- Extended isolated native QA with modifier-injected screen dispatch for Ctrl-left orbit, both angle changes, mouse release, unbound middle button, simulated Minecraft window focus loss, automatic annotation lift and animated return to flat. This does not synthesize actual OS keyboard/mouse or OS focus events. Native execution remains pending.
- Launch guard detected another Minecraft process (PID matched the existing QA process record); no game process, QA JAR, formal pack or save was changed. DADM connection failed, EADM isolated worktree used. Remote multiplayer map opening still depends on integrated-server presentation; the remote teleport payload is not proof of a working remote map UI. Do not claim dedicated-server end-to-end acceptance.

- Subsequent inspection of the isolated QA log confirmed V5-QA ORBIT PASS (yaw 18, elevation 54), CAMERA TRANSITION PASS, and V5-QA PASS all stages completed at 09:02:31 local time. The screenshot v5-map-tilted.png was written at 09:02:22. This run used the 09:00 build, prior to the final init/removal cleanup; actual physical modifier/focus, annotation occlusion/hit and visual inspection remain open.

## UI-09B native teleport acceptance

- On 2026-12-07 09:17 local time, the isolated full client acceptance run reported V5-QA PASS. The final lifecycle cleanup from 1c81d6e also passed the camera/orbit tests.
- Server preflight proved the target (1528,10312) was persisted FULL but not loaded, and the distant absent target had neither a loaded chunk nor disk data. Real network requests returned NOT_GENERATED, OUT_OF_BOUNDS and UNSAFE respectively, kept the player stationary, and the absent target remained unloaded and absent on disk.
- The successful surface teleport actually moved the player 1091.652875 blocks to (1528.5,73,10312.5). Server-side checks confirmed solid support, dry feet/head/support and no collision. Captured rejection and landing screenshots. This is an integrated-server test, not dedicated multiplayer acceptance.
- No snapshot of all surrounding chunk statuses was taken before this run. The absent-target rejection is verified, but successful teleport's vanilla chunk-ticket loading and subsequent player view-distance generation must not be conflated with proof of no surrounding terrain generation. The fixture is now at the far target; reset its starting position in the disposable world before repeating this fixed-target suite. No formal pack/save changed.

## UI-09C themed search fields

- Replaced the remaining vanilla black-background fields in region search, category picker, category manager, marker icon picker and RGB hex input with a shared V5TextField, retaining native EditBox editing, focus and cursor behavior. Uses V5 theme paper/border/text colors and an inset text area, including focus from the outer field edge.
- QA extended to cycle and capture the three themes, focus the region search through the screen click handler, and alternate known teleport fixture coordinates to avoid needing a manual position reset. Compilation passed; new visual/interaction changes still need game acceptance. No gameplay or core map changes.

## UI-09C native theme regression and UI-10 preview checkpoint

- The isolated full-pack client completed V5-QA PASS at 09:25:24 local time on 2026-12-07, on the production code from 26d0e5d. Theme cycle and themed region-search edge focus checks passed; forest/slate/earth region-manager screenshots were created. The original marker/icon/category/region editing flows and far unloaded FULL teleport back to (2587,83,10046), moving 1091.896 blocks, also passed. Screenshot contents have not been visually reviewed.
- Compiled 148 core test sources, executed all 128 standard executable suites against the exact production JAR (standard scale args). 128/128 passed, zero failures. SHA-256 C13D3C7A8BA13C2F30B0E8CA05E8E10DB9C9848681006C5804C12C19F0C2AC2A. Checked no V5AcceptanceQa class in production JAR.
- Staged a non-final RC1 preview at D:\games\hmcl\cartograph-v5-ui-qa\candidate\Cartograph-V5-RC1-preview.jar with README and regression results. Verified identical SHA-256; internal mod version metadata unchanged. No official instance/save changes. Roll back using the old JAR plus full backed-up save/config. Outstanding: actual screenshot inspection, narrow/GUI-scale, physical input, raised annotation hit/occlusion, successful teleport surrounding generation, dedicated multiplayer permission and baseline performance. DADM still unavailable; EADM used.

## UI-09A/C narrow and marker hit acceptance

- Native isolated full-pack QA at 10:00:33 local time 2026-12-07: PASS all stages. The production JAR remains the exact previously verified 128/128 build. Both managers passed widget-bounds checks at logical 320x180, effective scale 1.3333, and their screenshots were visually inspected with no obvious clipping in the empty-list fixture. Populated narrow lists and other screens are not covered by this assertion.
- Created a real QA marker away from the player, rendered in flat and 45-degree raised modes, then right-clicked its actual drawn icon through V4MapScreen.mouseClicked. Both context menu targets identified that marker. The two screenshots visibly show the flat icon and raised icon/label. The test does not establish every occlusion case or floating-region-name hit behavior.
- Reviewed forest/slate/earth, icon selection, region draft/editor, quality editor/results and atlas index screenshots. No obvious control clipping at captured dimensions. Flat and tilted terrain screenshots still exhibit pre-existing sparse/striped terrain presentation; this is not a performance or terrain-rendering quality claim.
- Current render benchmark (LOD 2, 125/100/75/50 percent) P90 7.97/5.49/5.15/6.78 ms, respectively. Not a matched V4.6 benchmark or game FPS. Existing RC1 preview is ready for controlled single-player user acceptance. Dedicated multiplayer map is not supported by the current integrated-world architecture. Physical OS input, representative region occlusion, successful teleport neighboring generation and matched baseline remain open; do not block a controlled preview on these, nor claim they passed.

## UI-10 controlled single-player acceptance deployment

- Staged a physically independent manual preview instance at D:\games\hmcl\cartograph-v5-rc1-preview using the disposable QA fixture, with 38 copied mod JARs (one clean Cartograph preview), 38 region files, independent config/save/cache/native files. No hardlinks created, no official instance/save changes. Production SHA-256 remains C13D3C7A8BA13C2F30B0E8CA05E8E10DB9C9848681006C5804C12C19F0C2AC2A.
- Start-V5-Preview.cmd invokes the copied start-v5-preview.ps1, using existing local launcher arguments in memory, redirecting gameDir, quickplay world and native paths, checking JAR hash and isolated marker, rejecting a concurrent Minecraft process, and omitting the QA flag. ValidateOnly passed; this does not establish a fresh manual preview startup. Chinese user acceptance instructions and regression evidence are staged alongside the launcher. The preview does not automatically close the client.

### Manual preview clean-JAR startup smoke

On 2026-12-07, the independent manual preview was launched at 10:09:18 local time and reached the copied singleplayer world at 10:11:06, with player login at (1528.5,73,10312.5). PID 10796 responded to the OS; no automated V5-QA stages appeared. Startup used the previously SHA-256-verified clean production JAR. The client was deliberately left running, no other client was stopped. This proves startup and world entry rather than physical-input acceptance. No manual user action is necessary to reach this checkpoint.

## RC1 release metadata packaging checkpoint

On 2026-12-07 the original environment retained a stale writer-operation guard after normal release/reacquire. The agent created a separate managed worktree from pushed b49fa32, without migrating dirty files or touching the original checkout, and reapplied the release-only Gradle configuration. Build with --offline -PcartographV5Rc1=true jar succeeded. The default development artifact naming/version remains unchanged by design. The release artifact is Cartograph-V5-0.5.0-rc1.jar, mod ID cartograph_v4_dev, display name Cartograph V5 (Release Candidate 1). ZIP entry SHA-256 comparison against the exact 128/128 and full native QA tested preview showed only META-INF/neoforge.mods.toml differs. No QA class. SHA-256 E344C54BFDE97A01745BC569FF4BF89A2D13502F9A212B9462F8061C0C718C5F. Staged alongside the prior preview under D:\games\hmcl\cartograph-v5-ui-qa\candidate. The running manual preview and official installation were not touched. No new RC metadata startup test yet; earlier clean preview startup and regression evidence applies to identical executable payload, not to a separately launched RC JAR. Remaining limitations: successful teleport surrounding generation, complex region occlusion and matched baseline performance; dedicated multiplayer map not supported. No mandatory user action to build the RC.


## RC2 first implementation: zoom-linked model detail and typography

User clarification: model precision is independent of framebuffer resolution, increases on zoom-in and decreases on zoom-out. Each preset exposes an independently editable/resettable target screen-space cell size (1–8 logical pixels; defaults HIGH 2, BALANCED 3, SMOOTH 4, LOW 6). Balanced retains the original 3px policy. Projection uses ceil(log2(targetPixels/effectiveScale)), clamped by existing LOD and page limits; it never generates terrain or changes archive coverage. Preferences V8 stores custom targets; old preference formats remain readable, and V7 remains writable when model targets equal defaults. Benchmark now replans each preset at the same current camera, uses that plan's LOD-specific resolution, includes page preparation in measured time and prioritizes finer measured LOD under the existing 12ms target. Current implementation tests one view, not all zoom/angle combinations; multi-scene benchmark and native visual regression remain open.

Typography root cause confirmed in NeoForge source: EditBox.textShadow defaults true, and centered text helpers draw shadow, unlike the V5 labels. Disable input shadow and use a shared no-shadow centered-text path for display values. Actual visual verification remains open.

Built the changed implementation JAR and ran MapRenderQualityTest (incl. zoom-linked LOD at nine zoom levels, flat and 45-degree views, target bounds, independent settings and V7/V8 roundtrip), MapQualityBenchmarkTest and MapPreferencesTest (800 roundtrips), all passed. The other user feedback items (HUD, unknown data, approximate label prefix, display panel placement, color picker, modal layering, icon and region style) remain RC2 work. No deployment to the running preview or official pack.


## RC2 UI cleanup and custom color picker implementation

- Removed toolbar subtitle and made close/center controls icon-only with hover help, keeping their original actions. Reopen settings at the map header rather than reusing the stale tool-row/drag position. Unknown HUD text now distinguishes pointer outside map vs absent surface, preserves exact flat X/Z when height is missing, and omits unavailable biome. This is a presentation fix, not proof that all underlying biome data is available.
- Structure and region name prefixes no longer display "~"; approximate geometry metadata is not changed. A separate approximate-location detail affordance remains to be added if needed.
- Fixed nested modal composition: parent render and flush, clear depth only (preserve color), then dimmer and current screen. Previously a parent editor used z=300 while its child's dimmer was at z=250 and its child content also at z=300; that explains possible parent text showing through. Shared by the annotation editor and color picker.
- Replaced swatch-only picker with HSV saturation/value area and hue drag, exact hexadecimal and RGB input, 20 swatches, preview, validation and transactional apply/cancel. Uses native text editing and shared modal composition. Source code and QA compile successfully. Targeted core suites MapHudLayoutTest (264 legacy size/diagnostic cases plus V5 layout), MapRenderQualityTest, MapQualityBenchmarkTest, MapPreferencesTest (800 round trips) passed. Added a native client test through the real marker color button, validating HEX/RGB, invalid inputs, HSV dragging and applying a custom value, with screenshot capture. The isolated QA instance launched, but the new native result and screenshot were not available at this checkpoint.
- No official game or save modifications. No claim of real-game visual acceptance yet. Remaining work: visual checks, style-specific annotation renderer, benchmark multi-scene evaluation, final RC2 packaging and regression.


## RC2 annotation visual strategy, first pass

Previous isolated QA completed all stages at 11:35:07 on 2026-12-07, including custom color HSV drag, invalid HEX/RGB, apply, and actual marker hit/teleport. Fixed-view benchmark actual LOD 1/2/2/3 for HIGH/BALANCED/SMOOTH/LOW, P90 8.5074/5.7715/5.4747/6.5385ms. This is evidence for the preceding build, not the new visual pass.

Added MapAnnotationStyle for source-neutral hand/satellite icon ink, contrast halos, label ink and region tones. The atlas retains original UI/player masks and adds deterministic hand stroke masks plus matching alpha dilation halos, without opaque rectangular backing. Both authored markers and detected structures use the same icon helper and continuous lift/tether; hit bounds for manual markers remain at the rendered icon. All map name labels drop rectangular backgrounds, use fine contrasting contours and hand-style italic text. Flat regions use translucent satellite fills and precise thin outlines or hand-style world-position color wash and bounded irregular strokes. Authored geometry, editor vertices and persisted color are unchanged. Existing raised terrain boundary mesh remains intact; more authentic hand-drawn cartography and representative 2.5D style checks remain open.

Production implementation compiled. MapAnnotationStyleTest (54 distinct hand masks plus determinism/transparency and world-space wash), MapIconsTest (56 icons), RegionFillTest (38 triangulations), MapHudLayoutTest (264 combinations) passed against the new JAR. New native screenshots/visual evaluation have not yet been performed. Further checks: mixed structure/manual marker views, flat region wash and contrast, steep terrain occlusion, native font rendering (including Chinese italic support), and performance of new label pass. No official game deployment.


## RC2 raised region style and native visual coverage

2.5D region boundary and draped surface fill now use MapAnnotationStyle as well as flat regions. Include style in mesh cache identity so switching hand/satellite updates the existing geometry without changing authored region data or terrain occlusion. RegionSurfaceFillTest, RegionDrapeTest and MapAnnotationStyleTest pass against rebuilt production JAR. Expanded native QA with same-marker hand/modern hit checks and screenshots, and saved-region screenshots in satellite flat, hand flat, hand raised views. QA compiles and the disposable instance launched at 11:49:44, PID 23108; results not yet confirmed at checkpoint. Inspected previous native color-picker screenshot: no visible parent coordinates piercing the picker; custom color #34AB76 and RGB 52/171/118 correctly shown. Hand visual quality and final RC2 acceptance remain open. No change to official installation.


## RC2 hand-drawn region visual refinement

Native screenshot review of the first style pass showed that the hand-style wash was too faint against the parchment map and the outline's single midpoint bend looked almost rectangular. Strengthened the translucent watercolor wash (76/255 alpha, with restrained world-anchored color variation), darkened the hand-ink edge, and replaced the single kink with a deterministic multi-segment brush line. Endpoints stay exact; the line is anchored to world coordinates and segment count is capped at 8 based on screen length to bound per-frame GUI work. Satellite fill and crisp border remain unchanged. Expanded style tests for exact endpoints, deterministic bounded offset, degenerate edges and style-specific fill alpha.

The previous complete native QA run passed every stage, including actual remote teleport to a saved FULL unloaded chunk (player moved 1091.9 blocks), rejection of absent chunks without adding disk/load data, out-of-bounds and unsafe landing rejection, plus 2D/2.5D marker/region rendering. After this final hand-style-only visual adjustment, production build and focused 9-class regression pass; a second native screenshot run is currently deferred because a separate Minecraft process was detected at 12:06:55 and was deliberately left untouched. No formal player instance or save was changed.


## RC2 build and repeatable marker fixture

RC2 production metadata now uses 0.5.0-rc2 via -PcartographV5Rc2=true, leaving default development and RC1 options and mod ID unchanged. RC2 production SHA256 B5A4B8C17BF16CDE3FE93D6EDE75E281E19D08EB594B41FDD86E738987796BDD, copied and verified under D:\games\hmcl\cartograph-v5-ui-qa\candidate. No QA code in production. Benchmark has a 45s per-preset and 180s overall bound; all stable warmup and sample requirements retained, partial results cannot recommend. Focused tests passed slow-frame and stalled-preset scenarios. Native RC2 benchmark passed on 2026-12-07 12:55:39 (P90 HIGH 11.847ms, BALANCED 5.496ms, SMOOTH 8.596ms, LOW 8.858ms; actual LOD 1/2/2/3). Native run proceeded through teleport, atlas and color picker, but failed stage 64 waiting for a drawn marker. Read-only inspection of disposable markers.cv4 confirmed two QA markers at 1560,73,10328, a collision in the repeated QA fixture. QA now selects a position separated from existing markers and logs visibility/placement diagnostics on delay. No existing marks deleted, no production collision rule altered. QA rebuild succeeded. Full native repeat and hand-region visual review still required. No multi-scene benchmark or final deployment claim.


## RC2 three-view performance calibration

The previous RC2 candidate remains unchanged (SHA256 B5A4B8C17BF16CDE3FE93D6EDE75E281E19D08EB594B41FDD86E738987796BDD). A new separately archived build adds a three-view benchmark: current camera, higher-detail flat view, wider 45-degree raised view, all centered on the same location. Each of four presets is measured in each view with its actual budget-constrained LOD and independently selected framebuffer resolution. Each stage resets readiness counters, requires the existing warmup and stable samples, and has a 45s stage and 180s global timeout. The summary reports ranges of actual LOD/resolution and worst median/P90 across views; recommendation requires all 12 measurements and considers the worst P90, with fastest worst-case fallback if no preset meets 12ms. Original camera is restored on completion/cancellation; benchmark views are temporary. No active terrain generation is introduced. Results characterize these views, not every possible terrain or whole-game FPS.

Production and QA compilation succeeded; MapQualityBenchmarkTest (three-scene sequencing, rejection of a slow scene and partial recommendations), MapRenderQualityTest and MapPreferencesTest (800 round trips) passed against the newly built production JAR. Production metadata remains RC2 and QA class is absent. Separate artifact D:\games\hmcl\cartograph-v5-ui-qa\candidate\Cartograph-V5-0.5.0-rc2-multiscene-preview.jar, SHA256 35A0A6CDAC03D4DF9EABF2387EA25F1514FEC15E84F240415FA91F034F0DBF2D. Native three-view measurements, camera restoration, marker-fixture rerun and visual screenshots are pending; user Minecraft PID 9456 was active and deliberately left untouched. DADM remained unavailable. No primary instance or save changed.


## RC2 multiscene full core regression

Compiled all 149 core test/probe sources against the exact archived multiscene production JAR (SHA256 35A0A6CDAC03D4DF9EABF2387EA25F1514FEC15E84F240415FA91F034F0DBF2D). Re-ran the previous 128-suite regression list plus MapAnnotationStyleTest: 129/129 passed. Two parameterized scale programs initially failed because their arguments were omitted; corrected with ScaleTest 16 64 (256 chunks, coverage 65536) and ShardScaleTest 1 1 256 fresh (4096 chunks, coverage 1048576, no source reads on persisted overview reopen). The larger 16-shard-edge trial timed out and is not claimed as a pass. Final corrected regression report archived as RC2-multiscene-core-regression.txt alongside the candidate. Added compiled native QA assertions for restoration of both the camera and quality preferences after accepting the benchmark recommendation into the draft then cancelling the editor. Still pending actual three-view render results, repeated marker-hit acceptance and latest visual screenshot review. No new production changes, old candidate untouched. No official game or save changed.


## RC2 independent manual preview delivery

2026-12-07: prepared D:\games\hmcl\cartograph-v5-rc2-preview from the idle, already isolated RC1 manual preview, copying config, one disposable world, required native libraries and mods as independent files, excluding session.lock and original Cartograph JAR. Installed the exact 129/129 core-regression multiscene RC2 candidate (SHA256 35A0A6CDAC03D4DF9EABF2387EA25F1514FEC15E84F240415FA91F034F0DBF2D) as the only Cartograph JAR. 38 mods and 38 region files; no linked mod/save files. Start-V5-RC2-Preview.cmd uses the existing hash-checked launch script with RC2 identity, validates local launch arguments without exposing credentials, and refuses concurrent Minecraft clients. ValidateOnly passed; original RC1 JAR hash unchanged. Copied regression report and Chinese acceptance instructions. No launch occurred because another Minecraft process remained active; this is a ready-to-launch manual preview, not a claim of final native QA or official pack deployment. Remaining acceptance: actual 12 multiscene measurements, camera restore, marker hit fixture and visual review. DADM unavailable; EADM used without interrupting the user's game.


## RC2 final native QA preflight

Confirmed DADM unavailable and EADM user Minecraft PID 9456 still active; do not terminate or modify it. Prepared the idle disposable QA folder with independently copied native libraries, updated the QA launcher to redirect native paths, reject source-instance paths and offer ValidateOnly before its existing concurrent-client guard. Updated fresh QA preparation to copy natives as well. Staged the exact archived multiscene RC2 JAR plus the compiled current V5AcceptanceQa.class. Compared every non-directory ZIP entry with the 129/129 production artifact: identical except the single added QA class. Backed up previous instrumented JAR. ValidateOnly passed without starting a process. No production code changes and no repeat of completed core tests. Final native QA requires a free game client slot or a separate accessible test machine. User can save and exit normally; no restart, admin action or manual install needed. Automatic QA launch remains guarded, and final PASS has not been observed.

## RC2 final native QA and preview handoff

On 2026-12-07 at 16:50:12 China Standard Time, the isolated EADM client logged `V5-QA PASS all stages completed` with Minecraft 1.21.1, NeoForge 21.1.265, an NVIDIA GeForce RTX 3050 Laptop GPU and a 1280×720 window. The production candidate is `Cartograph-V5-0.5.0-rc2-multiscene-preview.jar`, SHA-256 `35A0A6CDAC03D4DF9EABF2387EA25F1514FEC15E84F240415FA91F034F0DBF2D`. The installed QA JAR has the same 460 production entries plus `V5AcceptanceQa.class`.

All 12 client measurements completed. P90 timings in the table are in milliseconds.

| Preset | Current view | Detailed 2D | Wide 45° | Actual LOD range | Render scale |
| --- | ---: | ---: | ---: | ---: | ---: |
| High | 6.26 | 4.95 | 6.10 | 0–4 | 100–125% |
| Balanced | 6.98 | 3.06 | 5.13 | 1–4 | 90–100% |
| Smooth | 5.16 | 2.83 | 4.25 | 1–4 | 70–75% |
| Low | 7.53 | 3.10 | 3.95 | 2–5 | 50% |

The results screen recommended High. The benchmark restored the original camera, and cancelling after adopting the recommendation into the draft preserved the original quality settings. The new fixture placement passed marker picking in both 2D and 2.5D with the existing markers present.

Reviewed `v5-rc2-region-satellite.png`, `v5-rc2-region-hand.png` and `v5-rc2-region-raised.png` from this run. The screenshots show the thin satellite boundary, watercolor fill and irregular ink boundary in 2D, and a visible raised label tether at 45°. Region and marker management, the color picker, the atlas, and teleport checks completed in the same automated run. The saved unloaded target moved the player 1091.9 blocks and the rejected absent target remained absent.

The independent production preview loaded its copied single-player world at 16:53:42. Launch it with `D:\games\hmcl\cartograph-v5-rc2-preview\Start-V5-RC2-Preview.cmd` and open the map with `M`. The candidate note and preview instructions record this acceptance result.

Physical mouse gestures, broader steep-terrain visual coverage, and a matched performance comparison with V4.6 RC2 remain open.

## RC2 supplemental acceptance on EADM

On 2026-12-07, a disposable RC2 client received Ctrl and left-mouse input through the Windows window queue. GLFW reported both pressed, and the map HUD and camera changed from 0° yaw and 90° elevation to 6.30° yaw and 83.925° elevation. The camera remained fixed after releasing the buttons and moving the pointer. This validates the Windows-to-client input path with injected events. Physical device feel remains to be checked.

Compared the published V4.6 RC2 JAR (SHA-256 `325C79BF89A1763E255973C740352B47E286329B3D520B97EF24962BE43421C5`) with the archived V5 RC2 multiscene JAR. The cold fixtures had matching SHA-256 for 448 shared files and each used one verified Cartograph JAR. Both runs used the same saved world, the same observer, the RTX 3050 Laptop GPU, a 1024×640 window, render distance 12, simulation distance 8, a 60 FPS cap and VSync disabled. After 30 seconds of warmup, each client recorded three 20-second windows and exited with saved worlds.

| Client frame interval phase | V4.6 mean (ms) | V5 mean (ms) | V4.6 P95 (ms) | V5 P95 (ms) |
| --- | ---: | ---: | ---: | ---: |
| World before opening map | 27.16 | 36.52 | 48.84 | 73.21 |
| Map open | 32.66 | 41.98 | 82.72 | 97.86 |
| World after closing map | 28.27 | 26.83 | 74.07 | 55.92 |

The V5 run resumed from its untouched fixture after correcting the summary parser and retaining the completed V4.6 log. A visual probe ran between the two clients. The observed cold run had higher V5 frame intervals with the map open and lower intervals after closing it. The world phase and integrated-server load also varied. A reversed-order repetition and a warm-cache comparison remain open.

The cold terrain probe initially included an unavailable height and produced blank tilted captures. A subsequent warmed run identified a valid boundary at world `(2555, 10031)`, with surface heights Y=82–92 and a maximum change of 9 blocks between neighboring samples. The final probe targeted that measured polygon directly and captured `v5-steep-satellite-2d.png`, `v5-steep-hand-2d.png`, `v5-steep-hand-45.png` and `v5-steep-satellite-30.png`. The client passed and exited normally. The two tilted captures show region borders and fill on visible terrain, with `Region edges 20 | fill 473` in both renderer diagnostics.

The screenshots retain a strip of missing terrain through the polygon. The center sample lies in chunk `(159, 626)` in `r.4.19.mca`. The saved chunk is `minecraft:full` and the production decoder returned 256 valid surface columns. The copied Cartograph shard had no entry at the center for LOD 0–2, while adjacent reference points returned terrain. The live log recorded 84 queued dirty chunks and archive discovery still in progress, with zero source errors. Full terrain visibility at this location remains pending a recheck after acquisition settles.

The final captures are in `cartograph-v5-terrain-qa` and the read-only evidence is in `terrain-gap-archive-check` under the supplemental lab.

The lab under `D:\games\hmcl\cartograph-v5-rc2-supplemental-20261207` retains the compared fixture manifest, raw logs, `pair-ab\version-pair-result.json`, the two native-input frames and the warmed terrain fixture. The candidate and preview JARs both verified against the archived V5 RC2 SHA-256.

## RC2 warm-cache reverse-order recheck

On 2026-12-07, EADM ran the original V5 RC2 candidate before the official V4.6 RC2 JAR. Both disposable copies used the same saved world and identical initial Cartograph cache. The fixture manifest matched 550 shared files, and the Cartograph JAR was the only input with a different hash. Both used the RTX 3050 Laptop GPU, 1024×640 client window, render distance 12, simulation distance 8, 60 FPS limit and disabled VSync. Each completed the six-minute warmup, three paired 20-second samples, and a normal save and exit.

| Client frame interval phase | V4.6 mean (ms) | V5 mean (ms) | V4.6 P95 (ms) | V5 P95 (ms) |
| --- | ---: | ---: | ---: | ---: |
| World before opening the map | 16.83 | 16.78 | 21.01 | 20.76 |
| Map open | 16.79 | 16.80 | 21.41 | 22.05 |
| World after closing the map | 16.78 | 16.77 | 21.36 | 20.67 |

The map-open P95 difference was 0.64 ms in this warm reverse-order sample, compared with 15.14 ms in the earlier cold pair. Both runs still had collection work outstanding when the map-open phase began. V4.6 reported 125 archive entries waiting for active chunks and 734 pending save reviews. V5 reported 93 and 808, respectively. Both had zero queued dirty chunks at that sample. The existing quiet-acquisition validator rejected both logs under its Overworld counter gate. The figures characterize the warmed runs with this workload.

Revisited the earlier coverage gap after the V5 performance windows. Both the 90° and 45° captures use the original center `(2555, 10031)` and show the prior strip filled, with the center reporting Y=84. Read-only archive checks on copies confirm three previously missing sampled chunks changed from zero known columns to all 256 known columns in both runs. This verifies recovery in the sampled area during the warmup and measurement. The first moment of recovery within that interval remains unmeasured.

The lab `followup-warm-ba` retains the input manifest, `pair-ba/version-pair-result.json`, the original game logs, `settled-gap-flat.png`, `settled-gap-raised.png`, and the point-by-point results under `gap-after-warm`. The released RC2 candidate and isolated user preview still match the original SHA-256.

## RC2 recovered footprint timing

On 2026-12-07, the isolated EADM client cloned the cache and saved world used for the warm-cache reverse-order recheck, before that warm run filled the gap. All seven source chunks in the earlier L-shaped gap independently decoded to 256 surface columns. Their Cartograph LOD 0 archive entries initially had zero known columns. The timing probe used the first playable client tick as time zero and opened the map after 75 ms at the original center. It recorded the first successful terrain pick each tick and read the real archive about every 500 ms.

| Chunk | First visible pick (s) | First archive read of all 256 columns (s) |
| --- | ---: | ---: |
| 158, 624 | 17.910 | 18.144 |
| 159, 624 | 19.005 | 19.202 |
| 159, 625 | 16.148 | 16.067 |
| 159, 626 (original center) | 14.222 | 14.139 |
| 159, 627 | 17.203 | 17.605 |
| 159, 628 | 19.104 | 19.202 |
| 160, 628 | 20.522 | 20.794 |

The full footprint was visible at 20.522 s and all seven chunks were observed complete in the archive at 20.794 s, with zero archive read failures. The final screenshot shows the filled footprint. After a normal save and exit with code 0, a separate read-only pass against a copied shard counted 256 known columns in each of the seven chunks. The launch records and screenshot are under the EADM lab directory `coverage-footprint-latency`, and the post-exit check is `closed-footprint-verified/footprint.txt` within that directory.

An earlier three-point timing run drew its last sampled point at 25.192 s and read its three complete chunks at 25.251 s. The final screenshot from that run still showed a black corner. Its copied archive confirmed chunk (160, 628) had zero known columns, which prompted the seven-chunk recheck. These times describe the copied world, map pose, and EADM run. The candidate and the installed isolated preview both retain SHA-256 `35A0A6CDAC03D4DF9EABF2387EA25F1514FEC15E84F240415FA91F034F0DBF2D`.

## 2026-12-10: broad viewport archive priority follow-up

On an isolated EADM worktree based on `96ed63b`, broad viewport focus now probes the camera-anchor Anvil region and its eight adjacent regions before the bounded directory enumeration. Already-probed paths are skipped during enumeration, so saved slots are not scanned twice and distant saved regions remain eligible. The existing near-view coordinate ordering, per-turn region scan cap, global authoritative discovery, and saved-only behavior remain unchanged. This addresses the directory-order priority issue, not a demonstrated reduction in the earlier seven-chunk native recovery time.

Compiled all core and test sources with `javac --release 21` via a source argument file. EADM passed ArchiveFocusBoundsTest (including the new broad-view anchor-first assertion), ArchiveFocusTest, ArchiveFocusBatchTest, ArchiveFocusBurstTest, ArchiveAutoTest and ArchiveReconcilerTest. Production native packaging and paired in-game timing remain to be verified. Existing RC2 binaries and user saves were not modified.

### 2026-12-10 follow-up packaging and exact-JAR verification

Built with Java 21.0.12.1, NeoForge 21.1.265 and Gradle offline (`-PcartographV5Rc2=true compileJava jar`). The production JAR SHA-256 is `B1E1FB682D78CEEAF66E5794CE46E1B3E8F145144E4BC4D62E6AE7580BF2EF92`; compared the SHA-256 of every non-directory ZIP entry against the prior multiscene RC2: only `ArchiveFocus$Cursor.class` differs. The independently archived binary is `D:\games\hmcl\cartograph-v5-rc2-supplemental-20261207\coverage-broad-20261210-new\Cartograph-V5-0.5.0-rc2-coverage-priority.jar`. All 11 exact-production-JAR test programs passed (six archive tests listed above, MapTileCoverageTest, MapPresentationTest, MapQualityBenchmarkTest, MapRenderQualityTest, MapPreferencesTest). The old RC2 binary fails the new broad-view anchor-first assertion (exit 1), confirming the test detects the actual changed behavior rather than only passing on both versions.

Prepared a separate copy of the verified seven-chunk fixture and a broad 0.2 pixels/block coverage QA probe. Minecraft 1.21.1 reached integrated-server initialization, but the test process disappeared after an execution/lease interruption before the first playable-tick probe event. No completed `COVERAGE-QA PASS`, clean save marker, native timing or paired comparison was observed. Treat this run as inconclusive, not a gameplay failure or a measured improvement. Its logs, prepared manifest and unmodified production artifact are retained in the lab directory above. Repeat on a fresh disposable fixture, with an execution lifecycle that survives tool-call limits, before replacing the existing RC2 or publishing a new release.

### 2026-12-10 managed-process broad-view native run

Replaced the short-lived exec invocation with an ADM-managed development process. Both arms were independently copied from `followup-warm-ba/seed`, verified all seven full saved chunks, and compiled the identical QA probe (source SHA-256 `A6367E52E880CCD4BD256704EE39B763545A5027874ADBBBB4AA24520295F065`). Both used a 1024×640 window, GUI scale 2, the same camera center and 0.2 pixels/block, render distance 12, simulation distance 8, 60 FPS cap, and the original saved player position. The new production artifact and baseline retained their previously documented hashes.

The new artifact completed with exit code 0 and `COVERAGE-QA PASS`, after a normal save. First playable tick is the timing origin. Map opened at 89 ms; all seven coarse terrain picks were available at 1946 ms (LOD 6), while all exact LOD0 columns were still absent at the preceding poll. Exact center completed at 12578 ms and all seven exact chunks at 21729 ms. Exact chunk observations in probe order: 18193, 19701, 13831, 12578, 18193, 20341, 21729 ms; zero archive-read failures. Coarse picks do not prove exact local coverage. The seven target chunks are near the player, so live acquisition may contribute; this run does not isolate the new broad-region ordering from normal capture. No comparison with the earlier 2.6 pixels/block run is valid.

The baseline arm was interrupted during resource loading by the concurrent-client guard (reported competing PID 21240); no playable-tick measurement was collected. No unrelated process was terminated by this test. Evidence retained in `coverage-broad-20261210-pair-new` and `coverage-broad-20261210-pair-old` under the EADM supplemental lab. The new run is a successful native smoke/coverage check, not proof of acceleration. A clean matched baseline and a distant saved-region target outside live capture range are still needed to quantify the priority benefit. No official installation or user save changed.

### 2026-12-10 distant saved-region native acceptance

The initial frozen fixture census found 7591 full chunks, 7540 with complete geography, 51 missing, 9884 proto chunks, and zero source errors across 37 region files. Selected seven independently decoded full chunks (2,1; 3,1; 4,1; 4,2; 5,2; 6,2; 7,3), each with 256 source columns and no complete LOD0 entry in the initial copied geography. The player remained near (2587,10048), about 10.3 km away from camera (72,40), beyond normal active capture range. Both test arms used the same source fixture and probe SHA-256 `899737882D0DAF3B26FB5BB476B23A54407C008FEAE525F85000BB8E4FCB7D1F`, scale 0.2, flat view.

The priority artifact passed on EADM: map opened at 55 ms from first playable tick, all seven coarse picks appeared at 1048 ms (LOD6), and complete LOD0 observations in the listed order were 19194, 16558, 14369, 13273, 6810, 6263, 12762 ms. Zero archive read failures. The managed process exited 0 and all dimensions were saved. Independent `DistantCoverageCheck` on geography copies confirmed initial 0/7 and closed-world 7/7 complete chunks. The post-exit census found 7627 full, 7571 complete, 56 missing, 9916 proto and zero errors. The source set changed during gameplay, so this is not a fixed-denominator global convergence measurement and the all-world gate has not passed.

The baseline arm again aborted before the first playable tick, because its concurrent-client guard detected PID 4576. No unrelated process was stopped. Therefore no native acceleration claim is justified yet. Raw evidence is retained in `coverage-distant-20261210`, `coverage-distant-20261210-new`, and `coverage-distant-20261210-old` under the EADM supplemental lab, including the initial and closed census, source check, per-point persistence check, and logs. Next: matched baseline when the client slot is free, followed by a frozen-source full-coverage convergence gate that distinguishes new generation from collection lag. No official JAR or user save was changed.

### 2026-12-10 fixed-source archive convergence gate

Added `FrozenArchiveConvergenceProbe` to the standalone core test sources. It requires an isolated marked geography copy, checks SHA-256 for every regular source file before and after, independently enumerates full/proto chunks and verifies the exact full-coordinate set is unchanged. It drives the real production `WorldIoService.archiveAutoBurst` scheduler until discovery and eligible work settle, closes the service, and checks persisted LOD0 coverage. Compiled against the exact optimized RC2 production JAR using Java 21. On EADM, independently copied the frozen 37-region seed and its geography into `frozen-convergence-20261210`. Results: before 7591 full / 7540 covered / 51 missing / 9884 proto; after 7591 full / 7591 covered / 0 missing / 9884 proto. Source hashes and coordinate set unchanged; no source errors; PASS, 5375 ms including drain, close and final census/hash checks (not native game loading time). This is a scheduler/coverage gate using the standalone test mapper, not the Minecraft registry/color adapter. It does not establish native global convergence or relative speed against RC2. The production artifact, official installation and user saves remain unchanged.

### 2026-12-10 baseline convergence and real region priority comparison

The original multiscene RC2 JAR also passed the fixed-source convergence probe on a separate copy of the same seed: 7540/7591 to 7591/7591 complete, 9884 proto, unchanged source hashes and zero source errors. Elapsed 12916 ms, but this baseline ran during native-client preparation and the previous 5375 ms optimized run was not a matched timing experiment. Neither timing establishes a speedup; the convergence probe drives background archive turns, not the changed focus cursor.

Added read-only `FrozenFocusOrderProbe`, using the exact old/new JARs against the same frozen 37-region input and a fixed broad focus of 65536 chunks (anchor 6,2, bounds -128,-128 through 127,127). Both returned 6876 unique saved header candidates, with identical sorted coordinate SHA-256 `b37dbf26410397e12541a720cfd745a6a1155657084884e8c35557e5aa5a9d4c`. The old cursor began at (-1,-1); new cursor began at the anchor (6,2). Target ranks (old -> new): (2,1) 6438 -> 44; (3,1) 6423 -> 29; (4,1) 6410 -> 16; (4,2) 6405 -> 11; (5,2) 6397 -> 3; (6,2) 6395 -> 1; (7,3) 6403 -> 9. This establishes the actual ordering improvement on real Anvil headers without losing candidate coverage; ranks include proto and cached slots, not decode counts or loading times. Raw reports `focus-order-old.txt` and `focus-order-new.txt` are in the frozen convergence lab.

Native baseline retry prepared a fresh independent fixture but did not launch because an unrelated Minecraft process (PID 27072) occupied the client slot. No unrelated process was touched. Native speed comparison and real-adapter full convergence remain outstanding. No production code, release binary or user save was changed in this round.

### 2026-12-10 completed native distant baseline comparison

The baseline retry finally acquired an independent EADM client slot and exited 0 after `COVERAGE-QA PASS` and normal save. It used the same original RC2 SHA-256, frozen initial save and distant probe as the optimized arm. The first playable tick is the timing origin. Original versus optimized: map open 61/55 ms; seven coarse picks 897/1048 ms; first exact chunk 5619/6263 ms; center exact chunk 9962/13273 ms; all seven exact chunks 17946/19194 ms. Both had zero read failures. Original exact observations in probe order: 17946, 13671, 10970, 9962, 6135, 5619, 9962 ms. The optimized arm took 6.95% longer to complete the seven targets in this single pair, so the demonstrated ordering improvement has NOT established a native speedup. These noncontemporaneous single runs do not establish a statistically reliable regression either. Do not market the change as faster. Baseline evidence: `coverage-distant-20261210-baseline-retry` in the EADM supplemental lab. Preserve both candidates; prioritize delivery of the already validated V5 feature set and actual coverage rather than repeatedly benchmarking a minor scheduling change. Real-adapter full convergence remains outstanding at that checkpoint.

### 2026-12-10 native initial-source full-coverage acceptance

Independently enumerated all 51 initially missing full chunks from the fixed seed (7591 full chunks, 7540 covered, 9884 proto). Created a fresh disposable client using the exact optimized RC2 artifact, with a QA observer derived from the prior coverage probe that polls all 51 targets every five seconds; no draw timing claimed. Real Minecraft registry/material adapter, natural capture and archive scheduling retained. Player remained near (2587,10048); camera centered near (72,40) at 0.2 pixels/block. All 51 targets initially had zero complete columns; first observed complete targets at 10153 ms, 45/51 at 25251 ms, 51/51 at 30299 ms from first playable tick. Zero read failures; native QA PASS and normal save/exit code 0. After closing, independent ArchiveCoverageProbe compared the original frozen source to copied persisted geography: 7591/7591, 0 missing, 9884 proto, 0 source errors, 100%. This passes the initial-source native coverage gate on this fixture.

Separate census of the final game save found 7797 full chunks, 7591 complete, 206 missing, 9985 proto, zero errors (97.3580%). The fixture generated additional chunks while playing, then shut down immediately after the initial-source gate; new-chunk convergence was not verified. Do not claim 100% of the final moving source set or a general performance guarantee. Evidence in EADM supplemental lab `native-convergence-20261210` (missing.txt, observer source, state.json, closed-fixed-census.txt, closed-current-census.txt). No production code or official save changed. Initial-source acceptance is complete; actual-use deployment and incremental capture validation remain.
