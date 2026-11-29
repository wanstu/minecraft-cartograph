# Native client resource lifecycle QA

EadmResourceCycles.java is a QA-only hook, not a production source or a unit test. Use it only with a disposable local Minecraft NeoForge 1.21.1 game directory and a copied test world named ControlledQA. Never install the instrumented JAR into the user pack.

- Use the project's target native compile classpath with Java 21. Compile core and NeoForge sources plus this hook. Replace only the compilation input for CartographV4Client.java with a temporary copy that adds EadmResourceCycles.install() after registering CartographV4Client::shutdown.
- Package the compiled classes and production resources into an isolated QA JAR. Retain the normal release JAR separately; do not treat the instrumented binary as the release artifact.
- Start the copied pack with Quick Play singleplayer ControlledQA. The test waits for the integrated server and client player, then opens the actual map using the mapped M key.
- Eight cycles, each exercising five styles and alternating flat/45-degree views. Render-frame checks enforce existing limits (3 atlas planes, 512 slots, 512 CPU pages, 4 pending pages, 128 geometry groups, 32 MiB retained geometry). The hook detaches the map and calls the real private session release method, then checks empty caches and verifies the recorded live OpenGL texture names are no longer textures. Reopens through M for each cycle.
- Require RESOURCE-QA PASS with eight cycles and forty checks, no RESOURCE-QA FAIL, and normal shutdown. An exit code of zero alone does not certify the test.
- This is a repeated allocation/release test, not a multi-hour GPU memory measurement, input fidelity test, or proof of every driver-level VBO deletion. The explicit release call deliberately exercises the same release method used at world/dimension transition; ordinary map close intentionally retains bounded session caches.
- Latest reproduction fixture: ignored build/eadm-runtime-qa/client-resource-quickplay. The prior programmatic world-open attempt hit a KubeJS configuration-phase SyncStagesPayload exception before the resource test; Quick Play avoids that programmatic entry path; the follow-up passed eight cycles, 40 checks, 32 deleted textures and normal shutdown.

## Server resource observation analyzer

Run `python3 scripts/qa/analyze-server-soak.py /path/to/resources.jsonl` against the managed 120-minute soak sample file. The analyzer verifies ordered unique minutes, timing, explicit-GC flags and required resource fields, reports missing minutes and incomplete observation, RSS/thread peaks and post-GC heap changes. It ignores only a non-newline-terminated tail from an active writer. It does not certify the server process result, final save, tick latency or leak freedom. DADM real sample validation at minute 13: 14 records, no missing minutes, incomplete by design; post-GC delta 979 KiB. Synthetic full/partial/gapped/duplicate, invalid timing, GC flag and missing heap tests passed.

## Runtime tick timing log analyzer

Run pwsh -NoProfile -File scripts/qa/analyze-runtime-timing.ps1 -Log <server.log> -MinWindows 3 -RequireArchive for the opt-in runtime timing candidate. Requires complete 200-tick windows, server startup and stop markers, and nonzero observed archive commits when requested. Reports means and worst individual-window percentiles, not pooled percentiles, and rejects geographic IO/shutdown errors, source errors and decreasing commit counters. Exit 2 means incomplete or flagged; malformed samples are errors. A stop marker is not proof of clean process exit; separately check the runner exit code, final save, archive coverage, and baseline comparison. Tested with complete, incomplete, IO-error and malformed synthetic logs.

## Map window sample analysis

Use analyze-map-samples.py with a tab-separated capture log containing phase, monotonic_s, near_black_pixels and changed_pixels. Near-black pixels have all RGB channels below 20; changed pixels count pixels differing from the preceding sample (first sample uses -1). For the full-pack QA central 840x300 ROI:

    python3 scripts/qa/analyze-map-samples.py coverage-samples.tsv --pixels 252000

The report exposes sample gaps, dark-pixel counts and changed samples by phase. It does not certify all presented frames, detect every flash, distinguish legitimate dark terrain from rendering defects, or prove whole-world coverage.

## Archive idle gate

    python3 scripts/qa/archive_status.py client.log --dimension minecraft:overworld --windows 3
    python3 scripts/qa/test_archive_status.py

Exit 0 requires consecutive identical archive counters, completed discovery, no
pending work outside active chunks, and no recorded source errors or protected
conflicts. Exit 1 indicates insufficient evidence or remaining work. The caller
must use a log from the current live QA session and confirm the process is
still running; a saved log is evidence only of its recorded samples. This is an
archive-idle gate for one dimension, not proof all geography is collected or
that live block updates have stopped. Check live queue metrics independently
before measuring settled frame performance.

The archive gate also reports archive_quiet separately from archive_idle.
Quiet permits explicitly counted waitingProto tokens, provided all other
criteria and counter stability hold. Neither status proves full world coverage.
The CLI exit code continues to use the stricter archive_idle criterion.
When available, deferred is included in counter stability to reject ongoing
unsuccessful retry activity.

## Private accelerated display (Linux QA)

Use private-gpu-display.sh with an extracted Weston 13 package root, a new
log directory and optionally a command. It starts a headless compositor
and authenticated Xwayland :139 (1024x640), rejects a pre-existing display
or software GL, checks XTEST availability and cleans up its own processes.
Without a command it performs a bounded glxgears drawing smoke:

    timeout --kill-after=10s 30s scripts/qa/private-gpu-display.sh \
        build/private-gpu-probe/root build/private-gpu-probe/new-test

DADM probe dependencies were downloaded using apt-get download and
extracted using dpkg-deb -x into the project build directory only. Weston
13, libweston-13-0, libaml0t64, libfreerdp2-2t64, libfreerdp-server2-2t64,
libneatvnc0, libseat1, libwinpr2-2t64 and libxcb-composite0 were extracted.
Do not install system packages or switch the existing desktop. Guard the
Minecraft runner against other JVMs. It must reuse the supplied DISPLAY
and XAUTHORITY instead of starting Xvfb or forcing LIBGL_ALWAYS_SOFTWARE.
GLX and glxgears smoke success is not Minecraft FPS/input acceptance.
