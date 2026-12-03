# Cartograph V4 全图快速可见 · 执行交接单

## 当前目标澄清（2026-12-03，优先级高于历史吞吐量数字）

本项目的最终目标不是达到某个固定区块/秒数字，而是让地图真正可用：**打开地图能尽快看到真实地表；拖动到别处和缩放时不再长时间空白或等待；已经生成的区域最终全部可见。** 历史提出的 20,000 区块/秒只是探索性能上限的挑战性参考，不是硬性验收门槛，不得为追数字牺牲正确性、稳定性或实际显示体验。

本阶段的优化优先级：
1. **开图首屏等待**：从按下 M 到第一批有意义的真实地图画面出现，尽可能短；先展示已持久化的细节页，细节尚未就绪时允许用真实的低 LOD 概览补位。
2. **拖动与缩放等待**：视口改变后尽快显示已有数据；优先读取/复用相邻已缓存页面和其他 LOD，不因切换视口而重新扫描或重建整片地图；不能闪黑、长时间空白或反复抖动。
3. **未覆盖区域等待**：当玩家拖到尚未采集的 Chunky 预生成区域，优先补采当前视口，同时全局队列继续前进；未知数据必须明确保持未知，不能伪造地表。
4. **后台全量补齐**：完整扫描与地图页持久化继续在后台进行，不阻塞开图和交互；全图覆盖率最终达到 100%。
5. **吞吐量作为诊断指标**：记录真实唯一 FULL 区块采集速度和全图完成时间，用来定位瓶颈、比较改动；20,000/s 仅为参考挑战值，不设为必须通过的门槛。

每轮必须优先报告玩家实际等待时间（开图首屏、视口切换到首个真实像素、稳定画面完成），并区分冷缓存与热缓存、已覆盖与未覆盖区域。若采集吞吐量提高但开图/拖动仍慢，不算解决核心问题。反之，若交互已经足够快且稳定，即使没有达到 20,000/s，也可以视为达到可用性目标。

**最终交付一个可以放进 Minecraft 1.21.1 NeoForge 的 Cartograph 模组 JAR。** 玩家正常进入主世界后，模组自动把存档里已经生成的地表画到地图上，包括玩家没到过、由 Chunky 预生成的区域。玩家站着不动、一直关着地图，后台也要持续补全。按 M 能查看已有结果，重进世界能复用成果，地表变化后会更新。

本文件是给执行 Agent 的开发与验收任务。下文的实现和实机验收均待执行。

## 实施顺序

| 步骤 | 执行 Agent 要做的事 | 完成标志 |
| --- | --- | --- |
| 1. 保留 Gemini 改动，取得对照 | 从复核时的工作区保留 9 个实质修改文件及其上下文。在独立工作区构建基线 `c7dffb8` 和含本轮改动的候选。优先在 DADM 用同一份真实 Chunky 主世界的两个副本，各从空的 Cartograph 缓存启动。 | 有可复跑的基线、候选版本标识和同源存档样本。原始游戏存档不参与写入。 |
| 2. 打通全图补采 | 从进入世界开始，用现有 `SavedArchiveCursor` 遍历已有区域文件。全新分片复用 `LiveShardBootstrap`，已经有部分地图的分片由 `ArchiveReconciler` 补缺。让全局游标在关图时继续前进。进入和离开活跃状态时，用现有 gate 和源版本校验避免旧磁盘结果盖掉更新的地表。 | 角色静止、地图关闭时，远处未加载区域也持续得到完整地表。稀疏区域里的空洞保留，补采不会生成新区块。 |
| 3. 让已有地表尽早显示 | 分批提交独立区域的地表和地图页，首批数据可用就供客户端读取。已有细节页直接画，细节页在途时用 `MapTileCoverage` 取已有的真实概览，再替换为细节。同一处已有可见结果应持续显示。玩家附近或当前查看位置可提前处理，每轮给全局队列留出处理机会。 | 远处区域正在处理时，已完成的区域就能看。反复开关、缩放或换位置，后台仍能画完整张地图。 |
| 4. 优先降低玩家等待，再持续提速 | 分别测量开图首屏、拖动到已覆盖区域、拖动到未覆盖区域、缩放切换 LOD 的等待时间；同时记录区域发现、源文件读取、NBT 解压与地表提取、提交地图页、GPU 上传与首帧显示。每轮先优化直接造成玩家等待的最慢环节，再用同一视角/样本复测。 | 能说明冷/热缓存下开图首屏和视口切换耗时、全图覆盖进度及真实吞吐量；地图交互等待显著降低且没有正确性回退。 |
| 5. 构建并交付 | 运行现有核心回归和新增路径的专项回归，用项目的 NeoForge Gradle 构建正式 JAR。把该 JAR 装入隔离的 1.21.1 实例，进真实存档，按下表验收。 | 交付同一份实测 JAR、对应源码版本及一张实测结果表。 |

## 遇到瓶颈时怎么改

- **扫描阶段等得久。** 小批枚举区域头，发现有数据的区域就开始处理，随后继续枚举。已有部分地图的分片也要补缺。若近处或当前查看区域长期排不到，可追加去重的优先请求，全局游标独立保留。预生成区块的最终状态和真实地表取自存档。
- **读取和解压最慢。** 用现有 `ArchiveThroughputProbe` 对同一批真实文件测单路与多路。按区域顺序读取，在已有后台线程上并行提取地表，分批交回地图写入线程。按实测选择并行度，同一来源版本只解码一次。
- **已提取的地表积压在写盘。** 复用现有分片写入与变更通知。整片首次导入与部分补丁分别走对应路径，合并同一分片内的批次。核对跨分片共用回执时的部分成功处理。每一组只有在落盘成功后才确认，失败时重试尚未确认且仍有效的项目。
- **已提交地图页，玩家仍在等图。** 同时记录页面提交与首次实际显示的时间。若差距大，优先调现有概览页、可见页请求和上传顺序。世界中尚无真实地表数据的位置保持未知。若整片构建挡住第一次发布，只对首个等待区域走已有小批发布入口，余下交常规补采，避免两个写入者同时发布同一分片。

## 用什么判定做完

| 玩家关心的结果 | 在真实存档副本上的验收方法 |
| --- | --- |
| 所有已生成区块都能看 | 另行只读统计源存档中坐标与状态有效的 FULL 区块。逐坐标核对地图地表覆盖，目标为 100%、缺失 0。未完成区块和损坏或读取错误单独列出。用几个远处坐标核实画面与源地表一致。 |
| 自动补全，尽快可看 | 分别测试关图静置和开图查看两种场景。记录进世界到全图 50%、95%、100% 覆盖用时；另从空地图缓存及热缓存启动，记录进世界到首批数据、按 M 到第一批真实地表、打开地图到稳定首屏、拖动到已覆盖远区、拖动到未覆盖远区、缩放到其他 LOD 的等待时间。基线和候选使用同一存档、机器、视角与操作步骤，结果并排交付。 |
| 真实采集吞吐量（诊断指标） | 以冷启动存档路径提取完 256 列真实地表的唯一完整区块数除以相应实测用时；同时报告进世界到全图覆盖的总用时、样本规模、硬件和缓存状态。重复解码、缓存命中、合成数据单独统计。历史 **20,000 区块/秒** 仅作挑战性参考，不作为硬性通过条件。 |
| 重启和地表修改可靠 | 完成后重启，原地图能直接打开。核对未改的测试区域没有被整片重新解码。在副本中修改已知地表并保存，核对该处更新。中途退出再进入应能继续补缺，最终仍达全覆盖。 |
| 高负载时结果正确 | 覆盖新分片、已有部分地图的分片、存档与活跃区块交接、批量写入部分成功后重试，以及快速切换查看区域。确认最终地表一致、覆盖没有丢失。 |

执行结果表至少填写基线与候选的完整区块数、缺失数、源读取错误数、开图首屏等待、已覆盖/未覆盖视口切换等待、LOD 切换等待、真实采集区块/秒及全图完成秒数。优先比较玩家等待时间；20,000 区块/秒只记录是否接近，不作为硬性验收门槛。全覆盖已通过但速度未达标时，单独标明差距、最慢环节和已验证的限制。达到目标的结论以安装包实测为准。

## 12 月 3 日已核实的代码现状

EADM 的 `D:\projects\minecraft-cartograph` 复核时位于 `adm-dev/cartograph-v4-live-render-perf-20261203`，HEAD 为 `c7dffb8`。对比该提交，41 个已跟踪文件显示修改，排除行尾差异后，9 个 Java 文件有实质变化，另 32 个仅有行尾差异。以下是工作区代码复核，这批改动的构建、安装和实机成绩待验证。

| 环节 | 目前的行为 |
| --- | --- |
| 活跃区块排序 | 玩家附近搜索半径从 3 扩至 32 个区块。开图后加入相机中心，8 次脏区块调度中有 7 次可优先处理变更、视口或玩家附近，另一次保留给全局队列。调度只查已经活跃的区块。 |
| 实时采集和写入 | 健康档预算为每 tick 4096 列、最多启动 32 项、时间片 1.25 ms，在途上限从 2 提到 64。同一分片的整块与列补丁合并提交，每组最多 48 项。按每个完整区块 256 列、20 TPS 计算，活跃路径的列预算上限是 320 个完整区块/秒，实际还受时间片和写入限制。 |
| 未加载存档与显示 | 原有 `archiveAutoBurst` 会选择冷分片构建或常规存档补采，已有后台解码、来源校验和多级地图页。当前改动把视口提示接到了活跃调度器。`ColdShardCursor` 仍按区域文件目录迭代，远处尚无地图页的存档区域缺少对应的优先入口。地图绘制文件本轮只有行尾变化。 |

历史任务表 B02 记录过冻结样本 578/578 个完整区块、147,968 列逐列匹配，耗时 8.29 秒。H03 的约 4.77 万区块/秒来自合成数据构建。当前工作区在真实 Chunky 大存档上的冷启动采集速度和首屏时间仍待测。

## 12 月 3 日执行记录（EADM）
- 保留 Gemini 的 9 个实质修改文件；HEAD 仍为 c7dffb8，未提交、未发布。原候选通过 12 组核心回归。
- 新增冷分片优先入口：ColdShardCursor.preferred、WorldIoService.archiveAutoBurst 的 focus 参数、CartographV4Dev 接入地图中心或玩家位置。奇数次冷分片调度允许优先请求，偶数次走全局游标，每四次保留正常补采。已有部分数据的分片仍走 ArchiveReconciler。ArchiveAutoTest 新增远处 16 区块优先发布、持续相同焦点下全局 64 区块完整覆盖回归；该测试及其余 6 组相关回归通过。
- 真实源样本：EADM live-t1 主世界的 r.-21.17.mca、r.-22.15.mca、r.-21.14.mca、r.-21.15.mca 的独立副本。4096 FULL、1048576 列、0 proto、0 errors；各轮校验和均为 69277823714284。未确认该存档是否 Chunky 生成；未作操作系统冷缓存控制。原存档未写入。
- ArchiveThroughputProbe 新增 verified-surface，测与运行时相同的源身份校验、编码数据读取、指纹和地表解码，但不含 Minecraft 注册表映射、地图落盘、首帧显示。单次顺序测试：
  - direct：1 worker 3528.7/s (1.161s)；4 workers 7043.9/s (0.581s)。
  - verified-surface：1 worker 2655.0/s (1.543s)，2 workers 4208.0/s (0.973s)，4 workers 6062.7/s (0.676s)。
  - 尚未达到 20000/s；不能把该探针当成正式安装包采集速度。下一轮应扩大同源样本、控制缓存及硬件负载，评估验证路径读入和并行解码，再测注册表映射及提交阶段。
- 目标 NeoForge 21.1.265 离线构建失败（缺缓存依赖）；通过本机 7899 代理在线构建在 createMinecraftArtifacts 停滞，未生成本轮正式 JAR，已停止该构建。DADM 查询失败。正式构建、基线对照、真实大存档全覆盖/首帧/重启/更新验收均未完成。未启动游戏或修改整合包。

### EADM 本地运行库构建补充
复用 HMCL 的 NeoForge 21.1.265 client/universal JAR、Minecraft 1.21.1 client-srg JAR 及整合包版本 JSON 中已存在的 libraries，直接 javac --release 21 -encoding UTF-8 -proc:none 编译全部 V4 core 与 NeoForge adapter，jar 打包 classes 和 src/main/resources。编译成功（仅弃用 API 提示），检查了模组元数据、Mixin 配置和主要 class。
产物：v4/neoforge-1.21.1/build/local-265/Cartograph-V4-Dev-0.4.0-dev-local265.jar，590157 bytes，SHA256 1FB616203F60F0F59913F5F1E755280F5A703F92A94BB1896C13418C04431EFB。同目录 javac.args 记录编译参数。
这是使用目标版本本地运行库构建的测试候选，非完整 Gradle 构建；尚未启动游戏验收，未部署。Gradle userdev 缓存仍缺失，正式 Gradle 构建仍需修复，但不再阻塞本地候选 JAR 编译打包。

### 真实游戏验收与大存档优化
- 旧候选 local265 在真实 NeoForge 21.1.265 客户端成功运行。77 区域的小型独立存档关图静置后正常退出，ArchiveCoverageProbe 逐坐标核对原始源及退出后的源：955/955 FULL、0 缺失、16962 proto、0 源错误。该探针核对 256 列非空覆盖，不等价于逐列颜色/高度正确性或画面验收。
- 大存档 live-t1：408 个 MCA、约 1766 MiB。只使用独立副本。第一次只装 Cartograph 导致 Create 方块缺失，停止并改用 qa-large-modded（当前整合包的主要模组、配置、KubeJS，排除 Xaero、旧 Cartograph 和 I18nAutoUpdate）。仍有历史 Sophisticated Storage/Backpacks 等缺失项，因此不能作为完整地表一致性验收。
- 旧候选在 modded QA 中实际进入世界，15:10:56 玩家进入；15:11:39 归档提交 759，压力 2、批量 8、IO 队列 0；15:11:46 提交 1135；15:12:26 提交 32960；15:13:36 提交 135701（累计源错误 0，尚未完成发现）。稳定阶段单个十秒窗口峰值约 1938/s（41440 至 60832）；整体由入世界到最后日志约 160s，累计提交约 848/s。未达到目标，未验证完整覆盖；正常关闭测试进程，原始存档未写入。
- 实现初始覆盖优先调度：CaptureWorkBudget 新增 visibilityArchivePressure/Batch/Due；CartographV4Dev 初始扫描或可运行补缺尚未结束时仅依据有界 IO 队列调节后台归档压力，队列低于 8 时允许 32 批量/双冷分片，队列达到阈值降速；活跃区块仍使用原 tick 限制；完成覆盖后恢复原策略。尚未在同一大存档空缓存实测新策略的收益。
- 6 组核心回归通过：CaptureWorkBudgetTest、ArchiveAutoTest、ArchiveBurstTest、ParallelBootstrapTest、ArchiveReconcilerTest、CapturePumpTest。目标 21.1.265 本地运行库编译成功。新候选 v4/neoforge-1.21.1/build/local-265/Cartograph-V4-Dev-0.4.0-dev-visibility2.jar，590581 bytes，SHA256 ED021723CB9E5504654B17DCE8F6167F894FD68AC3301B10ABA38803A4BCF967。待新候选实机 A/B 与完整覆盖验证。未部署正式整合包。
- 下一轮：准备匹配源注册表的真实存档副本，空缓存重复大存档试验；按阶段统计冷分片读入/地表转换/LOD 写入耗时，再优化最大瓶颈，最终用 ArchiveCoverageProbe 对所有 FULL 坐标核对并验收实际画面。

### 存档读取路径优化（visibility3）
- EADM 有其他 Gradle/Minecraft Java 任务运行，未再启动游戏争用资源。32 个真实 MCA 副本，共 32544 FULL、224 proto；源读取错误 0。
- AnvilRegionReader 复用身份检查及载荷前缀缓冲，新增 verifiedSurface 直接读取精确长度的压缩内容到 reader-owned scratch，保留读取前后区块身份检查、SHA-256 内容指纹及发布前 source stamp/live reservation 校验；外置区块走既有验证路径。LiveShardBootstrap 使用新路径。整扇区读入的第一版实测速度反降，已改为精确载荷读取。
- 新增 gzip/zlib/raw/external 的逐列及指纹一致性、身份变化拒绝测试。7 组相关核心测试通过，最终精确载荷版本再次通过 5 组相关测试。
- 同一份样本、4 workers、交错 A/B/B/A：旧路径 7046.2、7748.2/s；新路径 7889.9、8336.9/s；两次算术平均约 +9.7%。累计线程分配量平均约 1867.2→1438.9 MiB（-23%）。全部 8331264 列及校验和 788313332026851 一致。非完整游戏采集/落盘速度；未控制其他任务和 OS 缓存。
- 编译打包成功：v4/neoforge-1.21.1/build/local-265/Cartograph-V4-Dev-0.4.0-dev-visibility3.jar，592091 bytes，SHA256 08DBE589942F7FC6B3C2EB27C2FB65313892CCD09D9B4E2F3A37AAE4D1D44B1F。未部署、未实机验证新版调度及新读取路径。
- 本轮大型旧候选覆盖核对命令因 writer 租约失效未执行完成；待使用冻结原始区域副本与停止后的地图副本重试。不得将旧候选 135701 提交数当成全覆盖。下一轮优先实机全量覆盖和分阶段端到端测速。

### 大型存档基线覆盖与阶段计时（visibility4）
- 408 个原始 MCA 冻结副本与停止后的旧候选地图副本独立核对：263071 FULL、151138 已完整覆盖、111933 缺失、50783 proto、0 读取错误，57.4514%。该进度对应人为中止的旧版本测试，并非完整扫描后遗漏结论；原始存档未修改。
- LiveShardBootstrap 分别记录验证读取/解码与实际 Minecraft 地表 mapper 的耗时；WorldIoService 增加成功发布冷分片的不可变累计计时快照，保留 merge/encode/commit/publish 耗时；CartographV4Dev 每 200 tick 记录。多 worker 累计耗时非墙钟耗时，只包含成功冷分片（常规补采和取消/失败路径未计入）。
- ArchiveAutoTest 增加成功发布统计断言；ArchiveAutoTest、ParallelBootstrapTest、LiveShardBootstrapTest、ArchiveReconcilerTest、AnvilRegionReaderTest、CaptureWorkBudgetTest 全部通过。第一次组合命令超时但产物已产生，独立测试重跑成功。
- 本地 21.1.265 候选：v4/neoforge-1.21.1/build/local-265/Cartograph-V4-Dev-0.4.0-dev-visibility4.jar，594177 bytes，SHA256 DA26407611AA95B651AAA527B4FB8715E0894DD1C9940A0BC8E512606E30C6E2。
- 使用先前 qa-large-modded 测试副本重启续采，原候选与基线地图副本均保留；不属于清空缓存的 A/B。正式整合包未部署。
- 真实重启：16:10:44 玩家进入，16:14:13 归档累计新增提交 111933，16:14:23 discovered=true、pending=21、waitingActive=21、waitingProto=0、sourceErrors=0，初始覆盖模式退出；正常关闭，进程退出码 0。复用旧地图并在约 209 秒内补齐与旧缺失数相同的新增提交数。最终完整覆盖率必须以退出后坐标探针为准。 退出后的独立覆盖探针已完成（exit=0）：408 region，263071 FULL，263071 covered，0 missing，50783 proto，0 errors，100.0000%，用时98秒。基于同一份原始冻结源副本与新地图副本核对。大规模主世界覆盖/重启续采通过；尚未验证逐列地表正确性、实际地图画面和空缓存全量速度。
- 41 个成功冷分片共 103887 区块，累计读解码 171691ms、映射 5030ms、LOD merge 1803ms、编码 5527ms、落盘 2027ms、发布 4320ms。上述已计时阶段的合计 190398ms，读解码约 90.2%；不要将多 worker 累计耗时当作墙钟。下一轮优先细分实际 Anvil 读取、指纹、inflate、NBT/地表提取，比较有界区域读取与多 lane 并行；不要牺牲源身份验证与活跃区块仲裁。后续再做真正的空地图端到端速度对照和画面验收。

### 读取细分与可控并行（visibility5）
- EADM 起初连接失败，DADM 恢复可用但其 hand-performance 工作树仍在旧版 v3.1；未覆盖任何旧工作树或正式存档。用 c7dffb8 的 core 独立副本做诊断，使用 BenchWorld 冻结复制的 32 个 MCA（299208704 bytes，32544 FULL、224 proto，8331264 columns，checksum 788313332026851，fingerprints 18564451543）。DADM 4 逻辑核。
- 4 workers 的精确载荷 scratch 与整区域缓冲 ABBA：3997.7 / 3797.7 / 3740.2 / 3732.4 chunks/s，校验一致、读取错误 0；整区域缓冲无收益，不合入。阶段计时 scratch 3906.1/s，read 456.8ms、hash 3216.4ms、identity 1357.5ms、inflate 13925.4ms、parse 12265.5ms（累计各 worker，解压+解析占已分项时间约83.9%）。实验源码与日志转存 EADM build/local-265/experiments/dadm-io-probe-20261203，未进入产品代码。
- EADM 恢复连接后修改 WorldIoService：正常初始覆盖根据逻辑核数自动选择 1–4 个独立冷分片 worker（每3逻辑核1路，上限4；池至少2便于保留原显式双路接口），压力1仅允许 lane 0，压力2取消/降级；保持全局单维度 admission、owner 串行发布、原 source/gate 校验。新增四路真实并发/私有阶段不可见/压力降级/回退完整覆盖/线程退出回归。ParallelBootstrapTest、ArchiveAutoTest、LiveShardBootstrapTest、ArchiveBurstTest、ArchiveReconcilerTest、CaptureWorkBudgetTest 共6组通过。
- EADM 同一真实源解码探针 2/4/4/2 workers：2388.0 / 7780.2 / 7730.1 / 5072.4 chunks/s，全部校验一致，0错误。2路样本离散较大，未控制机器负载，不能作为整游戏提速比例；4路具有潜力，需实际空缓存 A/B 验证。没有将诊断速度称为地图写入速度。
- 新候选 v4/neoforge-1.21.1/build/local-265/Cartograph-V4-Dev-0.4.0-dev-visibility5.jar，594336 bytes，SHA256 6F6D7D83D86E0D7565C922AE2F93D199E53CBAFA857E329539D47AA2B6208062。visibility4.jar、100% 大存档地图副本和验收记录保留；新候选仅编译和核心回归验证，未部署或游戏验收。
- 下一轮：优先启动已完成空缓存全量采集的 QA 世界，打开 M 并实际测量首屏、已覆盖远区拖动、未覆盖远区拖动和不同 LOD 缩放的首个真实地表出现时间；用 frame timing / coverage 日志定位是地理页读取、父级 LOD 回退、CPU 绘制还是 GPU 上传造成等待。再决定是否需要继续优化 NBT 解码。20,000/s 不作为当前主任务。DADM 现可用，但需同步最新未提交源码后才可运行候选；不使用旧分支冒充最新版本。

### visibility5 空缓存全量实机
- 使用与此前相同的 408 个冻结区域源文件复制到 qa-visibility5-cold，确认起始无 cartograph-v4-dev 缓存，保留原 100% QA 地图和全部旧 JAR。测试仍使用当前主要整合包模组，存在历史 sophisticated 缺失项；只修改独立测试副本。
- 12 逻辑核 EADM、visibility5，玩家静置关图。16:41:52.860 进入世界；归档日志 118.26s 达 138909（超过一半），188.25s 达 254779（超过95%），248.25s 首次发现完成且 pending=0、sourceErrors=0，归档提交 262853，另有活跃区块采集。最快日志区间 3984/s（约10秒），非持续平均速度。源错误0，16:46:14正常退出 exit=0。无匹配双路完整空缓存结果，不能精确归因于四路并行。日志 CSV 位于 build/local-265/qa-visibility5-cold-progress.csv。
- NBT 字符串精确有界复用实验在 DADM 隔离 core 副本上运行，原始/候选 ABBA 4093.1 / 3910.6 / 3688.6 / 3650.7 chunks/s，8331264 列、结构 checksum 和指纹 checksum 均一致，0错误；无明显收益，不合入。实验源码和日志已转存 EADM build/local-265/experiments/dadm-io-probe-20261203/nbt-experiment。EADM 上未进行该实验合入或构建，仍使用 visibility5。
- 游戏结束后复制地图到 qa-visibility5-cold-geocopy，与固定基线源逐坐标核对。 核对完成：408 region、263071 FULL、263071 covered、0 missing、50783 proto、0 errors、100.0000%。首次空缓存完整扫描日志时间248.25s，按原源FULL总数计算约1059.7/s；50%与95%首次采样越过分别118.26s及188.25s。空缓存大规模主世界持久化覆盖验收通过；仍未证明实际首帧、LOD显示与20k/s。保留旧候选、源码和两份全覆盖测试地图。下一轮优先实际画面验收及解码并行调度优化，避免把重复校验或未完成区块计作新采集。

### 真实地图交互基线与取消过期请求（visibility6）
- 按用户澄清，不再以20k/s作为硬性门槛，优先解决玩家实际等待。DADM 4逻辑核、硬件加速 Mesa Intel HD 4400、NeoForge 21.1.265，使用独立 BenchWorld 大型真实存档副本（已有部分地图缓存，不是全冷或全热样本），同步 c7dffb8 及 visibility5 全部12个实质修改的 main Java 文件；未覆盖原有工作树和正式存档。通过独立 QA overlay 的真实 M 键映射、mouseClicked/mouseDragged/mouseReleased、mouseScrolled 回调触发操作，在真实 V4MapScreen.renderMap 之后按已实际提交绘制的目标页统计首批真地表，并记录3帧全部目标页 resolved（exact或empty）的结束时间，保存实际帧截图。这里的 ready 不代表所有源地表已采集；empty 只是该时刻观察结果。旧地图在未知区可能尚未生成地理页。
- 测量（first / resolved，毫秒）：首次开图 2190/7904；远区A (-10496,8960) 17165/18353；缩小 LOD2→5 59/577；放大 LOD5→2 62/182；远区B (-11008,7936) 18586/19652；返回A 55/157；关闭后重新开图 98/243。两次远区等待初期地图页已返回 empty，随后真实数据发布才变成非空。七张截图保存，A、返回A、放大回A、重开A的PNG SHA256一致，实际查看A截图确认地表覆盖。游戏进程退出0，独立GPU显示清理成功。首屏较慢同时有EMI初始化及游戏负载，不宜推广为固定硬件结果；本轮不是EADM的263071全覆盖样本的UI对照，也未逐列验证材质。
- 关键发现：未覆盖远区的空白主要由冷分片后台发布粒度/焦点调度导致，而非读取已经缓存的地图或缩放数学。现有整片构建+全组完成后才接纳下一轮，焦点仅隔轮优先。优先下一步：在不打断全局补采及不绕过 LiveArchiveGate/源版本校验的前提下，为当前视口建立小批真实地表快速供给（中心优先、分批发布、已存在部分数据的分片也支持），避免等整个冷分片完成才显示，快速换视口时只保留最新优先请求。对同一初始地图副本/同坐标重复 UI QA；回归关图全覆盖和地表变更。先做到玩家可用，再继续吞吐量优化。
- 另一个独立问题：MapPresentationClient 原本直到过期异步请求完成才释放并发槽；本轮改为视口变更时取消不在新请求计划的未完成只读任务，保留重叠请求及已缓存页，同帧允许新视口发出请求。WorldIoService 的原有可取消读/CPU raster队列路径不受影响，绝不取消后台采集或持久化。新增确定性回归，验证旧任务取消、重叠任务保持、新页面同帧请求、返回时复用已完成页面；调整旧测试明确在目标重新进入视口后再制造过期响应。MapPresentationTest、PresentationLocalityTest、PresentationFairnessTest、PresentationCoalescingTest、PresentationObservationTest、RasterWorkerTest、MapTileCoverageTest 七组通过。
- 产物：v4/neoforge-1.21.1/build/local-265/Cartograph-V4-Dev-0.4.0-dev-visibility6.jar，594347 bytes，SHA256 8B087ADCD95AC420C5BBA7497BB39433C5313EE1BEA9221B4CE6A86FD23F75C1。本次实机测的是visibility5源码加QA overlay，visibility6已构建/核心回归，尚未复跑实机；不将旧实测延迟称为新版优化成果。
- QA实验源码、VISQA及阶段日志、启动脚本、七帧截图拼图已转存EADM的 build/local-265/experiments/dadm-ui-qa-20261203（完整路径相对于v4/neoforge-1.21.1）；DADM实验位于旧工作树 build/visibility-ui-qa-20261203，未改其跟踪文件。visibility5和历史JAR、验收存档保留。正式整合包未部署。

### 当前视口小批真实供给（visibility7）
- 新增 ArchiveReconciler.startFocused/finishFocused、WorldIoService.focusArchiveStep 以及服务器端单在途优先提示。以相机中心所在4×4区块格为稳定提示，中心向外扫描24×24区块范围，每次最多32个坐标；仅处理已存在区域文件、未完整覆盖且能取得现有 live/cold 仲裁保留的候选。复用普通归档的源身份/指纹/FULL状态验证、双路解码和 owner 串行持久化，首批不等待完整冷分片。缓存已完整的地表只在优先路径中跳过，不能证明源未变，不取消全局一致性扫描。优先队列不积累旧视口，当前在途批次仍正常提交，下一次使用最新视口。
- 优先路径可以与私有冷分片并行；普通 reconcile 与优先路径共用 pending 防止重复解码。重叠 reservation 由 beginCold 跳过，若视口批次先发布某分片，整片 promotion 由既有 published/shard 检查拒绝，未覆盖部分由全局 cursor 补齐；不允许覆盖已有地理数据。正常归档和 live 调度仍独立运行。当前优先扫描仅固定中心范围，并非整个大比例视口；若源变化/被占用跳过，仍依赖原权威扫描或后续视口提示。
- ArchiveFocusTest 通过：阻塞冷分片 mapper 时，独立远区与同分片焦点均可先提交可见页；再次换焦点可在已有部分数据的分片补采；同分片的私有 stage 不得覆盖已发布优先批次；随后全局发现96个原始区块全部提交且无重复计数、无源错误、正常退出。连同 ArchiveAutoTest、ArchiveBurstTest、ArchiveReconcilerTest、ArchiveAsyncTest、LiveShardBootstrapTest、ParallelBootstrapTest、CaptureWorkBudgetTest、MapPresentationTest、PresentationLocalityTest、RasterWorkerTest、MapTileCoverageTest 共12组通过。
- 本地目标版 NeoForge 21.1.265 编译打包：v4/neoforge-1.21.1/build/local-265/Cartograph-V4-Dev-0.4.0-dev-visibility7.jar，597999 bytes，SHA256 131B96EB962FCCB19A1E9920E07E1FC4FD82D5AE642F2366593FB6AEB74C9350。此前 JAR、全覆盖地图、测试日志均保留，未部署正式整合包。
- DADM 上同步 visibility6/7 四个更改的 main 文件，沿用同一 QA overlay 和同一独立初始源，保留上一轮 baseline-game、baseline-display。新的 402 个 MCA、区域及既有地图文件路径/大小清单与初始源匹配（未做全字节 SHA 核对）。重新编译后已开始实际地图交互 A/B 候选运行。
- 实机复测结束，进程 exit=0、源错误0（已采集过程），七张截图及日志保存。首批真地表/QA当时 resolved (ms)：open-local 2450/16110（exact12、empty3；原2190/7904，exact9、empty6，存在启动负载与覆盖差异）；pan-remote A 450/5208（exact9、empty7，原17165/18353 exact16）；zoom-out 104/1169；zoom-in 38/3143（最终exact16）；pan-other B 365/1178（exact4、empty12，原18586/19652 exact16）；pan-return 33/101；reopen 88/337。A/B首批可见延迟显著下降至半秒内，但禁止将 resolved 当成整个真实地表填满：截图A首批后呈大块圆形地表、B仍仅中心小块，后续需继续填充；A放大回去时已铺满请求页。基线与候选同源初始副本、同操作位置、真实GPU，不同时间及负载，单次数据不可泛化。实际画面截图已目检。
- 已将候选日志与七图拼图转存 EADM v4/neoforge-1.21.1/build/local-265/experiments/dadm-ui-qa-20261203/visibility7/，DADM 保留原始 PNG、完整日志及两份独立测试世界。最新大规模 100% 空缓存覆盖尚未重新验收（旧 visibility5 已验收，新增并行路径仅96区块并发回归通过）。
- 下一轮验收改用真实源视口 oracle，区分未采集/实际不存在；在同一视角保持静置至已生成地表覆盖95%及100%，记录第一批和全屏填充耗时。当前固定中心24×24范围不足以满足大视口：按实际可见范围及LOD由中心向外安排批次，兼顾相邻页与边缘，禁止仅凭 empty 认为加载完成；优化首次开图2秒以上等待，确保反复拖动不饿死全局扫描。随后重新验收最新版本关图全量覆盖、地图样式/LOD、真机稳定性，再考虑部署。20k/s不设硬性门槛。

### 实际可视范围优先采集（visibility8）
- 新增 ArchiveFocus：由 V4MapScreen 的实际 MapViewport.Plan.keys 计算全部请求页对应的区块边界，包含高程/倾斜投影的保守扩展，中心坐标按4×4区块量化；不再用固定24×24区块范围。近视图（<=16384区块）严格中心向外顺序访问全部坐标，远视图按实际已存在的区域文件与非空槽有界扫描（每轮最多32个文件，区域内按离中心距离排序，不保证区域间中心优先），不遍历数十亿个空区块。只影响优先级；权威全局游标和全部源验证不变。
- FocusCursor 每次最多缓存128个待检查坐标，最多32个真实候选进入解码；已覆盖/不存在的区域跳过，不占用解码批次。新焦点替换时关闭旧目录迭代器；Dimension关闭时释放。优先提示从实际屏幕渲染计划发出，调度由每4 tick改为每2 tick。现有 beginCold 仲裁、双路异步解码、owner 持久化和旧视口在途批次处理策略保留。大比例地图仍由目录枚举及全局扫描共同推进。
- ArchiveFocusBoundsTest：负坐标实际页面边界、近视图中心首先且所有坐标恰好一次、40,000,400,001坐标的广域稀疏查询只访问96个实际保存槽、边缘正确发布、全局补采计数96。ArchiveFocusTest 与其余11组相关归档/显示回归合计13组通过；目标 NeoForge 21.1.265 本地运行库编译成功。产物 v4/neoforge-1.21.1/build/local-265/Cartograph-V4-Dev-0.4.0-dev-visibility8.jar，602927 bytes，SHA256 4EE024BBBA3E77F8824828B6212B0B96129B09920876409CA46AC92CF0DF3592。
- 改进 DADM 隔离 QA oracle：从原始冻结初始源对两个既定远区附近16,673 FULL区块独立解码，零源错误，生成293个 LOD2 页的每4×4地表格真实非空列数 oracle.tsv；客户端按实际已绘制且来源为精确目标页的 Part.raster.coverage 对照该格预期，统计50%、95%、100%真实源覆盖时间，不把empty视为加载完成。仅评估LOD2两处远区（不校验材质/高度、不测其他LOD的oracle，近似覆盖计数不证明每列精确内容）。新版原始样本副本实机复测开始，保留visibility5/7基线世界、全部JAR、全覆盖历史地图，正式整合包未部署。
- visibility8 实机退出码0，7场景截图与日志已转存 EADM build/local-265/experiments/dadm-ui-qa-20261203/visibility8/（相对于 v4/neoforge-1.21.1），DADM 保留原始PNG、oracle.tsv 与三份QA存档。两处远区各16个LOD2请求页、262144预期非空列，实际精确绘制均达262144。首批/50%/95%/100% (ms)：A 1801/8244/11937/11937；B 564/8436/9660/9660；zoom-in 76/76/76/76；pan-return 38/38/38/38；reopen 55/55/55/55。open-local 首批2320ms、当时页面resolved 15315ms（15/15 exact，不代表所有真实源都已覆盖）；zoom-out首批100ms、resolved1324ms（5 exact/7 empty，未做LOD5 oracle）。两处远区截图已目检，整屏地表填满。运行过程中源错误0，后台仍有提交（日志14335区块），未进行全量覆盖最新回归。相比v7 首批A退步，B略慢；不能用v7 的resolved与v8 的真实覆盖直接比较。保留两版，不认定v8全面性能通过。
- 下一轮优先定位首屏与真实95%覆盖等待：分阶段测焦点等待/32批解码/串行持久提交/失效与GPU上传，不以最大吞吐作硬门槛；对比优先范围分批发布策略，减少重复页/LOD更新，兼顾快速连续拖动与全局扫描公平性。建立LOD5及首次开图oracle，确认高比例画面不是误判empty，完成最新版大存档100%回归及热缓存重启显示验收，最终再部署正式整合包。

### 视口小批接续与阶段计时（visibility9）
- 将 focusArchiveStep 的单次 tick 驱动升级为 focusArchiveBurst，完成一批即将下一批提交至共享 owner FIFO 队尾，每次最多8轮/240ms（期限限制新轮准入，不中断已开始的持久提交），保持32候选/批与原8MiB压缩载荷上限。queue>8/当前视口变化/关闭/普通解码占用时结束本轮；owner 再验证最新视口，避免已经排队但未开始的过期请求。正常归档继续独立推进，不取消已开始的有效提交，不强制重建地图。此轮尚未修改页写入算法。
- ArchiveReconciler新增成功 focus batch 累计计时 prepare（含读源/校验/准备）、decodeWait（含解码及等待owner）、finish（含源再验证、地理/结构/指纹/dirty提交），无论由正常 reconcile 还是 focus 回调结束均计一次；-Dcartograph.v4.focusTiming=true 输出累计日志。非CPU独占耗时，不等价于端到端画面耗时。
- ArchiveFocusBurstTest 验证解码阻塞时 owner 可读、切换视口后仅原已开始32个候选执行且停止后续准入、新目标边缘完整、全局256原始区块无重复提交；连同 ArchiveFocusTest、ArchiveFocusBoundsTest、ArchiveAutoTest、ArchiveBurstTest、ArchiveReconcilerTest、ArchiveAsyncTest、LiveShardBootstrapTest、ParallelBootstrapTest、MapPresentationTest、MapTileCoverageTest 共11组通过。目标NeoForge 21.1.265本地编译打包成功：v4/neoforge-1.21.1/build/local-265/Cartograph-V4-Dev-0.4.0-dev-visibility9.jar，606213 bytes，SHA256 06D8934306E02295F47C98908A81801D8BF6EFAA1D33A467857F7E1E313305CD。历史 JAR 和全覆盖地图保留，未部署正式整合包。
- DADM复用visibility8真实源覆盖oracle、坐标、GPU QA，更新3个main源码，保留visibility8 QA世界；重新复制原始存档和地图缓存启动候选。测试进程 proc_85cbdf3704cb9ab1，待结果；不能以核心测试代替实机。
- 实机正常结束 exit=0，A/B各262144/262144真实非空列（LOD2精确页）覆盖。首批/50%/95%/100% ms：A 663/7203/8765/8894；B 987/6513/11273/11273；zoom-in 102/102/102/102；pan-return 74/74/74/74；reopen 77/77/77/77。open-local 首批1976ms、当时resolved 14736ms（15 exact）；zoom-out首批96ms、resolved943ms（5 exact/7 empty，未验证LOD5 oracle）。相比visibility8，A全覆盖11.937→8.894s，B 9.660→11.273s，50%两处皆更早，但单次运行结果不一致，不能宣称整体性能已达标。关图全量覆盖最新回归仍待做。
- 88个成功焦点批次、2783新提交区块，累计prepare 2696ms、decodeWait 4201ms、finish 11071ms；finish占已计时总和约61.6%，约126ms/批，包含校验、地图页更新、结构/指纹、dirty提交等，不能直接归因磁盘。下一轮细分finish，优先优化重复父级聚合、事务提交及页更新；对照同一源的最终屏幕95%/100%，避免扩大批次导致首屏变慢。 
- 扩大常规核心回归：87组全部通过、0失败，未执行ScaleTest/ShardScaleTest两项规模压测。实机运行过程中日志sourceErrors=0、后台累计提交14687（日志最后采样，并非全图完成）。EADM build/local-265/experiments/dadm-ui-qa-20261203/visibility9/{results.log,focus-timing.log,core-regression.log}保留；DADM保留原始7张PNG、完整日志、旧版独立世界。正式整合包未部署，两端锁释放。

### 首批小、后续合并的视口事务（visibility10）
- 沿用visibility9的有界completion-driven focus burst，首个有实际新提交的批次之前固定32候选，之后空闲队列（<=4）允许96候选，压力较高恢复32；目标变化清除首批已发布状态。仍保留8MiB已准备压缩载荷上限、2解码worker、原source/gate验证、owner串行持久化、普通归档32候选上限与全局扫描。不更改地图文件格式/聚合语义。单个已准入较大事务可能增加视口切换尾延迟，需实机确认。
- ArchiveFocusBatchTest 新增：在同一源、两个独立空地理库，以32/96续批对照，断言首批<=32、最终相同提交数量、较少非空解码/提交批次，逐一比较347个LOD0–10请求页全部entryAt内容（忽略物理事务revision）；256合成FULL全通过，25→13非空解码批。真实冻结r.-21.17.mca 1024FULL、通用核心mapper（不是Minecraft实际材质注册表）对照：32批次/7004.3ms/finish4257.6ms 对16批次/6718.8ms/finish3354.8ms，首批575.3→441.4ms，所有页内容一致。单次A/B运行、未消除JIT/缓存差异，不外推整游戏提速。11组既有相关回归通过，加新测试合计12组。
- 本地目标版编译产物 v4/neoforge-1.21.1/build/local-265/Cartograph-V4-Dev-0.4.0-dev-visibility10.jar，606391 bytes，SHA256 279D2BDB8641D448BA78C0F5030A52BBBA868C37EFB3F7AD16F474A04B0DA56E。DADM 已同步两处main修改，复用同一UI oracle和初始源/缓存复制，保留visibility9-game，候选实机进程proc_78f92f46c128cacc。未部署正式整合包。
- visibility10 实机7场景正常结束 exit=0，同样真实GPU和初始复制世界。A/B各262144/262144 LOD2预期非空列，首批/50%/95%/100% ms：A 634/7605/9808/9808；B 746/5096/8033/8116；zoom-in 111/111/111/111；pan-return 83/83/83/83；reopen 86/86/86/86。首次open-local 2250ms首批，13066ms当时15 exact；zoom-out 181ms首批/1453ms resolved，LOD5仍无真实源oracle。A填满比v9慢0.914s、B快3.157s，不能认定每处都改善；两点简单平均10.0835→8.962s。 
- 相同焦点累计2783新提交：v9 88批 prepare2696/decodeWait4201/finish11071ms；v10 45批 prepare2776/decodeWait4187/finish7711ms，finish下降30.3%，非空批次数下降48.9%。读取解码阶段没有显著提升，仍需优化首屏与进一步细分finish。最新运行源错误0、后台日志末次提交13933，非完整全局覆盖。 
- EADM保留visibility10 JAR、核心测试、UI结果和focus-timing.log，DADM保留原始7张PNG、日志及前序测试世界。下一轮优先处理首次开图已有地图页/LOD快速复用与未采集远区连续填充、检查较大批次下快速连续移动的尾延迟；细分finish内部地理事务、结构、指纹和overview失效，使用相同样本决定是否继续优化。完成LOD5真实覆盖与最新版全局100%回归、热缓存重启、正式整合包部署验收；不以固定吞吐率阻止可用版本。

### 首次开图有限预热（visibility11）
- 首次开图前，在受支持的主世界/地表维度且玩家已进入、无其他屏幕、IO队列<=4时，建立正常地图session并对实际初始相机规划最多24个父级/精确页的CPU-only一次性预热。相机为空时仅以玩家当前位置生成预热计划，不写入相机或改变首次开图位置。计划惰性计算一次，最多40个有效调度tick；结束时取消尚未完成的预热读，已缓存页面及完成观察保留；按M时交由正常可视计划接管匹配请求。无GPU上传、无额外区块采集、无长期关图轮询，不影响全局扫描和源身份检查。若玩家在预热期间远移，初始预热位置可能失效，实际可视计划会取消无关读；不声称所有场景都提速。
- 新增MapOpeningWarmupTest验证忙队列不发请求、一次计划最多24页、结束后无轮询、打开时复用及journal失效、阻塞读取超时、真实打开保留重叠在途读。全部常规核心89组通过，0失败，ScaleTest/ShardScaleTest未跑。目标NeoForge 21.1.265 本地编译打包 v4/neoforge-1.21.1/build/local-265/Cartograph-V4-Dev-0.4.0-dev-visibility11.jar，608710 bytes，SHA256 FA6CDEE7D8808B5FAF80CD6D1763F838F0664E84FE27570EEC233389A602E11C。
- DADM同步新增core文件与client修改，复用同源初始缓存、真实GPU与LOD2覆盖oracle，保留visibility10-game；候选进程proc_7abb70c3ba4eff10。实机完成，进程exit=0。未部署正式整合包。
- 同源同操作实机：首开1691ms（v10 2250ms，-24.8%），15页当时exact完成11513ms（v10 13066ms）；A首批/50%/95%/100% 776/7539/8579/8579ms，B 968/6244/9018/9047ms，两个LOD2远区各262144/262144列独立源覆盖通过。缩小129ms首批/1689ms当时resolved，LOD5未做源覆盖；放大174ms完整，返回25ms完整，重开148ms完整。A/B平均完全覆盖8.813s vs v10 8.962s，变化不大，且B和重开回退；单次样本不宣称稳定全面提速。源错误0，末次后台提交15724，非全图完成。
- 焦点2783新提交/46批，prepare2304ms、decodeWait3648ms、finish8981ms。EADM保存visibility11/{results.log,focus-timing.log,core-regression.log}；DADM保留7张PNG、测试副本、历史世界及日志。两台机锁释放。下一轮：优先把最新全局完整覆盖与热缓存重启、真实大比例覆盖验收推进至可交付，首开仍1.7s，远区仍约9s填满；进一步提速不以固定20k/s阻止已满足可用性版本。仍需检查连续快速拖动及材质，正式整合包未部署。

### visibility11 关图空缓存验收（DADM）
- 同一 BenchWorld 原始402区域文件复制到独立 cold11/game，起始无 cartograph-v4-dev；visibility11生产源码编译类加仅用于自动停机的QA hook，未更改产品代码或正式存档。18:24:11.204进入世界（COLDQA JOIN），18:34:25.992首次日志记录 discovered=true,pending=0,sourceErrors=0,committed=261772；完整扫描采样耗时614.788s。18:36:11.243达到12分钟QA退出条件，进程exit=0。提交计数不是独立源覆盖证明。实际完整地图目录524MiB。日志已转存 EADM build/local-265/experiments/dadm-ui-qa-20261203/visibility11/cold-results.log。
- EADM恢复连接；DADM新增 ViewportCoverageProbe.java 已同步EADM并在两端成功编译。按同一UI远区A相机 (-10496,8960)、scale0.16777216、450×270 GUI 请求12个LOD5页，从冻结源48区域文件独立解析47808 FULL、1344 proto，期望12238848列，逐格对比已持久化聚合的known和MapRaster.coverage：missingColumns=0,extraColumns=0,rasterMissingCells=0,errors=0，exit=0。只证明所测LOD5视口地理数据及CPU栅格覆盖完整，不证明真实GPU显示时间、材质或每列高度。日志 lod5-coverage.log 同上。原始存档及游戏产物均未修改；核验在独立副本上执行。
- 独立全局L0覆盖探针使用 cold11/verify/region 与 cold11/verify/geo，进程proc_23dcf2e1a9812cc1正常结束exit=0：402区域、262046 FULL、262046 covered、missing=0、50345 proto、errors=0、coverage=100.0000%。visibility11关图空缓存全量覆盖回归通过，cold-coverage.log已转存EADM。下一步使用该已完整缓存的独立副本重启实机，验证开图/远区/缩放/快速连续拖动与实际GPU画面覆盖，确认后部署正式整合包。产品仍为visibility11，未部署正式整合包。

