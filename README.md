# MI: Storage

Modern Industry 的仓储子系统（NeoForge 1.21.1 addon）。
本仓库只包含仓储侧代码，**不包含 Core**，也不修改 Core。

## 模块

| 模块 | 内容 |
|---|---|
| `mi-storage` | 纯逻辑：货架/托盘/库存/PLC 指令/仓储条件。只允许 import `mi-api` 与原版类 |
| `mi-storage-neoforge` | NeoForge 胶水：`@Mod` 入口、方块/方块实体/物品注册、能力暴露、GameTest |

## 依赖来源

`mi-api` 走 Core 的公开 Maven 仓库（GitHub `maven` 分支）：

- 坐标 `io.github.muxue1230.mi:mi-api:${mi_api_version}`（当前 `0.8.0`），
  `compileOnly` + `testImplementation`，仓库地址写在根 `build.gradle`；
- 运行期需要 Core 发布包（`industrial-continuum-neoforge-*.jar`，`mod_id = mi`）：
  从 [IndustrialContinuum Releases](https://github.com/MuXue1230-owo/IndustrialContinuum/releases)
  下载后放进 `libs/`，`gradlew syncMiJar` 会把它同步到 `mi-storage-neoforge/run/mods`；
- 升级 Core/API 用 `tools/upgrade-core.ps1 -ApiVersion <x.y.z> -ModTag v<x.y.z>`。

`libs/` 已在 `.gitignore`，**jar 不入库**。

## 构建

```powershell
$env:JAVA_HOME = "D:\6\dependency\jdk-21"
$env:GRADLE_USER_HOME = "D:\6\dependency\gradle-home"
.\gradlew :mi-storage:test
.\gradlew :mi-storage-neoforge:build
.\gradlew syncMiJar :mi-storage-neoforge:runClient
.\gradlew syncMiJar :mi-storage-neoforge:runGameTestServer
```

## 规约

- 逻辑模块只 import `mi-api` + 原版；禁止 import Core 实现包。
- 一托一物，不混装；批次不进所含物品的 NBT/组件。
- 不为每个库位建方块实体，不做每 tick 全扫描。
- 不手改生成的结构/配方 JSON；数值唯一来源 `tools/balance.json`，改完依次跑
  `python tools/gen_storage.py`、`python tools/gen_manual.py`、`python tools/balance_check.py`。
- 数值三档由 `balance.preset`（`raw` / `balanced` 默认 / `custom`）控制，详见生成的
  `docs/MANUAL.md` 与 `MiStorageConfig`。
- 占位资产由 `tools/gen-placeholder-assets.ps1` 生成。
- 不跑全量 `gradlew test`，逐模块跑 `tools/test-modules.ps1`。