# Cartograph V5 RC2 — 优化候选交付

状态：已完成隔离客户端运行和专项回归；2026-12-10 已在 EADM 的正式 GeoWorld-Civilization-1.21.1 整合包安装 V5 RC2 优化候选，已于 2026-12-10 发布到 GitHub 独立预发行标签 [cartograph-v5-0.5.0-rc2](https://github.com/wanstu/minecraft-cartograph/releases/tag/cartograph-v5-0.5.0-rc2)，源提交 `3fefa8b16951558f87f37682e450a13b3624c1d0`。已重新下载发布附件并核验 JAR 与 SHA256SUMS.txt，和本地已验收、已部署的生产 JAR 一致。保留 V3.1 正式版为 Latest。此候选保持 RC2 版本标识，不冒充正式 0.5.0。正式世界尚未启动，等待实际使用验证。

- Minecraft 1.21.1 / NeoForge 21.1.265 / Java 21。
- V5 地图界面、标点、区域、地图册、传送、缩放联动模型精度与独立分辨率预设。
- 大范围视口优先扫描地图中心及邻近区域；不限制全地图覆盖、不主动生成区块、不使用世界种子。
- 固定生产 JAR：`Cartograph-V5-0.5.0-rc2-coverage-priority.jar`（1024433 bytes）。
- SHA-256：`B1E1FB682D78CEEAF66E5794CE46E1B3E8F145144E4BC4D62E6AE7580BF2EF92`。
- 生产代码基线：`27f9dcb`。相对原 RC2 只有 ArchiveFocus$Cursor.class 不同；后续提交为测试与文档。
- EADM 归档：`D:\games\hmcl\cartograph-v5-rc2-supplemental-20261207\coverage-broad-20261210-new\`。

## 验收状态

原 RC2 的 129 项核心回归与 12 项原生多场景测试保持为历史证据；优化候选直接使用生产 JAR 通过 11 项相关回归，两个隔离客户端运行正常保存退出。距玩家约 10 km 的七个缺失区块在退出后全部完整持久化。固定真实存档副本在独立测试映射器下达到 7591/7591 完整覆盖，未改变源文件。真实区域候选排序前移且候选集合一致。原生远距离对照已完成：原 RC2 与优化版七个区块完整采集分别为 17.946 秒、19.194 秒，粗略可见分别为 0.897 秒、1.048 秒；均无读取失败。单次对照未显示优化版速度优势，不将候选排序当作耗时提升，也不据此断言稳定性能退化。真实游戏映射器已通过初始存档覆盖验收：51 个缺失区块在 30.299 秒内全部补全，退出后独立核查原有 7591/7591 个完整区块均已持久化（100%）。运行期间另新增 206 个完整生成区块，退出时尚未全部采集，最终动态存档覆盖为 7591/7797（97.358%）；随后使用上轮退出后的独立存档副本实机验证：206 个积压区块在 55.524 秒内全部补全，无读取失败，正常保存退出。退出后核查启动前 7797/7797 个完整区块及本轮最终存档 8109/8109 个完整区块，均为 100% 覆盖，源读取错误为 0。该结果验证此测试存档的增量补采和最终持久化，不代表任意持续高速生成场景的吞吐保证。

## 整合包安装与回退

当前正式实例的 V4.6 RC2 哈希已核实为 `325C79BF89A1763E255973C740352B47E286329B3D520B97EF24962BE43421C5`。脚本 `scripts/install-v5-rc2-priority.ps1` 支持 Plan、Install、Verify、Rollback；默认 Plan 只检查，不写入。

```powershell
pwsh -File scripts/install-v5-rc2-priority.ps1 -Action Plan
# 仅在完成发布决策、确认游戏关闭并已保留独立存档备份后执行：
pwsh -File scripts/install-v5-rc2-priority.ps1 -Action Install -CandidatePath '<已核验候选JAR>' -GameStopped
pwsh -File scripts/install-v5-rc2-priority.ps1 -Action Verify
# 如需回滚，正常退出游戏后：
pwsh -File scripts/install-v5-rc2-priority.ps1 -Action Rollback -GameStopped
```

脚本只替换 Cartograph JAR，保留 V4.6 RC2 的 .disabled 文件；不访问存档。JAR 回退不等于回退游戏或地图数据。两次隔离 mods 目录安装/回滚与重装、错误哈希及进程保护测试已通过（隔离测试中模拟进程状态）；正式实例已在确认 Minecraft 关闭后执行 Install 和 Verify，均成功。部署前完整备份 saves 至 EADM supplemental lab `pre-v5-deployment-20261210/saves`，2529 个文件、3053133271 bytes，逐文件 SHA-256 校验一致；备份校验摘要位于同目录 `backup-verified.json`。旧 V4.6 RC2 JAR 保留为 .disabled，哈希未变；新 JAR 为唯一活动 Cartograph，哈希与候选一致。正式实例尚无 V5 运行日志；隔离实机增量补采与最终完整持久化已通过上述验收，正式世界日常使用反馈尚未取得。2026-12-10 再次 Verify 通过，V5 安装与 V4.6 RC2 回退文件完整。用户无需执行安装或手动测试才能结束本阶段；实际使用反馈为后续稳定版评估输入，不是 RC2 交付阻塞。DADM 连接仍不可用，未声称已部署至该机器。

详见 [V5 工程记录](../CARTOGRAPH_UI_V5_IMPLEMENTATION.md)。
