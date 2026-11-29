# Matched performance QA (disposable fixture only)

This independent client-side NeoForge 1.21.1 test mod is not Cartograph and must never be placed in the user's actual instance. Compile with Java 21 and the existing 21.1.265 native compile classpath (including NeoForge and client classes), not by adding it to production sources:

```sh
mkdir -p build/matched-qa/classes
javac -proc:none -cp "$NATIVE_CP" -d build/matched-qa/classes scripts/qa/matched/MatchedPerformanceQa.java
jar --create --file build/matched-qa/cartograph-matched-qa.jar \
  -C build/matched-qa/classes . -C scripts/qa/matched META-INF
```

Prepare two independent copies of the same frozen ControlledQA fixture. Both game-directory basenames must begin with cartograph-matched-qa- and each must contain a .disposable-cartograph-qa marker file. Copy identical observer JAR into both. Baseline has no Cartograph or other map mod; candidate differs only by the current uninstrumented Cartograph V4 production JAR. Never reuse a world modified by a previous run as the other group's initial fixture. Record hashes of original world, options, configs, non-Cartograph JARs and observer; use the same native GPU/display, JVM heap, CPU limit, resolution, view 32/sim 12 and FPS cap, no external input. Pass -Dcartograph.qa.matched=baseline or candidate to the corresponding instance. Do not start either when another game/test JVM is occupying resources.

After the world opens, warmup 30s; record 20s world-first; wait 8s (candidate opens map using M; baseline stays in world); record 20s second; wait 8s (candidate closes map); record 20s world-return; stop and save. Frame intervals are measured in RenderFrameEvent.Post; server tick timing spans Pre to Post observer callbacks, not all engine work or scheduler delay. Both use the identical observer, bounded arrays and no screenshot readback. Report includes count, mean, p95/p99/max and ticks >50ms. A complete result requires PASS and all phases; no map coverage claim. A separate check must verify the process exit code, saves and errors. Compare archive/live pressure independently; first pass may be collection-active. Repeat from fresh copies with reversed order; verify settled behavior separately rather than silently comparing a cold candidate with a warmed baseline.

```sh
python3 scripts/qa/matched/compare.py baseline.log candidate.log
python3 scripts/qa/matched/test_compare.py
```

The comparator rejects incomplete, failed or differently configured runs, but cannot verify the fixture manifest, GPU clock/driver parity, mod hashes, archive state, or whether the user sees every rendered frame. No acceptance verdict until actual matched runs complete.


## Frozen fixture preflight

Before launching either game, run:

```sh
python3 scripts/qa/matched/preflight.py "$BASELINE_ROOT" "$CANDIDATE_ROOT" \
  --candidate-sha "$REVIEWED_PRODUCTION_SHA256" \
  --observer-sha "$OBSERVER_SHA256" > build/matched-qa/fixture-manifest.json
python3 scripts/qa/matched/test_preflight.py
```

Both directories must be disposable, independently copied and stopped. The check
hashes every regular file and compares all directory paths; only the explicit V4
candidate JAR may differ. It rejects symlinks, hardlinks, mismatched options,
extra saves, unknown Cartograph-class-bearing JARs, and known test hooks in the
candidate. It requires a ControlledQA save with region data. Do not put the
manifest inside either fixture. A pass does not prove the absence of every
third-party map mod, an unchanged fixture after launch, or identical launch
arguments; inspect the mod inventory and runtime configuration separately.
The script does not copy, delete or modify either fixture.

## Create a cold matched pair

Use prepare.py only on a stopped existing disposable build/.../game fixture:

    python3 scripts/qa/matched/prepare.py SOURCE_GAME SOURCE_WORLD NEW_OUTPUT \
      --candidate PRODUCTION_JAR --observer QA_JAR \
      --candidate-sha PRODUCTION_SHA256 --observer-sha QA_SHA256

It copies the same world into ControlledQA, omits the old V4 cache and session
lock from the copied world, replaces the prior V4 JAR only in the candidate,
installs the identical observer in both, sets 32/12/60 and 1024x640 options,
then runs preflight and saves its manifest outside the game directories. It
never edits the source. Existing outputs are rejected; interrupted outputs
are retained for inspection. Repeat runs require fresh independent copies.

## Execute a matched pair on DADM

Start only when DADM has no other Java workload and at least 5 GiB available
RAM. Use the existing private-gpu-display.sh wrapper (authenticated display
:139 by default, verified native GPU). Within that display run:

    python3 scripts/qa/matched/run_pair.py MANIFEST NEW_RESULTS_DIR \
      --java JAVA21 --classpath DIRECT_CLASSPATH \
      --vm-args CLIENT_VM_ARGS --game-args CLIENT_PROGRAM_ARGS

Use the previously verified native client launcher inputs. Both groups use
the same launcher, 4 GiB heap maximum and 3 active CPUs. The runner checks
the frozen manifest, rechecks each fixture immediately before launch,
rejects conflicting launcher settings, monitors foreign Java processes,
and runs the groups sequentially. It requires clean process exit, all QA
phases and a save marker after PASS, checks runtime settings and rejects
known critical errors before writing comparison.json. Logs are outside
the fixtures. On interruption only its own child process group is stopped.
Reverse the order with --reverse on a newly prepared pair. A single pair
does not establish causal overhead, coverage, or settled performance.

The paired launch intentionally leaves Cartograph-specific frame timing
disabled. Use a separate diagnostic run for detailed map CPU stage logs.
Inherited JAVA_TOOL_OPTIONS, JDK_JAVA_OPTIONS and _JAVA_OPTIONS are rejected
so hidden JVM flags cannot change the comparison. Mock orchestration tests
validate execution ordering and manifest guards, not real client performance.

If an old private display has residual socket/lock files, choose a free
number in 130–149 with CARTOGRAPH_QA_DISPLAY_NUMBER (e.g. 140). The wrapper
and runner require the same number and never remove another display's locks.

An explicitly selected idle Gradle daemon may be retained with
`--idle-gradle-pid PID`. The runner verifies daemon command line, process
start identity, and last logged idle marker, and monitors new log bytes for
any build start throughout both runs. Other Java processes remain forbidden.
This is not permission to stop the daemon or to run concurrent builds.
Generated launcher argument-file comments are stripped before execution.

### Settled acquisition profile

Build the updated independent observer and prepare a new frozen pair using
the same formal production artifact. Use `run_pair.py --profile settled --reverse`
with the ordinary native launcher arguments and a wrapper timeout of at least
1530 seconds (each client has a 750-second deadline). Both groups get the same
360-second warmup followed by the existing three 20-second windows. Candidate
first avoids spending a baseline run on a candidate that fails the quiet gate.
The default cold profile still uses a 30-second warmup.

A long warmup alone is not a stability result. The settled profile validates
the logged actual warmup duration, then requires at least three quiet production
counter samples before the first measurement, continuing through all three
windows. Each observed dimension must have zero dirty/inactive backlog, fully
discovered archive, zero source errors/conflicts, and only proto deferrals.
Active count, dirty-start and archive-commit counters must stay unchanged.
Every window must contain a sample, and gaps must be at most 25 seconds.
Periodic review and deferred proto chunks are allowed. The gate is sampled
evidence, not a proof of zero background activity; if it fails, keep the
logs and do not label the run settled or generate a settled comparison.

### Warm-cache continuation

For a previously completed, stopped, disposable matched candidate, run
`prepare_warm.py SOURCE_CANDIDATE NEW_OUTPUT PREVIOUS_CANDIDATE_LOG`.
The caller must verify the original game process has exited successfully and
the log belongs to that source; a log alone cannot establish process ownership.
The new baseline and candidate share the same saved-world bytes, settings,
non-map JARs and observer. Only the candidate contains the formal Cartograph
JAR and its original derived saves/ControlledQA/cartograph-v4-dev subtree.
All cache files and directories are frozen separately and verified again before
launch. Cold preflight rejects derived cache on either side. Warm preflight
does not permit differences elsewhere. Original fixtures are never overwritten.
Use the normal settled profile for warm measurement; cached geography does not
guarantee that active-chunk validation has already finished.
