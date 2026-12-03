# V4.1 RC1 DADM warm QA (2026-12-03)

Product commit: b8cb53ad3a36fbb5404014ec3244772c14e29b2e. Baseline restored from verified visibility11 checkpoint (1f6bd8d). Product JAR SHA256 03DCEB0387315B2A887DAC0D2B7A37D0E446638D5CB5614EE8810479B2CBA6DB (EADM).

DADM environment env_d45286d6068436f8. QA-only source copy under build/v41-warm-qa/source; compiled Java 21 against matched NeoForge 21.1.265 client classpath. Full pack BenchWorld warm copy from prior warm11 run, not a byte-identical original pre-run snapshot. Intel HD 4400 hardware GL; isolated private display. Process proc_94e322e47e234fc0 exited 0. No changes to production pack.

Real map screen callbacks (not OS mouse input): settings open, scroll outside zooms, pan outside moves camera, scroll/drag inside does not move camera; PASS. QA instrumentation excluded from product source. Panel drag displacement itself still requires visual verification.

| case | visibility11 first ms | RC1 first ms | baseline exact/100% ms | RC1 exact/100% ms |
|---|---:|---:|---:|---:|
| open-local | 1017 | 1167 | 6968 | 9100 |
| remote A | 479 | 225 | 2364 | 2338 |
| zoom-out | 257 | 106 | 3987 | 1843 |
| zoom-in | 114 | 119 | 114 | 119 |
| remote B | 129 | 102 | 1851 | 3191 |
| return | 80 | 47 | 80 | 47 |
| reopen | 103 | 62 | 103 | 62 |
| rapid-pan-final | 23 | 25 | 23 | 25 |

All eight settled exact-ready, all six LOD2 oracle cases expected=drawn=262144 columns. First open and B exact completion slower: repeat under controlled starting snapshot; cannot declare full performance pass. 120-frame work p95 21.5ms, interval p95 504.8ms during loading/interaction; not proof of smoothness. Logs and eight screenshots in build/v41-warm-qa/{results.log,client.log,game/screenshots}. No continuous-frame flicker inspection yet.

Pending: full cold archive coverage, visual Chinese HUD and menus, IME, marker CRUD/restore, scaling, player center, 45-degree anchor, repeated performance comparison. No production installation until these pass.

## Annotation interaction QA
Process proc_f64ab8b6c821a2f5, same isolated warm BenchWorld copy. QA-only VisibilityUiProbe exercised actual screen mouse/key/char callbacks and awaited durable IO receipts. All stages passed:
- Chinese locale resource lookup and Unicode charTyped delivery into actual EditBox.
- Right-click on observed surface, create marker, save and read acknowledged active snapshot.
- Left drag starting on rendered marker moves camera.
- Right-click on rendered marker, edit Chinese name, save.
- Settings marker-size plus control increases icon size without moving camera; player center exactly matches player X/Z.
- Double confirm delete; marker appears in trash; open manager, switch to trash, restore and confirm active snapshot.
- Language JSON parity: 158 keys each, no missing static non-prefix translatable keys.

Evidence: build/v41-warm-qa/annotations-results.log and annotations-client.log; QA source copy under source/v4. Screenshots requested before frame presentation caught prior map framebuffer, NOT valid visual evidence for marker editor/manager. Prior warm map screenshot was visually checked and Chinese HUD is rendered; coarse LOD biome is explicitly unknown. Real OS IME composition not covered by charTyped, and marker persistence across game restart not yet separately checked. Need frame-synchronized editor/manager visual acceptance, close/reopen durability, cold coverage and controlled performance recheck before formal delivery. Collection/archive/storage product sources unchanged versus 1f6bd8d.

## RC2 observed cursor detail and restart/visual QA
Product commit bb9f93d6322ca513c79af3fe534429c8e7770162.
DADM product JAR build/Cartograph-V4-Dev-0.4.0-dev-v41-cn-rc2.jar SHA256 72ee7b0b1b7a0fb55bccc6c2ac2506c9954847f54274967a99d22388b81312a3.
New optional leaf-page cursor read is cancellable, has one in-flight request, 300ms dwell, page-local cache, and checks journal invalidation. Flat map coarse/preview LOD can show actual stored column height and biome. Raised map remains rendered-ray based; no speculative exact biome. Unknown source remains unknown. No change to archive/capture write path or persisted format.
11 targeted core tests passed: MapCursorProbe, MapRayPicker, MapPresentation, MapHudLayout, MapTileCoverage, MapOpeningWarmup, SurfaceAnchor, MapDisplaySettings, MarkerStore, NamedRegion, WorldIoService. Full suite batch was interrupted by tool timeout and is not an acceptance pass.
Real full pack DADM process proc_3ab46e45f0a8d285:
- Restored Chinese marker e1204411-f1ec-42da-8d78-1d0b9cddc08a read from active snapshot after full game shutdown/restart.
- At LOD2, cursor X -10496 Y 97 Z 8960, exact 1-block precision, minecraft:taiga, localized 针叶林. Screenshot inspected.
- Marker manager and marker editor screenshots captured after three actual rendered frames; both inspected, Chinese labels/name/coordinates/buttons visible without clipping at 900x540. No OS IME composition tested; Unicode input callback verified in RC1.
- RC2QA ALL PASSED. Evidence: build/v41-warm-qa/rc2-results.log, rc2-client.log, game/screenshots/rc2-*.png.
- Exact hover screenshot taken during ongoing terrain fill, not a flicker or complete coverage acceptance screenshot. Remaining: cold full coverage, controlled warm timing regression, continuous frame capture, actual desktop IME and scaled/other panel visual QA. Do not replace production JAR yet.

## RC3 scaled layer popover input
A direct probe of the actual three NeoForge panel classes across 24 viewport/UI-scale combinations found an RC2 layer panel bug: rounding every fractional drag delta dropped all twenty 0.25-pixel steps (24/24 failures). Retained double-precision position and rounded only for rendering/hit bounds. RC3 probe passes all 24 combinations, zero fractional drag failures. Tests cover outside input, capture/release, remaining open, and accumulated small drag movement; they are not an in-game visual test. Reproducible test at v4/neoforge-1.21.1/src/test/java/com/wanstu/cartograph/v4/neoforge/PanelInputProbe.java.
RC3 candidate build/Cartograph-V4-Dev-0.4.0-dev-v41-cn-rc3.jar SHA256 1615c4aaeabf934751b8549d2472c95f284f65e8e65e2758ff0fe60916df2e22. Only V4LayerPanel product class differs from RC2; cold test in progress on RC2 is applicable to unchanged collection and storage code, but is not RC3 client acceptance. No production installation.
Cold fixture: build/v41-rc2-cold, 402 frozen source regions from visibility11 verification; absent cache at launch. Process proc_a190839dea3557a5, RC2COLD JOIN 21:19:43; at 21:21:15 archive committed=32075, sourceErrors=0 (not independent coverage). Verification script verify-after-stop.sh checks stopped world, copies geography and compares against frozen source. Preserve originals and previous warm fixture.

## RC3 final paired warm regression preparation
Independent QA copy build/v41-rc3-warm/classes compiled with RC3 product classes and only the original map-screen/session/client probe hooks. Added actual screen callback test for accumulated quarter-pixel layer drag at requested UI scale 1.25, verifying panel displacement and unchanged map camera. Added per-render coverage sampling during rapid pan/zoom, blank-frame count, LOD2 exact-column checks, and frame work/interval statistics. These instrumented measurements do not by themselves prove pixel-level absence of black flashes. Original warm probe/results/screenshots retained.
prepare-fixtures.sh gates on stopped cold instance and independent zero-missing verification; makes separate baseline and RC3 instances from the same completed cache and world. run-private.sh reuses isolated Intel GPU setup. Both scripts syntax-checked; probes compiled. No second Minecraft process launched during cold collection, to avoid resource contention on DADM. Paired runs and visual flicker acceptance remain pending. No production source changed in this preparation.

Latest cold sampling (not independent coverage): [21:25:01] [Server thread/INFO] [ca.v4.dev/]: V4 archive minecraft:overworld: ArchiveProgress[decoded=169268, unchanged=7200, committed=169268, deferred=2252, sourceErrors=0, discovered=false, pending=0, waitingActive=0, lastSourceError=, protectedConflicts=0, lastConflict=, sourceChanges=0, waitingProto=0, protoDecoded=2252, protoReused=0]

## Cold archive scan completed; independent verification started
RC2 cold process proc_a190839dea3557a5 exited normally (exit=0). RC2COLD JOIN 21:19:43; first sampled discovered=true,pending=0,waitingActive=0,sourceErrors=0 at 21:29:11, approximately 568s after joining, vs historical visibility11 614.788s. Commit count 261772, protoDecoded=50345; no direct coverage inference. Controlled shutdown via qa-stop after complete scan; no forced kill. Geography 521MiB. Independent L0 and LOD5 verifier process proc_cf886ec76d799f75 uses copied stopped geography and the original frozen 402-region fixture. Await actual zero-missing result.
RC3 JAR independently checked: all ZIP entries valid, exact same entry names as RC2, only V4LayerPanel.class content differs, no QA probe or test classes. Therefore cold archive implementation is identical between RC2 and RC3. Both warm fixtures have identical 97 classpath entries after normalization, identical source coverage oracle. Same timed probe bytecode with RC3-only UI/visual tests moved AFTER timed scenarios, reducing measurement bias. Actual paired runs not yet executed.

## Independent cold coverage gate PASS
Process proc_cf886ec76d799f75 exited 0 at 21:33:00. Independent frozen-region census against stopped RC2 geography:
regions=402 full=262046 covered=262046 missing=0 proto=50345 errors=0 coverage=100.0000%
lod=5 pages=12 sourceRegions=48 full=47808 proto=1344 expectedColumns=12238848 missingColumns=0 extraColumns=0 occupiedCells=12000 rasterMissingCells=0 errors=0
402 regions; all 262046 FULL chunks covered, missing=0, errors=0. LOD5 viewport independent source-column comparison 12238848 columns; missing/extra/rasterMissingCells all 0. 50345 incomplete proto chunks deliberately excluded. RC3 JAR differs only by V4LayerPanel.class, so identical collection and persistence implementation. Cold gate passed; paired GPU timing and visual regression remain.

## RC3 focused core recheck
37 unique core tests exited successfully on RC3 production classes (results at build/v41-rc3-core-results/status.tsv; per-test logs in same directory). Covered cursor/renderer/HUD/styles/LOD/markers/regions/structures. MarkerStoreTest initially hit the 12s per-test timeout while the independent coverage verifier was running; retry with 30s cap passed (atomic Unicode CRUD, restore/purge and durability). The 90-test conventional suite has not been completed on RC3; no full-suite pass claimed. Paired warm fixtures are being copied from the same stopped, verified cold world using proc_f4fc19386ca69a7d.

## Matched visibility11 vs RC3 real-client regression
Separate copies of same stopped cold cache, same oracle and 97 normalized classpath entries, identical timed probe bytecode, Intel HD Graphics 4400 hardware acceleration. Both exit=0; baseline proc_8e240a620033ea9b, RC3 proc_a82b097a0e8e75d8. All 8 scenarios exactReady=true; all 6 LOD2 oracle scenarios 262144/262144 observed columns. First/open and zoom-out complete columns are not independently measured in those timed frames; use stable exact-page confirmation. Independent cold LOD5 gate already passed.
case | baseline-first | RC3-first | baseline-complete | RC3-complete | coverage
open-local | 1427 | 1107 | 7373 | 6731 | PASS
pan-remote | 391 | 336 | 2979 | 3040 | PASS
zoom-out | 181 | 100 | 1857 | 2407 | PASS
zoom-in | 60 | 202 | 60 | 202 | PASS
pan-other | 69 | 166 | 1832 | 2680 | PASS
pan-return | 42 | 89 | 42 | 89 | PASS
reopen | 160 | 111 | 160 | 111 | PASS
rapid-pan-final | 56 | 39 | 56 | 39 | PASS
baseline rapid: RC3QA RAPID frames=13 blankFrames=0 knownSamples=13 missingSamples=6 frameWorkMaxMs=16 intervalP95Ms=91
RC3 rapid: RC3QA RAPID frames=8 blankFrames=0 knownSamples=8 missingSamples=4 frameWorkMaxMs=23 intervalP95Ms=152
RC3 panel: RC3QA PASS fractional layer drag via actual screen callbacks, camera unchanged
Both runs reached settled coverage; assess timing variability and visual captures separately.
RC3 settings open-map zoom/pan and scaled fractional layer drag real screen callbacks pass. 9 separate rapid-pan visual screenshots after timed run checked as contact sheet; central crop exact background and <=12 RGB dark pixel counts both 0 in all nine. No observed black patches, not exhaustive proof of all frames. Rapid timing samples small (13 vs 8), with 0 wholly blank frames each, temporary incomplete exact coverage in both. First-open improves but B +848ms, zoom-out +550ms, rapid interval p95 91->152ms; single pair, mixed regression, not enough to claim full no-regression or attribute causality. Recommend bounded repeat/diagnostic before final production installation, not reopen unlimited performance optimization. RC3 remains valid interaction experience candidate; no production install yet. Evidence in build/v41-{baseline,rc3}-warm/{client.log,results.log,game/screenshots}, RC3 comparison.log/visual-review.log/visual-review/rapid-01.jpg. OS IME remains untested.

## Bounded second paired performance run
Preserve first-pair logs, visual contact sheet, display logs and all changed/deleted game fixture files in build/v41-{rc3,baseline}-warm/repeat1. Restore each independent test game from the same stopped cold fixture using rsync --checksum --delete --backup; previous changes are retained in old-game-changes. Reverse order (RC3 then visibility11) to reduce run-order bias; reuse identical timing probe and oracle. Process proc_39de8562625b7aad launched and both fixtures restored; RC3 private GPU launched successfully. compare-repeats.py validates all eight scenarios and oracle before reporting two-run medians. Two observations per build will not prove statistical significance; focus on practical regressions, no open-ended tuning. Product RC3 unchanged. No formal installation.

Second RC3 timed pass: all eight exactReady=true; six oracle scenarios 262144/262144. First/open 1070/7196ms, A 589/3501ms, zoom-out 210/2833ms, zoom-in 151/151ms, B 70/1558ms, return 60/60ms, reopen 58/58ms, rapid-final 41/41ms (first/complete, exact-page confirmation for open and zoom-out). Rapid samples 12, blankFrames=0, p95 interval 111ms, max work 15ms. Settings and fractional layer drag pass again. B improved from RC3 first pass 2680 to 1558ms, indicating meaningful run-to-run variability. Second visibility11 counterpart pending; no final comparative verdict until both have completed.

## Bounded paired repeat completed; V4.1 experience candidate release decision
Both repeated runs exit=0 (pair process proc_39de8562625b7aad); all eight scenarios exactReady=true in both builds, all measured LOD2 oracle checks matched. Two-run median summary:
case | baseline completion runs ms | RC3 completion runs ms | median delta ms | baseline first median | RC3 first median
open-local | [7373, 7376] | [6731, 7196] | -411.0 | 1231.0 | 1088.5
pan-remote | [2979, 3122] | [3040, 3501] | 220.0 | 329.0 | 462.5
zoom-out | [1857, 2794] | [2407, 2833] | 294.5 | 144.5 | 155.0
zoom-in | [60, 67] | [202, 151] | 113.0 | 63.5 | 176.5
pan-other | [1832, 1658] | [2680, 1558] | 374.0 | 75.5 | 118.0
pan-return | [42, 95] | [89, 60] | 6.0 | 68.5 | 74.5
reopen | [160, 54] | [111, 58] | -22.5 | 107.0 | 84.5
rapid-pan-final | [56, 65] | [39, 41] | -20.5 | 60.5 | 40.0
Two runs per build; order reversed, same frozen fixture. Report mixed results; not a statistically conclusive benchmark.
Accept RC3 as the V4.1 interaction experience candidate: first opening and reopen remain fast, coverage is complete, interaction passes, small absolute regressions in some scenarios and variable frame intervals remain recorded. This is not a universal performance no-regression guarantee. Stop bounded V4.1 performance tuning. OS-level IME is unverified; user experience acceptance remains after installation. DADM test artifacts preserved. EADM source fast-forwarded from b8cb53a to 72203aa and RC3 built against installed NeoForge 21.1.265 libraries; packaging/installation to be recorded separately.
