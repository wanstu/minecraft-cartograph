# Native client resource lifecycle QA

EadmResourceCycles.java is a QA-only hook, not a production source or a unit test. Use it only with a disposable local Minecraft NeoForge 1.21.1 game directory and a copied test world named ControlledQA. Never install the instrumented JAR into the user pack.

- Use the project's target native compile classpath with Java 21. Compile core and NeoForge sources plus this hook. Replace only the compilation input for CartographV4Client.java with a temporary copy that adds EadmResourceCycles.install() after registering CartographV4Client::shutdown.
- Package the compiled classes and production resources into an isolated QA JAR. Retain the normal release JAR separately; do not treat the instrumented binary as the release artifact.
- Start the copied pack with Quick Play singleplayer ControlledQA. The test waits for the integrated server and client player, then opens the actual map using the mapped M key.
- Eight cycles, each exercising five styles and alternating flat/45-degree views. Render-frame checks enforce existing limits (3 atlas planes, 512 slots, 512 CPU pages, 4 pending pages, 128 geometry groups, 32 MiB retained geometry). The hook detaches the map and calls the real private session release method, then checks empty caches and verifies the recorded live OpenGL texture names are no longer textures. Reopens through M for each cycle.
- Require RESOURCE-QA PASS with eight cycles and forty checks, no RESOURCE-QA FAIL, and normal shutdown. An exit code of zero alone does not certify the test.
- This is a repeated allocation/release test, not a multi-hour GPU memory measurement, input fidelity test, or proof of every driver-level VBO deletion. The explicit release call deliberately exercises the same release method used at world/dimension transition; ordinary map close intentionally retains bounded session caches.
- Latest reproduction fixture: ignored build/eadm-runtime-qa/client-resource-quickplay. The prior programmatic world-open attempt hit a KubeJS configuration-phase SyncStagesPayload exception before the resource test; Quick Play avoids that programmatic entry path, but its success must be verified from the test log.
