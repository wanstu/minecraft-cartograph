# Cartograph V4 首轮体验版

## 当前候选版本

- Minecraft NeoForge 1.21.1（21.1.265），Java 21。
- 生产源码：cd18f91；正式 Gradle 构建产物 Cartograph-V4-Dev-0.4.0-dev.jar，531317 字节。
- SHA-256：a2006bbde58459558d36383429ea8123f41cae15454b13b09b8cb5f3b24ad7fc。
- 状态：待长期服务端测试结论，未安装到正式整合包。此文件不是已发布声明。
- 正式构建版已在 EADM 55-JAR 客户端副本及 DADM 44-JAR 服务端副本验证；GPU 会话释放专项使用独立 QA hook，不是正式 JAR。

## 体验范围

主世界地表地图，已生成且实际观察到的区块；旧存档可以补采，但不迁移旧地图缓存、不预测 seed、不主动生成新区块。首次补采需要时间。未探索区域不会因地图显示而被生成。五种风格、正交 2.5D 地形、自由旋转、等高线、结构及自定义标点、区域与图层管理。远距离概览色块可能只覆盖部分已探索地形。

洞穴模式、下界地图、地图册物品/升级、自动赶路不属于此次体验范围。末地尚未作为正式视觉验收范围。不承诺所有硬件及超大真实存档的性能。

## 玩家验收（建议顺序）

1. 原有世界正常进入，M 打开地图；初次补采允许逐步出现地图，移动回已采区域不应反复长时间空白。
2. 多次拖动、滚轮缩放、拖回原处；观察黑块、跳动、卡顿、已探索区域缺失。尝试从标点位置开始拖动。
3. 切换五种风格及 90/60/45/30 度视角，旋转并返回玩家位置；不应显示错误风格残图。
4. 新建/编辑/删除一个测试标点，查看图层、区域及设置面板；确认弹窗操作不穿透地图。
5. 正常游戏中建造或拆除地表方块、关闭重开地图；确认地图逐步反映变化。无需为验收专门修改正式存档；可用独立测试世界。
6. 保存退出、重进，检查既有地图与标点，观察游戏本身是否产生持续卡顿。

发现异常时记录风格、视角、缩放等级、是否首次打开、操作顺序及截图；无需逐个缩放等级截图。先区分未采集区域、已采集但未显示、显示异常。若影响正常游戏，优先停止体验并回滚。

## 安装及回滚（开发机执行）

关闭 Minecraft，不在安装期间自动启动游戏。使用 scripts/install-v4-preview.ps1，ModsDirectory 指向实际 mods 目录，PreviewJar 指向校验过的正式构建产物，先 Plan 再 Install。脚本只替换 Cartograph，保留原 V3.1 RC3 为 .disabled。Rollback 恢复原版并停用 V4。中断后若没有活动地图 JAR，Recover 恢复已验证的 V3.1；残缺的暂存文件保留供检查。不要手动删除未知文件。脚本不删除独立 V4 数据目录，不迁移旧数据，不操作存档、其他模组或配置。

## 发布门槛

正式 JAR、完整整合包基础客户端和服务端冒烟、安装回滚演练、GPU 生命周期专项已完成。当前两小时服务端观察仍在进行；scripts/qa/analyze-server-soak.py 校验每分钟 JSONL 记录及 GC 标记，输出完整性和资源趋势，但不能单独判定无泄漏。最终另核对进程退出、保存、采集异常、tick 延迟和实际负载。数小时 GPU 显存观测及用户的大规模存档体验仍未完成，不把首轮体验版称为稳定正式版。

## 2026-11-28 continuation checkpoint

- Development HEAD db9625d records the unique synthetic million-chunk rerun; the production candidate remains cd18f91. EADM managed process proc_fea3886483aac41e exited 0: 1,048,576 unique synthetic chunks, 2 workers, 22.766s, 46,059.5 chunks/s, 2,606,763,653 bytes, 256 flushes, reopen verification 681.219ms, no recovery log; persisted overview 16.141ms, 4 hits, zero source reads/assemblies. This is storage throughput, not real-world collection or rendering throughput.
- DADM proc_f2d769c56f0be2d2 remains running, 30-minute process uptime; complete samples 0–29 with no missing minutes. Post-explicit-GC heap at minutes 0/10/20: 712532/713511/714933 KiB; peak sampled RSS 1838964 KiB, peak threads 69, latest 54. Latest tick query around minute 28: mean 0.9ms, p95 1.1ms, p99 4.2ms. Collection pressure/dirty queue/source errors zero in the observed tail. Not a completed soak or leak verdict.
- EADM read-only Plan returned PLAN_OK against the actual HMCL mods directory. Candidate SHA-256 matches the reviewed release. All 54 non-Cartograph active JARs and all 684 KubeJS files match the prior deployment-preflight fixture. Post-run fixture config differs (17 comparison rows, including generated caches and QA map/MiniHUD files); one of two resourcepacks differs by hash (language pack). Do not claim exact current config/resourcepack parity after the previous fixture ran.
- No production source or user installation/save was changed. Keep the existing candidate and gate deployment on completed soak, final save and error review; verify current fixture differences if another full-pack run is needed.

### Follow-up environment parity audit

- DADM managed soak at 37 minutes: samples 0–35 continuous; explicit-GC heap 712532/713511/714933/714092 KiB at minutes 0/10/20/30; peak RSS 1838964 KiB. No final verdict yet.
- The language-pack ZIP has 23 entries in both copies; uncompressed names, lengths and SHA-256 hashes all match. FML config differs in early window size; Iris and WorldEdit in timestamp comments; Sodium options in donation prompt state. Cache bytes and QA-generated files are not evidence of production settings divergence.
- Actual HMCL options.txt: renderDistance=32, simulationDistance=12, enableVsync=true, guiScale=0, maxFps=120, zh_cn, language and Squareful packs selected. Deployment-preflight game options: renderDistance=6, simulationDistance=4, guiScale=2, maxFps=120, language pack only. Prior preflight validates compatibility and interaction, not performance parity at the user's settings. Before claiming such parity, run an isolated current-pack test with 32/12 and actual resource pack selection; separate initial generation and steady-state, and compare capture disabled/enabled without changing user settings. Do not confuse the prior 625-active-chunk pressure fixture with the exact 32/12 setup.

- Prepared new ignored EADM fixture v4/neoforge-1.21.1/build/eadm-runtime-qa/actual-settings-qa, 55 JARs and reviewed cd18f91 JAR checksum, with a copy of the existing isolated ControlledQA world (not the user's save). All 187 config, 684 KubeJS, 2 resourcepack and 4 shaderpack files match actual installation byte-for-byte, plus matching options.txt (32/12 render/simulation distances). Launch argument paths point to the new fixture. No game started, no actual installation changed. This is a prepared test, not a runtime pass.

## First user-world feedback: severe initial collection throttling

- Original installed cd18f91, actual user world at 22:08:42: 4810 active, 4363 dirty, 505 live commits, archive decoded/committed zero, discovered=false, deferred48, IO queued0; pressure2/64 columns/1 archive candidate per40 ticks. At 22:10:12: 5017 active, 3958 queued dirty, 949 live commits, archive committed0/deferred71. About 5 live commits/s after startup, and roughly one archive candidate per four seconds due to dimension rotation. No source errors; several server overload warnings during startup. The screenshot is LOD10 remote overview, which is not a valid measure of individual chunk rendering throughput.
- Fix: keep tick-time caps (0.75/0.5/0.25ms) and queue gates, but remove the extra 64/128 column cap, allow 256 columns per tick, pace asynchronous archive on a 2-tick period with 32/16/8 candidates according to pressure, and skip an idle/backed-off/in-flight dimension instead of consuming a submission turn. High-pressure empty-queue candidate offer ceiling changes from 5/200 ticks to 800/200 ticks globally, not a measured throughput claim. Same source/dirty/live authority arbitration remains unchanged.
- Core compile, CaptureWorkBudgetTest, ArchiveBackoffTest, CapturePumpTest, ArchiveReconcilerTest, WorldIoServiceTest, ActiveChunkSchedulerTest and native 21.1.265 API compilation passed. Current user game still runs original JAR; do not replace it in use. Full native build and real-world throughput verification of the patch pending. A further architectural issue remains: initial archive discovery excludes active chunks even when map data is absent; evaluate a safe saved-snapshot bootstrap with later live authority, and faster background bulk backfill rather than treating this scheduler patch as the final performance solution.

## User-world client crash, 22:10:18

Crash report crash-2026-11-28_22.10.18-client.txt: Rendering screen, Render thread, IllegalArgumentException: View exceeds page budget, MapProjection.plan:47 -> V4MapScreen.updatePlan:66. Scaled window 480x248, framebuffer 1920x991, GUI scale4. This is a separate renderer planning fault, not an out-of-memory diagnosis or proof of a capture-caused crash. Previous minimum scale ignored tilt, rotation, height padding and the smaller relief page budget. Compute conservative LOD10 minimum scale from actual projection, viewport, height range and page cap before planning, including alignment slack; use the same limit for zoom. Added 7200 extreme zoom cases covering window sizes, angles, negative/border positions. Projection/camera/transform/picking/view-options/budget tests and native API compile pass. Runtime recheck and rebuilt deployment pending; user installation still original.

## Chunky-scale archive throughput, first iteration

User target: challenge 20,000 fully mapped and persisted real chunks/s, with correctness, bounded memory and game performance retained. Not a promise. Earlier 46–47k/s was synthetic storage, not game capture or GPU rendering. User's stopped world read-only inventory: 408 region files, 1,852,116,992 bytes, 313,854 allocated header slots including protochunks, 11 zero-length files (not counted as valid chunks). No save writes. EADM i5-11260H, 6 cores/12 logical processors.

Copied eight real region files into ignored build/archive-throughput-fixture; 40,644,608 bytes, 5859 full chunks, 2065 proto, zero decode errors, 1,499,904 non-null columns. ArchiveThroughputProbe measures region reads, inflate and surface extraction, excludes Minecraft registry/material mapping and geography writes. Baseline 1/4/6 workers: 1608.8/3312.3/3976.7 chunks/s. Optimized frozen-reader+selective NBT palette decode 1/4/6 workers: 2279.8/4585.4/4796.8, second six-worker 4940.1. Single-run variation, not yet sustained throughput. Same canonical SHA256 of every decoded column and sorted structure facts across baseline and optimized (760c57a2693dba141e0a7977c9240714658db94c075ebb71ccd8b7ebecd19511).

Implementation: frozen-only reader avoids repeated header identity checks; live path retains checks. Buffered inflation, bulk packed long array reads, parse raw structurally validated section spans then materialize only surface-referenced palettes. Semantic validation of unused underground palettes no longer performed (not map input); malformed surface data still rejected. Runtime reconciler reuses read-only channels within bounded batch, without removing current identity checks. Core tests AnvilRegionReaderTest, SavedChunkSurfaceTest, OfflineRegionBackfillTest, ArchiveReconcilerTest, WorldIoServiceTest pass. Not built/deployed; current user JAR unchanged.

Next: larger representative frozen sample, optimize inflate and palette decoding/allocation, bounded parallel read/decode/map and bulk shard commits, integrate production async bootstrap preserving live authority and prioritizing nearby updates. Verify full registry mapping, exact data parity, durable commits, end-to-end throughput, and actual game MSPT separately. Do not assume 20k/s achievable on this hardware; do not count proto/header slots as captures. Zero-length archive files must remain distinct from corrupt nonempty headers and be handled without endless discovery blockage.

### Frozen parallel bulk import prototype

- Added bounded parallel fresh-shard import with independent reader/transaction ownership, new destination root only, resolved-parent source overlap guard, per-worker state resolution cache (4096 cap; actual position-dependent MapColor still evaluated). Nonempty malformed headers remain errors; zero-byte placeholders are empty for discovery and do not block a full scan. Interrupted or failed import must not be regarded as complete; previously completed isolated shards may remain. No live-world publication or user-save writes.
- Prior interrupted-turn measurements on the same eight copied real region files, using benchmark-only constant color/terrain mapper: 5859 full chunks, 1499904 columns, 2092 durable pages, 2606858 bytes. One worker 1357.8 chunks/s (4.315s), four workers 1801.1 chunks/s (3.253s); all individual L0 entries read back equal, verification excluded from build time. The benchmark mapper was subsequently adjusted to reuse features by material/biome; those figures apply to the earlier run, not a fresh retest of final source. Structure index and source fingerprint publication are not included in this prototype; these results are not production end-to-end throughput. Earlier 4940.1/s is extraction only.
- Extended fixture tests for two disjoint shards, empty placeholders, rejected overlapping source/target, existing output and mapping failure. Six targeted core suites and native 21.1.265 compilation pass. A larger 32-region copy was deliberately not taken because the user had Minecraft running; no game stopped or changed. DADM long soak was stopped on user request at ~61 min, no remaining Cartograph process; do not restart long soak.
- Next: reduce decode allocation/deflate cost, benchmark larger frozen samples with actual registry and structures, parallel live archive preparation with bounded CPU/memory and correct live revisions, publish progressively with low-priority scheduling, verify real end-to-end rate and MSPT. Current installed jar remains old, and 20k/s is not achieved.

### Archive reader reuse and sector reads

- Frozen path now reads the allocated chunk sectors in one positioned read, bounded to available bytes for an unpadded final sector. Reuses reader-owned sector and native zlib inflater buffers, returns owned payload bytes, retains checksum/size checks and trims large inflate scratch. Live reconciliation uses the reusable inflater but retains before/after identity checks and source fingerprints. Reader is worker-confined; no game thread involvement or save writes.
- Same eight-region frozen copy: 5859 complete chunks, 2065 protochunks, zero errors, 1499904 columns. Extraction 1/4/6 workers 2917.2/5664.7/6078.5 chunks/s; second six-worker 6266.5/s (prior best 4940.1/s). Frozen and verified read paths both reproduce the original full-column/structure SHA256 760c57a2693dba141e0a7977c9240714658db94c075ebb71ccd8b7ebecd19511.
- Frozen bulk build with benchmark-only mapper: 1 worker 1872.7/s, 4 workers 3269.3/s (previous 1357.8/1801.1); 2092 pages, 2606858 bytes, exact readback of all columns. Mapper caching also changed between these measurements, so improvement cannot be attributed solely to reader reuse. Registry mapping, structure index, source fingerprint publication and live orchestration remain excluded.
- Five core suites and native API compilation pass; additional tests cover corrupted zlib recovery, independent returned payload, frozen unpadded tail and external chunks. No new JAR deployed. EADM only; no DADM processes started. Next target selective decoder allocation and production async archive preparation/commit with live authority, then full registry end-to-end benchmark and bounded resource validation. 20k/s remains a challenge, not achieved.

### Production asynchronous archive decode, first integration

- WorldIoService now owns two low-priority decoder workers with a bounded executor queue. ArchiveReconciler prepares verified compressed candidates on the IO owner, then submits two striped decode lanes; subsequent archive turns poll without waiting. Registry mapping, geographic and structure publication, dirty acknowledgements and source fingerprints stay on the single IO owner. At most one pending batch per resident dimension, up to 32 chunks and 8 MiB compressed staging (one oversized candidate allowed up to the existing input cap). Workers reuse zlib decoder scratch within each batch and never access live chunks or geographic stores.
- Recheck live gate and current page/structure revisions after the asynchronous handoff; invalidated candidates remain retryable, and newer live writes retain authority. Closing/evicting a dimension releases reservations and cancels pending futures; executor shutdown is included in WorldIoService close. Unfinished discovery is revisited on reopen. Queue rejection is retryable.
- Seven core suites (ArchiveAsyncTest, ArchiveReconcilerTest, WorldIoServiceTest, AnvilRegionReaderTest, OfflineRegionBackfillTest, CaptureWorkBudgetTest, ArchiveBackoffTest) and native 21.1.265 compilation pass. Deterministic delayed-worker tests and real executor test cover nonblocking polling, live read/write interleaving, active reload invalidation, retry, queue saturation, durable publication and worker shutdown.
- This is a first production-path integration, not a measured runtime speedup. Region discovery/read, fingerprint calculation, registry mapping and writes still occupy the IO owner, and prepare/commit turns remain Tick-paced. No new full production throughput benchmark, game MSPT verification, JAR deployment or DADM usage. Next: measure async stage throughput, remove Tick-driven bulk pacing safely, optimize mapping and bulk publication, and preserve active chunk priority with bounded CPU/memory. Previous measured extraction 6266.5/s and benchmark-only durable bulk 3269.3/s remain unchanged; 20k/s not achieved.

### Completion-driven archive bursts

- Production Dimension now calls WorldIoService.archiveBurst. Decode completion schedules the next bounded turn at the tail of the IO queue without waiting for another game tick; no polling thread or busy wait. One coalesced burst per dimension, total bursts capped by resident-dimension budget. Pressure-dependent admission of 8/16/32 turns, 200 ms soft time budget, and IO queue thresholds 0/2/8. An individual durable commit may exceed the time budget; next burst remains subject to server admission/backoff. Shutdown prevents further continuations and completes pending burst receipts. Live reads and writes retain FIFO access between archive turns.
- ArchiveBurstTest: 48 observed chunks, 3 admissions, maximum 32 commits in one admission at batch=8; duplicate admission coalesced and normal map read serviced between batches. Six targeted suites and NeoForge API compile pass.
- ArchiveAdmissionProbe on one real copied region r.-1.14.mca, 663 full chunks, 359 proto deferrals, 0 source errors, same benchmark-only mapping and 100 ms simulated admission delay, batch=32. Single-turn API: 64 admissions, max32 commits/admission, 8.977s, 73.9 chunks/s. Burst API: 10 admissions, max128 commits/admission, 3.105s, 213.5 chunks/s. Includes normal reconciliation and durable geography/structure/fingerprint operations; no active chunks, no game registry mapping, no measured game MSPT. Approximately 2.89x in this controlled comparison, not actual gameplay rate. Previous 6266.5 extraction and 3269.3 frozen fresh-build remain different metrics.
- Remaining: measure individual reconciliation costs and eliminate repeated incremental LOD/write work on initial import through safe fresh-shard bootstrap; extend mapping/reading parallelism, retain active authority and actual game load limits. 20k/s goal remains unachieved. No user save changes, no DADM usage or deployment.

### Initial shard publication and spatial locality

- SavedArchiveCursor now groups candidates by Morton order within each region, aligning adjacent 2x2 chunks to the same L0 page and reducing upper-level repeated updates. WorldGeography.publishArchiveBatch uses packed bottom-up fresh construction for a missing shard instead of creating an empty shard then doing incremental writes. Published shards still follow the existing incremental path. No overwrite; live authority remains on the IO owner. This is first-batch construction only, not full-shard asynchronous bootstrap.
- ArchiveLocalityTest verifies all 1024 negative-coordinate positions in aligned groups, 22 exact L0-L10 page comparisons before/after reopening against independent incremental publication, cached-empty overview invalidation and preservation of existing live changes. Eight prior targeted tests and NeoForge API compile pass.
- Same 663 full chunks/359 proto deferrals, benchmark-only mapper, 100ms simulated admission interval, zero source errors. First new run 310.4/s vs previous 213.5/s. Immediate later paired rerun much slower overall (baseline 82.8/s, new 93.1/s), so do not claim a stable 45% throughput gain. Stronger direct evidence: generated output directory 789881 -> 404510 bytes (-48.8%) on paired run. Not a user-world or full-registry throughput result. A rerun initially encountered an existing output directory and was repeated into unique new paths.
- Next: full-shard asynchronous bootstrap with safe publication arbitration and parallel mapping, quantify actual CPU contention and fresh vs incremental costs, actual registry end-to-end validation. 20k/s remains unachieved. No deployment, no user save modification, no DADM processes started.

### Whole-shard staged publication foundation

- FreshRegionBuilder.Staged constructs a complete private shard in a same-filesystem temporary root. The geography IO owner alone can promote the completed shard by atomic move. It checks world identity, absence of a published/physical target and caller-provided source validity before and after overview invalidation; an intervening live shard wins, never overwritten. Successful promotion registers the shard and invalidates intersecting presentation pages. Failure/rejection cleanup removes only the private staging directory.
- OfflineRegionBackfill.stageShard connects the frozen-source path to this primitive. StagedShardTest exercises a full 4096-chunk synthetic shard (1048576 known columns), concurrent unrelated live write while worker is blocked, same-shard live collision, invalidated source guard, failed build cleanup and durable reopen. OfflineRegionBackfillTest also verifies real Anvil-schema staged publication and cross-world rejection. Nine targeted suites and NeoForge API compile pass.
- This is the worker/owner publication foundation, not yet production whole-shard archive orchestration. Remaining: reserve and validate live source candidates across the full shard, bounded background scheduler, retries/dirty handoff, structure and fingerprint publication, abandoned staging recovery on crash, actual registry mapping and representative throughput/MSPT. Guard alone is not a guarantee against concurrent source changes; production must implement proper source reservations and live authority. No new throughput measurement, no user save writes, deployment or DADM usage.
