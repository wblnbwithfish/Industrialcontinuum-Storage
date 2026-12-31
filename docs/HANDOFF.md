# HANDOFF（每次会话结束更新）

- main HEAD: e28ce98（待本地新提交）：包前缀 `io.github.muxue1230.mi.storage`（命名空间 `mi_storage`），`mi-api` **0.10.0**、运行期 Core `industrial-continuum-neoforge-0.8.3.jar`（`mods.toml` 要求 `[0.8.3,)`）；已完成 S1–S3 全套仓储设施、全套工业叉车改造（汽车式 WASD 驾驶/重力碰撞/左键回收/门架升降与骑乘取放）、低温储罐主动保冷（MI 原生 `EnergyPort` 直连 `mi:lv_cable` 焦耳/瓦特，移除 FE 适配）、立体仓库堆垛机磨损停机与扳手维护、生存合成与 11 主题研究树、世界内货物/液位/堆垛机渲染与客户端实时同步、`mi-api 0.9.0/0.10.0` 多方块货架与储罐状态读数、以及四阶段全项目 CI 加固
- 绿基线: **241 单测（40 个测试类，0 失败/错误/跳过）+ 185 GameTest + `python tools/balance_check.py` + 四阶段 `python tools/ci_check.py`**（Core `0.8.3` / `mi-api 0.10.0`）
  最新一轮（全仓深度巡检修复与优化：AGV 回收与行驶中载货守恒 / GUI 防吞货 / 散料清空换料与未成型大筒仓守恒 / 叉车下车清速与越界护栏 / 区块边界与客户端同步加固）：
  - AGV：`Agv.drainCargoForDrop()` 无视行驶态排空载货，修复 `AgvEntity.remove` 行驶中销毁丢货；`AgvEntity` 新增 `hurt()` 左键敲拆回收（生存返 `agv_spawn_egg`、无论模式载货守恒）、`getPickResult()`、沿行驶方向转向 `yRot` 与客户端交互预测；新增 `AgvTest.drainCargoForDropConservesCargoEvenWhileMoving` 与 `AgvGameTests.agv_hurt_recovers_item_and_preserves_cargo_even_while_moving`；
  - 叉车：`ForkliftEntity.removePassenger` 下车清零油门/转向与残余 `forwardSpeed`（防客户端重上车猛冲）；`pickFrom`/`placeInto` 校验 `isInWorldBounds`/`isLoaded` 及 `setBlockAndUpdate` 返回值防吞托；`hurt()` 客户端防骑乘误拆对齐；`ForkliftGameTests` 补下车清速与越界护栏断言；
  - GUI 防吞货：`AbstractStorageMenu` 新增 `storageSlotMaxStackSize` 钩子并在 `PalletMachineMenu` 将托盘槽单格上限设为 1（修复多只空托盘点击/Shift 搬入被 `setItem` 截断吞货）；`RackMenu` 插入槽覆写 `mayPlace=false`/`mayPickup=false` 防 `ClickType.SWAP`/`QUICK_CRAFT` 写入空 `HolderContainer` 吞物，并在 `tryExtract` 取空末页时自动夹回合法页码；新增 `PalletMachineGameTests.pallet_machine_gui_pallet_slot_clamps_empty_pallet_stack` 与 `RackMenuGameTests.rack_menu_insert_slot_does_not_void_items_on_swap_and_clamps_page`；
  - 散料换料与大筒仓守恒：`SiloBlockEntity`/`BulkSiloBlockEntity`/`YardStakeBlockEntity` 排空至 0 时释放 `store = null`（修复清空后永久锁死拒收异种散料）；`BulkSiloBlockEntity` 读档未成型时直接物化 `SiloStore` 保留存量（移除 `pending`），修复未成型读档出料失效与拆控制器丢货；扩展 `SiloGameTests`/`YardGameTests` 并新增 `BulkSiloGameTests.bulk_silo_empty_switches_material_and_unformed_load_conserves_contents`；
  - 客户端同步与边界加固：`SphereTankBlock` 扳手修复客户端改查 `displayRuptured()`；`RollerBlockEntity`/`SorterBlockEntity`/`AccessPortBlockEntity` 邻接查询前增 `isLoaded` 防区块边界强制加载；`TankDropSink`/`AtmTankBlockEntity` 外溢补 `isInWorldBounds` 校验；`CrateBlockEntity` 缓存 `faceSlots` 消除每 tick 数组分配；`tools/gen_manual.py` 重生成 `docs/MANUAL.md`；
  上一轮（`e28ce98`：工业叉车全套重构：汽车式 WASD 操控 + 真实物理碰撞/重力/爬半砖 + 左键回收 + 骑乘货叉取放与动态门架升降）：
  - `ForkliftEntity` 开启真实物理（移除 `noPhysics = true`，`maxUpStep() = 0.6F` 爬半砖），新增汽车式驾驶积分（`MAX_FORWARD_SPEED = 0.22`、`MAX_REVERSE_SPEED = 0.12`、滑行刹停、倒车反向转向、不随鼠标视角乱转、`lerpTo` 平滑插值、真人乘客走客户端预测 + 原版 `ServerboundMoveVehiclePacket`）、`hurt()` 左键敲拆回收（骑乘防误拆、生存返生成物品、无论模式掉托守恒）、以及骑乘态 `performForkAction`（前方 1–2 格按门架层高优先取放）与 `cycleMastLevel`（`0/1/2` 档位、`DATA_MAST_LEVEL` 同步与存档）；
  - 新增 C2S `ForkliftActionPayload`（`mi_storage:forklift_action`，校验驾驶乘客）并在 `MiStorageNeoForge` 注册；新增客户端专用 `ForkliftClientInput`（采集 `WASD` + `R` 取放 / `V` 升降门架，在 `MiStorageClient` 注册）；升级 `ForkliftRenderer` 渲染伸缩内门架与随货叉同步升降的整托/货物；
  - `tools/gen_assets.py` 补齐 9 个叉车按键与提示双语键、`tools/gen_manual.py` 重生成 `docs/MANUAL.md`；`ForkliftGameTests` 替换旧驾驶用例并新增 3 条（物理/墙体/半砖、左键敲拆回收、骑乘态货叉与门架高度），总计 **179 GameTest**；
  上一轮（`410ff25`：升级 Core `0.8.3` + `mi-api 0.10.0`，闭环 Issue #2 并通过真低压电缆供电联测）：
  - `gradle.properties` 升至 `mi_api_version=0.10.0`，`neoforge.mods.toml` 要求 `mi [0.8.3,)`，`.github/workflows/ci.yml` 默认拉取 `v0.8.3/industrial-continuum-neoforge-0.8.3.jar`；本地 `libs/` 与 `gradle/local-repo/` 已同步 `Core 0.8.3` 与 `mi-api 0.10.0` 并通过 SHA-256 校验；
  - `CryoTankGameTests` 新增 `cryo_tank_powered_by_core_lv_cable_suppresses_boil_off`：验证 `MiApi.ports().energy(...)` 识别低温储罐能源口、`mi:creative_generator → mi:lv_cable → mi_storage:cryo_tank` 真电网供电抑制蒸发（`boiledOff=0`），断开电缆并耗尽缓冲后恢复蒸发且 `amount + boiledOff == 10000L` 守恒；
  上一轮（`22b2e45`：低温储罐重构为 MI 原生 `EnergyPort`（J/W），彻底移除 NeoForge FE 适配）：
  - `CryoTank` 实现公开 `io.github.muxue1230.mi.api.energy.EnergyPort`（`EnergyMedium.ELECTRIC`、`VoltageTier.LV` 400 V、`CurrentType.ANY`，仅接收不输出），常量升级为 `DEFAULT_ENERGY_CAPACITY_JOULES = 25000L`、`DEFAULT_COOLING_POWER_WATTS = 2000L`（`Units.energyFor(2000L, 1L) = 100 J/tick`，小功率 `1..19 W` 保底 `1 J/tick`），存档键 `"energy"` 改写 `long`（`getLong` 兼容旧 `IntTag`）；
  - 删除 `CryoTankEnergyStorage` 并移除 `Capabilities.EnergyStorage.BLOCK` 注册（FE 转换归主模组 `mi:grid_tie_converter`）；`CryoTankBlockEntity` 直接实现 `EnergyPort`、`ControlPoint`/`DataPointProvider` 暴露 `ENERGY`/`ENERGY_CAPACITY`/`COOLING_POWER`/`ACTIVE_COOLING`（`energy`/`energy_capacity`/`cooling_power`/`active_cooling`）；
  - `tools/balance.json`、`BalancePreset`（`long cryoTankCoolingPowerWatts`）、`MiStorageConfig`（`cryo_tank.coolingPowerWatts` `LongValue`）、`tools/balance_check.py`（放宽 `L` 后缀与下划线正则）与 `tools/gen_manual.py`（重生成 `docs/MANUAL.md`）全链路对齐；
  - `CryoTankTest`、`BalancePresetTest`、`CryoTankGameTests`（断言 `Capabilities.EnergyStorage.BLOCK == null` 并校验 `EnergyPort` 全契约）与 `ClientSyncGameTests` 同步更新；
  上一轮（`981f6eb`：低温储罐主动保冷 + AS/RS 堆垛机磨损强制停机与 `mi:wrench` 维护 + `loc_take` 模拟一致性）：
  - 低温储罐主动保冷（初版 FE 接入，已于本轮按方案 B 重构为 MI 原生 `EnergyPort`）：
    * `CryoTank` 新增 `DEFAULT_ENERGY_CAPACITY = 10000`、`DEFAULT_COOLING_FE_PER_TICK = 40`、4 参构造、能量缓冲区（`receiveEnergy`/`setEnergyStored`）与主动保冷状态 `activeCooling()`：罐内有液且电量足够时每 tick 消耗 `coolingFePerTick` 抑制全部蒸发（`BOILED_OFF` 不增），空罐消耗 `0 FE` 休眠，电量不足或 `coolingFePerTick=0` 时停止保冷并恢复蒸发；`resetContents()` 清除 `activeCooling` 同时保留 `energyStored`，`save`/`loadInternal` 持久化 `"energy"` 与 `"active_cooling"`；
    * NeoForge 侧新增 `CryoTankEnergyStorage`（仅接收不提取）并在 `MiStorageNeoForge.onCapabilities` 为 `CRYO_TANK` 注册 `Capabilities.EnergyStorage.BLOCK`；`CryoTankBlockEntity` 接入 `MiStorageConfig.cryoTankCoolingFePerTick()`、`serverTick` 按能量/保冷状态变化节流置脏同步、`ControlPoint`/`DataPointProvider` 新增 `ENERGY`/`ENERGY_CAPACITY`/`ACTIVE_COOLING`（`energy`/`energy_capacity`/`active_cooling`）、客户端同步瞬态 `DisplayCooling`（不落盘）驱动 `TankGaugeRenderer` 顶部保冷状态灯（青色主动保冷 / 琥珀色被动蒸发 / 暗灰空闲）；
    * `tools/balance.json`、`BalancePreset`、`MiStorageConfig`（`cryo_tank.coolingFePerTick`）、`tools/balance_check.py` 与 `tools/gen_manual.py`（重生成 `docs/MANUAL.md`）全链路对齐；
  - AS/RS 堆垛机磨损强制停机与扳手维护：
    * `Asrs` 在 `insert`（含多格拆分 `while (remaining > 0 && !wornOut())` 精确在 `WEAR_CAPACITY_STEPS` 截断及 `simulate` 磨损预算对齐）、`extract`、`relocate` 与 `tickTasks` 强制校验 `wornOut()`（磨完后拒收/拒取/暂停队列并保持暂存与队列货物 100% 守恒，`cancelQueue`/`takeOutput` 仍可安全取回），新增 `Asrs.repair()` 清零 `wearSteps`；
    * `AsrsBlock` 接入 `mi:wrench` 右键维护（客户端/服务端以 `displayRepairable` / `wearSteps > 0` 严格对齐，未磨损时返回 `PASS` 且不误把扳手放入仓库）；`AsrsBlockEntity` 同步瞬态 `DisplayRepairable`（不落盘）、`repair()` 立即刷新同步、`loadAdditional` 在缺少 `TAG_WEAR` 时复位 `wearSteps = 0L`；
    * 新增 `StorageHost.extractableCount(Item)`（`AsrsBlockEntity` 计入暂存 + 未磨损时库位存量），修正 `LocTakeCommand` `SIMULATE=1` 与真实取出的数量一致性；
  - 测试增量：新增 6 条单测（`CryoTankTest` 3 条、`AsrsTest` 2 条、`AsrsQueueTest` 1 条）与 3 条新 GameTest（`CryoTankGameTests`、`AsrsGameTests`、`LocWriteCommandGameTests`）+ 扩展 `ClientSyncGameTests`，总计 **240 单测（40 类）+ 175 GameTest** 全绿；
  上一轮（`d6d441d`：生存配方与研究树 + 世界内视觉渲染/客户端同步 + 多方块 `rack_bay`/储罐状态读数 + 生成器与 CI 同步）：
  - 生存合成与 11 主题研究树（`tools/gen_storage.py`）：
    * 生成全部 38/38 个注册物品的 `data/mi_storage/recipe/*.json`（35 方块 + `label`/`forklift_spawn_egg`/`agv_spawn_egg`）；
    * 生成 11 个 MI 研究主题 `data/mi_storage/mi/research/*.json`（`unit_load`、`bulk_handling`、`wms_data`、`pallet_automation`、`bulk_yards_and_silos`、`fluid_and_gas_vessels`、`high_density_racks`、`automated_warehousing`、`cryo_and_sphere_vessels`、`controlled_zones`、`mobile_logistics`），覆盖全部 38 物品且 0 重复解锁；
    * 新增 `RecipeAndResearchGameTests`（2 条）验证服务端配方管理器覆盖全部 38 物品与研究主题 JSON 解析；
  - 世界内视觉渲染与客户端实时同步：
    * 客户端注册 10 个 `BlockEntityRenderer`（`MiStorageClient.onRenderers`）：`UnitLoadBlockEntityRenderer`（`PALLET`/`ROLLER`/`SORTER`/`WEIGH_SCALE`/`SCAN_GATE`，带 `Roller`/`Sorter` 客户端进度插值推进）、`TankGaugeRenderer`（`ATM_TANK`/`GAS_HOLDER`/`CRYO_TANK`/`SPHERE_TANK` 四面工业视镜液位条 + 球罐状态 LED）、`AsrsStackerRenderer`（`ASRS` 库容条、动态堆垛车滑块及磨损/队列 LED）；`ForkliftRenderer`/`AgvRenderer` 渲染同步载货；
    * 10 个 BE 实现轻量纯展示 `getUpdateTag` + `handleUpdateTag` + `onDataPacket`（不污染 `saveAdditional` 磁盘存档，缺省字段时正确复位、覆盖标签清除与称重台清空重置；`CryoTankBlockEntity` 按变化节流、`AsrsBlockEntity` 按状态变化检测发包）；
    * `ForkliftEntity`（`DATA_CARGO`/`DATA_CARGO_ITEM`/`DATA_CARGO_FILL`）与 `AgvEntity`（`DATA_CARGO`）新增 `SynchedEntityData` 同步；新增 `ClientSyncGameTests`（3 条）覆盖 10 个 BE 与两类实体的同步往返及无盘污染；
  - `mi-api 0.9.0` 多方块货架与储罐空手状态读数：
    * `MultiblockRackLookup` 新增 `extractPallet`/`insertPallet`（复用 `MiStorage.palletMaterializer()` 与 `StorageEvents`），接入 `ForkliftEntity.pickFrom`/`placeInto` 与 `RackBayBlock.useItemOn`（支持已成型多方块 `rack_bay` 直接右键整托上架或经 `ManualIO` 填散件）；
    * 新增 `TankStatusHelper` 并接入 `AtmTankBlock`/`GasHolderBlock`/`CryoTankBlock`/`SphereTankBlock` 的 `useWithoutItem` 空手右键动作栏状态读数（流体名、存量/容量 mB、液位%、温度 °C、压力 bar 及空罐/未成型/损毁提示）；
    * `MultiblockRackLookupTest` 新增 1 条空值/边界单测（共 234 单测），新增 `TankStatusAndMultiblockGameTests`（2 条）覆盖四类储罐读数与多方块 `rack_bay` 交互；
  - 生成器与 CI 加固：
    * `tools/gen_assets.py` 新增 11 个研究主题标题/描述键及 4 个储罐状态提示键（`en_us`/`zh_cn` 共 87 键），`tools/gen_manual.py` 同步更新 `docs/MANUAL.md`；
    * `tools/ci_check.py` 在 `--static` 与 `--jar` 扩展：100% 配方/研究覆盖校验、配方环路可接地校验、`%s` 本地化占位符一致校验、`research.mi_storage.<topic>`(+`.desc`) 双语键校验及同步 BE 的 `handleUpdateTag` ↔ `onDataPacket` 配对静态校验。
  上一轮（`1cdf75f`：`mi-api 0.9.0` / Core `0.8.2` 深化收口 + 四类储罐拆除清理 + 资产生成/CI/GameTest 卫生）：
  - `mi-api 0.9.0` 集成（含 Commit 1 `c5f7f6a` + Milestone 2 深化）：
    * `SphereTank` 接入 `mi-api 0.9.0` `VesselSafety`（`FixedValve(1.6 bar, 1.3 bar, 100‰)`）统一管理安全阀泄放与超压 `RUPTURED`/修复；
    * `ScanGateBlockEntity` 命中过滤规则（非 simulate）经 `MiApi.plc().postEvent(new PlcEvent(..., EVENT_SCAN_MATCH = 10, count, itemId))` 推 PLC 事件；`Api090IntegrationGameTests` 验证 `StorageEvent` 自动转发至 PLC/基础控制器、`PlcApi.subscribe`、`StorageApi.removeListener`（幂等返回值）与 `StructureApi` 未加载区块零加载查询；
    * 多方块货架查询：`MultiblockRackLookup` 经 `StructureApi.structureAt` / `logicAt` 按控制器或任意已加载成员解析已成型 `RackLogic`（不加载未加载区块），接入 `LocSupport` 与 `StorageInventoryProvider`（`MultiblockRackLookupTest` 覆盖空值与边界安全）；
    * `RackLogic` 补 `onResumed(StructureContext)`（恢复 `storage` 并置 `idle()`，不调用 `ctx.markDirty()`）与 `writeDataPoints(DataPointSink)`（`occupied`/`free`/`slots`/`total`/`kinds`，`storage == null` 时全发 `0L`），`RackLogicTest` 新增两条单测；
    * **为什么暂保留 `RackControllerBlockEntity` 而不切 `StructureApi.newController`/`trackController`**：经 Core `0.8.2` 字节码核对，`newController` 生成的 `ControllerBlockEntity` 仅实现 `DataLabeled`/`MiConfigurable`，未实现 `ControlPoint`/`DataPointProvider`/`RackHost`/`StorageHost`，且 `ControllerBlock.useWithoutItem` 硬连 Core 内部 `ControllerBlockEntity.menuOpener`（无自定义 `MenuProvider` 钩子）；切换会同时破坏 `RackMenu`、`ControlPoint`/数据网络、~12 套无 `rack_bay` 单放控制器 GameTest 及既有世界 NBT/blockstate 兼容，因此延后至 `mi-api` 为控制器开放 `ControlPoint`/`DataPointProvider`/自定义 GUI 钩子后再行替换；
  - 四类储罐拆除流体清理：
    * 逻辑层 `AtmosphericTank` / `GasHolder` / `CryoTank` / `SphereTank` 新增 `dismantle(DropSink)`（`TankDismantleDropSinkTest` 2 条单测）；
    * 加载器侧新增 `TankDropSink implements DropSink`：液体罐（常压罐/低温罐/球罐）生存拆除在周围已加载可替换位置放置 `min(8, amount / 1000)` 格流体源（不足 1000 mB 余量不落方块，跳过 `fluidState.isEmpty() || fluidState.createLegacyBlock().isAir()` 并与 `AtmTankBlockEntity.spillToWorld()` 对齐该 `isAir()` 护栏）；气柜生存拆除走 `TankDropSink.gasVenting()` 直接放散、不向世界放液体方块；
    * `SphereTankBlockEntity.dropContents` 在未成型 `tank == null && pending != null` 时先按 `loadKeepingOverflow` 物化再拆除并清 `pending`，防止读档未成型球罐拆罐丢液；四类储罐方块均在 `playerWillDestroy` 创造模式打 `markContentsDropped()` 保证零外泄，并在 `onRemove` 非同类替换时先 `dropContents` 再 `super.onRemove`；新增 `TankDismantleGameTests` 3 条全绿；
  - 16x16 工业像素美术 + 3D 方块/实体模型：
    * 新增 `tools/gen_assets.py`（支持 `--art` / `--data` / `--all`，默认 `--all`；`PIL` 惰性导入于 `run_art()` 内部，无 Pillow 也可跑 `--data`），生成 55 张 16x16 工业贴图、3 张 16x16 物品图标、2 张 64x64 4x4 实体图集、39 个方块模型（含 `pallet`/`cage`/`roller`/`sorter`/`weigh_scale`/`scan_gate`/`yard_stake` 真实 3D 模型及 `access_port_in`/`out`、`vibrator_off`/`on` 状态模型）、38 个物品模型、35 个 blockstate、33 个方块战利品表（排除 `pallet`/`cage`）、`mineable/{pickaxe,axe}.json` 与 `en_us`/`zh_cn` 语言文件；
    * `MiStorageBlocks` 为 `pallet`/`cage` 补 `.noOcclusion()`；`ForkliftRenderer`/`AgvRenderer`/`PlaceholderBoxRenderer` 升级为基于 64x64 4x4 UV 图集的多部件 3D 实体渲染；`ForkliftEntity` 骑乘时同步 `setYRot(rider.getYRot())`；
    * `tools/gen-placeholder-assets.ps1` 默认仅生成数据资产（`loot_table` / `mineable` 标签 / `lang`）并清理重复战利品列表，仅传 `-ForcePlaceholders` 时才生成占位图与平面模型，不再意外覆盖 16x16 美术与 3D 模型；
  - 全项目四阶段 CI 加固：
    * `tools/ci_check.py` 与 `.github/workflows/ci.yml` 对齐 Core `0.8.2`：校验模型 `#key`/parent 贴图引用、战利品表目标方块匹配、结构 JSON 方块 ID 与符号合法性、研究 JSON `icon`/`unlocks` 指向已注册 ID、`MiStorageBlocks`→`ITEMS` 与 `MiStorageBlockEntities` 注册完整性；`--unit-reports` 扫描全部含 `@Test`/`@ParameterizedTest`/`@RepeatedTest` 的类（39→40 类 / 233 用例）；`--jar` 校验 35 方块/物品/实体资产、战利品表、挖掘标签、结构/研究 JSON 与全部关键注册类；`--gametest-log` 全仓扫描 `@GameTest`（165 条）并扩展日志错误/资源加载异常模式；
  - GameTest 卫生清理：
    * 补齐 7 个 GameTest 文件共 15 处 `MiApi.storage().addListener(...)` 的 `removeListener` 清理（同步与 `runAfterDelay` 异步路径 `try/finally` + 异常兜底），零监听器泄漏；
    * 15 个 GameTest 文件内所有原 `rel >= 6` 用例全部收进 `empty` 模板水平 `1..5`（`ZoneRoomGameTests` 5×5×5 围护移至 `(3,3,3)`、`BulkSiloGameTests` `d=5` 移至 `(3,1,3)` 而 `d=7` 缩容用例放高空 `y=10` 并清壳、`SphereTankGameTests` 3 条用例按 `y=14/26/38` 错层并在结束前清球壳），彻底消除邻居格串区风险；
  上一轮（试玩反馈：叉车像没做完）：`ForkliftEntity.interact` 潜行右键改为按
  `玩家朝向侧 → 左 → 右 → 背面 → 上 → 下` 搜索叉车紧邻方块（空槽取第一处可取的整托 / 有货放第一处可放位置，
  码垛机托盘槽仍只出不进）；放置到空位前跳过被玩家/生物占着的格子（忽略掉落物实体）；
  骑乘保持 `noPhysics = true`（试过开启碰撞，GameTest 世界 tick 暴涨卡死，已回退）；客户端 `interact` 返回 SUCCESS 做挥手预测；
  新增 GameTest `forklift_sneak_searches_adjacent_blocks`；手册叉车行与试玩包 README 同步；
  上一轮（试玩反馈：托盘交互不了，导致整托拿不到、其他机器都试不了）：`PalletBlock` 加人工交互——
  手持标准 64 堆叠散件右键托盘方块装货（首次建 `PalletRecord`，一托一物，托盘 16 堆/物料笼 27 堆，
  异种/满托 FAIL 不吞物品；潜行右键交回默认放方块）、空手右键取回一组（≤64，取空移除记录回到空托）、
  潜行+空手右键连货收回成物品（保留 `pallet_id`，`markDropped` 抑制 `onRemove` 掉落，创造也能拿整托）；
  码垛机托盘槽可预先放空托盘/空物料笼（仍拒收整托与散件），攒满 16 堆后原位换成对应容器整托
  （物料笼保留 27 堆容量；槽空时仍自动产出托盘）；`PalletItem` 提示补人工操作行；新增 GameTest 3 条
  （托盘装/卸/取空/满托上限/物料笼容量、潜行收回保留 id 无重复掉落、码垛机空容器槽产出）；手册与试玩包 README 同步；
  上一轮（试玩反馈）：人工右键取放——新增 `neoforge/ManualIO`（手持物品右键放入 / 空手右键取出一组，
  客户端 simulate 预判、服务端落盘，被拒返回 PASS 不吞物品），接入辊筒、分拣器（潜行空手取回 / 普通空手开界面）、
  称重台、扫描门（同分拣器）、存取口（送入/取出/潜行切换进料口-出料口）、料仓/堆场标桩/大型筒仓（散料倒入/铲出）、
  驶入式与重力货架/立体仓库（整托入库/出库）、料箱穿梭库（散件入库/取出）、货架控制器（手持整托直接入库）；
  工业箱 GUI 改为 6 行可见 + 右侧滚动条——`AbstractStorageMenu.MAX_VISIBLE_ROWS=6` / `HIDDEN_SLOT_Y=-9999`、
  `setStorageSlotLayout` 只替换 Slot 对象（须手动补 `slot.index`，否则客户端点击发错槽号）并把滚出可见区槽挪到屏幕外，
  `CrateMenu` 玩家背包固定在可见区下方，`AbstractStorageScreen` 画轨道/滑块并处理滚轮与拖动、`renderSlot` 跳过隐藏槽，
  `CrateScreen` 锁定格金框跳过隐藏槽；新增 `ManualInteractionGameTests` 6 条（含工业箱布局/滚动槽位索引不变）；
  手册设施表/交互表补人工取放与滚动条并重生成 `docs/MANUAL.md`；试玩包 README 同步；
  上一轮：手册托盘货架行注明 interim 现状（`rack_bay` 结构段占位、成型校验待 C1、控制器固定 128 库位）并重生成；
  上一轮：新增 `rack_menu_paging_maps_grid_and_clamps`（60 托 2 页、翻页按钮映射库位与越界 -1、首末页夹取）；
  上一轮：手册 §1 补挖掘工具标签说明（机器/结构方块 pickaxe、木托盘 axe）并重生成 `docs/MANUAL.md`；
  上一轮：新增 `pallet_block_save_load_keeps_id_and_record`（地面物料笼存读档保留 pallet_id 与 27 堆记录）；
  10 处拆除/破坏掉落断言由固定 `runAfterDelay` 改 `GametestWait.waitUntil`（服务端卡顿时 QueuedDrops 分 tick 掉落偶发读 0）；
  上一轮：`GuiOpenGameTests.gui_blocks_consume_right_click` 扩展：除 10 个 GUI 方块空手右键返回
  消耗动作外，对 MenuProvider 型 BE（工业箱 / 码垛机）再断言 `createMenu` 非空且槽数 = 容器槽 + 36
  （货架/分拣器/扫描门/冷库/危险品库用 SimpleMenuProvider 包装，BE 本身不实现 MenuProvider）；
  上一轮：新增 `GuiOpenGameTests.gui_blocks_consume_right_click`（10 个 GUI 方块空手右键经
  `useWithoutItem` 返回消耗动作）；`agv_follows_guide_marker_route_and_carries_cargo` 轮询时显式
  `AgvEntity.tick()` 去抖动（远端区块偶发不 tick 实体导致条件等待超时）；
  上一轮：修复 `RackMenu.canGiveToPlayer/giveToPlayer` 遍历 `Inventory.getContainerSize()`（含盔甲/副手槽）
  导致主背包满时托盘可能进盔甲槽的问题，改为只遍历 `Inventory.INVENTORY_SIZE`（36 格主背包），
  `rack_menu_extract_rejected_when_inventory_full` 改为只塞满 36 格并断言盔甲槽空；
  上一轮：修复 GUI 槽位规则被绕过——1.21 原版 `Slot.mayPlace` 恒 true 不查 `Container.canPlaceItem`，
  `AbstractStorageMenu.addStorageSlots` 改匿名 `Slot` 覆写 `mayPlace` 委托 `container.canPlaceItem`，
  工业箱锁定格与码垛机/拆垛机散件槽/托盘槽规则在 GUI 生效；新增 GameTest
  `pallet_machine_gui_quickmove_and_slot_rules`、`crate_gui_locked_slot_rejects_other_items`；
  上一轮：手册设施表辊筒行由过时「LINK 站链」改为实际输送行为并重生成 `docs/MANUAL.md`；
  上一轮：手册交互表补齐码垛机/拆垛机、存取口、称重台三行并重生成 `docs/MANUAL.md`
  （`balance_check.py` 通过；代码与测试基线不变）；
  上一轮：新增 GameTest `forklift_save_load_keeps_pallet`（叉车存读档保留 pallet_id）、
  `forklift_spawn_item_spawns_entity`（生成物品右键地面生成并消耗）、
  `agv_save_load_keeps_cargo_and_position`（AGV 存读档保留载货与逻辑坐标）；
  上一轮：新增 GameTest `ForkliftGameTests.forklift_rides_along_rider_facing`（玩家骑乘后
  每 tick 沿乘客朝向位移 `RIDE_SPEED`、垂直轴不变；此前只验证了 `startRiding` 未验位移）；
  上一轮：模组方块挖掘工具标签——`tools/gen-placeholder-assets.ps1` 新增生成
  `data/minecraft/tags/block/mineable/pickaxe.json`（全部机器/结构方块）与 `axe.json`（木托盘）并重跑
  （此前无任何挖掘标签，镐/斧无提速）；新增 GameTest `all_storage_blocks_have_mining_tool_tag`
  （全部注册方块带标签且铁镐/铁斧 `getDestroySpeed > 1`）；
  上一轮：叉车/AGV 实体右键交互修复——`ForkliftEntity`/`AgvEntity` 覆写 `isPickable()` 返回 true
  （原版 `Entity` 默认 false，客户端右键射线点不到实体）；`ForkliftEntity.interact` 普通右键骑乘
  （`player.startRiding`，此前无任何骑乘入口）、潜行+右键保留拾放；`AgvEntity.interact` 新增玩家人工装卸
  （手持物品装货/空手卸进背包，行驶中 PASS）；新增 GameTest `forklift_interact_rides_and_sneak_uses_blocks`、
  `agv_player_interact_loads_and_unloads_cargo`（经 `player.interactOn`）；手册交互表补 AGV 人工装卸行并重生成；
  上一轮：叉车可拾放地面托盘/物料笼方块与码垛机/拆垛机托盘槽——`ForkliftEntity.pickFrom` 新增
  `PalletBlockEntity` 分支（`markDropped()` + `removeBlock`，带 id 载带原 `pallet_id` 的容器物品，空托纯容器物品）
  与 `PalletMachineBlockEntity` 分支（取托盘槽整托/回收空托）；`placeInto` 新增空位分支（目标可替换时放成
  对应 `PalletBlock` 方块并 `setPalletId` 回填同一 id）与 `PalletMachineBlockEntity` 分支（`canPlaceItem` 校验，
  码垛机托盘槽只出不进放置被拒）；新增 GameTest `forklift_picks_and_places_ground_pallet_blocks` 与
  `forklift_picks_and_places_pallet_machine_slot`；`tools/gen_manual.py` 设施表补叉车行、交互表补叉车拾放说明
  并重新生成 `docs/MANUAL.md`；
  上一轮：新增称重台/扫描门红石端到端 GameTest（相邻原版比较器实读模拟输出；核对字节码确认
  `BlockEntity.setChanged()` 已通知邻更新，未改生产代码）；AGV 路线用例由固定 `runAfterDelay(5)`
  改为 `GametestWait.waitUntil(!moving(), 100)` 防偶发调度误报；修正 `AccessPortBlockEntity` 过期注释；
  上一轮：贴标签（`LabelItem`）与部分拆垛（`PalletMachineBlockEntity.tickDepalletizer`）重建
  `PalletRecord` 时改用 7 参构造保留 `container` / `capacityStacks`，修复物料笼贴标签/拆垛后退化成托盘；
  两条现有 GameTest 补容器/容量断言；
  上一轮：四个设置界面硬编码英文标签改为 `Component.translatable`（`gui.mi_storage.apply` /
  `sorter.rule` / `sorter.face.*` / `scan_gate.filter` / `cold_room.target` / `hazard_store.class`），
  语言键经 `gen-placeholder-assets.ps1` 生成并在 GameTest 中校验 en/zh 均存在；
  上一轮：四个设置类 payload 被 handler 拒绝时向玩家发动作栏提示
  `message.mi_storage.setting_rejected`（语言键 en/zh 经 gen-placeholder-assets.ps1 生成），
  新增 GameTest `settings_payloads_reject_invalid_and_have_feedback_text`，手册交互表同步；
  上一轮：`AtmTankBlockEntity.revalidateBerm` 在 `awaitingChunks` 时不再改写 `contained`
  （避免读档瞬间清掉存档的「有堤」判定导致溢流外泄）；冷库/危险品库 `awaitingChunks` 注释改为与实际一致
  （按未成型处理+退避重试；尝试保留旧区会因破墙洪水泄入未加载区块而永判成型，GameTest 已否决该方案）；
  上一轮：常压储罐防火堤读档区块未加载重试——`AtmTankBlockEntity.revalidateBerm` 记录未加载区块，
  未成环且扫到未加载时置 `awaitingChunks` 指数退避重试（20→…→400 tick），`AtmTankBlock` 补 `getTicker`；
  上一轮：大型筒仓/球罐读档区块未加载重试——两个 `revalidateShape()` 扫描时记录未加载区块
  `sawUnloaded`，置 `awaitingChunks` 并按 20→…→400 tick 指数退避重试，`BulkSiloBlock` /
  `SphereTankBlock` 补 `getTicker`（与冷库/危险品库同策略）；修复跨区块结构读档被判未成型后
  永不重试的锁死；
  上一轮：大型筒仓结拱无法疏通修复——`BulkSiloBlockEntity` 补 `vibrate()` 与进料时
  `vibrateFromNeighbors()`，`VibratorBlock.vibrateAround` 同时疏通 `SiloBlockEntity` /
  `BulkSiloBlockEntity`；新增 GameTest `BulkSiloGameTests.bulk_silo_vibrator_clears_jam`；
  `gen_manual.py` 补说明并重新生成 `docs/MANUAL.md`；
  上一轮：数据点与 ControlPoint 读键对齐——补常压罐 `temperature/overflow`、气柜 `temperature`、
  低温罐 `temperature/boil_rate`、球罐 `temperature/max_pressure_bar/safety_valve_bar/overflowed`、
  料仓 `capacity`、筒仓 `volume`、堆场 `capacity`、料箱库 `aisles/bays/levels`、
  立库 `lanes/bays/levels`、存取口 `items_rate/pallets_rate`、称重台 `redstone/loaded`、
  扫描门 `loaded/matched/pulse/redstone`；`DataNetworkGameTests` 补断言并新增
  `tanks_and_bulk_hosts_expose_control_parity_data_points`；
  上一轮：修复冷库/危险品库 `Room.contains` 只按包围盒判定——`EnclosedZone.Result` 增逐格成员
  `interior` 与 `contains(x,y,z)`（`floodDetailed` 传入 `visited`），两个 BE 的 `roomView.contains`
  改走该精确判定，避免 Core `RoomApi.roomsAt/property` 把内部隔墙/凹角算进房间；
  单测 `EnclosedZoneTest` 补断言 + 新增 `interiorObstacleExcludedFromContains`；
  新增 GameTest `ZoneRoomGameTests.cold_room_room_view_contains_only_interior_cells`；
  上一轮：球罐损毁态玩家修复路径——`SphereTankBlock.useItemOn` 检测手持 Core 扳手
  `mi:wrench`（经 `BuiltInRegistries` 按 id 取，不 import Core 类）且控制器 `ruptured()` 时
  调 `SphereTankBlockEntity.repair()` 清除损毁并恢复收料，其余物品仍走桶交互；
  新增 GameTest `SphereTankGameTests.sphere_tank_wrench_repairs_rupture`；
  `gen_manual.py` 球罐行/交互表补扳手修复说明并重新生成 `docs/MANUAL.md`；
  上一轮：托盘/物料笼物品提示——`PalletItem.appendHoverText` 显示容量（托盘 16 堆/1024 个、
  物料笼 27 堆/1728 个），满托（带 `pallet_id`）额外金色「已装载货物（不可堆叠）」；
  `gen-placeholder-assets.ps1` 新增 `tooltip.mi_storage.pallet.capacity/.loaded`（en/zh）并重跑；
  `gen_manual.py` 交互表补该行并重新生成 `docs/MANUAL.md`；
  新增 GameTest `PalletGameTests.pallet_tooltip_shows_capacity_and_loaded`（翻译键/参数/金色样式/双语键）；
  上一轮：`tools/gen_manual.py` 新增第 4 节「交互与界面（S1–S3）」（工业箱锁定格、货架分页 GUI、
  分拣器/扫描门/冷库/危险品库配置界面、储罐桶装交互、叉车/AGV 生成物品、标签），重新生成 `docs/MANUAL.md`；
  上一轮：冷库/危险品库 `awaitingChunks` 重试改指数退避（20→…→400 tick 封顶，围护变化仍即时重算），
  避免开放世界/测试里每 20 tick 反复 16384 格洪水填充；
  注意：`runGameTestServer` 偶发（约 1/5）批次卡死——批次里少数用例停在 `GameTestInfo.chunksLoaded=false`
  等区块加载、不吃超时（服务端仍正常 tick，进度条 42/50 不动）；同一代码重跑即过，属 vanilla GameTest
  调度抖动，遇到时杀掉 java 重跑即可；
  上一轮：四个配置界面（Sorter/ScanGate/ColdRoom/HazardStore）`setInitialFocus` 聚焦首个输入框 +
  Enter 等同 apply；修正 `RackMenu` 过期注释；
  上一轮：`ForkliftGameTests` 骑乘用例由诊断打印改为真实断言 `forklift_player_can_ride`
  （mock 玩家 `startRiding/getVehicle/乘客数/stopRiding`；`FakePlayer` 覆写 `startRiding` 恒 false 不能用）；
  修正 `ForkliftEntity`/`AgvEntity` 过期渲染注释；
  上一轮：叉车/AGV 占位实体渲染（`PlaceholderBoxRenderer` + `ForkliftRenderer`/`AgvRenderer`，
  `gen-placeholder-assets.ps1` 生成 `textures/entity/forklift.png`、`agv.png`）；
  GameTest 稳定性：`build.gradle` 每次 `runGameTestServer` 前清 `run/world`（持久化世界曾 600MB+ 卡死卸载队列）；
  `CreativeBreakGameTests` 相对坐标收进 ≤5 + 清残留同步断言；`MiniLoadGameTests` 清残留 + `take` 清掉落；
  `LootTableGameTests` 落点移 rel(5,5,5)；`AgvGameTests.entity_placeholder_textures_present`；连续 3 次全绿；
  上一轮：补战利品表——`gen-placeholder-assets.ps1` 为 33 个可放置方块（托盘/物料笼除外）生成
  `data/mi_storage/loot_table/blocks/<name>.json`（掉落自身），修复此前破坏方块不掉落方块物品；
  新增 `LootTableGameTests.all_storage_blocks_drop_themselves`；
  上一轮：创造页签 + AGV 生成物品——新增 `MiStorageCreativeTab`（`mi_storage:storage`，收录全部
  模组物品）、`AgvSpawnItem` + `AGV_SPAWN_ITEM`（右键生成 AGV 并立刻初始化逻辑坐标，此前无生成物品）；
  `gen-placeholder-assets.ps1` 补两张生成物品贴图/模型与 `agv_spawn_egg` / 页签语言键并重跑；
  新增 GameTest `AgvGameTests.agv_spawn_item_and_creative_tab`；
  上一轮：冷库目标温度 GUI——新增 `ColdRoomTargetHandler` / `SetColdRoomTargetPayload` /
  `ColdRoomMenu` / `ColdRoomScreen`（菜单类型 `COLD_ROOM`、payload 注册、`ColdRoomBlock.useWithoutItem`
  右键打开）；`ColdRoomBlockEntity.setTargetCelsius` 校验后同步客户端 + 更新包；
  新增 GameTest `ZoneRoomGameTests.cold_room_target_handler_and_sync`；
  上一轮：修掉两条偶发并发抖动用例——`PalletGameTests.seedPallet` 先清空气再放托盘拿全新 BE
  并清理自己的掉落物；`SorterRuleGameTests.placeSorter/placeRoller` 摆前清掉同坐标残留单元；
  连续两次 GameTest 全绿（123 × 2）；
  上一轮：危险品库分类 GUI——新增 `HazardClassHandler` / `SetHazardClassPayload` /
  `HazardStoreMenu` / `HazardStoreScreen`（菜单类型 `HAZARD_STORE`、payload 注册、`HazardStoreBlock.useWithoutItem`
  右键打开）；`HazardStoreBlockEntity.setHazardClass` 同步客户端 + 更新包 + 数据点 `hazard_class`；
  新增 GameTest `ZoneRoomGameTests.hazard_store_class_handler_and_sync`；
  上一轮：储罐桶交互——新增 `TankBucketInteraction`（`FluidUtil.interactWithFluidHandler`），
  常压罐 / 气柜 / 低温罐 / 球罐四类方块 `useItemOn` 接入空桶装罐与流体桶倒入；
  新增 GameTest `AtmTankGameTests.atm_tank_bucket_interaction`；
  上一轮：冷库 `writeControl`——`ColdRoomBlockEntity.writeControl("TARGET_C", v)` 校验 -30..10°C
  与有限值后写入目标温度并 `setChanged`；新增 GameTest `ZoneRoomGameTests.cold_room_write_control_sets_target`；
  上一轮：扫描门过滤规则 GUI——新增 `ScanGateRuleHandler` / `SetScanFilterPayload` /
  `ScanGateMenu` / `ScanGateScreen`（菜单类型 `SCAN_GATE`、payload 注册、`ScanGateBlock.useWithoutItem`
  右键打开）；`ScanGateBlockEntity` 实现 `getUpdatePacket/getUpdateTag` 且 `setFilter` 后同步客户端；
  新增 GameTest `ScanGateGameTests.scan_filter_handler_and_sync`；
  上一轮：辊筒链输送速度修复——`RollerBlockEntity.tryPullFromBehind` 从上游辊筒拉取前
  要求 `prev.progress() >= 1.0`（此前下游空辊筒每 tick 直接拉走，慢速档在途时间被绕过）；
  新增 GameTest `RollerGameTests.roller_chain_respects_travel_time`；
  上一轮：工业箱锁定格同步客户端——`CrateBlockEntity` 实现 `getUpdatePacket/getUpdateTag`
  （完整存档标签含锁定表与槽内容），`setLock` 后 `sendBlockUpdated`；`CrateScreen.renderBg`
  对锁定槽位描金色边框；新增 GameTest `CrateGameTests.crate_lock_state_syncs_via_update_tag`；
  上一轮：`IndustrialCrateBlock` / `PalletMachineBlock` 的 `openMenu(be)` 改 `openMenu(be, pos)`，
  修复客户端菜单构造读不到附加坐标；上一轮：`SorterBlock.useWithoutItem` 右键打开 `SorterMenu`；`SorterBlockEntity` 实现
  `getUpdatePacket/getUpdateTag` 并在 `setRule/setLabel` 后 `sendBlockUpdated` 同步客户端规则；
  `SorterRuleGameTests` 补更新包规则往返断言；
  上一轮：`SorterRuleHandler.MAX_RULE_LENGTH=128` 拒绝超长规则，`SetSorterRulePayload.handleServer`
  校验玩家到分拣器 ≤8 格；`RackMenu/SorterMenu.stillValid` 改 `Container.stillValidBlockEntity`；
  `RackMenu.tryExtract` 改先预检背包再 `extractPallet`，取到后才发放物品，
  背包满拒绝且不推 RETRIEVE；新增 GameTest `rack_menu_extract_rejected_when_inventory_full`；
  上一轮：货架 GUI 修复——`RackMenu.ReadOnlySlot` 客户端缓存槽位同步包显示堆（网格不再空白），
  `palletStackAt` 按登记簿容器物化（物料笼显示笼），客户端 `ContainerData` 缓存 occupied/free/page/pageCount
  （页数不再恒 1/1）；新增 GameTest `rack_menu_grid_shows_container_item`；
  上一轮：货架 `RackStorage.insertPallet` 拒绝同 UUID 重复上架（新增 `hasPallet(UUID)`，
  重复返回 -1 不写登记簿 / 不占第二库位 / 不重复计入 summary）；存取口整托入库在扣令牌前
  检查重复 UUID（整份退回不空耗令牌），登记簿 `update` 移到插入成功后；新增单测
  `insertPalletRejectsDuplicateUuid`，`port_pallet_simulate_does_not_mutate_registry_container`
  补重复 UUID 与另一托同 tick 上架断言；
  上一轮：存取口整托入库模拟不再改写 `PalletRegistry` 容器字段，新增 GameTest
  `port_pallet_simulate_does_not_mutate_registry_container`；
  上一轮：`PalletRecord` 增可选 `container`/`capacityStacks`（托盘 16 / 笼 27），
  货架/叉车/存取口/GUI 物化与补货按承载容器保留笼身份与 27 堆容量，新增单测（含 Codec 往返）
  与叉车 GameTest 断言；
  上一轮：称重台红石比例按台面单元实际容量换算（物料笼 27 堆，不再固定按托盘 16 堆），
  `UnitMachineGameTests` 补物料笼 864/1728 → 红石 8 断言；
  上一轮：料仓 / 大型筒仓 `extract` 结拱时模拟同样返回空（与真实出料/堵塞一致），
  `SiloGameTests` 补模拟断言，新增 GameTest `BulkSiloGameTests.bulk_silo_jam_blocks_simulated_and_real_output`；
  上一轮：冷库/危险品库接入 Core `RoomApi`（`logic.MiStorageRooms` 登记 `cold_room`/`hazard_store`
  房间类型，成型 publish、失效/移除 withdraw，冷库暴露 `RoomApi.TEMPERATURE` 开尔文属性），
  `ZoneRoomGameTests` 补断言；
  上一轮：`EnclosedZone.floodDetailed` 区分区块未加载中止与确定不封闭；冷库/危险品库
  `awaitingChunks` 每 20 tick 重试（危险品库补 ticker），修复跨区块围护读档后永久不成型，
  新增单测 `floodDetailedDistinguishesUnloadedChunksFromBrokenShell`；
  上一轮：辊筒推送/拉取与分拣器三面输出接入称重台、扫描门（可串成整托流水线），新增 GameTest
  `UnitMachineGameTests.roller_line_passes_through_weigh_and_scan`；
  上一轮：常压罐 / 气柜 / 低温罐 / 球罐的 `receive` 改为比较调用前后的拒收/溢流/放散计数，
  「接收量为 0 但统计变化」时同样 `setChanged()`（修复统计与损毁态不落盘），新增 GameTest
  `AtmTankGameTests.atm_tank_rejection_and_contained_overflow_mark_changed`；
  上一轮：常压罐 / 气柜 / 低温罐补 `loadKeepingOverflow`（容量配置调小后读档保留全部存量、
  超容量期间只出不进，`receive` 的 `room` 夹到 ≥0），三个方块实体读档改走该方法；
  `AtmosphericTankTest` / `GasHolderTest` / `CryoTankTest` 各补 1 条单测，`AtmTankGameTests`
  补超容量存档读档守恒断言；
  上一轮：料仓读档改用 `SiloStore.restoreKeepingOverflow`，容量配置调小后读档保留全部存量
  （只出不进直到回落，不再吞货），`SiloGameTests.silo_save_load_keeps_items_and_jam` 补超容量
  存档读档守恒断言；
  上一轮：存取口 `AccessPortBlockEntity.extract` 先模拟探明物品并按物品单堆上限截断，
  修复货架跨托盘 / 料箱库跨料箱拼出超堆 ItemStack（末影珍珠 64 只返回 16），
  `AccessPortGameTests.port_binds_storage_host` 补模拟/真实截断与余量 48 断言；
  上一轮：AGV 载货上限改为 `min(64, 物品 maxStack)`（`Agv.cargoCapacity`，load 与读档同口径，
  末影珍珠一车 16 不再超堆），新增单测 `AgvTest.cargoRespectsItemMaxStackForNon64Items`，
  `AgvGameTests` 补末影珍珠 64 只收 16 剩 48 / 卸货 16 断言；
  上一轮：球罐拆外层球壳缩容不再吞存量（`SphereTank.loadKeepingOverflow` 保留全部存量、
  `receive` 的 `room` 夹到 ≥0，超容量期间只出不进；`SphereTankBlockEntity.revalidateShape`
  重建改用该方法），新增单测 `SphereTankTest.shrinkKeepsOverflowAndBlocksInputUntilDrained` 与
  GameTest `SphereTankGameTests.sphere_tank_shell_shrink_preserves_contents`（外径 15 存 200000 mB
  缩成外径 9 容量 123000 仍 200000、拒收新料、抽空后按新容量收料）；
  上一轮：大型筒仓拆外壳缩容不再吞存量（`SiloStore.restoreKeepingOverflow` 保留全部存量、
  `accepted` 超容量返回 0 只出不进，`BulkSiloBlockEntity.revalidateShape` 重建改用该方法），
  新增单测 `SiloStoreTest.restoreKeepingOverflowPreservesContentsAndBlocksInput` 与 GameTest
  `BulkSiloGameTests.bulk_silo_shell_shrink_preserves_contents`（外径 7 存 30000 沙缩成外径 5
  仍 30000、拒收新料、出料 30000 守恒、清空后按新容量收料）；`SiloBlock` / `BulkSiloBlock`
  的 `onRemove` 补 `!level.isClientSide`；
  上一轮：其余带内容设施（立体仓库 / 料箱穿梭库 / 驶入式与重力货架 / 料仓 / 大型筒仓 /
  堆场标桩 / 称重台 / 扫描门 / 辊筒 / 分拣器）补齐创造模式破坏保护：
  各 BE 新增 `contentsDropped` 标记与 `markContentsDropped()`，`dropContents` / `onBroken`
  先判标记；各方块 `playerWillDestroy` 在创造模式只打标记不掉内容，生存模式照常掉落。
  新增 GameTest `CreativeBreakGameTests.creative_break_no_contents_for_storage_hosts_and_units`
  （8 类设施创造破坏零掉落）；
  称重台 `redstoneStrength` 按当前托物品满载容量（`PALLET_STACKS × 物品 maxStack`）换算
  填充比例（`UnitMachineGameTests` 补末影珍珠 128/256 → 红石 8 断言）；
  `PortItemHandler.extractItem` 按 `min(请求量, getSlotLimit)` 截断（`AccessPortGameTests`
  补槽位上限 1 时请求 1000 只返回 1 断言）；
  `MiniLoadItemHandler.extractItem` 单次按 `min(请求量, 64, 物品 maxStack)` 截断
  （新增 `MiniLoad.firstStoredItem()`），新增 GameTest
  `miniload_item_handler_extract_respects_stack_limits`；
  料仓 / 大型筒仓 / 堆场 `ItemHandler.extractItem` 单次按槽位上限与物品 maxStack 截断
  （不再返回整仓超堆 ItemStack），新增 `SiloGameTests.silo_item_handler_extract_caps_to_slot_limit`；
  新增 GameTest `CrateGameTests.crate_gui_clamps_to_item_max_stack`（GUI 放置/Shift 搬入
  末影珍珠按 16 截断、余量留在光标/玩家槽不丢货）；
  `balance_check.py` 对齐 `RackStorage` 每托容量新公式（复用 `PalletPacking.PALLET_STACKS`，
  平衡核对恢复通过）；`LocFindCommand.findInHost` 延迟到首次扫到库位才取快照；
  `CrateMenu.clicked` 锁定格判定改用本菜单 `getCarried()`（修复手持物品点击被误判空手
  切锁），`crate_gui_manual_move_fires_storage_events` 扩展断言；
  `PalletItem.withPallet` 写入 `MAX_STACK_SIZE=1`（满托全路径不可堆叠，空托仍 64），
  新增 `PalletGameTests.full_pallet_item_is_unstackable`；
  堆场出料 simulate 改为只读预测受潮态（新增 `ArchState.predictMoisture`，模拟不再改动
  堆场堵塞状态），新增 `YardStoreTest.predictMoistureDoesNotMutateState`；
  `AccessPortBlockEntity.count` 邻接 `StorageHost` 时走宿主 `count(filter)`
  （修复 Asrs/驶入式货架单次模拟 extract 只覆盖一个库位导致的漏计），`AccessPortGameTests` 补 31 沙断言；
  `RackStorage` 每托容量改按 `16 × max(1, 物品 maxStack)` 计算（普通物品 1024、
  末影珍珠 256），`insert`/`topUp` 同口径，新增 `palletCapacityFollowsItemMaxStack`；
  `loc_put`/`loc_take` 的 SIMULATE 改为一次试算（修复循环重放同一份容量/库存，
  `loc_take` 对 StorageHost 走 `countItem`、容器走一次 simulate extract）；`ContainerInventoryHandle`
  空槽按 `min(容器上限, 物品 maxStack)` 填充（末影珍珠等不再超堆丢货）；`RackStorage.insert`
  模拟不再重复占用同一空位；单测 +2、`LocWriteCommandGameTests` 补模拟断言；
  存取口通用宿主整托入库改为按「每次 1 托」扣整托令牌（修复一次传入多个同 UUID
  整托绕过 `ports.palletsPerTick` 整托节流），`AccessPortGameTests` 补断言；
  码垛/拆垛机能力路径改用 `PalletMachineItemHandler`（托盘槽单格上限 1，同 UUID
  多托一次塞入不再被 `setItem` 截断吞货），新增 `pallet_machine_capability_clamps_pallet_slot`；
  工业箱 GUI 人工点击 / Shift 搬运按容器净变化补推 STORE/RETRIEVE
  （`AbstractStorageMenu.fireStorageDelta`，仅切换锁定格不推），新增
  `CrateGameTests.crate_gui_manual_move_fires_storage_events`；
  工业箱 `setItem` 按 `min(容器上限, 物品 maxStack)` 截断，新增 `crate_clamps_to_item_max_stack`；
  工业箱 LOC 写指令补事件闭环断言（loc_put STORE 100 / loc_take RETRIEVE 40）；
  立体库队列入库任务实际入库补推 STORE 事件（出库暂存取货仍由 extract 推 RETRIEVE，不双推）；
  立体库任务队列/出库暂存按物品单堆上限；散料能力槽位与料仓/大型筒仓拆除掉落按物品实际堆叠上限拆分；
  `Asrs.restore` / `LaneRack.restoreLane` / `MiniLoad.restore` 超堆栈按上限拆槽（读档安全）；
  `MiniLoad.restore` 超堆栈按有效箱容量拆到后续空箱（读档守恒）；
  `MiniLoad` 增加 `countItem/kinds` 直扫料箱（控制点读键免快照）；
  `LaneRack.restoreLane` 对超单堆上限的堆按堆上限拆槽（读档安全）；
  存取口货架快路径（整托/填托/出库）真实变更后补 `markBoundChanged()` 置脏邻接宿主；
  货架 GUI（`RackMenu`）与叉车人工上下架改走 `RackControllerBlockEntity.extractPallet/insertPallet`，
  补推 RETRIEVE/STORE 存储事件；`RackMenuGameTests` / `ForkliftGameTests` 补断言；
  修复 `MiniLoad` 料箱容量按 `min(binCapacity, item maxStack)` 截断（入库拆箱 + 读档）；
  修复 `RackStorage.extract` 部分取货后汇总表 `locations` 丢失原托库位（按原托整量移除后
  剩余量重新 add）；`RackStorageTest` 补断言；
  工业箱能力路径（`CrateItemHandler`）补推 STORE/RETRIEVE 存储事件（漏斗/管道），
  模拟/限速拒绝不推；`CrateGameTests.crate_hopper_compat` 补事件断言；
  新增 `port.StorageControl` 统一 ControlPoint 读键（SLOTS/OCCUPIED/FREE/TOTAL/KINDS/
  COUNT:<item>），各整库宿主补齐 TOTAL/KINDS/COUNT，工业箱与码垛/拆垛机升级实现 ControlPoint，
  分拣器/辊筒/称重台/扫描门/存取口补 ControlPoint 数值读键，货架控制器 `countItem/kinds` 走增量
  汇总表 O(1)，并由 `BasicControllerRuleGameTests` 验证 Core 基础控制器按 `crateg2b.TOTAL` 驱动阀门；
  新增 `port.StorageEvents` 统一按单堆上限拆存储事件载荷（散料仓/筒仓/堆场大额收发不再发
  超堆 ItemStack），各宿主与 `EventFiringHandle` 事件推送全部收口；存取口被拒入库不再空耗令牌；
  Asrs / LaneRack 部分入库按实际接受量推 STORE 事件、超堆（>64）按堆上限拆多库位入库
  （修存档 `Value must be within range [1;99]` 报错），纯逻辑补 `totalCount()`
  注：`survival_one_drop_same_uuid` / `sorter_rule_payload_sets_and_routes` 跨运行持久化残留已修
  （摆方块前清残留 BE/单元、用例自清掉落物；连续两次 GameTest 全绿）
- 依赖:
  - mi-api **0.9.0** 走 Core 公开 Maven：`https://raw.githubusercontent.com/MuXue1230-owo/IndustrialContinuum/maven`
  - 运行期 Core 发布包放 `libs/industrial-continuum-neoforge-0.8.2.jar`（`mod_id = mi`，`mods.toml` 依赖 `mi >= 0.8.2`），
    `syncMiJar` 同步到 `run/mods`；`.github/workflows/ci.yml` 默认拉取 `v0.8.2/industrial-continuum-neoforge-0.8.2.jar`；仓库位于 `MuXue1230-owo/IndustrialContinuum`
- 本机环境: `JAVA_HOME=D:\6\dependency\jdk-21`，`GRADLE_USER_HOME=D:\6\dependency\gradle-home`
  （其中 `gradle.properties` 配了 `127.0.0.1:7890` 代理 + mojang/mavenCentral 直连白名单）
- 已完成: WP0–WP4 与 S1 的工业箱、托盘/物料笼、托盘货架、存取口、辊筒线、分拣器、称重台、扫描门、叉车，
  以及散料基座（`BulkMaterial` / `ArchState` / `BulkStore` / `SiloStore` / `YardGeometry` / `YardStore`）、
  料仓 + 振动器（`mi_storage:silo` / `mi_storage:vibrator`，配置 `silo.capacityCubicMeters` / `silo.humidityPercent`）
  与散料堆场标桩（`mi_storage:yard_stake`，两根同高对角标桩圈地、1 m³ = 4 堆、顶倒侧铲、
  配置 `yard.rainHumidityPercent=0` 默认关，开启后雨淋受潮结块、遮雨/停雨自动晾干）、
  码垛机 / 拆垛机（`mi_storage:palletizer` / `mi_storage:depalletizer`，16 散件槽 + 1 托盘槽、
  一托 16 堆 = 1024 个、散件↔整托、拆完回收空托、界面 + ItemHandler）、
  标签物品（`mi_storage:label`，`label_text` 组件或铁砧重命名，可贴到工业箱/货架控制器/托盘记录，
  空白清除，扫描门/分拣器按标签识别）
- G1 收尾: 拆除掉落分 tick（`logic.DropQueue` + `neoforge.drop.QueuedDrops` SavedData，
  配置 `drops.stacksPerTick=8`，货架控制器拆除入队、`LevelTickEvent.Post` 每 tick 限量生成）；
  已删除废弃的 `AccessPortEndpoint`，G0 `access_port_rate_limit` 改用真实 `AccessPortBlockEntity`；
  补齐真实宿主 `StorageInventoryProvider.view/handle` GameTest
- S1 末补齐: 数值三档 `balance.preset`（raw/balanced 默认/custom）+ `MiStorageConfig` 路由 +
  `CrateTier.slots()` 走配置；工具链 `tools/balance.json` / `gen_storage.py` / `gen_manual.py` /
  `balance_check.py`，`pallet_rack.json` 与 `docs/MANUAL.md` 均为生成物（勿手改）
- S2a 首批（信息层）: `data.WarehouseDirectory` SavedData（标签 → 控制器坐标 + 容量目录，同名取最近，
  存读档往返）；`RackControllerBlockEntity` 在 `setLevel/loadAdditional/setLabel` 自动登记、方块
  `onRemove` 注销，并实现 `ControlPoint`（`OCCUPIED/FREE/SLOTS/TOTAL/KINDS/COUNT:<item>`）；
  `LOC_*` 指令族注册到 `MiApi.plc()` 且带 `PlcCall` schema：`loc_query` / `loc_summary` /
  `loc_count` / `loc_find`（PENDING 游标续扫）/ `loc_reserve` / `loc_commit` / `loc_release`，
  目标解析支持 `X/Y/Z`、`pos`、`LABEL`（经库位数据库）与缺省 `plcPos()`；
  料仓与堆场标桩也实现 `ControlPoint` + 标签持久化。
  注意：Core 0.8.1 已带 PLC 运行时（`PlcBlock` / `PlcRequests` 分发已注册 `PlcCommand`，
  带预算与 PENDING state 重试），S2b「执行器缺失」阻塞已解除
- S2a 常压储罐 + 防火堤: `logic.AtmosphericTank`（单罐单液、100–3000 m³ 容量夹取、常压 1 atm、
  超额定压力拒收并计数、满罐溢流有堤 `containedSpills` / 无堤 `spilled`、加权温度/取低纯度、存读档，
  实现 `FluidEndpoint`）；`logic.BermCheck`（半径 ≤ 8 逐圈校验矩形堤环，支持同层或 y-1，
  成型/变动时校验不每 tick 扫描）；方块 `mi_storage:atm_tank` + `mi_storage:berm`
  （`AtmTankBlockEntity` 实现 `FluidEndpoint` / `ControlPoint` / `DataPointProvider` + 标签，
  `Capabilities.FluidHandler.BLOCK` → `AtmTankFluidHandler`；无堤溢流把待外泄量落成罐周围水/流体源，
  最多 8 格；`BermBlock.onPlace/onRemove` 通知半径 9 格内的储罐重校验）；
  数值进 `balance.json`（`atm_tank.*` 与预设 `atm_tank_capacity_cubic_meters=500` /
  `atm_tank_max_pressure_bar=1.2`）、`BalancePreset` / `MiStorageConfig.atm_tank.*` / `balance_check.py` /
  `gen_manual.py` / 占位资产脚本；`AtmosphericTankTest` 7 + `BermCheckTest` 6 单测，
  `AtmTankGameTests` 1 条 GameTest
- S2a 气柜: `logic.GasHolder`（单柜单气、500–5000 m³ 容量夹取、恒压 1.0 bar 削峰、
  低于设定压力拒收并计 `lowPressureRejects`、满柜超出计 `vented` 放散、加权温度/取低纯度、存读档，
  实现 `FluidEndpoint`）；方块 `mi_storage:gas_holder`（`GasHolderBlockEntity` 实现 `FluidEndpoint` /
  `ControlPoint` / `DataPointProvider` + 标签，`Capabilities.FluidHandler.BLOCK` → `GasHolderFluidHandler`）；
  数值进 `balance.json`（`gas_holder.*` 与预设 `gas_holder_capacity_cubic_meters=1000` /
  `gas_holder_pressure_bar=1.0`）、`BalancePreset` / `MiStorageConfig.gas_holder.*` / `balance_check.py` /
  `gen_manual.py` / 占位资产脚本；`GasHolderTest` 8 单测，`GasHolderGameTests` 1 条 GameTest
- S2a 大型筒仓: `bulk.SiloGeometry`（外径 5–9、高 8–24，外框边界环 `4d-4` 格/层，
  净截面 `(d-2)²`，容积 = 净截面 × 高，容量 = 容积 × 堆/m³ × 64，优先大外径再高层数）；
  方块 `mi_storage:bulk_silo`（控制器）+ `mi_storage:silo_shell`（外壳）：
  `BulkSiloBlockEntity` 实现 `ItemEndpoint` / `ControlPoint`（`ITEMS/STACKS/CAPACITY/JAMMED/FORMED/DIAMETER/HEIGHT/VOLUME`）/
  `DataPointProvider` + 标签；外壳增删/邻居变化触发重校验；未成型拒收但可出料；读档按现成外壳重建容量；
  `Capabilities.ItemHandler.BLOCK` → `BulkSiloItemHandler`（顶进底出只收散料）；
  `balance.json` 新增 `silo_tower.*`，`balance_check.py` 校验常量，手册与占位资产同步；
  `SiloGeometryTest` 7 单测，`BulkSiloGameTests` 1 条 GameTest
- S2a 驶入式/重力货架: `logic.LaneRack`（多巷道 × 深度，默认 4 × 8 = 32 托盘库位；
  `Mode.LIFO` 驶入式后进先出：入库插队首；`Mode.FIFO` 重力式先进先出：入库排队尾；
  出库均从队首取；模拟存取、过滤出库、部分取出、按巷道恢复）；
  方块 `mi_storage:drive_in_rack`（LIFO）/ `mi_storage:gravity_rack`（FIFO）共用方块实体类型 `lane_rack`：
  `LaneRackBlockEntity` 实现 `ItemEndpoint` / `ControlPoint`（`SLOTS/OCCUPIED/FREE/MODE/LANES/DEPTH`）/
  `DataPointProvider` + 标签；`Capabilities.ItemHandler.BLOCK` → `LaneRackItemHandler`
  （每条巷道一个槽位，槽位内容为巷道队首）；存读档按巷道顺序恢复，拆除掉落全部托盘；
  `balance.json` 新增 `lane_rack.lanes/depth`，`balance_check.py` 校验常量，手册与占位资产同步；
  `LaneRackTest` 7 单测，`LaneRackGameTests` 2 条 GameTest
- S2b 写指令 + 存储事件: `port.ContainerInventoryHandle`（原版 Container 适配，先并堆再占空槽、
  过滤+上限取货、模拟不改容器）；`port.EventFiringHandle`（装饰写侧句柄，非模拟存取成功后
  `MiApi.storage().fire(StorageEvent(STORE/RETRIEVE, level, pos, stack))`）；
  `StorageInventoryProvider.handle` 自动包一层事件推送；`LocSupport.handleAt` 解析货架宿主
  （整库）或原版 Container 目标并包事件层；
  新指令 `mi_storage:loc_put`（ITEM/QTY/可选 SIMULATE + 目标，输出 ok/inserted/leftover，按整堆分批）
  与 `mi_storage:loc_take`（ITEM/QTY/可选 SIMULATE + 目标，输出 ok/taken/leftover，循环取至需求或取空），
  均已在 `MiStorage.init()` 注册；
  `BulkSiloBlockEntity` / `SiloBlockEntity` / `LaneRackBlockEntity` 真实存取成功后推 STORE/RETRIEVE 事件；
  `ContainerInventoryHandleTest` 4 单测，`LocWriteCommandGameTests` 1 条 GameTest
  （注意：mi-api 0.8.0 的 `StorageApi` 只有 addListener/fire，没有 removeListener；Core 侧也暂无
  把 StorageEvent 注入 PLC 的 API，事件目前落在 StorageApi 监听器上）
- G2a 闭环验证: `BasicControllerRuleGameTests`（不 import Core 实现包：按注册 id 取 `mi:basic_controller` /
  `mi:valve`，反射调 `setProgram/buildError/opening`，数据设备走 mi-api `DataLabeled`）：
  货架标签 `rackg2a` 写入 100 铁 → 规则 `IF rackg2a.OCCUPIED > 0 THEN VALVE valveg2a 100 ELSE VALVE valveg2a 0`
  → 阀门 `opening()` 变 100；清空货架 → 30 tick 后 `opening()` 变 0（注意 Core `ValveBlockEntity` 初始开度非 0，
  且 `BasicControllerBlock$ControllerBE` 的 `runtimeError` 是私有字段无 getter，只有 `buildError()` 公开）
- S3 低温储罐: `logic.CryoTank`（容量夹 200–2000 m³ × 1000 mB，默认 500 m³；单罐单液、溢出计 overflowed、
  温度加权/纯度取低；每 tick 按 存量×蒸发率‰/s 定点累加蒸发，不足 1 mB 进累加器；boiledOff 累计；空罐清空；
  常压出库；save/load 含 boil_off_acc）；
  方块 `mi_storage:cryo_tank`：`CryoTankBlockEntity` 实现 `FluidEndpoint` / `ControlPoint`
  （`AMOUNT/CAPACITY/FILL/TEMPERATURE/BOILED_OFF/OVERFLOWED/BOIL_RATE`）/ `DataPointProvider` + 标签；
  `CryoTankBlock.getTicker` 每 tick 调 `serverTick`；`Capabilities.FluidHandler.BLOCK` → `CryoTankFluidHandler`；
  `BalancePreset` 17 参（cryo capacity 500、boil-off raw 2.0/balanced 1.0），`MiStorageConfig.cryo_tank` 段，
  `balance.json` 新增 `cryo_tank` 范围与预设键，`balance_check.py` 校验，手册/占位资产同步；
  `CryoTankTest` 9 单测，`CryoTankGameTests` 1 条 GameTest
- S3 球罐: `logic.SphereGeometry`（仅奇数外径 9–15，R=(d-1)/2；外壳 `(R-1)² < dist² ≤ R²`：
  d=9→134 格/d=11→258/d=13→410/d=15→494；净容积 dist²≤(R-1)²：123/257/515/925 m³；detect 15→9 优先大外径）；
  `logic.SphereTank`（容量=净容积×1000 mB；单液、overflowed、温度加权/纯度取低；
  MAX_PRESSURE_BAR=1.6 超压拒收；SAFETY_VALVE_BAR=1.3 阀起跳泄放 10%（VENT_PERMILLE=100）计入 vented，
  罐压封顶 1.3 bar；常压出库按罐压；save/load 含 pressure/vented/overflowed）；
  方块 `mi_storage:sphere_tank`（球心控制器）+ `mi_storage:sphere_shell`（球壳，通知扫描半径 7 立方体）：
  `SphereTankBlockEntity` 实现 `FluidEndpoint`/`ControlPoint`（AMOUNT/CAPACITY/FILL/PRESSURE_BAR/TEMPERATURE/
  VENTED/OVERFLOWED/MAX_PRESSURE_BAR/SAFETY_VALVE_BAR/FORMED/DIAMETER/VOLUME）/`DataPointProvider` + 标签；
  未成型拒收新料、容量 0、仍可出料；`Capabilities.FluidHandler.BLOCK` → `SphereTankFluidHandler`；
  `balance.json` 新增 `sphere_tank` 范围/压力常量，`balance_check.py` 校验，手册/占位资产同步；
  `SphereGeometryTest` 6 + `SphereTankTest` 7 单测，`SphereTankGameTests` 1 条 GameTest
  （注意：`Units.ATMOSPHERE_PA` 换算为 1.01325 bar，不是 1.0）
- S3 立体仓库: `logic.Asrs`（巷道×列×层×深，默认 2×8×4：单深 64/双深 128 库位；双深入库优先后排，
  取后排且前排有货按双伸位倒库额外 2 步；堆垛机每巷道独立，初始 (0,0)，按移动距离+倒库代价最小选库位，
  同分巷道小→列小→层低→入库偏深/出库偏前；totalSteps 累计代价+1；支持过滤/部分/模拟存取；snapshot/restore）；
  方块 `mi_storage:asrs_single`（SINGLE）/ `asrs_double`（DOUBLE）共用方块实体类型 `asrs`：
  `AsrsBlockEntity` 实现 `ItemEndpoint` / `ControlPoint`（SLOTS/OCCUPIED/FREE/LANES/BAYS/LEVELS/DEEP/STEPS）/
  `DataPointProvider` + 标签，真实存取推 STORE/RETRIEVE 事件；`AsrsItemHandler`（每巷道一接口槽位，
  槽位号不代表具体库位，getStackInSlot 返回空）；存读档恢复全部库位（空槽存空 CompoundTag 判 isEmpty），
  步数/堆垛机位置归零；拆除掉落全部托盘；`balance.json` 新增 `asrs` 常量，`balance_check.py` 校验，
  手册/占位资产同步；`AsrsTest` 7 单测，`AsrsGameTests` 1 条 GameTest
- S3 冷库 / 危险品库: `logic.EnclosedZone`（6 邻域洪水填充，围护格不算内部，上限 16384 / 下限 8，
  未加载/越界视为漏气返回 null，返回 cells+bounds；仅成型/围护变动时重算）；
  `logic.ColdRoom`（tenths 定点温度：环境 200、目标默认 -50 夹 -300..100、每 tick 向目标或环境移 1 tenth、
  成型且 ≤40 tenths(4°C) 时 spoilFactor=0.25 否则 1.0、save/load target/current）；
  `logic.HazardRoom`（zone + hazardClass 默认 general、trim/空回退/截断 32、save/load）；
  方块 `mi_storage:cold_room`（ticker 推进温度）+ `cold_panel`、`mi_storage:hazard_store` + `haz_wall`；
  `ColdRoomBlockEntity` / `HazardStoreBlockEntity` 实现 `ControlPoint`（FORMED/CELLS/VOLUME，
  冷库另有 TARGET_C/CURRENT_C/SPOIL_FACTOR）/ `DataPointProvider` + 标签；围护方块增删通过静态活跃登记表
  （WeakHashMap 同步集合，按 level 过滤）通知重算；控制器 onPlace/neighborChanged/setLevel 也重算；
  `balance.json` 新增 `zone_room` 常量，`balance_check.py` 校验，手册/占位资产同步；
  `EnclosedZoneTest` 4 + `ColdRoomTest` 5 + `HazardRoomTest` 3 单测，`ZoneRoomGameTests` 2 条 GameTest
  （注意：GameTest 构建 5×5×5 围护时每放一块围护都会触发一次洪水填充，未封闭时 BFS 会跑到上限/未加载格才返回）
- S3 料箱穿梭库: `logic.MiniLoad`（巷道×列×层，默认 1×8×4=32 料箱、每箱 16 件；每巷道穿梭车 bay=0 + 提升机 level=0；
  insert 可跨箱拆分填同物品未满箱/空箱，每次放箱计 |Δbay|+|Δlevel|+1 步；extract 按过滤从最近箱起跨同物品箱拼满，
  每取一箱计步；同分巷道小→列小→层低；simulate 用 clone 数组不改状态/步数；snapshot/restore 后步数位置归零）；
  方块 `mi_storage:miniload`：`MiniLoadBlockEntity` 实现 `ItemEndpoint`/`ControlPoint`
  （SLOTS/OCCUPIED/FREE/AISLES/BAYS/LEVELS/BIN_CAPACITY/STEPS）/`DataPointProvider` + 标签，真实存取推事件；
  `MiniLoadItemHandler`（每巷道一接口槽位，getStackInSlot 返回空）；存读档 ListTag 空槽存空 CompoundTag；
  拆除掉落全部料箱物品；`balance.json` 新增 `miniload` 常量，`balance_check.py` 校验，手册/占位资产同步；
  `MiniLoadTest` 9 单测，`MiniLoadGameTests` 1 条 GameTest
- S3 AGV: `logic.Agv`（x,z 网格；路线航点相邻同 x 或同 z、首航点须与当前位置同行/列；每 tick 走 1 格，
  到达切下一航点、走完回 IDLE 清空路线；单堆载货 64 仅停稳可装卸，行驶中返回原堆/空；save/load 含路线/进度/载货
  需 registries）；实体 `mi_storage:agv`（`AgvEntity`：逻辑坐标同步实体位置、实现 ItemEndpoint、拆除掉货、
  空渲染器 `AgvRenderer`；`dispatchNearest` 32 格内最近存活 AGV，目标格下方须 `guide_marker`，
  L 形路线 `[(agvX,targetZ),(targetX,targetZ)]`，返回实体 id）；方块 `mi_storage:guide_marker`；
  PLC 指令 `mi_storage:agv_dispatch`（X/Z）→ `plc.AgvTasks` 派发桥（逻辑模块不依赖实体，加载器在
  `MiStorageNeoForge` 构造中 setDispatcher(AgvEntity::dispatchNearest)）；`balance.json` 新增 `agv.cargo_capacity`，
  `balance_check.py` 校验；手册/占位资产同步（entity.mi_storage.agv）；`AgvTest` 7 单测，`AgvGameTests` 1 条 GameTest
  （注意：Agv 坐标是绝对世界坐标；实体 y 保持在生成高度，blockPosition().y-1 用于找导引标记）
- G3 放行证据: `logic.Asrs.relocate(filter, targetLane, targetBay, targetLevel, targetDepth, simulate)`
  （匹配最优源整托移到指定空库位；目标越界/占用/无匹配 false；双深源/目标后排且前排有货各 +2 步；
  计步=源代价+1+移库行程+目标代价+1；模拟不改状态）；`AsrsGateTest` 3 条：
  20480 库位（8×40×32×2）300 入 + 300 出 < 5s 且守恒；2×2×2 双深满库 16 托反复取放 50 轮无死锁、
  腾位后 relocate 成功、剩余 15 托全部取出；relocate 边界与模拟。
  空闲休眠现状：MiniLoad 无 ticker；Asrs 有 ticker 但队列空时 `tickTasks()` 首行即返回（无扫描）；
  ColdRoom 到温后 tick()=false 不 setChanged；CryoTank 空罐 tick()=0；RackLogic 成型 `ctx.idle()`
- S3 规格补齐（AS/RS FIFO 队列）: `Asrs.MAX_QUEUE=16`；`TaskKind{STORE,EXTRACT}` + 内部 `Task`（public 构造）；
  `queueStore/queueExtract/queueSize/queueFull/peekTask/queueSnapshot/clearQueueAndOutput/restoreQueue/
  restoreOutput/setTaskCounters`；`output` 暂存上限为物品单堆上限（普通物品 64，异种占位等待）；`tickTasks()` 每 tick 至多一个动作：
  STORE 放不下原地等待（不丢货）、EXTRACT 无匹配/取空出队 failed++、部分取到保留余量；
  `AsrsBlock` 注册 ticker → `AsrsBlockEntity.serverTick`；`extract` 优先取暂存；ControlPoint 增
  QUEUE/QUEUE_CAPACITY/TASKS_DONE/TASKS_FAILED/OUTPUT；DataPoint 同步；NBT 存 queue/output/tasks_done/tasks_failed；
  拆除掉落库位+暂存+队列中 STORE 货物；`balance.json` asrs 增 max_queue 并校验；
  `AsrsQueueTest` 7 单测，`AsrsGameTests` 增 1 条队列 GameTest
- S3 规格补齐（AS/RS）: `Asrs.DEFAULT_LANES/BAYS/LEVELS` 改为 2/20/25（单深 1000、双深 2000 库位）；
  `WEAR_CAPACITY_STEPS=200000L`，`wearSteps` 每次真实 insert/extract/relocate +1、simulate 不计、restore 保留；
  `wearRemaining()/wornOut()`；`AsrsBlockEntity` 实现 `WearView.Provider`（wearParts 返回匿名 `stacker`，
  damage=wearSteps、capacity=wearCapacity）；ControlPoint 增 `WEAR_STEPS/WEAR_REMAINING/WORN_OUT`；
  DataPoint 增 wear_*；NBT 存 `wear`（>0 时）；`balance.json` asrs 更新（20/25/200000）并校验；
  `AsrsTest` 增 2 条、`AsrsGameTests` 更新 SLOTS=1000/2000 与磨损断言（含读档保留磨损）
- S3 规格补齐（料箱穿梭库）: `MiniLoad.DEFAULT_AISLES/BAYS/LEVELS/BIN_CAPACITY` 改为 2/20/15/16
  （600 料箱，规格 500–5000）；注意多巷道时第二只料箱会落在另一巷道原地（每巷道独立穿梭车/提升机，
  距离 0 优先）；`balance.json` miniload 更新并校验；`MiniLoadTest`/`MiniLoadGameTests` 断言已同步
- S3 规格补齐（球罐超压损毁）: `SphereTank` 增 `ruptured`；`receive` 中先查 ruptured→0、单液冲突→0、
  `incoming.pressure() > maxPressurePa()` 时非模拟：现有存量计入 `vented`、`resetContents()`、`ruptured=true`、返回 0；
  `repair()` 仅损毁时返回 true 并清除；`drain` 损毁返回空；save/load 存 `ruptured`；
  `SphereTankBlockEntity` 增 `ruptured()/repair()`、ControlPoint `RUPTURED`、DataPoint `ruptured`，
  超压状态变化触发 setChanged；手册球罐行同步；`SphereTankTest`/`SphereTankGameTests` 已更新
  （注意：Core mi-api 无压力损毁接口，此为 Storage 侧损毁语义，Core 提供接口后可替换）
- G3 性能基线（Asrs）: `PerfBaselineTest` 增 20480 库位（8×40×32×2）NBT 存档体积/加载耗时与单次存取代理耗时，
  写入 `docs/perf-baseline.md`（空位空 CompoundTag、非空 stack.save(RegistryAccess.EMPTY)，与 AsrsBlockEntity 结构一致）；
  运行 `gradlew :mi-storage:test` 会自动重写该文档
- 守恒补齐（大型筒仓拆除）: `BulkSiloBlockEntity.dropContents(level,pos)` 将仓内散料 64/堆经
  `QueuedDrops.get(serverLevel).enqueue(pos, stack)` 入队（分 tick 生成），清空 `store/pending`；
  `BulkSiloBlock.onRemove` 非同类替换时调用；注意 GameTest 区域清理也会触发 onRemove → 用例结束前需清空
  大量存量（否则污染全局掉落队列并干扰 `QueuedDropGameTests`）；`BulkSiloGameTests` 增拆除掉落守恒用例
- 拆除掉落分 tick：`AsrsBlockEntity`/`MiniLoadBlockEntity`/`LaneRackBlockEntity.dropContents` 改走
  `QueuedDrops.get(serverLevel).enqueue`（非服务端回退 `Block.popResource`）；新增 3 条拆除守恒 GameTest
  （Asrs/MiniLoad/LaneRack），并在既有用例结束前清空库存防止 GameTest 区域清理污染全局掉落队列
- 守恒补齐（料仓/堆场）: `SiloBlockEntity.dropContents(level,pos)` 将仓内散料 64/堆经 `QueuedDrops` 分 tick 掉落，
  `SiloBlock.onRemove` 调用；`YardStakeBlockEntity.onBroken` 存量掉落改走 `QueuedDrops`；
  `SiloGameTests` 新增 `silo_break_drops_stored_bulk_conserved`；`YardGameTests` 破坏掉落改等 5 tick 核对；
  既有料仓/堆场用例结束前清空存量避免区域清理污染全局掉落队列
- AS/RS 任务取消守恒: `Asrs.cancelQueue()` 清空队列与暂存并返回其中持有的货物（暂存 + STORE 余量），
  `AsrsBlockEntity.cancelQueue()` 暴露；`dropContents` 复用；`AsrsQueueTest` 增 1 单测、`AsrsGameTests` 增 1 GameTest
- 过时 API 清理（`-Xlint:deprecation` 0 警告）: `MiStorageDataComponents` 用
  `createDataComponents(Registries.DATA_COMPONENT_TYPE, modId)`；`S1ThreeGameTests` 用带 `ConnectionType.NEOFORGE`
  的 `RegistryFriendlyByteBuf` 构造；`YardStakeBlockEntity` 用 `hasChunk(x>>4, z>>4)`；清理重复 `ServerLevel` import
- 统一整库宿主 `StorageHost`: 新增 `port.StorageHost extends ItemEndpoint`（`slots/occupied/free/totalCount/
  snapshot/kinds/countItem/view` 默认口径，`snapshot` 与库位索引一一对应、空位 EMPTY，`view` 只列非空副本）；
  `AsrsBlockEntity` / `MiniLoadBlockEntity` / `LaneRackBlockEntity` / `BulkSiloBlockEntity` / `SiloBlockEntity`
  实现 `StorageHost`（LaneRack snapshot 按巷道×深度展开 `lane*depth+i`；散料仓按 1 库位计、`countItem` 取存量）；
  `StorageInventoryProvider.view/handle` 在 `RackHost` 后新增 `StorageHost` 分支，`handle` 用私有 `EndpointHandle`
  直接委托宿主 `insert/extract`（宿主已 `setChanged`+推事件，不再包 `EventFiringHandle` 防双事件）；
  `LocSupport` 增 `storageHostAt`、标签解析接受两类宿主、`viewAt/handleAt` 优先整库提供者；
  `loc_summary/loc_count/loc_find` 新增 `StorageHost` 分支（`loc_find` 按 snapshot 索引扫描 + PENDING 游标续扫），
  `loc_put/loc_take` 经 `handleAt` 直接可用；5 个 BE 在 `setLevel/loadAdditional/setLabel` 登记 `WarehouseDirectory`，
  对应方块 `onRemove` 注销坐标。测试：`StorageHostTest` 3 单测、`StorageHostGameTests` 4 条 GameTest
  （Asrs / MiniLoad / LaneRack / Silo+BulkSilo；注意 GameTest 世界跨运行持久化，用例开头清同名残留登记、
  结尾按坐标断言注销；Asrs 每巷道独立堆垛机，第二托会落另一巷道原地索引 500）
- 堆场标桩接入 `StorageHost` + 拆除掉落统一: `YardStakeBlockEntity` 实现 `StorageHost`（1 库位、主桩存量），
  `insert/extract` 真实存取补推 `StorageEvent`（仓库坐标=规范主桩），`setLevel/loadAdditional/setLabel`
  登记 `WarehouseDirectory`，`YardStakeBlock.onRemove` 注销；`CrateBlockEntity.dropContents` 与
  `PalletMachineBlockEntity.dropContents` 服务端改走 `QueuedDrops` 分 tick；`StorageHostGameTests` 增 1 条
  堆场 GameTest（相对高度 31 避开 YardGameTests 的 1/11/21），`PalletMachineGameTests` 破坏掉落改等 5 tick
- 单托盘单元设施守恒与能力: `SorterBlockEntity` / `RollerBlockEntity` / `WeighScaleBlockEntity` /
  `ScanGateBlockEntity` 增 `dropContents`（拆除经 `QueuedDrops.drop` 分 tick 掉落整托），对应方块 `onRemove` 调用；
  `QueuedDrops.drop(Level,BlockPos,ItemStack)` 统一服务端入队/非服务端即时回退；称重台与扫描门补注册
  `Capabilities.ItemHandler.BLOCK`（新增 `pallet.PalletUnitItemHandler` 单槽整托适配）；清理 `ForkliftEntity.remove`
  遗留诊断 println；`UnitMachineGameTests` 2 条 GameTest（能力暴露/整托守恒、四设施拆除掉落守恒）
- 工业箱接入库位数据库与标签解析: `CrateBlockEntity` 在 `setLevel/loadAdditional/setLabel` 登记
  `WarehouseDirectory`（slots = 箱槽数），`IndustrialCrateBlock.onRemove` 注销；`LocSupport.target`
  标签解析增加 `Container` 兜底（`isStorageAt`），按标签的 `LOC_*` 对工业箱生效；
  `StorageHostGameTests` 增 1 条 `crate_label_directory_and_loc_commands`
- 预留体系闭环验证: `StorageHostGameTests.storage_host_reserve_commit_flow` 以 MiniLoad 为宿主验证
  `loc_reserve → available 扣减 → loc_commit 扣库存(COMMITTED) → 超额 ok=0 → loc_release 恢复`
  经 `StorageInventoryProvider` view/handle 对 `StorageHost` 生效
- 货架并入统一整库宿主: `RackHost extends StorageHost`；`RackControllerBlockEntity` 实现
  `slots/occupied/totalCount/snapshot/count/insert/extract`（置脏 + 推 STORE/RETRIEVE 事件）；
  `StorageInventoryProvider` 删除 RackHost 专用分支与私有 SnapshotView，统一 `StorageHost.view()` /
  `EndpointHandle`；`LocSupport.handleAt/viewAt/isStorageAt` 收敛为单一 StorageHost 判定；
  `StorageHostGameTests` 增 `storage_host_rack_controller_unified`
- 数据网络补齐: 工业箱/码垛机/分拣器/辊筒/存取口补 `DataPointProvider`（slots/occupied/free/total/kinds、
  mode/loose/pallet、loaded/progress、loaded/progress/speed、bound）；码垛机/分拣器/辊筒/存取口/称重台/扫描门
  补 `DataLabeled`（`label` 存档持久化，LabelItem 可贴）；`DataNetworkGameTests` 1 条 GameTest 覆盖
- 创造破坏修复: `CrateBlockEntity` / `PalletMachineBlockEntity` / `RackControllerBlockEntity` 增
  `markContentsDropped()`；`IndustrialCrateBlock` / `PalletMachineBlock` / `RackControllerBlock` 的
  `playerWillDestroy` 创造模式打标记（此前 onRemove 兜底仍会掉内容），生存照常掉落；
  `CreativeBreakGameTests` 1 条 GameTest（注意并行用例掉落物串区：扫描范围用 2.5 格）
- 工业箱端口限速: `CrateBlockEntity implements PortRateLimit.Limited`（`ports.itemsPerTick`）；
  新增 `CrateItemHandler`（包 `InvWrapper`，模拟不耗令牌，真实按实际收发扣令牌）；
  CRATE 能力注册改用它；`CrateGameTests.crate_item_handler_is_rate_limited` 覆盖
- 存取口绑定任意整库宿主: `refreshBinding` 先 RackHost（RackInventoryHandle）再任意 `StorageHost`
  （`StorageInventoryProvider.INSTANCE.handle`）；新增 `insertPalletGeneric` / `insertLooseGeneric`
  （整托 palletBucket、散件 bucket、模拟不耗令牌）；`AccessPortGameTests.port_binds_storage_host`
  以 MiniLoad 验收整托 pallet_id 往返与散件收发；拆除掉落扫描半径统一收到 3 格防并行串区
- 存取口存储事件: `AccessPortBlockEntity` 记录 `boundPos`，货架快路径（insertPallet/topUp/
  RackInventoryHandle.extract）补推 STORE/RETRIEVE（仓库坐标=宿主坐标），模拟不耗令牌；
  `AccessPortGameTests.port_rack_operations_fire_storage_events` 覆盖
- 工业箱满载存读档: `CrateGameTests.crate_full_load_roundtrip` 覆盖 54 槽满载 + 逐槽锁定 + 标签存读档
- 工业箱漏斗对接: `CrateGameTests.crate_hopper_compat`（上漏斗推入 / 下漏斗拉取各 8 铁）；
  新增测试工具 `DropProbe`（方块自身格水平 1 格内）并替换多处宽 AABB 掉落扫描；
  `UnitMachineGameTests` 只认本用例托盘 id 且只清理自己的掉落，消除并行串区
- `loc_summary` 通用容器分支: `LocSummaryCommand` 对 `Container` 目标用 `getContainerSize()` 作
  `slots`、`free = 容量 - 占用`（此前恒 0），计费同口径；工业箱用例已断言 54/52
- `loc_count` 通用分支: 输出 `slots` 统一为占用库位数（与货架/StorageHost 分支一致），计费不变
- 下一步候选: 待 `mi-api` 为 `StructureApi.newController` 开放 `ControlPoint`/`DataPointProvider` 与自定义菜单钩子后，将 `RackControllerBlockEntity` 薄替换/兼容至 `newController`/`trackController`；或推进尚未定义规格的 S4 设施扩展（需先在 `docs/PLAN.md` 明确规格与验收条件）
- 债清单: 编译期 0 警告；全 38 项生存合成配方与 11 主题研究树、10 个 BE 客户端渲染与 `SynchedEntityData` 同步、多方块 `rack_bay`/叉车与储罐状态读数均已实测通过（**234 单测 / 40 类 + 172 GameTest + `balance_check.py` + 四阶段 `ci_check.py`**）；
  `RackLogic` 委托/`onResumed`/`writeDataPoints` 与 `MultiblockRackLookup` 已由单测 + G0 + `Api090IntegrationGameTests` + `TankStatusAndMultiblockGameTests` 覆盖；
  四类储罐拆除清理（`TankDropSink`）、全 15 处 `StorageApi.removeListener` 清理、15 个 GameTest 文件 `rel 1..5`/纵向错层隔离（含 `SphereTankGameTests` `y=14/26/38` 清壳与 `BulkSiloGameTests` `d=7` 缩容高空清壳）、以及 `tools/gen_assets.py` / `gen-placeholder-assets.ps1` / `ci_check.py` 四阶段校验已全部解决；
  `YardGameTests` 三个用例仍使用不同高度（1/11/21）避免并行标桩互相误配对（标桩配对半径 64 格）；
  新写 GameTest 须继续遵守 `empty` 模板水平 `1..5`（并行间距 `bounds.xsize + 5 = 6`）、大于 5 格的多方块结构采用高空 `y >= 10` 错层 + 结束清壳、并在 `try/finally` 内清理监听器（`removeListener`/`Subscription.close`）与掉落物（`DropProbe.take`）；
  待 Core 补齐 `newController` 外部控制/数据点/菜单钩子后可评估控制器进一步收敛。
