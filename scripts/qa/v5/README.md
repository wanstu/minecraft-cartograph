# Cartograph V5 native-client acceptance

This directory contains QA-only instrumentation. `V5AcceptanceQa.java` is compiled separately and injected only into `Cartograph-V5-QA-Instrumented.jar` inside a disposable game directory. It is never included in the production JAR or release.

## Disposable fixture

- Source: existing disposable `cartograph-dev8-runtime-qa` game directory.
- QA copy: `cartograph-v5-ui-qa`.
- World: a separate copy of `cartograph-dev8-probe`, renamed `cartograph-v5-acceptance`.
- The old V3.1 Cartograph JAR is omitted from the copied mods; other mod JARs are hard-linked read-only from the source instance. The V4 candidate and QA hook are copied into a separate instrumented JAR.
- The source world and source instance are never launched or modified. The formal V4.6 RC2 pack and player saves remain untouched.

## Build, prepare and launch

Run from the repository root with Java 21:

```powershell
$env:JAVA_HOME="$env:USERPROFILE\.gradle\jdks\eclipse_adoptium-21-amd64-windows.2"
& 'v3.1\neoforge-1.21.1\gradlew.bat' -p v4\neoforge-1.21.1 -I scripts\qa\v5\v5-acceptance.gradle --offline compileV5AcceptanceQa
pwsh -NoProfile -File scripts/qa/v5/prepare-v5-acceptance.ps1
pwsh -NoProfile -File scripts/qa/v5/run-v5-acceptance.ps1
```

The preparation script refuses to overwrite an existing QA directory. The runner refuses to start if another Minecraft client/launcher JVM is active; it never kills or takes over an existing game. It reuses the authenticated disposable launch arguments in memory, changes only the game directory and Quick Play target, and starts the isolated world.

## Automated stages

The client hook logs `V5-QA PASS` only after:
1. The map opens and observed terrain pages stabilize.
2. A non-native offscreen render target is actually applied.
3. The display settings entry opens the V5 quality editor; all four presets are benchmarked and the results/recommendation UI opens.
4. Map pan and wheel zoom respond.
5. The explicit teleport confirmation reaches the integrated server and returns successfully.
6. The atlas opens; its geographic index shows 25 positions, only purchased pages are selectable, and direct navigation to page 3 works.
7. Marker and region managers open and render distinct screenshots.
8. Create a uniquely named custom category; search/select a train glyph and category, save a marker, rename/delete the category with migration, edit/delete the marker, and restore/purge through the real client IO state.
9. Draw a polygon by map right-clicks, save, drag an existing vertex, save again, search through the region manager, delete, restore/purge through the real client IO state. All fixtures are restricted to the disposable test save. The marker/region editor entry is also constructed directly for some steps; this is not a test of every right-click menu entry.

Screenshots are saved in the isolated game directory as `v5-*.png`. A timeout, missing terrain pages, resolution fallback, failed teleport, or unexpected screen is reported as `V5-QA FAIL` and the disposable client stops.

## Still requires visual/manual review

- Inspect generated screenshots for clipping, theme consistency, icon quality and map readability.
- Verify physical Ctrl+left-drag rotation/tilt and mouse-release/focus behavior. Core gesture tests cover the math and ownership rules; the current hook tests pan and wheel dispatch rather than synthesizing physical Ctrl-drag.
- Test a multiplayer server/client pair and dedicated-server permission/denial feedback separately.
- Compare GPU performance against a matched full-pack baseline; the in-client preset benchmark measures the current map draw pass, not whole-game FPS.

Never point this runner at a player's normal game directory or a non-disposable save.


## Teleport and theme follow-up

The complete QA run also checks persisted FULL unloaded chunk preflight, actual far player movement, absent chunk rejection and unchanged disk/load state after rejection, invalid coordinates and unsafe exact landing rejection. Two fixed destinations in the disposable fixture alternate based on the current starting position; each run must still pass server-side preflight. The theme follow-up captures the region manager under all three palettes and checks focus from the themed field edge. The successful teleport check does not prove absence of surrounding vanilla chunk generation.