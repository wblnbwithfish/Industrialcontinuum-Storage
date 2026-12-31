# Changelog

## 未发布（接手整理）

### 深度检查、守恒修复与边界优化

- **AGV 回收与行驶中载货守恒**：`Agv` 新增 `drainCargoForDrop()` 无视行驶态排空载货；`AgvEntity` 修复行驶中拆除/销毁调 `unload` 返回空导致丢货的问题，新增 `hurt()` 左键敲拆回收（生存返 `agv_spawn_egg` + 无论模式载货守恒）、`getPickResult()` 中键取物、行进方向自动转向 `yRot` 与客户端交互预测；新增单测与 GameTest；
- **叉车物理/边界加固**：`ForkliftEntity` 覆写 `removePassenger()` 下车立即清零油门/转向与残余 `forwardSpeed`（防客户端重上车猛冲）；`pickFrom`/`placeInto` 校验 `isInWorldBounds`/`isLoaded` 与 `setBlockAndUpdate` 返回值防止放置失败吞托；`hurt()` 客户端与骑乘防误拆对齐；
- **GUI 防吞货修复**：`AbstractStorageMenu` 新增 `storageSlotMaxStackSize` 钩子并在 `PalletMachineMenu` 将托盘槽单格上限设为 1（修复界面点击/Shift 搬运多只空托盘被 `setItem` 静默截断吞货）；`RackMenu` 插入槽覆写 `mayPlace=false`/`mayPickup=false` 防止 `ClickType.SWAP`/`QUICK_CRAFT` 把物品写入空 `HolderContainer` 吞掉，取空末页时自动夹回合法页码；
- **散料换料与未成型大容器守恒**：`SiloBlockEntity`、`BulkSiloBlockEntity`、`YardStakeBlockEntity` 排空至 0 时释放 `store = null`，修复曾经装过一种散料清空后永久锁死拒收其他散料的缺陷；`BulkSiloBlockEntity` 与 `SphereTankBlockEntity` 读档未成型时直接物化保留存量（移除死 `pending` 路径），修复未成型读档后无法出料以及拆控制器静默丢货（未成型球罐拆罐后同步清空 `tank` NBT）；
- **客户端同步、区块边界与零分配优化**：`SphereTankBlock` 扳手修复客户端改查 `displayRuptured()` 与服务端对齐；`RollerBlockEntity` / `SorterBlockEntity` / `AccessPortBlockEntity` 邻接查询前增 `isLoaded` 护栏防区块边界强制加载；`TankDropSink` / `AtmTankBlockEntity` 流体外溢补 `isInWorldBounds` 校验；`CrateBlockEntity` 缓存 `faceSlots` 避免漏斗每 tick 重复分配数组；
- 同步 `tools/gen_manual.py` 重生成 `docs/MANUAL.md`；绿基线升级为 **241 单测（40 类，0 失败/错误/跳过）+ 185 GameTest + `balance_check.py` + 四阶段 `ci_check.py`**。

### 叉车 · 工业叉车全套重构（汽车式 WASD 驾驶、物理碰撞、左键回收与动态门架升降）

- `ForkliftEntity` 开启真实重力与方块碰撞（移除 `noPhysics = true`，`maxUpStep() = 0.6F` 爬半砖），重构为汽车式操控（W 加速前进、S 刹车并倒车、A/D 转向且倒车反向、松手滑行刹停、不随鼠标视角乱跑），补齐 `lerpTo` 插值与 `getControllingPassenger()` 联动原版载具同步包；
- 新增 `hurt()` 左键敲拆回收（骑乘自身防误拆，生存模式返还 `forklift_spawn_egg`，无论模式所载整托一律守恒掉落）与 `getPickResult()`；
- 新增骑乘态 `performForkAction`（`R` 键取放前方 1–2 格整托，优先货架/机器/端点）与 `cycleMastLevel`（`V` 键循环 `0/+1/+2` 格，`DATA_MAST_LEVEL` 同步及存读档）；新增 `ForkliftActionPayload` 与客户端专用 `ForkliftClientInput`；升级 `ForkliftRenderer` 渲染动态伸缩内门架与随货叉同步升降的托盘/货物；
- 同步 `tools/gen_assets.py` 双语键与 `tools/gen_manual.py` 手册；`ForkliftGameTests` 替换 `forklift_car_style_driving_and_steering` 并新增物理/左键回收/骑乘货叉门架 3 条 GameTest，绿基线升级为 **240 单测（40 类）+ 179 GameTest**。

### 依赖与联测 · 升级 Core `0.8.3` 与 `mi-api 0.10.0`（Issue #2 闭环）

- 升级 `mi_api_version=0.10.0`、`mods.toml` 运行期要求 `mi [0.8.3,)`，CI 默认拉取官方发布 `industrial-continuum-neoforge-0.8.3.jar`（已通过 SHA-256 校验）；
- 新增 GameTest `CryoTankGameTests.cryo_tank_powered_by_core_lv_cable_suppresses_boil_off`：验证 `MiApi.ports().energy(...)` 识别低温储罐公开 `EnergyPort`，并通过 `mi:creative_generator → mi:lv_cable → mi_storage:cryo_tank` 真电网供电完全抑制蒸发，断线耗尽后恢复蒸发且守恒；
- 绿基线升级为 **240 单测（40 类，0 失败/错误/跳过）+ 176 GameTest + `balance_check.py` + 四阶段 `ci_check.py`**（Core `0.8.3` / `mi-api 0.10.0`）。

### 低温储罐 · 重构为 MI 原生 `EnergyPort`（J / W），移除 NeoForge FE

- `CryoTank` 与 `CryoTankBlockEntity` 直接实现公开 `io.github.muxue1230.mi.api.energy.EnergyPort`（`EnergyMedium.ELECTRIC`、`VoltageTier.LV` 400 V、`CurrentType.ANY`，仅接收不输出），默认缓冲 `DEFAULT_ENERGY_CAPACITY_JOULES = 25000L`（25 kJ）、额定保冷功率 `DEFAULT_COOLING_POWER_WATTS = 2000L`（2 kW = `100 J/tick`，小功率 `1..19 W` 保底 `1 J/tick`），存档 `"energy"` 字段改用 `long`（兼容旧 `IntTag`）；
- 删除 `CryoTankEnergyStorage` 并移除 `MiStorageNeoForge.onCapabilities` 中的 `Capabilities.EnergyStorage.BLOCK` 注册（外部 FE 转换归主模组 `mi:grid_tie_converter`）；`ControlPoint`/`DataPointProvider` 改暴露 `ENERGY`（J）、`ENERGY_CAPACITY`（J）、`COOLING_POWER`（W）、`ACTIVE_COOLING`（`energy`/`energy_capacity`/`cooling_power`/`active_cooling`）；
- `tools/balance.json`、`BalancePreset`（`long cryoTankCoolingPowerWatts`）、`MiStorageConfig`（`cryo_tank.coolingPowerWatts`）、`tools/balance_check.py` 与 `tools/gen_manual.py`（重生成 `docs/MANUAL.md`）同步切换至 J / W；
- `CryoTankTest`、`BalancePresetTest`、`CryoTankGameTests`（新增 `Capabilities.EnergyStorage.BLOCK == null` 与 `EnergyPort` 契约断言）及 `ClientSyncGameTests` 同步更新；注：Core `0.8.2` 的 `EnergyEndpoints.find` 尚未适配公开 `api.energy.EnergyPort`，待 Core 侧适配后即可直连 `mi:lv_cable`。

### 低温储罐 · 主动保冷 FE 能力接入与状态渲染（已于上条重构为 EnergyPort）

- `CryoTank` 新增 `DEFAULT_ENERGY_CAPACITY = 10000`、`DEFAULT_COOLING_FE_PER_TICK = 40`、4 参构造及能量缓冲（`receiveEnergy`/`setEnergyStored`）：罐内有液且电量足够时每 tick 消耗 `coolingFePerTick` 抑制全部蒸发，空罐 0 FE 休眠，断电或 `coolingFePerTick=0` 恢复按累加器蒸发；`resetContents()` 清 `activeCooling` 同时保留 `energyStored`，存读档持久化 `"energy"` 与 `"active_cooling"`；
- 新增 `CryoTankEnergyStorage`（仅接收）并在 `MiStorageNeoForge.onCapabilities` 为 `CRYO_TANK` 注册 `Capabilities.EnergyStorage.BLOCK`；`CryoTankBlockEntity` 接入 `MiStorageConfig.cryoTankCoolingFePerTick()`、`serverTick` 变更节流同步、`ControlPoint`/`DataPointProvider` 新增 `ENERGY`/`ENERGY_CAPACITY`/`ACTIVE_COOLING`（`energy`/`energy_capacity`/`active_cooling`）、瞬态 `DisplayCooling` 同步驱动 `TankGaugeRenderer` 顶部保冷状态灯；
- `tools/balance.json`、`BalancePreset`、`MiStorageConfig`、`tools/balance_check.py` 与 `tools/gen_manual.py`（重生成 `docs/MANUAL.md`）同步新增 `energy_capacity_fe` 与 `coolingFePerTick` 参数；

### 立体仓库 · 堆垛机磨损强制停机、`mi:wrench` 维护与 `loc_take` 模拟一致

- `Asrs` 在 `insert`（含多格拆分 `WEAR_CAPACITY_STEPS` 精确截断与 `simulate` 磨损预算对齐）、`extract`、`relocate` 与 `tickTasks` 强制执行 `wornOut()` 停机保护（队列与暂存物品 100% 守恒，`cancelQueue`/`takeOutput` 仍可取出），新增 `Asrs.repair()` 清零磨损；
- `AsrsBlock` 支持手持 `mi:wrench` 右键维护修复（客户端/服务端以 `displayRepairable` / `wearSteps > 0` 对齐，未磨损时返回 `PASS` 不误入库）；`AsrsBlockEntity` 同步瞬态 `DisplayRepairable`、`repair()` 即时刷新客户端、读档无 `TAG_WEAR` 时复位 `wearSteps = 0L`；
- `StorageHost` 新增 `extractableCount(Item)`（`AsrsBlockEntity` 覆盖以计入暂存与磨损状态），`LocTakeCommand` `SIMULATE=1` 改走 `extractableCount` 修复与真实出库不一致的问题；
- 新增 6 条单测（`CryoTankTest` / `AsrsTest` / `AsrsQueueTest`）与 3 条 GameTest（`CryoTankGameTests`、`AsrsGameTests`、`LocWriteCommandGameTests`）+ 扩展 `ClientSyncGameTests`，绿基线 **240 单测（40 类，0 失败/错误/跳过）+ 175 GameTest + `balance_check.py` + 四阶段 `ci_check.py`**。

### 配方与研究 · 全 38 注册物品生存合成配方与 11 主题 MI 研究树

- `tools/gen_storage.py` 生成全部 38/38 个 `MiStorageBlocks.ITEMS` 注册物品（35 方块 + `label`、`forklift_spawn_egg`、`agv_spawn_egg`）的标准工作台有序/无序配方 `data/mi_storage/recipe/*.json`；
- 生成 11 个阶段研究主题 `data/mi_storage/mi/research/*.json`（`unit_load`、`bulk_handling`、`wms_data`、`pallet_automation`、`bulk_yards_and_silos`、`fluid_and_gas_vessels`、`high_density_racks`、`automated_warehousing`、`cryo_and_sphere_vessels`、`controlled_zones`、`mobile_logistics`），覆盖全部 38 物品且 0 重复解锁；
- 新增 `RecipeAndResearchGameTests`（2 条）验证服务端 `RecipeManager` 覆盖全部 38 物品与研究 JSON 校验；

### 渲染与同步 · 世界内货物/液位/堆垛机视觉渲染与客户端同步

- `MiStorageClient.onRenderers` 注册 10 个 `BlockEntityRenderer`：
  - `UnitLoadBlockEntityRenderer`（`PALLET`/`ROLLER`/`SORTER`/`WEIGH_SCALE`/`SCAN_GATE`）：在托盘/物料笼与输送设备上渲染同步整托及货物堆叠，并为 `RollerBlock`/`SorterBlock` 提供客户端 `progress` 平滑插值推进；
  - `TankGaugeRenderer`（`ATM_TANK`/`GAS_HOLDER`/`CRYO_TANK`/`SPHERE_TANK`）：四面绘制工业液位视镜与介质着色液柱，球罐附带成型/损毁状态 LED；
  - `AsrsStackerRenderer`（`ASRS`）：绘制库容填充柱、由 `displayStep`/`displayQueue` 驱动的动态堆垛车滑块以及就绪/繁忙/磨损 LED；
- 升级 `ForkliftRenderer`（货叉前端渲染同步整托与货物堆叠）与 `AgvRenderer`（顶部举升平台渲染同步载货）；
- 为 10 个同步 BE 实现轻量纯展示 `getUpdateTag` + `handleUpdateTag` + `onDataPacket`（不写入 `saveAdditional` 磁盘存档，缺省字段时准确复位、覆盖标签清除与称重台清空复位；`CryoTankBlockEntity` 按状态变化节流、`AsrsBlockEntity` 按占用/队列/磨损/步数变化发包）；
- `ForkliftEntity`（`DATA_CARGO`/`DATA_CARGO_ITEM`/`DATA_CARGO_FILL`）与 `AgvEntity`（`DATA_CARGO`）新增 `SynchedEntityData` 同步；新增 `ClientSyncGameTests`（3 条）验证 10 个 BE 与两类实体的同步往返及无存档污染；

### 交互 · 多方块 `rack_bay` 整托/散件入库、叉车多方块取放与储罐空手状态读数

- `MultiblockRackLookup` 新增 `extractPallet`/`insertPallet`（委托 `MiStorage.palletMaterializer()` 与 `StorageEvents`），接入 `ForkliftEntity.pickFrom`/`placeInto` 与 `RackBayBlock.useItemOn`（支持已成型多方块 `rack_bay` 右键整托上架或经 `ManualIO` 填散件）；
- 新增 `TankStatusHelper` 并接入 `AtmTankBlock`/`GasHolderBlock`/`CryoTankBlock`/`SphereTankBlock` 的 `useWithoutItem` 空手右键动作栏状态读数（流体名、存量/容量 mB、液位%、温度 °C、压力 bar 及空罐/未成型/损毁提示）；
- `MultiblockRackLookupTest` 新增 1 条空值/边界单测（234 单测 / 40 类），新增 `TankStatusAndMultiblockGameTests`（2 条）验证四类储罐读数与多方块 `rack_bay` 交互；

### 工具、手册与 CI · 本地化补全、手册同步与静态/JAR 校验加固

- `tools/gen_assets.py` 补充 11 个研究主题 `research.mi_storage.<topic>`(+`.desc`) 与 4 个储罐状态提示键，重新生成 `en_us.json` 与 `zh_cn.json`（各 87 键）；
- `tools/gen_manual.py` 同步生存配方、11 主题研究、世界内视觉渲染、多方块 `rack_bay` 交互与储罐空手状态读数并重生成 `docs/MANUAL.md`；
- `tools/ci_check.py` 扩展配方/研究 100% 覆盖校验、配方环路可接地校验、`%s` 本地化占位符一致校验、`research.mi_storage.*` 双语键校验及同步 BE `handleUpdateTag` ↔ `onDataPacket` 配对校验；
- 绿基线 **234 单测（40 类，0 失败/错误/跳过）+ 172 GameTest + `balance_check.py` + 四阶段 `ci_check.py`**。

### 清理 · GameTest 监听注销与并行网格坐标隔离

- 补齐 7 个 GameTest 文件共 15 处 `MiApi.storage().addListener(...)` 的 `removeListener` 清理
  （同步路径与 `runAfterDelay` 异步路径 `try/finally` + 异常兜底），消除跨用例监听器泄漏；
- 将 15 个 GameTest 文件内所有原水平 `rel >= 6` 坐标收进 `empty`（`1x1x1`）模板 `1..5` 安全范围
  （`ZoneRoomGameTests` 5×5×5 围护移至 `(3,3,3)`、`BulkSiloGameTests` `d=5` 移至 `(3,1,3)`、
  `d=7` 缩容用例移至 `y=10` 并清壳、`SphereTankGameTests` 3 条用例按 `y=14/26/38` 错层并在结束前清球壳），
  消除并发用例网格串区；
- 绿基线 **233 单测（40 类）+ 165 GameTest + `balance_check.py` + 四阶段 `ci_check.py`**。

### 工具与 CI · 资产生成脚本统一与全项目四阶段覆盖校验

- `tools/gen_assets.py` 支持 `--art` / `--data` / `--all`（默认 `--all`），并将 `PIL` 延迟导入
  `run_art()` 内部（`--data` 生成战利品表、挖掘标签与双语文件无需 Pillow）；
- `tools/gen-placeholder-assets.ps1` 默认仅生成数据资产并移除重复战利品列表条目，仅显式传
  `-ForcePlaceholders` 时才生成占位贴图与平面模型，不再误覆盖 16x16 工业像素美术与 3D 模型；
- `tools/ci_check.py` 与 `.github/workflows/ci.yml`（Core `0.8.2`）加固四阶段校验：模型 `#key`/parent
  贴图引用、战利品表目标方块匹配、结构 JSON 方块 ID 与符号合法性、研究 JSON `icon`/`unlocks`、
  `MiStorageBlocks`→`ITEMS` 与 `MiStorageBlockEntities` 注册完整性、`--unit-reports` 全量 `@Test` 扫描、
  `--jar` 全部资产/结构/研究/注册类校验、`--gametest-log` 全仓 `@GameTest` 与资源加载错误模式扫描。

### 储罐 · 四类储罐拆除流体清理与 `RackLogic` `0.9.0` 增强

- 补齐 `TankDropSink implements DropSink` 并接入四类储罐方块（`AtmTankBlock` / `GasHolderBlock` /
  `CryoTankBlock` / `SphereTankBlock`）及其方块实体：
  - 液体储罐（常压罐/低温罐/球罐）生存拆除在周围已加载可替换位置放置 `min(8, amount / 1000)` 格流体源
    并清空罐内库存（跳过 `fluidState.isEmpty() || fluidState.createLegacyBlock().isAir()`，并对齐
    `AtmTankBlockEntity.spillToWorld()` 的 `isAir()` 护栏）；
  - `SphereTankBlockEntity.dropContents` 在未成型 `tank == null && pending != null` 时先按
    `loadKeepingOverflow` 物化并拆除，同时清除 `pending`，防止未成型读档球罐拆罐丢液；
  - 气柜生存拆除走 `TankDropSink.gasVenting()` 直接放散、不在世界放液体方块；四类储罐创造模式破坏
    在 `playerWillDestroy` 标记 `markContentsDropped()` 保证零外泄，`onRemove` 非同类替换时先清理再卸载；
  - 新增 `TankDismantleGameTests` 3 条覆盖液体外泄/pending-NBT/气柜放散/创造零外泄；
- `RackLogic` 覆写 `onResumed(StructureContext)`（恢复 `storage` 并置 `idle()`，不调用 `ctx.markDirty()`）
  与 `writeDataPoints(DataPointSink)`（`occupied`/`free`/`slots`/`total`/`kinds`，`storage == null` 时全发 `0L`），
  `RackLogicTest` 新增 2 条单测、`MultiblockRackLookupTest` 新增 1 条空值安全单测。

### 集成与美术 · `mi-api 0.9.0` / Core `0.8.2` 升级与 16x16 工业像素画 + 3D 模型

- 依赖升级：`mi_api_version=0.9.0`、`mods.toml` Core 要求 `[0.8.2,)`、CI 拉取 `industrial-continuum-neoforge-0.8.2.jar`；
- `SphereTank` 接入 `mi-api 0.9.0` `VesselSafety`（`FixedValve(1.6 bar, 1.3 bar, 100‰)`）；
- `ScanGateBlockEntity` 命中过滤（非 simulate）通过 `MiApi.plc().postEvent(...)` 推送 `EVENT_SCAN_MATCH = 10`；
- 新增 `MultiblockRackLookup`（经 `StructureApi.structureAt` / `logicAt` 按控制器或成员解析已成型 `RackLogic`，
  不加载未加载区块）接入 `LocSupport` 与 `StorageInventoryProvider`；`RackControllerBlockEntity` 继续保留至
  `mi-api` 为 `newController` 开放 `ControlPoint` / `DataPointProvider` / 自定义菜单钩子；
- 逻辑层 `AtmosphericTank` / `GasHolder` / `CryoTank` / `SphereTank` 新增 `dismantle(DropSink)` 经
  `DropSink.fluid(TemperedFluid)` 移交流体（`TankDismantleDropSinkTest` 2 条单测）；
- 新增 `Api090IntegrationGameTests` 3 条端到端验证 `StorageEvent` 自动转发 PLC、`PlcApi.subscribe`、
  `StorageApi.removeListener`、`ScanGate` PLC 事件与 `StructureApi` / 流体外泄接口；
- 新增 `tools/gen_assets.py` 生成全套 16x16 工业像素画材质、物品图标、64x64 4x4 实体图集与 3D 方块模型
  （`pallet`/`cage`/`roller`/`sorter`/`weigh_scale`/`scan_gate`/`yard_stake` 等，`pallet`/`cage` 补 `.noOcclusion()`），
  `ForkliftRenderer`/`AgvRenderer`/`PlaceholderBoxRenderer` 升级为多部件 3D 模型渲染，`ForkliftEntity` 骑乘同步转向。

### 交互 · 叉车潜行取放改为搜索紧邻方块

- `ForkliftEntity.interact` 潜行右键不再只认「玩家朝向侧」那一格：按 `玩家朝向侧 → 左 → 右 → 背面 → 上 → 下`
  依次搜索叉车紧邻方块，空槽时取第一处能取到整托的位置、有货时放到第一处可放位置（码垛机托盘槽仍只出不进）；
  放置到空位前检查该格是否被玩家/生物占着（跳过，避免把托盘塞到脚下），忽略掉落物实体；
- 骑乘保持 `noPhysics = true`（无碰撞穿行）：曾试过开启碰撞，GameTest 下世界 tick 暴涨卡死，已回退；
- 客户端 `interact` 返回 SUCCESS 做挥手预测，服务端逻辑不变；
- 新增 GameTest `forklift_sneak_searches_adjacent_blocks`（非朝向侧托盘可取、实体占位格不放托盘）；
- `tools/gen_manual.py` 叉车设施行/交互行同步并重生成 `docs/MANUAL.md`。

### 交互 · 托盘方块人工装货 / 卸货 / 收回（试玩：先有整托才能玩别的）

- `PalletBlock` 新增人工交互：手持标准 64 堆叠散件右键托盘方块装货（首次自动建 `PalletRecord`，
  容器=托盘/物料笼、容量 16/27 堆；一托一物，异种/满托返回 FAIL 不吞物品；潜行右键交回默认放方块）；
  空手右键取回一组（≤64，取空移除记录并回到空托）；潜行 + 空手右键把托盘连货收回成物品
  （保留 `pallet_id`，先 `markDropped` 抑制 `onRemove` 兜底掉落，创造模式也能拿整托物品去喂其他机器）；
- `PalletMachineBlockEntity` 码垛机托盘槽改为可预先放一个空托盘 / 空物料笼（仍拒收整托与散件），
  攒满 16 堆散件后原位换成对应容器的整托（物料笼记录保留 27 堆容量）；托盘槽为空时行为不变（自动产出托盘）；
- `PalletItem` 提示补一行人工操作说明（zh_cn / en_us）；
- 新增 GameTest 3 条（`ManualInteractionGameTests`）：托盘装货/异种拒收/卸货/取空回空托/满托上限/物料笼容量、
  潜行收回保留 `pallet_id` 且无重复掉落、码垛机托盘槽收空托盘/空物料笼并产出对应整托；
- `tools/gen_manual.py` 设施表/交互表补托盘人工交互与码垛机空托规则并重生成 `docs/MANUAL.md`。

### 交互 · 人工右键取放（试玩：无管道/PLC 也能玩）

- 新增 `neoforge/ManualIO`：所有整库宿主与单托盘设施实现 `ItemEndpoint`，统一「手持物品右键放入
  （至少收 1 个才算成功，否则返回 PASS 交回放方块/用物品）」「空手右键取出一组到背包（背包满掉脚边不丢货）」；
  客户端只用 simulate 预判，服务端落盘；
- 接入方块：辊筒（放入/取回）、分拣器（手持整托放入；潜行空手取回，普通空手仍开规则界面）、
  称重台（放入/取回）、扫描门（同分拣器，潜行空手取回/普通空手开过滤界面）、存取口（手持物品送入
  相邻宿主 / 空手取出一组 / 潜行空手切换进料口-出料口）、料仓 / 堆场标桩 / 大型筒仓（手持散料倒入 /
  空手铲出一组）、驶入式与重力货架 / 立体仓库（手持整托入库 / 空手出库）、料箱穿梭库（手持散件入库 /
  空手取出一组）、货架控制器（手持整托直接入库）；
- 新增 GameTest `ManualInteractionGameTests` 6 条：辊筒、分拣器（含潜行取回与普通右键开界面）、
  料仓（倒入/铲出/非散料拒收不吞物品）、料箱穿梭库、立体仓库、工业箱界面可见行与滚动布局；
- `tools/gen_manual.py` 设施表与交互表补人工取放说明并重生成 `docs/MANUAL.md`。

### 界面 · 工业箱 GUI 改为 6 行可见 + 滚动条

- `AbstractStorageMenu` 新增 `MAX_VISIBLE_ROWS = 6` 与 `HIDDEN_SLOT_Y = -9999`；`addStorageSlots` 抽出
  `createStorageSlot`，新增 `setStorageSlotLayout(startX, startY, firstVisibleRow, visibleRows)`：
  界面滚动时只替换 Slot 对象（索引与容器槽号不变），可见行落回面板、其余行挪到屏幕外（不渲染不可点）；
- `CrateMenu` 玩家背包固定在可见区（最多 6 行）下方，不再随总行数下移；
- `AbstractStorageScreen`：`visibleRows()`/`maxScrollRow()`、`imageHeight` 按可见行计算、右侧滚动条
  （轨道 + 滑块，`renderBg` 绘制）、`mouseScrolled` 滚轮、`mouseClicked`/`mouseDragged`/`mouseReleased`
  拖动滑块、`renderSlot` 跳过屏幕外槽位；`CrateScreen` 锁定格金框跳过滚出可见区的槽位；
  钢箱（9 行）/不锈钢箱（12 行）出现滚动条，铁箱（6 行）与货架/码垛机界面布局不变；
- 试玩包 README 更新人工取放与滚动条说明。

### 文档 · 手册货架行注明 interim 现状

- `tools/gen_manual.py` 设施表托盘货架行补充说明：`rack_bay` 为结构段占位、成型校验待 C1，
  当前 interim 控制器固定 128 库位，避免手册描述与当前可玩行为不一致；重生成 `docs/MANUAL.md`，
  `balance_check.py` 通过。

### 测试 · 货架界面翻页映射与边界夹取

- 新增 `RackMenuGameTests.rack_menu_paging_maps_grid_and_clamps`：60 托入库后
  `pageCount=2`、第 0 页首格→库位 0、点下一页后 `page=1` 且首格→库位 `GRID_SLOTS`、
  末个占用格→库位 59、越界格返回 -1；末页再点下一页夹在末页、首页再点上一页夹在 0；
- 绿基线 228 单测 + 149 GameTest + `balance_check.py`。

### 文档 · 手册补充挖掘工具标签说明

- `tools/gen_manual.py` §1 设施表后新增一行：全部机器与结构方块带 `mineable/pickaxe`（镐加速）、
  木托盘带 `mineable/axe`（斧加速），重新生成 `docs/MANUAL.md`，`balance_check.py` 通过。

### 测试 · 地面物料笼存读档 + 拆除掉落等待去抖动

- 新增 `PalletGameTests.pallet_block_save_load_keeps_id_and_record`：地面物料笼方块
  `saveWithFullMetadata` → 新实例 `loadCustomOnly` 后保留同一 `pallet_id`，登记簿记录
  件数 1728 与 27 堆容量不变；
- 6 处拆除掉落断言（`crate_dismantle_drops_contents`、`pallet_machine_save_load_and_drop`、
  `bulk_silo_break_drops_stored_bulk_conserved`、`silo_break_drops_stored_bulk_conserved`、
  `asrs_break_drops_stored_conserved`、`lane_rack_break_drops_inventory_conserved`）由固定
  `runAfterDelay(2/5)` 改为 `GametestWait.waitUntil` 等掉落数量到位（超时 100 tick）：
  服务端偶发卡顿（曾观测 `Running 2674ms or 53 ticks behind`）时固定 tick 会抢在
  `QueuedDrops.flush` 之前读到 0 导致偶发失败；
- 另 4 处依赖 QueuedDrops 掉落的断言（`creative_break_no_contents_for_crate_machine_rack`、
  `miniload_break_drops_stored_contents`、`unit_machines_dismantle_drops_pallet_units`、
  `yard_break_drops_all_bulk`）同样改为 `GametestWait.waitUntil` 条件等待；
- 绿基线 228 单测 + 148 GameTest + `balance_check.py`。

### 测试 · 界面右键入口覆盖 + AGV 路线测试去抖动

- 新增 `GuiOpenGameTests.gui_blocks_consume_right_click`：工业箱三档 / 货架控制器 / 分拣器 / 扫描门 /
  冷库 / 危险品库 / 码垛机 / 拆垛机共 10 个 GUI 方块经 `BlockState.useWithoutItem` 空手右键，
  断言返回消耗动作且不抛异常；对实现 `MenuProvider` 的 BE（工业箱 / 码垛机）再断言 `createMenu`
  非空、槽数 = 容器槽 + 36；
- `AgvGameTests.agv_follows_guide_marker_route_and_carries_cargo` 的轮询条件在 AGV 仍 MOVING 时显式调用
  `AgvEntity.tick()`：GameTest 网格远端区块偶发不在实体 tick 范围导致条件等待超时，显式推进仍走
  `AgvEntity.tick() → Agv.tick() → syncPosition` 真实路径，消除偶发失败；
- 绿基线 228 单测 + 147 GameTest + `balance_check.py`。

### 修复 · 货架 GUI 取出整托不再占用盔甲/副手槽

- `RackMenu.canGiveToPlayer` / `giveToPlayer` 原遍历 `Inventory.getContainerSize()`（41，含盔甲 36–39
  与副手 40）：主背包满而盔甲槽空时会把托盘塞进盔甲槽，且误判「有空间」；
  改为只遍历主背包 `Inventory.INVENTORY_SIZE`（36 格 0..35）；
- `RackMenuGameTests.rack_menu_extract_rejected_when_inventory_full` 改为只塞满 36 格主背包、
  断言盔甲槽保持空，取货仍被拒且库存/事件不变；
- 绿基线 228 单测 + 146 GameTest + `balance_check.py`。

### 修复 · GUI 槽位规则被原版 Slot.mayPlace 绕过（工业箱锁定格 / 码垛机拆垛机槽位）

- 1.21 原版 `Slot.mayPlace(ItemStack)` 恒返回 true，不查 `Container.canPlaceItem`；此前
  `AbstractStorageMenu.addStorageSlots` 用裸 `Slot`，导致经 GUI 可把异种物品塞进工业箱锁定格、
  把散件/异种散料塞进码垛机散件槽与托盘槽、往拆垛机散件槽或托盘槽乱放物品（能力路径有
  `PalletMachineItemHandler`/`CrateItemHandler` 拦截，仅 GUI 路径漏了）；
- `AbstractStorageMenu.addStorageSlots` 改为匿名 `Slot` 覆写 `mayPlace` 委托
  `container.canPlaceItem(getContainerSlot(), stack)`，工业箱与码垛机/拆垛机界面同时生效；
- 新增 GameTest `PalletMachineGameTests.pallet_machine_gui_quickmove_and_slot_rules`
  （界面槽数、Shift 搬入散件槽、托盘槽拒收散件且光标不丢货、散件槽拒收整托与异种散料、
  托盘槽 Shift 取出保留 `pallet_id`、拆垛机散件槽拒收手动放入、托盘槽只收登记簿有记录的整托）与
  `CrateGameTests.crate_gui_locked_slot_rejects_other_items`（点击锁定格拒收异种并保留光标、
  同种可叠加、Shift 搬运异种只进未锁槽）；
- 绿基线 228 单测 + 146 GameTest + `balance_check.py`。

### 文档 · 手册辊筒描述对齐实现

- `tools/gen_manual.py` 设施表辊筒行由过时的「LINK 站链」改为实际行为
  （每 tick 前进配置格数，朝前推给相邻辊筒/分拣器/存取口/称重台/扫描门，空位从后侧上游拉取），
  重新生成 `docs/MANUAL.md`，`balance_check.py` 通过。

### 文档 · 手册交互表补齐码垛机/拆垛机、存取口、称重台

- `tools/gen_manual.py` 交互表新增码垛机/拆垛机（右键 17 格界面、攒满 1024 自动压托、
  托盘槽只出不进、拆完回收空容器）、存取口（自动绑定相邻货架、整托/散件分别限速）、
  称重台（比较器输出随托盘填充比例）三行，重新生成 `docs/MANUAL.md`，`balance_check.py` 通过。

### 测试 · 叉车 / AGV 存读档保留载货与生成物品

- 新增 GameTest `ForkliftGameTests.forklift_save_load_keeps_pallet`：叉车装载整托后 `save`/`load`
  往返仍载着同一 `pallet_id` 的托盘物品（防重载丢货）；
- 新增 GameTest `ForkliftGameTests.forklift_spawn_item_spawns_entity`：生存模式用
  `mi_storage:forklift_spawn_egg` 右键地面生成 1 台叉车并消耗 1 个生成物品；
- 新增 GameTest `AgvGameTests.agv_save_load_keeps_cargo_and_position`：AGV 载货 10 沙后
  `save`/`load` 往返保留载货与逻辑坐标；
- 绿基线 228 单测 + 144 GameTest + `balance_check.py`。

### 测试 · 叉车骑乘驾驶前进验证

- 新增 GameTest `ForkliftGameTests.forklift_rides_along_rider_facing`：玩家骑上叉车后每 tick
  沿乘客朝向（朝南 +Z）前进 `RIDE_SPEED` 且垂直方向不变 —— 此前只测了 `startRiding` 成功，
  未验证骑乘驱动的实际位移（行为本身正确，本次补上验证）；
- 绿基线 228 单测 + 141 GameTest + `balance_check.py`。

### 补齐 · 模组方块挖掘工具标签（mineable/pickaxe、mineable/axe）

- `tools/gen-placeholder-assets.ps1` 新增生成 `data/minecraft/tags/block/mineable/pickaxe.json`
  （全部金属/石质机器与结构方块）与 `axe.json`（木托盘 `mi_storage:pallet`）并重跑；
  此前 35 个方块均无挖掘标签，用镐/斧挖机器没有任何提速（按基础硬度硬挖）；
- 新增 GameTest `LootTableGameTests.all_storage_blocks_have_mining_tool_tag`：遍历全部注册方块，
  断言带 `mineable/pickaxe` 或 `mineable/axe` 标签，且对应工具（铁镐/铁斧）`getDestroySpeed > 1`；
- 绿基线 228 单测 + 140 GameTest + `balance_check.py`。

### 修复 · 叉车 / AGV 实体右键交互（可选中、骑乘、上下架、AGV 人工装卸）

- `ForkliftEntity` / `AgvEntity` 覆写 `isPickable()` 返回 true：原版 `Entity` 默认 false，
  客户端右键射线根本点不到这两个实体（此前 GameTest 直接调方法/`startRiding` 未暴露）；
- `ForkliftEntity.interact` 区分右键语义：普通右键骑乘（`player.startRiding(this, true)`，
  此前从未有任何路径让玩家骑上叉车）；潜行 + 右键保留原拾放逻辑（取/放玩家朝向前方方块的整托）；
- `AgvEntity.interact` 新增玩家人工装卸：手持物品右键停稳的 AGV 装货（单堆同物品、上限 64、
  不超过物品堆叠上限，剩余留手），空手右键卸货进背包（背包满掉车旁），行驶中一律 PASS 不装卸；
- 新增 GameTest `ForkliftGameTests.forklift_interact_rides_and_sneak_uses_blocks`（普通右键骑乘、
  潜行右键取/放面前辊筒整托）与 `AgvGameTests.agv_player_interact_loads_and_unloads_cargo`
  （装货/封顶/异种拒收/空手卸进背包/行驶中拒装卸，均经 `player.interactOn` 走真实交互入口）；
- `tools/gen_manual.py` 交互表明确叉车「普通右键骑乘 / 潜行 + 右键上下架」并补 AGV 人工装卸行，
  重新生成 `docs/MANUAL.md`；
- 绿基线 228 单测 + 139 GameTest + `balance_check.py`。

### 补齐 · 叉车可拾放地面托盘 / 物料笼方块与码垛机 / 拆垛机托盘槽

- `ForkliftEntity.pickFrom` 新增 `PalletBlockEntity` 分支：空槽时把地面上的托盘/物料笼方块连记录一起提走
  （`markDropped()` 抑制 `onRemove` 兜底掉落，避免复制），载入带原 `pallet_id` 的容器物品（空托则无 id）；
- `ForkliftEntity.placeInto` 新增空位分支：目标为空气/可替换方块时，把槽内托盘/物料笼物品放成对应方块并
  回填同一 `pallet_id`，与登记簿记录保持一致（此前叉车只能与货架/`ItemEndpoint` 交互，地面托盘方块无法叉取）；
- `ForkliftEntity.pickFrom` / `placeInto` 新增 `PalletMachineBlockEntity` 分支：叉车可从码垛机/拆垛机托盘槽
  取走整托或回收的空托，可把带记录整托放进拆垛机托盘槽（`canPlaceItem` 校验；码垛机托盘槽只出不进，放置被拒）；
- 新增 GameTest `ForkliftGameTests.forklift_picks_and_places_ground_pallet_blocks`（带 id 物料笼方块提走→
  放到空位→记录不变→空笼提走并放回）与 `forklift_picks_and_places_pallet_machine_slot`（拆垛机托盘槽
  往返保留 id 且无额外掉落、码垛机放置被拒但可取走产出整托）；
- `tools/gen_manual.py` 设施表补叉车行、交互表补叉车拾放说明，并重跑生成 `docs/MANUAL.md`；
- 绿基线 228 单测 + 137 GameTest + `balance_check.py`。

### 测试 · 称重台 / 扫描门红石端到端（相邻比较器实读模拟输出）+ AGV 用例去固定延时

- 新增 `S1ThreeGameTests.weigh_scale_redstone_reaches_comparator` 与
  `scan_gate_pulse_reaches_and_clears_comparator`：在称重台/扫描门旁放真实原版比较器
  （FACING 指向输入侧），验证满托点亮、取出/脉冲结束熄灭——覆盖此前只断言 BE 内部
  `redstoneStrength()` 而未验证红石实际传播的缺口；核对 Minecraft 字节码确认
  `BlockEntity.setChanged()` 已调 `updateNeighbourForOutputSignal`，故无需改生产代码；
- `AgvGameTests.agv_follows_guide_marker_route_and_carries_cargo` 的固定 `runAfterDelay(5)`
  改为 `GametestWait.waitUntil(... !moving(), 100)`，消除批次调度下偶发的实体 tick 延迟误报；
- 修正 `AccessPortBlockEntity` 过期的「mi-api 0.5.0 无配置入口」注释；
- 绿基线 228 单测 + 135 GameTest + `balance_check.py`。

### 修复 · 贴标签 / 部分拆垛丢失物料笼的容器与容量信息

- `LabelItem.useOn` 更新托盘记录时改用 7 参构造保留 `container` / `capacityStacks`；
  此前用 5 参构造重建 `PalletRecord`，给物料笼贴标签后记录退化成托盘（取回变托盘、容量回到 16 堆）；
- `PalletMachineBlockEntity.tickDepalletizer` 部分拆垛（跨 tick 剩余 >0）时同样改用 7 参构造保留容器/容量；
- 扩展 `LabelGameTests.label_applies_to_crate_rack_and_pallet`（物料笼贴标签后容器/容量不变）与
  `PalletMachineGameTests.depalletizer_unpacks_and_recycles_empty_pallet`（部分拆垛后容器/容量不变）；
- 绿基线 228 单测 + 133 GameTest + `balance_check.py`。

### 补齐 · 设置界面硬编码英文标签改为语言键（en / zh_cn）

- `SorterScreen` / `ScanGateScreen` / `ColdRoomScreen` / `HazardStoreScreen` 的 apply 按钮、
  面标签（straight/left/right）、规则/过滤/目标温度/危险品分类标题从 `Component.literal`
  改为 `Component.translatable`（`gui.mi_storage.*`），中文语言包下不再显示英文；
  `tools/gen-placeholder-assets.ps1` 语言表新增 9 个键（en/zh）并重跑生成；
- `S1ThreeGameTests.settings_payloads_reject_invalid_and_have_feedback_text` 扩展为同时校验
  这些语言键在 en_us / zh_cn 都存在；
- 绿基线 228 单测 + 133 GameTest + `balance_check.py`。

### 补齐 · 设置界面非法输入的动作栏提示

- 分拣器规则 / 扫描门过滤 / 冷库目标温度 / 危险品库分类四个 `Set*Payload` 在服务端校验
  返回 false 时，向操作玩家发动作栏提示 `message.mi_storage.setting_rejected`（此前静默丢弃，
  玩家不知道输入被拒）；`tools/gen-placeholder-assets.ps1` 语言表新增该键（en/zh）并重跑生成；
- 新增 GameTest `S1ThreeGameTests.settings_payloads_reject_invalid_and_have_feedback_text`
  （四类 handler 拒绝非法输入 + en_us/zh_cn 均含提示键）；`tools/gen_manual.py` 交互表补提示说明并重生成手册；
- 绿基线 228 单测 + 133 GameTest + `balance_check.py`。

### 修复 · 防火堤扫描不完整时不再误清存档围护状态；冷库/危险品库注释与行为对齐

- `AtmTankBlockEntity.revalidateBerm`：扫描因未加载区块不完整（`awaitingChunks`）时不再把
  `contained` 改成 false（此前会在读档瞬间把存档里的「有堤」判定清掉并落盘，导致随后溢流外泄），
  保留原判定等退避重试完成后再定；
- 冷库/危险品库 `awaitingChunks` 字段/方法注释改为与实际行为一致（区块未加载时本次按未成型处理并退避重试，
  而非「保留原成型态」——若保留，破墙后洪水泄入未加载区块会永远判成型，已由 GameTest 验证）；
- 绿基线 228 单测 + 132 GameTest + `balance_check.py`。

### 修复 · 常压储罐防火堤读档时区块未加载导致误判无堤（补退避重试）

- `AtmTankBlockEntity.revalidateBerm` 扫描防火堤时记录未加载区块：堤环未在已加载区域内成环且扫到
  未加载区块时置 `awaitingChunks`，按 20→…→400 tick 指数退避重试，`AtmTankBlock` 补 `getTicker`；
  此前跨区块的防火堤在储罐区块先加载时会被判无堤且不再重算，满罐溢流会直接外泄而不是被堤拦截；
- 现有 `AtmTankGameTests`（桶交互、防火堤拦截/无堤外泄、超压拒收）132 GameTest 全绿；
- 绿基线 228 单测 + 132 GameTest + `balance_check.py`。

### 修复 · 大型筒仓 / 球罐读档时区块未加载导致永久未成型（补退避重试）

- `BulkSiloBlockEntity.revalidateShape` / `SphereTankBlockEntity.revalidateShape` 扫描外壳时
  记录是否遇到未加载区块；遇到则置 `awaitingChunks` 并按 20→40→80→160→320→400 tick
  指数退避重试（与冷库/危险品库同一策略），`BulkSiloBlock` / `SphereTankBlock` 补 `getTicker`；
  此前跨区块的筒仓/球罐在控制器区块先于外壳区块加载时会被判未成型且再无重试（球罐存量卡在
  pending 既不能收也不能出，筒仓同样锁死），只能手动拆放外壳方块恢复；
- 现有 `BulkSiloGameTests` / `SphereTankGameTests` 覆盖成型/失效/存量保留路径（132 GameTest 全绿）；
- 绿基线 228 单测 + 132 GameTest + `balance_check.py`。

### 修复 · 大型筒仓结拱无法疏通（振动器补齐）

- `BulkSiloBlockEntity` 复用 `SiloStore`（细粉如糖/火药一装即结拱、堵塞期间不出料），
  但此前没有 `vibrate()` 且 `VibratorBlock` 只找 `SiloBlockEntity`，导致大型筒仓一旦结拱永久
  不出料、只能拆控制器；现补 `BulkSiloBlockEntity.vibrate()` / 进料时邻接通电振动器自动疏通，
  `VibratorBlock.vibrateAround` 同时疏通料仓与大型筒仓；
- 新增 GameTest `BulkSiloGameTests.bulk_silo_vibrator_clears_jam`（火药结拱 → 放振动器 + 红石块
  通电疏通 → 出料 64；已通电振动器邻接时进料不残留堵塞）；
- `tools/gen_manual.py` 料仓/大型筒仓说明补振动器覆盖范围并重新生成 `docs/MANUAL.md`；
- 绿基线 228 单测 + 132 GameTest + `balance_check.py`。

### 补齐 · 数据网络（`DataPointProvider`）读键与 `ControlPoint` 对齐

- 补上此前只有 ControlPoint 读键、缺数据点的字段，传感器/基础控制器规则可直接读：
  - 常压储罐：`temperature`、`overflow`；气柜：`temperature`；低温储罐：`temperature`、`boil_rate`；
  - 球罐：`temperature`、`max_pressure_bar`、`safety_valve_bar`、`overflowed`；
  - 料仓：`capacity`；大型筒仓：`volume`；散料堆场：`capacity`；
  - 料箱穿梭库：`aisles`/`bays`/`levels`；立体仓库：`lanes`/`bays`/`levels`；
  - 存取口：`items_rate`/`pallets_rate`；称重台：`redstone`/`loaded`；扫描门：`loaded`/`matched`/`pulse`/`redstone`；
- `DataNetworkGameTests` 原用例补称重台/扫描门/存取口/辊筒新数据点断言，新增
  `tanks_and_bulk_hosts_expose_control_parity_data_points`（9 类宿主未成型态安全读取并与 ControlPoint 值一致）；
- 绿基线 228 单测 + 131 GameTest + `balance_check.py`。

### 修复 · 冷库/危险品库 `Room.contains` 按真实内部格判定（不再只看包围盒）

- `EnclosedZone.Result` 新增逐格成员集合 `interior` 与 `contains(x,y,z)`，`floodDetailed`
  把洪水填充的 `visited` 集合带入结果；`ColdRoomBlockEntity` / `HazardStoreBlockEntity` 的
  `roomView.contains` 改走 `Result.contains`。此前按包围盒判定会把凹形库房 / 内部隔墙也当成
  房间内部，导致 Core `RoomApi.roomsAt(level,pos)` / `property(...)` 对隔墙坐标误报命中；
- 单测：`EnclosedZoneTest` 补 `contains` 断言并新增 `interiorObstacleExcludedFromContains`；
- 新增 GameTest `ZoneRoomGameTests.cold_room_room_view_contains_only_interior_cells`
  （5×5×5 围护 + 内部隔墙 → 26 格；隔墙坐标 `contains=false` 且 `roomsAt` 不命中，内部坐标命中）；
- 绿基线 228 单测 + 130 GameTest + `balance_check.py`。

### 新增 · 球罐损毁态玩家修复路径（扳手右键）

- `SphereTankBlock.useItemOn`：损毁态（RUPTURED）手持 Core 扳手 `mi:wrench` 右键控制器调用
  `SphereTankBlockEntity.repair()` 清除损毁并恢复收料（此前 `repair()` 仅 API/测试可达，玩家无法修复）；
  非扳手物品仍走 `TankBucketInteraction` 桶交互；
- 新增 GameTest `SphereTankGameTests.sphere_tank_wrench_repairs_rupture`（超压损毁 → 非扳手不修复 →
  扳手修复 → RUPTURED 归 0 且恢复收料）；
- `tools/gen_manual.py` 球罐行与交互表补扳手修复说明并重新生成 `docs/MANUAL.md`；
- 绿基线 227 单测 + 129 GameTest + `balance_check.py`。

### 新增 · 托盘/物料笼物品提示（容量与已装载状态）

- `PalletItem.appendHoverText`：空托显示容量（托盘 16 堆 / 1024 个，物料笼 27 堆 / 1728 个），
  带 `pallet_id` 的满托额外显示金色「已装载货物（不可堆叠）」；
- `tools/gen-placeholder-assets.ps1` 语言表新增 `tooltip.mi_storage.pallet.capacity` /
  `tooltip.mi_storage.pallet.loaded`（en/zh）并重跑；`tools/gen_manual.py` 第 4 节交互表补
  托盘/物料笼物品提示行并重新生成 `docs/MANUAL.md`；
- 新增 GameTest `PalletGameTests.pallet_tooltip_shows_capacity_and_loaded`（校验翻译键、参数、
  金色样式与 en/zh 语言键存在）；
- 绿基线 227 单测 + 128 GameTest + `balance_check.py`。

### 文档 · 手册补「交互与界面」章节

- `tools/gen_manual.py` 新增第 4 节「交互与界面（S1–S3）」并重新生成 `docs/MANUAL.md`：
  工业箱锁定格、货架分页 GUI、分拣器/扫描门/冷库/危险品库配置界面（含 Enter 提交与距离/长度校验）、
  四类储罐桶装交互、叉车/AGV 生成物品与创造页签、标签物品；
- `balance_check.py` 通过（生成文件与脚本一致）。

### 改进 · 冷库/危险品库“待区块加载重试”改指数退避

- `ColdRoomBlockEntity` / `HazardStoreBlockEntity`：`awaitingChunks` 重试从固定每 20 tick 改为
  指数退避（20→40→80→160→320→400 tick 封顶），区域确定/成型后复位；围护方块变化仍经
  `notifyShellChanged` 立即重算。此前在开放世界/区块边缘，控制器每 20 tick 就做一次最多 16384 格的
  洪水填充（GameTest 里多个开放控制器并发时明显拖慢 tick）；
- 绿基线 227 单测 + 127 GameTest + `balance_check.py`。

### 改进 · 四个配置界面支持打开即聚焦 + 回车提交

- `SorterScreen` / `ScanGateScreen` / `ColdRoomScreen` / `HazardStoreScreen`：`init()` 后
  `setInitialFocus` 聚焦首个输入框（避免聚焦前按 E 误关界面），并覆写 `keyPressed` 让
  Enter/小键盘 Enter 等同点 apply；修正 `RackMenu` 里“网格同步留待 pass”的过期注释；
  绿基线 227 单测 + 127 GameTest + `balance_check.py`。

### 测试 · 叉车骑乘由诊断打印改为真实断言

- `ForkliftGameTests.forklift_ride_diag` → `forklift_player_can_ride`：删掉遗留 `[RIDE-DIAG]` println，
  改用 GameTest mock 玩家断言 `canAddPassenger`、`startRiding`、`getVehicle`、乘客数与 `stopRiding`
  （注意 NeoForge `FakePlayer` 覆写 `startRiding` 恒返回 false，不能用于骑乘断言）；
- 同步修正 `ForkliftEntity` / `AgvEntity` 注释里“渲染空实现”的过期描述，并在 HANDOFF 记录
  `empty` 模板并行格间距实为 6 格（模板宽 + 5）。

### 新增 · 叉车 / AGV 占位实体渲染 + GameTest 世界隔离

- 新增 `PlaceholderBoxRenderer`（占位贴图长方体），`ForkliftRenderer` / `AgvRenderer` 不再渲染空内容；
  `gen-placeholder-assets.ps1` 生成 `textures/entity/forklift.png` 与 `agv.png`（此前 agv 贴图缺失）；
- GameTest 稳定性：
  - `build.gradle`：每次 `runGameTestServer` 前清掉 `run/world`（持久化世界曾堆到 600MB+/614 region，
    造成跨运行残留与卸载队列卡死；现在每次从干净世界跑）；
  - `CreativeBreakGameTests.creative_break_no_contents_for_storage_hosts_and_units` 相对坐标收进 ≤5
    并改为清残留后同步断言（1x1 模板并行间距 6，rel≥6 会踩进右邻居格，曾与 `MiniLoadGameTests` 掉落物互扰）；
  - `MiniLoadGameTests.miniload_break_drops_inventory_conserved` 开始清残留、断言用 `take` 顺手清掉落；
  - `LootTableGameTests` 落点移到 rel(5,5,5) 避开邻居用例常用坐标；
  - `AgvGameTests.entity_placeholder_textures_present` 校验两张实体占位贴图存在；
- 绿基线 227 单测 + 127 GameTest + `balance_check.py`（连续 3 次 GameTest 全绿）。

### 修复 · 模组方块破坏后不掉落自身方块物品

- 根因：`data/mi_storage` 下此前没有任何 `loot_table` JSON，方块默认战利品表键
  `mi_storage:blocks/<name>` 查不到 → 除托盘/物料笼（`PalletBlock.getDrops` 自定义）外，
  挖掉机器/货架/输送线/储罐等方块不掉落方块物品（直接蒸发）；
- `tools/gen-placeholder-assets.ps1` 新增战利品表生成：为全部 33 个可放置方块（托盘/物料笼除外）
  生成 `data/mi_storage/loot_table/blocks/<name>.json`（`survives_explosion`，掉落自身）并重跑；
- 新增 `LootTableGameTests.all_storage_blocks_drop_themselves`：遍历全部注册方块逐一
  `destroyBlock(abs, true)`，断言掉落物里包含自身方块物品；绿基线 227 单测 + 126 GameTest + `balance_check.py`。

### 新增 · 创造页签 + AGV 生成物品 + 刷怪蛋占位资产

- 新增 `MiStorageCreativeTab`（`mi_storage:storage` 创造页签，收录本模组全部方块/物品）；
- 新增 `AgvSpawnItem` 与 `MiStorageBlocks.AGV_SPAWN_ITEM`（`mi_storage:agv_spawn_egg`）：右键地面生成
  AGV 并立即把逻辑坐标定在落点格（此前 AGV 无生成物品，生存/创造都无法获得，只能 `/summon`）；
  叉车生成物品提为 `MiStorageBlocks.FORKLIFT_SPAWN_ITEM`；
- `tools/gen-placeholder-assets.ps1` 补两张生成物品贴图/模型（此前 `forklift_spawn_egg` 缺模型贴图）
  与 `item.mi_storage.agv_spawn_egg` / `itemGroup.mi_storage.storage` 语言键并重跑生成；
- `AgvGameTests` 新增 `agv_spawn_item_and_creative_tab`；绿基线 227 单测 + 125 GameTest + `balance_check.py`。

### 新增 · 冷库目标温度 GUI（游戏内可配置）

- 新增 `ColdRoomTargetHandler`（复用 `writeControl("TARGET_C", …)` 校验 -30..10°C / 拒绝非有限值，
  被拒保留旧目标）与 `SetColdRoomTargetPayload`（服务端校验玩家到控制器 ≤8 格后应用）；
- 新增 `ColdRoomMenu` / `ColdRoomScreen` 与 `MiStorageMenus.COLD_ROOM` 注册、客户端屏幕注册、
  payload 注册；`ColdRoomBlock.useWithoutItem` 右键打开目标温度界面（坐标经附加数据下发）；
- `ColdRoomBlockEntity` 新增 `setTargetCelsius`（校验后同步客户端）并实现
  `getUpdatePacket/getUpdateTag`，GUI 初始显示当前目标温度；
- `ZoneRoomGameTests` 新增 `cold_room_target_handler_and_sync`（合法/越界/NaN/非冷库拒绝、
  更新包同步目标温度、payload 往返）；绿基线 227 单测 + 124 GameTest + `balance_check.py`。

### 修复 · `survival_one_drop_same_uuid` / `sorter_rule_payload_sets_and_routes` 跨运行偶发抖动

- 根因：GameTest 世界跨运行持久化——同坐标残留的托盘方块实体可能已带 `dropped=true`
  （导致新用例 `markDropped()` 返回 false、掉落数变 0），残留辊筒/分拣器也可能还压着上一轮的单元
  （导致链路断言 `sorter.isEmpty()` / `straight.isEmpty()` 偶发失败）；
- `PalletGameTests.seedPallet` 与 `setblock_pallet_drops_empty` 先清成空气再放托盘拿全新 BE，
  三个掉落用例结束前 `discard` 自己的掉落物（避免下次运行 4 格范围计数多算）；
- `SorterRuleGameTests.placeSorter/placeRoller` 摆方块前先 `extract` 清掉同坐标残留单元；
- 连续两次 GameTest 全绿（各 123 条），绿基线 227 单测 + 123 GameTest + `balance_check.py`。

### 新增 · 危险品库分类标记 GUI（游戏内可配置）

- 新增 `HazardClassHandler`（去空白后 ≤32 字符；空串按逻辑层回落 `general`；超长拒绝并保留旧分类）
  与 `SetHazardClassPayload`（服务端校验玩家到控制器 ≤8 格后应用）；
- 新增 `HazardStoreMenu` / `HazardStoreScreen` 与 `MiStorageMenus.HAZARD_STORE` 注册、客户端屏幕注册、
  payload 注册；`HazardStoreBlock.useWithoutItem` 右键打开分类界面（坐标经附加数据下发）；
- `HazardStoreBlockEntity` 新增 `setHazardClass`（改动后 `setChanged` + `sendBlockUpdated`），
  实现 `getUpdatePacket/getUpdateTag` 同步分类，数据点新增 `hazard_class` 字符串读数；
- `ZoneRoomGameTests` 新增 `hazard_store_class_handler_and_sync`（去空白、超长拒绝保留旧值、
  空白回落 general、更新包同步、非危险品库拒绝）；绿基线 227 单测 + 123 GameTest + `balance_check.py`。

### 新增 · 储罐类方块支持桶装/倒流体

- 新增 `TankBucketInteraction`：手持空桶右键从罐内装 1000 mB、手持流体桶右键倒入 1000 mB
  （走 `Capabilities.FluidHandler.BLOCK`，与管道共用容量/单液/压力/纯度约束；非流体容器物品不拦截）；
- 常压储罐 `AtmTankBlock`、气柜 `GasHolderBlock`、低温储罐 `CryoTankBlock`、球罐 `SphereTankBlock`
  统一接入 `useItemOn` 桶交互；
- `AtmTankGameTests` 新增 `atm_tank_bucket_interaction`（水桶倒入变空桶、空桶装回变水桶、
  非流体容器不拦截）；绿基线 227 单测 + 122 GameTest + `balance_check.py`。

### 新增 · 冷库控制器支持 `writeControl("TARGET_C", …)` 设置目标温度

- `ColdRoomBlockEntity` 实现 `ControlPoint.writeControl`：仅接受 `TARGET_C`（键名大小写不敏感），
  范围 -30..10°C（`ColdRoom.MIN/MAX_TARGET_TENTHS`），非有限值 / 越界 / 未知键返回 false 且不改状态；
  成功后 `setChanged()` 并在 `readControl("TARGET_C")` 立即可见，供 Core 控制器/PLC 设定冷库目标温度；
- `ZoneRoomGameTests` 新增 `cold_room_write_control_sets_target`（含大小写、上下限边界、NaN/∞、
  未知键拒绝、拒绝后保持原值）；绿基线 227 单测 + 121 GameTest + `balance_check.py`。

### 新增 · 扫描门过滤规则 GUI（游戏内可配置）

- 新增 `ScanGateRuleHandler`（与分拣器同格式校验：`label:<子串>` / `item:<id>` / 空串清空，
  超长 128 拒绝且保留旧规则）；新增 `SetScanFilterPayload`（服务端校验玩家到扫描门 ≤8 格后应用）；
- 新增 `ScanGateMenu` / `ScanGateScreen` 与 `MiStorageMenus.SCAN_GATE` 注册、客户端屏幕注册、
  payload 注册；`ScanGateBlock.useWithoutItem` 右键打开过滤界面（坐标经附加数据下发）；
- `ScanGateBlockEntity` 实现 `getUpdatePacket/getUpdateTag`，`setFilter` 后 `sendBlockUpdated`
  同步客户端过滤规则；
- `ScanGateGameTests` 新增 `scan_filter_handler_and_sync`（规则校验/旧规则保留/更新包同步/payload 往返）；
  绿基线 227 单测 + 120 GameTest + `balance_check.py`。

### 修复 · 辊筒链被下游空辊筒即时拉走，慢速档在途时间失效

- `RollerBlockEntity.tryPullFromBehind` 从上游辊筒拉取前先检查 `prev.progress() >= 1.0`：
  上游必须走完自己这一格（默认 0.05 格/tick ⇒ 20 tick）才交棒，辊筒链的输送速度不再被
  下游空辊筒绕过；从存取口 / 称重台 / 扫描门拉取仍即时（它们无在途进度概念）；
- `RollerGameTests` 新增 `roller_chain_respects_travel_time`（5 tick 时单元仍在 A、B 为空，
  走完本格后交棒到 B）；绿基线 227 单测 + 119 GameTest + `balance_check.py`。

### 修复 · 工业箱锁定格不同步客户端且界面无锁定标记

- `CrateBlockEntity` 实现 `getUpdatePacket` / `getUpdateTag`（返回完整存档标签，含锁定表与槽内容），
  `setLock`（含 `toggleLock` 路径）后 `sendBlockUpdated` 通知客户端，客户端方块实体获得锁定状态，
  修复客户端点击预测与服务端锁定状态不一致的问题；
- `CrateScreen` 重写 `renderBg`：对锁定槽位描金色边框，玩家可直观看到哪些槽位被单物品锁定；
- `CrateGameTests` 新增 `crate_lock_state_syncs_via_update_tag`（更新包往返携带锁、锁定物品与槽内容，
  解锁后同步清除）；绿基线 227 单测 + 118 GameTest + `balance_check.py`。

### 修复 · 工业箱 / 码垛机 GUI 打开时未写附加坐标（客户端菜单解析失败）

- `IndustrialCrateBlock.useWithoutItem` 与 `PalletMachineBlock.useWithoutItem` 的
  `serverPlayer.openMenu(be)` 改为 `serverPlayer.openMenu(be, pos)`（`IPlayerExtension` 会把坐标写进
  附加数据）；此前客户端 `CrateMenu` / `PalletMachineMenu` 的 `buf.readBlockPos()` 读到空缓冲；
  绿基线 227 单测 + 117 GameTest + `balance_check.py`。

### 修复 · 分拣器界面无打开入口 / 客户端规则不同步

- `SorterBlock` 新增 `useWithoutItem`：右键分拣器由服务端 `openMenu` 打开 `SorterMenu`
  （坐标经附加数据传给客户端菜单），此前 `SorterMenu`/`SorterScreen` 在游戏中无法打开；
- `SorterBlockEntity` 实现 `getUpdatePacket` / `getUpdateTag`，`setRule` / `setLabel` 后调用
  `sendBlockUpdated`，客户端 BE 收到规则/标签同步，GUI 初始显示不再恒为空；
- `SorterRuleGameTests` 补 `getUpdateTag` → 新 BE `loadWithComponents` 规则往返断言；
  绿基线 227 单测 + 117 GameTest + `balance_check.py`。

### 加固 · 分拣规则长度/距离校验 + 货架取货原子化

- `SorterRuleHandler` 新增 `MAX_RULE_LENGTH = 128`，超长规则（label/item）直接拒绝且保留旧规则；
  `SetSorterRulePayload.handleServer` 校验玩家到分拣器距离（≤ 8 格，`distanceToSqr > 64` 丢弃），
  防止任意客户端远程改分拣器规则；
- `RackMenu.stillValid` / `SorterMenu.stillValid` 改为 `Container.stillValidBlockEntity`（8 格内），
  玩家远离后服务端关闭菜单，避免远程持续操作；
- `RackMenu.tryExtract` 改为先 `canGiveToPlayer` 预检 → `host.extractPallet(loc)` 真正取出 →
  确认 `taken != null` 后再 `giveToPlayer`，避免「取货失败却已发物品」的复制风险；
  背包满时拒绝且不推 RETRIEVE 事件；
- 新增 GameTest `RackMenuGameTests.rack_menu_extract_rejected_when_inventory_full`，
  `SorterRuleGameTests` 补超长规则拒绝断言；绿基线 227 单测 + 117 GameTest + `balance_check.py`。

### 修复 · 货架 GUI 网格客户端空白 / 物料笼显示成托盘 / 页数不刷新

- `RackMenu.ReadOnlySlot` 客户端侧缓存服务端槽位同步包带来的只读显示堆（`storage == null` 时
  `getItem()` 返回同步副本、`set` 接收副本），不再恒为空；服务端仍按库位动态取；
- `RackMenu.palletStackAt` 改按 `PalletRegistry` 记录容器物化（`PalletItem.withPallet(record)`），
  物料笼在网格中显示笼图标而非托盘；
- 客户端 `ContainerData` 代理缓存同步来的 occupied/free/page/pageCount（此前 `pageCount()` 恒 1、
  `setPage` 恒夹到 0，导致客户端页数显示永远 1/1）；
- 新增 GameTest `RackMenuGameTests.rack_menu_grid_shows_container_item`；
  绿基线 227 单测 + 116 GameTest + `balance_check.py`。

### 修复 · 同 UUID 整托重复上架可刷占库位 / 空耗整托令牌

- `RackStorage.insertPallet` 先查 `hasPallet(record.id())`（新增公开 `hasPallet(UUID)`），
  同 UUID 已在架上时返回 -1，不再重复写登记簿 / 占用第二个库位 / 重复计入 summary；
- 存取口 `AccessPortBlockEntity.insertPalletUnit` 在扣令牌前检查 `storage.hasPallet(palletId)`，
  重复 UUID 整份退回且不消耗整托令牌（不占新库位、不覆盖登记簿）；
  登记簿 `update` 移到 `storage.insertPallet` 成功之后，插入失败时不写登记簿；
- 新增单测 `RackStorageTest.insertPalletRejectsDuplicateUuid`；
  `AccessPortGameTests.port_pallet_simulate_does_not_mutate_registry_container` 补重复 UUID
  不重复上架、不空耗令牌、另一托同 tick 仍可上架断言；
  绿基线 227 单测 + 115 GameTest + `balance_check.py`。

### 修复 · 存取口整托入库模拟路径会改写登记簿容器字段

- `AccessPortBlockEntity.insertPalletUnit` 在补齐 `PalletRecord` 的承载容器 / 容量时未判断
  `simulate`，模拟入库（`IItemHandler.insertItem(..., true)` / LOC 模拟 / 管道探测）会把
  物料笼身份与 27 堆容量真实写进 `PalletRegistry`；现仅在真实入库时更新登记簿，模拟只用于
  本地判断且不占库位、不耗令牌。新增 GameTest
  `AccessPortGameTests.port_pallet_simulate_does_not_mutate_registry_container`（模拟不改登记簿、
  真实入库补笼身份与 27 堆、整笼取出物化仍为 `CAGE_ITEM`）；
  绿基线 226 单测 + 115 GameTest + `balance_check.py`。

### 修复 · 物料笼经货架 / 叉车 / 存取口流转后退化为托盘，且补货按 16 堆上限截断

- `PalletRecord` 新增可选 `container`（承载容器物品）与 `capacityStacks`（托盘 16 / 物料笼 27，
  ≤0 按托盘 16）字段并随记录编解码 / 存档保存；`PalletRegistry.update` 在新记录未指定容器/堆数时
  沿用旧值（只改数量/标签/批次不丢物料笼身份）；`create` 增重载供码垛机写入托盘身份；
  存取口 / 叉车 / 货架 GUI 入库时若记录缺容器则按手中单元物品补齐（含笼 27 堆容量）。
- `PalletItem.withPallet(PalletRecord)` 按记录容器物化（笼→笼、托→托），货架控制器取托、
  叉车取托、货架 GUI 取托、`PalletMaterializer` 全部改走该口径；`RackStorage` 对已有托/笼的
  补货容量按记录 `effectiveCapacityStacks() × 物品单堆上限` 计算（物料笼 1728 而非 1024）。
- 新增单测 `RackStorageTest.topUpRespectsRecordContainerCapacityStacks`、
  `CodecRoundTripTest.palletRecordRoundTripsContainerAndCapacity`；`ForkliftGameTests.forklift_rack_roundtrip`
  补物料笼上架→叉车取→放回→整笼取出后仍为 `CAGE_ITEM` 且登记簿保留 27 堆断言；
  绿基线 226 单测 + 114 GameTest + `balance_check.py`。

### 修复 · 称重台红石填充比例按托盘 16 堆计算，物料笼（27 堆）比例失真

- `WeighScaleBlockEntity.palletCapacity` 此前固定用 `PalletPacking.PALLET_STACKS`（16 堆），
  物料笼（`PalletItem.capacityStacks() = 27`）上台时满载容量被低估：864/1728（50%）会算成
  864/1024（84%）→ 红石 13 而非 8；现按台面单元实际 `PalletItem.capacityStacks()` 换算
  （非 PalletItem 兜底 16 堆）。`UnitMachineGameTests` 补物料笼 864 金锭 → 红石 8 断言；
  绿基线 224 单测 + 114 GameTest + `balance_check.py`。

### 修复 · 料仓 / 大型筒仓结拱时模拟出料仍报可出料

- `SiloBlockEntity.extract` / `BulkSiloBlockEntity.extract` 的 `simulate` 分支此前未检查结拱，
  真实出料被堵返回空、模拟却返回整份物品，导致 `IItemHandler.extractItem(..., true)`、
  存取口预览、`loc_take` 模拟结果与真实行为不一致；现结拱期间模拟同样返回空。
  `SiloGameTests` 结拱用例补模拟断言；新增 GameTest
  `BulkSiloGameTests.bulk_silo_jam_blocks_simulated_and_real_output`；
  绿基线 224 单测 + 114 GameTest + `balance_check.py`。

### 功能 · 冷库 / 危险品库接入 Core RoomApi（房间类型登记、成型发布、失效/拆除撤回）

- 新增 `logic.MiStorageRooms`：在 `MiStorage.init()` 登记 `mi_storage:cold_room` / `mi_storage:hazard_store`
  两种房间类型（按方块注册名判定围护，逻辑模块不引用加载器侧方块类）；
  `ColdRoomBlockEntity` / `HazardStoreBlockEntity` 成型时向 `MiApi.rooms().publish` 发布房间
  （控制器坐标、体积、内部包含判定），拆围护/未成型或方块实体移除时撤回；冷库房间提供
  `RoomApi.TEMPERATURE`（开尔文）实时属性（`RoomApi.property` 取非负最大值，故不暴露负摄氏值）。
  `ZoneRoomGameTests` 补断言：类型已登记、成型发布、`roomsAt` 可查、温度 K 换算、拆墙撤回、补墙恢复。
  绿基线 224 单测 + 113 GameTest + `balance_check.py`。

### 修复 · 冷库 / 危险品库在邻接区块未加载时读档成型失败后永不恢复

- 冷库与危险品库控制器读档/放置时立即洪水填充，若围护跨区块且邻接区块尚未加载，
  填充会中止并判定未成型；此后只有围护方块增删或控制器重载才会再校验，房间可能永久
  停在未成型态。`EnclosedZone` 新增 `floodDetailed` 区分「区块未加载中止」与「确定不封闭/过大」
  （原 `flood` 行为不变）；两个方块实体记录 `awaitingChunks`，未加载中止后保留每 20 tick
  重试，直到区块加载给出确定结果（危险品库补注册 ticker）。
  新增单测 `EnclosedZoneTest.floodDetailedDistinguishesUnloadedChunksFromBrokenShell`；
  绿基线 224 单测 + 113 GameTest + `balance_check.py`。

### 功能 · 辊筒线 / 分拣器接入称重台与扫描门，可串成整托流水线

- 此前 `RollerBlockEntity` / `SorterBlockEntity` 只向辊筒 / 存取口 / 分拣器推送或拉取整托，
  称重台与扫描门只能靠外部管道单独进出，无法串在辊筒线上；现补齐：
  辊筒推送与分拣器三面输出均支持送入称重台 / 扫描门，辊筒空位时也可从称重台 / 扫描门
  拉取整托（称重、扫描后继续向后流转）。
  新增 GameTest `UnitMachineGameTests.roller_line_passes_through_weigh_and_scan`
  （辊筒 A → 称重台 → 辊筒 C → 扫描门 → 辊筒 B 整托流转、同一 UUID 守恒、称重读数 64）；
  绿基线 223 单测 + 113 GameTest + `balance_check.py`。

### 修复 · 储罐拒收/溢流只改计数时不置脏，统计与损毁态可能不落盘

- `AtmTankBlockEntity` / `GasHolderBlockEntity` / `CryoTankBlockEntity` 的 `receive` 此前只在
  接收量 > 0（或常压罐有外泄）时 `setChanged()`；超压/低压拒收计数、有防火堤满罐溢流的
  `overflowed/containedSpills`、气柜放散 `vented`、球罐满罐 `overflowed` 等「接收量为 0 但
  统计已变」的情况不会标记区块待保存，统计可能丢失。
  现各 BE 在调用前记录相关计数、调用后比较变化，计数变化同样 `setChanged()`。
  新增 GameTest `AtmTankGameTests.atm_tank_rejection_and_contained_overflow_mark_changed`
  （超压拒收与有堤满罐溢流后区块 `isUnsaved()` 为真）；绿基线 223 单测 + 112 GameTest + balance_check。

### 修复 · 常压罐 / 气柜 / 低温罐容量配置调小后读档吞存量，且超容量时 receive 返回负值

- 与料仓同源：`AtmosphericTank` / `GasHolder` / `CryoTank` 读档时按当前容量夹取存量，
  配置调小后读档会删掉超出部分；且存量超容量时 `room = capacity - amount` 为负，
  `receive` 会返回负数接收量。
  现三者均新增 `loadKeepingOverflow`（保留全部存量、允许暂时超容量），`receive` 的
  `room` 夹到 ≥0（超容量期间只出不进，来料整份计溢流/放散），三个方块实体读档改走
  `loadKeepingOverflow`。新增单测 `AtmosphericTankTest` / `GasHolderTest` / `CryoTankTest`
  各 1 条 `loadKeepingOverflowPreservesContentsAndBlocksInput`，`AtmTankGameTests` 补
  超容量存档读档守恒断言；绿基线 223 单测 + 111 GameTest + `balance_check.py`。

### 修复 · 料仓容量配置调小后读档会吞掉超出新容量的存量

- `SiloBlockEntity.loadAdditional` 读档时仍用 `SiloStore.restore` 按当前容量夹取存量，
  若存档后把 `silo.capacityCubicMeters` 调小（或旧存档存量高于当前容量），读档会直接
  删除超出部分，违反物品守恒；现改用 `restoreKeepingOverflow`，保留全部存量并保持
  「只出不进」直到回落到容量以下。`SiloGameTests.silo_save_load_keeps_items_and_jam`
  补超容量存档读档守恒断言（存量保留、拒收新料、全部可出料）；
  绿基线 220 单测 + 111 GameTest + `balance_check.py`。

### 修复 · 存取口跨托盘/跨料箱出库可拼出超堆 ItemStack

- `AccessPortBlockEntity.extract` 此前把请求量直接交给句柄：货架 `RackStorage.extract`
  跨托盘、料箱穿梭库 `MiniLoad.extract` 跨料箱会按请求量拼满，末影珍珠（单堆 16）等
  非 64 堆叠物品一次请求 64 会返回 64 个的超堆 ItemStack（模拟与真实路径同）。
  现先模拟探明将取出的物品，按 `物品 maxStack` 截断：模拟直接返回截断后的副本，
  真实取出改用截断后的数量（不再多取后丢弃），截断后仍只推一次 RETRIEVE。
  `AccessPortGameTests.port_binds_storage_host` 补末影珍珠 64 入库后模拟/真实经端口
  单次最多取 16、宿主剩 48 断言；绿基线 220 单测 + 111 GameTest + `balance_check.py`。

### 修复 · AGV 载货未按物品单堆上限约束（末影珍珠等可形成超堆）

- `Agv.load` / `Agv.load`（读档）此前只按固定 64 件限制载货，末影珍珠（单堆 16）等非 64
  堆叠物品可装入 64 件形成超堆，卸货返回超堆 ItemStack，实体移除时还会掉落超堆
  ItemEntity；现载货上限改为 `min(CARGO_CAPACITY=64, 物品 maxStack)`，读档同样按该上限截断。
  新增单测 `AgvTest.cargoRespectsItemMaxStackForNon64Items`，`AgvGameTests` 补末影珍珠
  64 只收 16 剩 48、卸货 16 断言；绿基线 220 单测 + 111 GameTest + `balance_check.py`。

### 修复 · 球罐拆外层球壳缩容会吞掉超出新容量的存量

- 与大型筒仓同源问题：`SphereTankBlockEntity.revalidateShape` 在容量变化时用 `SphereTank.load`
  重建罐体，`load` 会把存量夹到新容量上限，外径 15 罐存 200000 mB 后拆掉外层缩成外径 9
  （容量 123000）会凭空丢失 77000 mB；同时 `SphereTank.receive` 在存量超容量时
  `room = capacity - amount` 为负会返回负数接收量。
  现 `SphereTank` 新增 `loadKeepingOverflow`（保留全部存量、允许暂时超容量），
  `receive` 的 `room` 下限夹到 0（超容量期间只出不进、来料整份计溢流拒收），
  球罐重建（含读档后补识别球壳）统一改用该方法。新增单测
  `SphereTankTest.shrinkKeepsOverflowAndBlocksInputUntilDrained` 与 GameTest
  `SphereTankGameTests.sphere_tank_shell_shrink_preserves_contents`；
  绿基线 219 单测 + 111 GameTest + `balance_check.py`。

### 修复 · 大型筒仓拆外壳缩容会吞掉超出新容量的存量

- `BulkSiloBlockEntity.revalidateShape` 在容量变化时重建 `SiloStore` 并调用 `restore`，
  而 `restore` 会把超容量存量夹到新上限：例如外径 7 仓存入 30000 沙后拆掉外层缩成外径 5
  （容量 18432），会凭空丢失 11568 沙，违反物品守恒。
  现 `SiloStore` 新增 `restoreKeepingOverflow`（保留全部存量、允许暂时超容量），
  `accepted` 在存量 ≥ 容量时返回 0（只出不进），直到存量回落到容量以下；大型筒仓
  重建仓体（含读档后补识别外壳）统一改用它。新增单测
  `SiloStoreTest.restoreKeepingOverflowPreservesContentsAndBlocksInput` 与 GameTest
  `BulkSiloGameTests.bulk_silo_shell_shrink_preserves_contents`。
- 顺带修复 `SiloBlock` / `BulkSiloBlock` 的 `onRemove` 缺 `!level.isClientSide` 判断
  （客户端也会走 `dropContents`）；绿基线 218 单测 + 110 GameTest + `balance_check.py`。

### 修复 · 其余带内容设施创造模式破坏仍会掉落内容

- 之前只有工业箱 / 码垛机 / 货架控制器在 `playerWillDestroy` 里区分创造模式（标记已处理，
  避免 `onRemove` 兜底掉落）；立体仓库、料箱穿梭库、驶入式/重力货架、料仓、大型筒仓、
  堆场标桩、称重台、扫描门、辊筒、分拣器在创造模式破坏时仍会经 `onRemove` 掉出全部内容。
  现这些设施统一补 `contentsDropped` 标记与 `markContentsDropped()`，方块
  `playerWillDestroy` 在创造模式只打标记、不掉内容，生存模式仍正常掉落。
  新增 GameTest `CreativeBreakGameTests.creative_break_no_contents_for_storage_hosts_and_units`
  覆盖 8 类设施（立体仓库/料箱库/驶入式货架/料仓/称重台/扫描门/辊筒/分拣器）；
  绿基线 217 单测 + 109 GameTest + `balance_check.py`。

### 修复 · 称重台红石填充比例未按物品单堆上限换算满载容量

- `WeighScaleBlockEntity.redstoneStrength` 此前固定按 1024（16 堆 × 64）换算填充比例，
  非 64 堆叠物品（如末影珍珠一托仅 256）会严重低估：128/256 只输出红石 2 而非 8。
  现按当前托 `PalletPacking.PALLET_STACKS × 物品 maxStack` 计算满载容量，普通物品仍为 1024；
  `UnitMachineGameTests.weigh_and_scan_expose_unit_item_handler` 补 128 末影珍珠 → 红石 8 断言。

### 修复 · 存取口能力 extractItem 未按声明的槽位上限截断

- `PortItemHandler.extractItem` 此前把请求量直接交给 `AccessPortBlockEntity.extract`，而端口对外
  `getSlotLimit` 跟随 `ports.itemsPerTick`（限速 1 时声明为 1），请求 1000 仍会一次拉出多托拼成的
  超堆 ItemStack，违反 `IItemHandler` 槽位上限契约；现单次取出量按 `min(请求量, getSlotLimit)`
  截断（`amount <= 0` 或上限 0 返回空）。`AccessPortGameTests.port_binds_storage_host` 补
  「槽位上限 1 时模拟请求 1000 只返回 1」断言。

### 修复 · 料箱穿梭库能力 extractItem 跨料箱拼出超堆 ItemStack

- `MiniLoadItemHandler.extractItem` 此前把请求量直接传给 `MiniLoad.extract`，后者会跨多只料箱
  拼满（请求 1000 返回 1000 堆沙；多箱末影珍珠会拼出 64 堆 > 单堆上限 16），违反
  `IItemHandler` 槽位上限 / 物品堆叠上限契约；现新增 `MiniLoad.firstStoredItem()`，能力路径
  单次按 `min(请求量, 64, 物品 maxStack)` 截断。新增 GameTest
  `MiniLoadGameTests.miniload_item_handler_extract_respects_stack_limits`（100 沙单次取 64 余 36；
  64 末影珍珠单次取 16 余 48）；绿基线 217 单测 + 108 GameTest。

### 修复 · 散料能力 extractItem 单次返回超过槽位上限（超堆 ItemStack）

- `SiloItemHandler` / `BulkSiloItemHandler` / `YardItemHandler` 的 `extractItem` 此前把调用方
  请求量直接传给宿主，管道一次请求 1000 会拿到 count=1000 的超堆 ItemStack，违反
  `IItemHandler` 槽位上限（`getSlotLimit = 64`）契约；现单次取出量按
  `min(amount, 槽位上限, 物品 maxStack)` 截断（`amount <= 0` 返回空），整仓散料分批取。
  新增 GameTest `SiloGameTests.silo_item_handler_extract_caps_to_slot_limit`，
  `BulkSiloGameTests` / `YardGameTests` 断言同步更新；绿基线 217 单测 + 107 GameTest。

### 测试 · 工业箱 GUI 超堆物品放置守恒

- 新增 GameTest `CrateGameTests.crate_gui_clamps_to_item_max_stack`：手持 64 末影珍珠点击空槽
  只放 16、光标留 48；Shift 搬入 64 只放 16、玩家槽留 48，确认 GUI 路径按物品单堆上限截断
  且不丢货。绿基线 217 单测 + 106 GameTest + `balance_check.py`。

### 修复 · balance_check 与货架每托容量新公式不一致；LOC_FIND 延迟快照

- 之前把 `RackStorage` 每托容量改为按物品 maxStack 计算后，`tools/balance_check.py` 仍按旧正则
  查找 `capacityPerPallet = 16 * 64`，导致平衡核对失败；现 `RackStorage.palletCapacity` 复用
  `PalletPacking.PALLET_STACKS`，平衡检查改为断言该公式（`PALLET_STACKS` 本身仍与
  `balance.json` 的 `pallet.stacks` 核对）。`balance_check.py` 恢复通过。
- `LocFindCommand.findInHost` 改为首次真正扫到库位时才取 `host.snapshot()`，`FROM` 越界或
  预算立即耗尽的 PENDING 不再整库拷贝快照。

### 修复 · 工业箱 GUI 锁定格判定误用玩家当前菜单的携带物

- `CrateMenu.clicked` 用 `player.containerMenu.getCarried().isEmpty()` 判断是否空手，
  当该菜单不是玩家当前打开的菜单（或测试/特殊交互注入菜单）时会误判为空手，手持物品点击
  有物品的槽会被当成切换锁定而不放入物品；现改为检查本菜单自己的 `getCarried()`。
  `CrateGameTests.crate_gui_manual_move_fires_storage_events` 扩展断言：手持 16 铁点击
  已放 16 铁的槽应叠加到 32、不切换锁定，并推 STORE 16。

### 修复 · 满托物品未真正不可堆叠

- `PalletItem.withPallet` 此前只写 `pallet_id` 组件，未限制堆叠上限，同 UUID 满托仍可堆到 64
  （各能力/GUI 路径只能靠零散 clamp 兜底）；现同时写入 `DataComponents.MAX_STACK_SIZE = 1`，
  满托在背包 / GUI / 漏斗 / 机器等所有路径天然不可堆叠，空托仍保持 64 堆叠。新增 GameTest
  `PalletGameTests.full_pallet_item_is_unstackable`；绿基线 217 单测 + 105 GameTest。

### 修复 · 堆场出料模拟会改动受潮结块状态

- `YardStakeBlockEntity.extract` 的 `simulate` 分支此前先调用 `store.updateMoisture(...)`，
  模拟取料（LOC 模拟 / 端口计数 / 能力模拟）会真实改动堆场的受潮结块状态，违反
  「simulate 不改状态」；现新增只读预测 `ArchState.predictMoisture(material, humidity)`，
  模拟仅按当前湿度预测是否堵塞、不落状态，真实出料才更新湿度并置脏。新增单测
  `YardStoreTest.predictMoistureDoesNotMutateState`。

### 修复 · 存取口 count 对通用整库宿主只计单个库位

- `AccessPortBlockEntity.count` 此前对所有句柄都用 `extract(filter, Integer.MAX_VALUE, true)`
  模拟取回凑总量；Asrs / 驶入式货架的 `extract` 模拟每次只返回一个库位/巷道，跨库位库存会
  漏计（如驶入式货架 31 条巷道各 1 沙只报 1）。现邻接 `StorageHost` 时直接走宿主自己的
  `count(filter)`（Asrs/LaneRack 等整库统计），注入句柄 / 非 `StorageHost` 宿主保持原路径；
  `AccessPortGameTests.port_rejected_insert_does_not_burn_tokens` 补 31 沙计数断言。

### 修复 · 货架托盘容量未按物品单堆上限计算

- `RackStorage.insert` / `topUp` 此前每托固定按 `16 堆 × 64 = 1024` 计，非 64 堆叠物品
  （如末影珍珠，单堆 16）一托会被塞入超过 16 堆的量，与「一托 16 堆」规格不符；现按
  `16 × max(1, 物品 maxStack)` 计算（普通物品仍 1024，末影珍珠 256），`topUp` 同样受该上限约束。
  新增单测 `RackStorageTest.palletCapacityFollowsItemMaxStack`。

### 修复 · LOC 写指令 SIMULATE 重复计入同一份容量/库存

- `LocPutCommand` / `LocTakeCommand` 的 `SIMULATE` 分支此前沿用真实路径的循环，模拟不改状态
  导致同一份容量/库存被反复计入（如仅剩 32 空位时模拟写 100 沙会报 `ok=1/inserted=100`，
  仅有 10 个时模拟取 20 会报 `taken=20`）。现模拟改为一次试算：`loc_put` 按整量调用一次
  `insert(..., true)`；`loc_take` 对 `StorageHost` 走 `countItem(item)`、对原版容器走一次
  `extract(..., qty, true)`，按真实可用量输出 `taken/leftover/ok`，不改库存也不推事件。
- `ContainerInventoryHandle.insert` 空槽填充此前用容器上限（64）而非
  `min(容器上限, 物品 maxStack)`，写入末影珍珠等非 64 堆叠物品会形成超上限堆（在工业箱等会
  被 `setItem` 截断丢货）；现按物品堆叠上限填充。
- `RackStorage.insert` 模拟分支复用 `firstFree()` 却不占位，空库位有限时一次大额模拟会把
  同一空位重复算容量；现模拟预先收集空位并逐个消耗。
- 测试：`ContainerInventoryHandleTest.insertRespectsItemMaxStackInEmptySlots`、
  `RackStorageTest.simulateInsertRespectsFreeSlotCountForLargeRequests`、
  `LocWriteCommandGameTests` 补模拟超量取 / 容器模拟容量不足断言；绿基线 215 单测 + 104 GameTest。

### 修复 · 存取口通用宿主整托入库绕过整托节流

- `AccessPortBlockEntity.insertPalletGeneric` 此前把整份堆直接交给宿主、整托令牌只扣 1，
  一次传入 N 个同 UUID 整托会全部入库（绕过 `ports.palletsPerTick` 整托节流）；现改为按
  「每次 1 托」入库：先模拟确认宿主可收 1 托再扣 1 个整托令牌并真实入库，返回扣掉 1 托后的
  余量（模拟同口径），宿主放不下 / 令牌不足 / 最终拒收均整份退回且不谎报已收。
  `AccessPortGameTests.port_rejected_insert_does_not_burn_tokens` 补通用宿主（驶入式货架）
  一次传入 2 托只收 1 托、余 1 托退回的断言。

### 修复 · 码垛/拆垛机能力路径托盘槽未限 1 导致吞货

- `MiStorageNeoForge` 对 `PALLET_MACHINE` 直接注册 `InvWrapper(be)`，而托盘物品默认 64 堆叠：
  外部物流一次塞入多个同 UUID 整托时，`PalletMachineBlockEntity.setItem` 会静默截断到 1，
  但能力层按全部插入返回余量，多出的整托凭空消失。新增 `PalletMachineItemHandler`
  （托盘槽 `getSlotLimit=1`，按实际可容纳量返回余量；散件槽保持原 `canPlaceItem` 语义），
  能力注册改用该适配器；新增 GameTest
  `PalletMachineGameTests.pallet_machine_capability_clamps_pallet_slot`（2 个同 UUID 整托 →
  槽内 1 + 退回 1 守恒）。

### 修复 · 工业箱 GUI 人工操作不推存储事件

- `CrateMenu.clicked` / `quickMoveStack` 此前直接操作容器槽位，不经过 `CrateItemHandler`
  或 `EventFiringHandle`，人工放入/取出工业箱不会推 `StorageEvent`；现由
  `AbstractStorageMenu` 在操作前后比对容器内容（按物品+组件聚合净变化），增加推 STORE、
  减少推 RETRIEVE（仓库坐标=工业箱，数量由 `StorageEvents` 按单堆上限拆条），客户端预测
  调用不推；空手点击只切换锁定格不改内容，因此不推事件。新增 GameTest
  `CrateGameTests.crate_gui_manual_move_fires_storage_events`（点击放入 16、仅锁不推、
  Shift 取出 16、Shift 放入 8）。

### 修复 · 工业箱 setItem 未按物品单堆上限截断

- `CrateBlockEntity.setItem` 原固定按容器 64 上限截断，读档/外部写入非 64 堆叠物品（如末影
  珍珠）可能形成非法 `ItemStack`；现改为 `min(容器上限, 物品 maxStack)`。新增 GameTest
  `CrateGameTests.crate_clamps_to_item_max_stack`。

### 测试 · 工业箱 LOC 写指令事件闭环断言

- `StorageHostGameTests.crate_label_directory_and_loc_commands` 补断言：工业箱 `loc_put 100 铁`
  推 STORE 合计 100、`loc_take 40 铁` 推 RETRIEVE 合计 40，仓库坐标均为工业箱（容器路径
  `ContainerInventoryHandle + EventFiringHandle` 的事件闭环）。

### 修复 · 立体库队列任务实际入库不推存储事件

- `AsrsBlockEntity.serverTick` 推进队首入库任务时直接调用逻辑 `tickTasks()`，此前只置脏不推
  `StorageEvent`；现在 `Asrs` 记录队列入库任务实际接受量，宿主 tick 后推 STORE
  （仓库坐标=控制器，载荷按物品堆叠上限拆分由 `StorageEvents` 保证）。队列出库任务仅移动到
  `output()` 暂存，不算离库；待外部从暂存 `extract` 时才由 `AsrsBlockEntity.extract` 推 RETRIEVE，
  避免同批货双推事件。
- 测试：`AsrsGameTests.asrs_fifo_queue_processes_tasks_and_keeps_output` 补队列入库 STORE 5、
  从出库暂存取货 RETRIEVE 2 断言。

### 修复 · 立体库任务队列/出库暂存未按物品堆叠上限

- `Asrs.queueStore` 超单堆上限按堆上限拆成多个任务（队列容量不够则整份拒绝，不丢货）；
  `queueExtract` 请求量与 `tickTasks` 出库暂存容量改为按物品单堆上限截断，避免非 64
  堆叠物品（如末影珍珠）在任务/暂存中形成非法 `ItemStack` 被存档；`AsrsQueueTest` 补断言。

### 修复 · 散料能力/掉落按物品实际堆叠上限拆分

- 料仓 / 大型筒仓 / 堆场的 `ItemHandler.getStackInSlot` 与料仓/大型筒仓拆除掉落此前
  固定按 64 拆分，若注册了非 64 堆叠的自定义散料会产生超上限 `ItemStack`；现统一按
  `max(1, item maxStack)` 拆分（堆场拆除原本已按 maxStack）。

### 修复 · 立体库读档未拆超堆栈

- `Asrs.restore` 此前把存档堆原样放入单个库位，旧存档/外部调用传入超单堆上限堆
  （如 100 铁）会形成非法 `ItemStack`；现按物品最大堆叠数拆到后续空库位（无空位才截断），
  合法快照仍保持库位对齐；`AsrsTest` 新增 `restoreSplitsStacksAboveMaxStackSizeAcrossSlots`。

### 修复 · 小型立库读档超堆栈丢弃余量

- `MiniLoad.restore` 此前对超物品堆叠上限的存档堆只截断到单箱容量，多出的物品被丢弃；
  现按有效箱容量拆到后续空料箱（无空箱才截断），合法快照仍保持库位对齐；
  `MiniLoadTest` 补 2 箱拆分断言。

### 优化 · 小型立库汇总查询免快照拷贝

- `MiniLoad` 新增 `countItem(Item)` / `kinds()` 直接扫描料箱，`MiniLoadBlockEntity` 覆写
  `StorageHost.countItem/kinds`，避免控制点 `COUNT:<item>` / `KINDS` 读键构造 600 料箱快照副本；
  `MiniLoadTest` 补断言。

### 修复 · 驶入式/重力货架读档未拆超堆栈

- `LaneRack.restoreLane` 此前直接 `addLast(stack.copy())`，旧存档或外部调用传入
  超单堆上限的堆（如 100 铁）会生成非法 `ItemStack`；现按物品最大堆叠数拆成多个库位
  顺序入巷（深度不足仍截断）；`LaneRackTest` 补断言。

### 修复 · 存取口货架快路径未置脏宿主控制器

- `AccessPortBlockEntity` 绑定货架控制器时走 `RackInventoryHandle` 直接改 `RackStorage`
  （整托上架 / 填托 / 出库），此前只补推事件，未调用控制器 `setChanged()`，存在区块已保存后
  再经端口改动丢失持久化的风险。现货架快路径真实变更后调用 `markBoundChanged()` 置脏
  邻接宿主方块实体；通用整库宿主仍由自身 `insert/extract` 置脏。

### 修复 · 货架 GUI 整托存取不推存储事件

- `RackMenu.tryInsert/tryExtract` 此前直接调用 `storage.insertPallet/extractPallet`，
  绕过控制器置脏与事件推送；现改走 `host.insertPallet/extractPallet`，玩家 GUI 上下架
  整托同样推 STORE/RETRIEVE（仓库坐标=控制器、载荷=带 UUID 托盘物品）。
- 测试：`RackMenuGameTests` 两个用例补事件断言。

### 修复 · 叉车人工上下架货架不推存储事件

- `ForkliftEntity.pickFrom/placeInto` 对货架控制器直接操作 `RackStorage`，绕过了
  `RackControllerBlockEntity` 的置脏与事件推送；现新增带事件的
  `RackControllerBlockEntity.extractPallet/insertPallet`，叉车改走这两个入口，真实取/放整托
  分别推 RETRIEVE/STORE（仓库坐标=控制器、载荷=带 UUID 的托盘物品）。
- 测试：`ForkliftGameTests.forklift_rack_roundtrip` 补事件断言。

### 修复 · 小型立库料箱容量未按物品堆叠上限截断

- `MiniLoad` 入库/读档此前只按配置 `binCapacity` 截断；当 `binCapacity` 大于物品最大堆叠数
  （如 64 > 末影珍珠 16）时会存出超过物品堆叠上限的 `ItemStack`。现有效容量取
  `min(binCapacity, stack.getMaxStackSize())`，入库按该容量拆箱、读档同步截断。
- 测试：`MiniLoadTest` 新增 `binCapacityIsClampedByItemMaxStack`；绿基线 211 单测 + 101 GameTest。

### 优化 · 立体库汇总查询免快照拷贝

- `Asrs` 新增 `countItem(Item)` / `kinds()` 直接扫描库位，`AsrsBlockEntity` 覆写
  `StorageHost.countItem/kinds`，`totalCount()` 委托 `asrs.totalCount()`；避免控制点
  `COUNT:<item>` / `KINDS` 读键为 1000–2000 库位构造整库快照副本；`AsrsTest` 补断言。

### 修复 · 存取口能力槽位上限跟随注入吞吐

- `PortItemHandler.getSlotLimit` 此前固定返回配置默认 `ports.itemsPerTick`，`setRateLimit`
  注入自定义/测试吞吐后能力层仍显示旧值；现改为读取 `port.itemsRateLimit()`（无上限返回
  `Integer.MAX_VALUE`），与端口实际限速一致；`AccessPortGameTests` 补能力槽位上限断言。

### 修复 · 货架部分取货后汇总表库位列表丢失原托

- `RackStorage.extract` 部分取货时只调用 `SummaryTable.remove(item, take, loc)`，
  而 `remove` 会无条件把 `loc` 从物品库位列表移除；导致部分取货后 `summary.locations(item)`
  丢失仍有余量的托盘库位（违反 5.4 #4 汇总表增量维护口径）。现改为按原托整量移除后
  以剩余量重新 `add`，数量与库位列表同时保持正确。
- 测试：`RackStorageTest.itemLevelInsertAndExtractKeepThreeTablesConsistent` 补
  `locations` 部分取货保留 / 取空清空断言；绿基线 210 单测 + 101 GameTest + `balance_check`。

### 修复 · 工业箱能力路径（漏斗/管道）补推存储事件

- `CrateItemHandler` 此前经 `Capabilities.ItemHandler.BLOCK` 的插入/取出不推 `StorageEvent`，
  与整库宿主/`LOC_*` 路径口径不一致；现真实入库推 STORE（数量=实际接受量）、真实出库推
  RETRIEVE（仓库坐标=工业箱坐标），模拟与限速拒绝不推事件、不耗令牌。
- 测试：`CrateGameTests.crate_hopper_compat` 补断言：上漏斗推入 8 铁 → STORE 8；
  下漏斗拉走 8 铁 → RETRIEVE 8（均按工业箱坐标归集）。

### 新增 · ControlPoint 库存读键统一 + 工业箱接入 ControlPoint

- 新增 `port.StorageControl`：统一 `SLOTS / OCCUPIED / FREE / TOTAL / KINDS / COUNT:<item>`
  读键（大小写不敏感），同时提供 `read(StorageHost)` 与 `readContainer(Container)` 两种口径。
- 统一整库宿主（Asrs / MiniLoad / LaneRack / 货架控制器 / 料仓 / 大型筒仓 / 堆场标桩）的
  `readControl` 未知键回退到 `StorageControl.read`，补齐 `TOTAL / KINDS / COUNT:<item>`；
  `CrateBlockEntity` 由 `DataLabeled` 升级实现 `ControlPoint`（`readControl` 走
  `StorageControl.readContainer`），基础控制器/PLC 规则可按标签读取工业箱库存。
- `PalletMachineBlockEntity`（码垛机/拆垛机）同样升级实现 `ControlPoint`：新增 `MODE`
  （0 码垛 / 1 拆垛）、`LOOSE`（散件总数）、`PALLET`（托盘槽占用），其余键走通用容器读键；
  `PalletMachineGameTests` 码垛用例补控制点断言。
- `RackControllerBlockEntity` 覆写 `countItem` / `kinds` 走增量 `SummaryTable`（O(1) / O(种类数)），
  避免控制点 `COUNT:<item>` 读键退化为扫描全库快照；`AccessPortGameTests` 货架用例补
  `TOTAL/KINDS/COUNT` 断言。
- 传感器/端口接入 `ControlPoint`：`SorterBlockEntity`（LOADED/OCCUPIED/PROGRESS）、
  `RollerBlockEntity`（LOADED/OCCUPIED/PROGRESS/SPEED）、`WeighScaleBlockEntity`
  （COUNT/WEIGHT/REDSTONE/LOADED/OCCUPIED）、`ScanGateBlockEntity`
  （LOADED/OCCUPIED/PULSE/REDSTONE/MATCHED）、`AccessPortBlockEntity`
  （BOUND/ITEMS_RATE/PALLETS_RATE）；`DataNetworkGameTests` 补各读键断言。
- 测试：`StorageHostTest` 新增 `containerControlKeysReadUniformly` 覆盖容器口径读键（单测 210）；
  `StorageHostGameTests` 料仓用例补 `TOTAL/KINDS/COUNT:<item>` 控制点断言（非仓内物料为 0）；
  清理 `RackControllerBlockEntity` 失效导入；绿基线 210 单测 + 101 GameTest + `balance_check`。
- 测试：`StorageHostTest` 新增 `controlKeysReadInventoryUniformly`（单测 209）；
  `StorageHostGameTests` Asrs 与工业箱用例补 `TOTAL/KINDS/COUNT/SLOTS/OCCUPIED/FREE`
  控制点断言；`BasicControllerRuleGameTests` 新增 `basic_controller_rule_reads_crate_and_drives_valve`
  （Core 基础控制器规则 `IF crateg2b.TOTAL > 0 THEN VALVE valveg2b 100 ELSE ...` 读取工业箱库存
  驱动阀门，清空后关阀）；绿基线 209 单测 + 101 GameTest + `balance_check`。

### 修复 · 存储事件载荷按单堆上限拆分（散料/大额存取不再发超堆 ItemStack）

- 新增 `port.StorageEvents`：统一按物品 `getMaxStackSize()` 把事件数量拆成合法堆再逐条
  `MiApi.storage().fire(...)`，合计数量守恒；此前散料仓/大型筒仓/堆场一次收发 20000 件会发出
  `ItemStack` 数量 20000 的事件，监听方序列化会越界。
- 各宿主事件推送统一改走 `StorageEvents`：`AsrsBlockEntity` / `LaneRackBlockEntity` /
  `MiniLoadBlockEntity` / `RackControllerBlockEntity` / `AccessPortBlockEntity` /
  `SiloBlockEntity` / `BulkSiloBlockEntity` / `YardStakeBlockEntity` / `EventFiringHandle`。
- 测试：`StorageHostGameTests` 新增 `silo_large_event_stack_is_split_to_max_stack`
  （料仓一次入库 200 沙 → STORE 拆 4 条 64/64/64/8 合计 200；一次取 150 → RETRIEVE 合计 150，
  每条事件均 ≤64）；绿基线 208 单测 + 100 GameTest + `balance_check`。

### 修复 · 存取口被拒入库不再空耗令牌

- `AccessPortBlockEntity`：货架散件 `insertLoose`、货架整托 `insertPalletUnit`、通用宿主
  `insertLooseGeneric` / `insertPalletGeneric` 此前在入库前先扣令牌，宿主拒收（无同种托盘可填、
  登记簿无此 pallet_id、货架/宿主已满）时令牌被白白耗尽，同 tick 后续可入库请求被误限速。
  现先模拟（或检查空位/登记簿）确认可接受量，只按实际可接收量扣令牌，模拟不耗令牌；
  `insertLoose` 模拟直接返回模拟余量。
- 测试：`AccessPortGameTests` 新增 `port_rejected_insert_does_not_burn_tokens`
  （货架无同种托盘散件拒收 25 次、未知 pallet_id 整托拒收 25 次、驶入式货架满库散件拒收 25 次后，
  正常入库仍成功）；绿基线 208 单测 + 99 GameTest + `balance_check`。

### 修复 · Asrs / LaneRack 部分入库不推事件与超堆（>64）拆槽入库

- `AsrsBlockEntity.insert` / `LaneRackBlockEntity.insert` 此前只按整堆是否入完推事件，
  部分入库（余量非空）时已接受部分不推 `StorageEvent`；现按实际接受量
  `accepted = stack.getCount() - leftover.getCount()` 推送 STORE 事件并 `setChanged`。
- `Asrs.insert` / `LaneRack.insert` 对超过 `ItemStack.getMaxStackSize()` 的堆按堆上限拆成多库位
  （Asrs 每放一库位累加步数与磨损，模拟按 `freeSlots * maxStack` 计算接受量且不改状态；
  LaneRack 同理按空位拆多槽），避免存储 count>64 的非法 `ItemStack` 导致存档报错
  `Value must be within range [1;99]`；返回余量语义不变。
- `Asrs` / `LaneRack` 纯逻辑补充 `totalCount()`（全库总量，口径同 `StorageHost.totalCount`）。
- 测试：`AsrsTest` / `LaneRackTest` 新增 `insertSplitsStacksAboveMaxStackSizeAcrossSlots`；
  `StorageHostGameTests` 新增 `asrs_partial_insert_fires_store_event`（999/1000 槽满库时插入 100 铁，
  只接受 64 余 36 且 STORE 事件量恰为 64）；绿基线 208 单测 + 98 GameTest + `balance_check`。

### 修复 · loc_count 通用视图分支的 slots 口径统一为占用库位

- `LocCountCommand` 通用视图分支：输出 `slots` 改为实际占用库位数（与货架 / `StorageHost`
  分支口径一致），计费仍按 `PlcApi.inventoryCost(view.slots())`；`StorageHostGameTests`
  工业箱用例补断言 `slots=2`。

### 修复 · loc_summary 对原版容器给出真实容量与空闲数

- `LocSummaryCommand` 通用视图分支：目标方块实体实现原版 `Container` 时，以
  `container.getContainerSize()` 作为 `slots`（计费同口径），`free = max(0, 容量 - 占用)`；
  此前通用分支 `free` 恒为 0。`StorageHostGameTests` 工业箱用例补断言 `slots=54`、`free=52`。

### 测试 · 工业箱原版漏斗对接 + 掉落探针防串区

- `CrateGameTests` 新增 `crate_hopper_compat`：上漏斗推入 8 铁、下漏斗从工业箱拉走 8 铁，
  验证 WP3「外部物流（漏斗 / 机械臂）可对接」。
- 新增 `DropProbe` 近邻探针（只统计方块自身格水平 1 格内的掉落物），替换 Asrs / MiniLoad /
  LaneRack / Silo / BulkSilo / PalletMachine / Crate / CreativeBreak 的宽范围 AABB 扫描；
  `UnitMachineGameTests` 只认本用例四个托盘 id 并只清理自己的掉落，消除并行用例掉落物串区；
  绿基线 206 单测 + 97 GameTest。

### 测试 · 工业箱满载存读档一致（WP3 验收补齐）

- `CrateGameTests` 新增 `crate_full_load_roundtrip`：54 槽全部装满 64 铁并逐槽上锁后存读档，
  核对容量、每槽数量/物品、逐槽锁定、总量 3456 与标签一致；绿基线 206 单测 + 96 GameTest。

### 修复 · 存取口驱动货架时补推存储事件

- `AccessPortBlockEntity` 绑定邻接宿主时记录宿主坐标 `boundPos`；货架快路径（整托 `insertPallet`、
  散件 `topUp`、`RackInventoryHandle.extract`）此前绕过 `RackControllerBlockEntity` 的
  `insert/extract`，不会推 `StorageEvent`；现补推 STORE / RETRIEVE（仓库坐标 = 宿主坐标，
  模拟调用不推、不耗令牌）；通用 `StorageHost` 句柄仍由宿主自身推事件，不重复。
- 测试：`AccessPortGameTests` 新增 `port_rack_operations_fire_storage_events`（整托上架 STORE×1、
  散件填托 STORE=8、端口出库 RETRIEVE=8，仓库坐标均为货架控制器）；绿基线 206 单测 + 95 GameTest。

### 新增 · 存取口可绑定任意统一整库宿主

- `AccessPortBlockEntity.refreshBinding`：货架控制器（`RackHost`）优先，其次任意 `StorageHost`
  （Asrs / MiniLoad / LaneRack / BulkSilo / Silo / YardStake），经 `StorageInventoryProvider` 取整库句柄；
  非货架宿主的整托 / 散件入库走新的通用分支（整托节流 `palletBucket`、散件令牌桶可部分接受），
  模拟调用不耗令牌；`extract/count` 走通用句柄。
- 测试：`AccessPortGameTests` 新增 `port_binds_storage_host`（邻接 MiniLoad 自动绑定、整托保留
  `pallet_id` 往返、散件入库/计数/部分取出）；同时把 Asrs / MiniLoad / LaneRack / Silo / BulkSilo
  拆除掉落的扫描半径从 6 格收到 3 格，避免并行用例掉落物串区；绿基线 206 单测 + 94 GameTest。

### 新增 · 工业箱 ItemHandler 按 WP3 接入端口限速

- `CrateBlockEntity` 实现 `PortRateLimit.Limited`（`ports.itemsPerTick`，与存取口同一口径）；
- 新增 `CrateItemHandler` 包一层 `InvWrapper`：模拟调用不消耗令牌，真实插入/取出按实际可接收/可取出的
  数量扣令牌，超限部分原样返回；`MiStorageNeoForge` 的 CRATE 能力注册改用它；
- 测试：`CrateGameTests` 新增 `crate_item_handler_is_rate_limited`（耗尽令牌同 tick 拒收/拒取、
  下一 tick 恢复、模拟不耗令牌），绿基线 206 单测 + 93 GameTest。

### 修复 · 创造模式破坏不掉内容（工业箱 / 码垛机 / 货架控制器）

- 三者的 `playerWillDestroy` 此前在创造模式跳过了 `dropContents` 但没有打已处理标记，
  随后的 `onRemove` 兜底仍会把内容掉出来（与代码注释及托盘行为不一致）。
- 新增 `markContentsDropped()`，`playerWillDestroy` 创造模式调用标记、生存模式照常掉落；
  `onRemove` 的非玩家路径（爆炸 / `/setblock`）保持兜底。
- 测试：新增 `CreativeBreakGameTests` 1 条 GameTest（创造破坏三设施无内容掉落 + 生存对照正常掉落，
  扫描范围 2.5 格避免并行用例掉落物串区），绿基线 206 单测 + 92 GameTest。

### 新增 · 剩余机器补数据网络读数与标签

- `DataPointProvider`：工业箱（`slots/occupied/free/total/kinds`）、码垛/拆垛机（`mode/loose/pallet`）、
  分拣器（`loaded/progress`）、辊筒（`loaded/progress/speed`）、存取口（`bound`）。
- `DataLabeled`（标签持久化 `label`）：码垛/拆垛机、分拣器、辊筒、存取口、称重台、扫描门；
  标签物品 `LabelItem` 现在也能贴到这些机器上。
- 测试：新增 `DataNetworkGameTests` 1 条 GameTest 覆盖 7 台机器的标签读写与数据点读数，
  绿基线 206 单测 + 91 GameTest。

### 重构 · 货架控制器并入统一整库宿主

- `RackHost` 改为继承 `StorageHost`：货架控制器与 Asrs / MiniLoad / LaneRack / BulkSilo / Silo /
  YardStake 同属统一整库宿主族，仍保留 `storage()` 供索引/汇总 O(1) 快路径。
- `RackControllerBlockEntity` 实现 `StorageHost`：`slots/occupied/totalCount/snapshot/count/insert/extract`
  （真实存取置脏并推 `StorageEvent`），`StorageInventoryProvider` 的 `RackHost` 专用分支与私有快照视图
  一并删除，统一走 `StorageHost.view()` / `EndpointHandle`；`LocSupport.handleAt/viewAt/isStorageAt`
  同步收敛为单一 `StorageHost` 判定（`LocSummary/LocCount/LocFind` 仍先走 RackHost O(1) 快路径）。
- 测试：`StorageHostGameTests` 新增 `storage_host_rack_controller_unified`（标签登记、insert/extract 事件、
  整库 view/handle、按标签 loc_put/loc_summary/loc_find、拆除注销），绿基线 206 单测 + 90 GameTest。

### 测试 · 统一整库宿主的预留/提交/释放闭环

- `StorageHostGameTests` 新增 `storage_host_reserve_commit_flow`：以 MiniLoad 为宿主验证
  `loc_reserve` → `available` 扣减 → `loc_commit` 实际扣库存（COMMITTED，total=20）→
  超额预留 `ok=0` → 再次预留 + `loc_release` 恢复可用量；确认 Core 预留体系经
  `StorageInventoryProvider` 的 view/handle 对 `StorageHost` 完整生效。绿基线 206 单测 + 89 GameTest。

### 新增 · 工业箱接入库位数据库与标签解析

- `CrateBlockEntity` 在 `setLevel / loadAdditional / setLabel` 自动登记 `WarehouseDirectory`
  （标签 → 坐标 + 箱槽数），`IndustrialCrateBlock.onRemove` 注销坐标；带标签的工业箱可按 `LABEL` 解析。
- `LocSupport.target` 标签解析新增容器兜底（`Container` 也算可访问存储），
  `LOC_*` 指令族（`loc_summary/loc_count/loc_find/loc_put/loc_take` 及预留族）对按标签指向的工业箱同样生效。
- 测试：`StorageHostGameTests` 新增 `crate_label_directory_and_loc_commands`（目录登记/容量、
  按标签 put/summary/count/find/take 守恒、拆除注销），绿基线 206 单测 + 88 GameTest。

### 修复 · 单托盘单元设施拆除守恒与能力暴露

- `SorterBlockEntity` / `RollerBlockEntity` / `WeighScaleBlockEntity` / `ScanGateBlockEntity` 新增
  `dropContents(level, pos)`：拆除时把停留在槽/台上的整托经 `QueuedDrops.drop` 分 tick 掉落
  （此前直接丢失，违反拆除守恒）；对应 4 个方块 `onRemove` 调用。
- `QueuedDrops.drop(Level, BlockPos, ItemStack)`：服务端入队分 tick，非服务端回退 `Block.popResource`。
- 称重台与扫描门补注册 `Capabilities.ItemHandler.BLOCK`（新增共享 `PalletUnitItemHandler`：
  单槽、只收/只出带 `pallet_id` 的整托），Core 物流/管道可对接。
- 清理 `ForkliftEntity.remove` 中遗留的诊断 `System.out.println`。
- 测试：新增 `UnitMachineGameTests` 2 条 GameTest（称重台/扫描门 ItemHandler 能力与整托守恒；
  分拣器/辊筒/称重台/扫描门拆除掉落整托守恒），绿基线 206 单测 + 87 GameTest。

### 新增 · 堆场标桩接入 `StorageHost` + 工业箱/码垛机拆除掉落分 tick

- `YardStakeBlockEntity` 实现 `StorageHost`（散料堆场按 1 个库位计，`countItem`/`snapshot` 取主桩存量），
  `insert` / `extract` 真实存取时补推 `StorageEvent(STORE/RETRIEVE)`（仓库位置取规范主桩坐标）；
  在 `setLevel / loadAdditional / setLabel` 登记 `WarehouseDirectory`，`YardStakeBlock.onRemove` 注销坐标。
  至此 `LOC_*` 指令族与 `StorageInventoryProvider` 对堆场标桩同样可用（含标签解析与 `loc_put/loc_take`）。
- 工业箱 `CrateBlockEntity.dropContents` 与码垛机 `PalletMachineBlockEntity.dropContents` 的服务端掉落
  改经 `QueuedDrops.enqueue` 分 tick 生成（非服务端回退 `Block.popResource`），完成性能红线 7 的拆除掉落统一。
- 测试：`StorageHostGameTests` 新增 `storage_host_yard_provider_and_loc_commands`（堆场整库 view/handle、
  标签解析、`loc_summary/loc_count/loc_find/loc_put/loc_take`、STORE/RETRIEVE 事件合计、拆除目录注销；
  相对高度 31 与 YardGameTests 错开避免跨用例同高误配对）；`PalletMachineGameTests` 破坏掉落核对改等 5 tick；
  `CrateGameTests` 既有 2 tick 等待已覆盖队列掉落（2 堆 ≤ 每 tick 上限 8）。

### 新增 · 统一整库宿主 `StorageHost`（Asrs / MiniLoad / LaneRack / BulkSilo / Silo 接入）

- 新增 `port.StorageHost extends ItemEndpoint`：统一整库只读口径 `slots / occupied / free / totalCount /
  snapshot / kinds / countItem / view`（`view()` 只列非空库位、`get` 返回副本；`snapshot()` 与库位索引
  一一对应，空位为 `ItemStack.EMPTY`，长度 == `slots()`）。
- `AsrsBlockEntity` / `MiniLoadBlockEntity` / `LaneRackBlockEntity` / `BulkSiloBlockEntity` / `SiloBlockEntity`
  实现 `StorageHost`；LaneRack 的 `snapshot()` 按「巷道 × 深度」展开（第 lane 条巷道第 i 个托盘落在
  `lane * depth + i`）；散料仓（Silo / BulkSilo）按 1 个库位计，`countItem` 直接返回存量。
- `StorageInventoryProvider`：`view/handle` 在 `RackHost` 之后新增 `StorageHost` 分支；
  `handle` 用 `EndpointHandle` 直接委托宿主 `insert/extract`（宿主内部已 `setChanged` 并推
  `StorageEvent`，不再包 `EventFiringHandle`，避免双事件）。
- `LocSupport`：新增 `storageHostAt`；标签解析接受 `RackHost` 或 `StorageHost`；
  `viewAt/handleAt` 优先走整库提供者，其余回退 Core 视图 / `Container` 适配。
- `LocSummaryCommand` / `LocCountCommand` / `LocFindCommand`：在货架快路径后新增 `StorageHost` 分支
  （汇总/计数按占用库位计费；`loc_find` 按 `snapshot()` 库位索引扫描，PENDING 游标续扫逻辑一致）；
  `LocPutCommand` / `LocTakeCommand` 经 `handleAt` 直接可用。
- `WarehouseDirectory` 登记：5 个方块实体在 `setLevel / loadAdditional / setLabel` 自动登记
  （`slots()` 为容量），对应方块 `onRemove` 注销坐标；标签同步持久化。
- 测试：`StorageHostTest` 3 条单测（默认口径 / 视图副本 / 空宿主与 free 不为负）；
  `StorageHostGameTests` 4 条 GameTest（Asrs / MiniLoad / LaneRack / Silo+BulkSilo 的整库 view/handle、
  标签解析、`loc_summary/loc_count/loc_find/loc_put/loc_take`、单次事件推送、拆除目录注销；
  注意 GameTest 世界跨运行持久化，用例开头清理同名残留登记，结尾按坐标断言注销）。

### 修复 · 料仓 / 堆场拆除掉落守恒（分 tick 队列）与编译警告清零
- 此前 `mi_storage:silo` 料仓被拆除时仓内散料直接消失（违反守恒不变量与性能红线 7）：
  - `SiloBlockEntity.dropContents(level, pos)`：将仓内散料按 64 个/堆拆分，经 `QueuedDrops.enqueue`
    进入每维度掉落队列（`drops.stacksPerTick` 分 tick 生成），并清空仓体避免重复掉落；
    非服务端回退 `Block.popResource`；
  - `SiloBlock.onRemove`：方块变化（非同类替换）时调用 `dropContents`；
  - `YardStakeBlockEntity.onBroken` 的堆场存量掉落同样改走 `QueuedDrops` 分 tick 生成；
  - 测试：`SiloGameTests` 新增 `silo_break_drops_stored_bulk_conserved`（100 沙拆除后掉落守恒）；
    `YardGameTests` 破坏掉落用例改为等 5 tick 后核对；既有料仓 / 堆场用例结束前清空存量，
    避免 GameTest 区域清理把库存灌入全局掉落队列干扰并发用例。
- 过时 API 清理（`-Xlint:deprecation` 0 警告）：
  - `MiStorageDataComponents` 改用 `DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, modId)`；
  - `S1ThreeGameTests` 的 `RegistryFriendlyByteBuf` 改用带 `ConnectionType.NEOFORGE` 的非过时构造；
  - `YardStakeBlockEntity` 的 `hasChunkAt(BlockPos)` 改用 `hasChunk(x >> 4, z >> 4)`；
  - 清理 `AsrsBlockEntity` / `MiniLoadBlockEntity` 重复的 `ServerLevel` import。

### 新增 · AS/RS 任务取消守恒（cancelQueue）
- `logic.Asrs.cancelQueue()`：清空 FIFO 队列与出库暂存，返回取消瞬间仍由它们持有的全部货物
  （出库暂存 + 各 STORE 任务未入库余量；EXTRACT 请求本身不持货），保证「库位 + 在途」守恒
  （PLAN 5.5 四条路径之「任务取消」）。
- `AsrsBlockEntity.cancelQueue()` 暴露给胶水层并 `setChanged()`；`dropContents` 复用 `cancelQueue()`
  收集暂存与队列货物后统一经 `QueuedDrops` 掉落。
- 测试：`AsrsQueueTest.cancelQueueReturnsAllHeldGoodsConserved` 单测；
  `AsrsGameTests.asrs_cancel_queue_returns_held_goods` 覆盖未处理 STORE 任务返还与出库暂存返还。

### 新增 · S2a 首批：库位数据库 + LOC_* 指令族 + ControlPoint 接入

### 新增 · S2a 首批：库位数据库 + LOC_* 指令族 + ControlPoint 接入
- 纯逻辑 `data.WarehouseDirectory`（每维度 SavedData `mi_storage_warehouses`）：
  把带标签的仓库登记为「标签 → 控制器坐标 + 容量」目录（标签清洗沿用 `LabelText`，
  同名取最近登记，支持存档/读档往返）；库存仍以控制器 `RackStorage`（库位索引 + 汇总表 + 登记簿）为准。
- 货架控制器 `RackControllerBlockEntity` 接入库位数据库：`setLevel / loadAdditional / setLabel`
  自动登记，方块破坏 `onRemove` 注销；同时实现 `ControlPoint`（`DataLabeled` 扩展），
  PLC 可按标签读控制点 `OCCUPIED / FREE / SLOTS / TOTAL / KINDS / COUNT:<物品id>`。
- `LOC_*` 指令族全部注册到 `MiApi.plc()`（带 `PlcCall` schema，可被 Core 0.8.1 PLC 世界内调用）：
  - `mi_storage:loc_query`（补 schema，保持原逐格预算 PENDING 语义）
  - `mi_storage:loc_summary`（汇总表口径：found/slots/occupied/free/total/kinds/label；非宿主退回通用库存视图）
  - `mi_storage:loc_count`（按 `ITEM` 统计总量与扣预留后可用量；宿主查汇总表 O(1)）
  - `mi_storage:loc_find`（按 `FROM` 起逐库位扫描定位首个匹配槽位，逐格计费、PENDING 游标断点续扫）
  - `mi_storage:loc_reserve / loc_commit / loc_release`（对接 `InventoryApi` 预留-提交-释放）
  - 目标解析统一：`X/Y/Z` 坐标 / `pos` 打包坐标 / `LABEL`（经库位数据库找已加载宿主）/ 缺省 `plcPos()`；
    参数名大小写不敏感，非法参数返回 `FAILED` + `error`。
- 散料设施接入 `ControlPoint` + 标签持久化：料仓（`ITEMS/STACKS/JAMMED/CAPACITY`）、
  堆场标桩（`ITEMS/STACKS/AREA/JAMMED/CAPACITY`），可被 PLC 按标签读取。
- 测试：`WarehouseDirectoryTest` 4 条 + `LocCommandsTest` 4 条单测（schema/参数/错误语义）；
  `LocCommandGameTests` 1 条 GameTest 在真实货架宿主上覆盖全指令族、预算 PENDING 续扫、
  预留/提交/释放、ControlPoint 与改标签目录同步；`YardGameTests` 三个用例改用不同高度
  避免 GameTest 并行间距 42 格 < 配对半径 64 格的跨用例误配对（并补堆场 ControlPoint 断言）。
- 说明：Core 0.8.1 已带 PLC 运行时（`PlcBlock` / `PlcRequests` / 注册 `PlcCommand` 分发与预算/状态），
  原先 S2b「Core PLC 执行器缺失」阻塞已解除，LOC_* 指令按 schema 可被 PLC 程序世界内调用。

### 变更 · 拆除掉落统一走分 tick 队列（Asrs / MiniLoad / 驶入式货架）
- `AsrsBlockEntity.dropContents`、`MiniLoadBlockEntity.dropContents`、`LaneRackBlockEntity.dropContents`：
  服务端掉落改经 `QueuedDrops.get(serverLevel).enqueue(pos, stack)` 按 `drops.stacksPerTick` 分 tick 生成
  （非服务端回退 `Block.popResource`），不再一次性喷出全部掉落物（性能红线 7）。
- 测试：
  - 新增 3 条拆除守恒 GameTest：`asrs_break_drops_inventory_conserved`（沙 5 + 砾石 3）、
    `miniload_break_drops_inventory_conserved`（沙 20 + 砾石 5）、`lane_rack_break_drops_inventory_conserved`（沙 2 + 砾石 1）；
  - 既有 Asrs / MiniLoad / LaneRack 用例结束前清空库存，避免 GameTest 区域清理时拆除控制器把库存灌入全局掉落队列
    干扰并发用例（尤其 `QueuedDropGameTests`）。

### 修复 · 大型筒仓控制器拆除掉落守恒（分 tick 队列）
- 此前 `mi_storage:bulk_silo` 控制器被拆除时仓内散料不会掉落（违反守恒不变量与性能红线 7）。
- `BulkSiloBlockEntity.dropContents(level, pos)`：将仓内散料按 64 个/堆拆分，经 `QueuedDrops.enqueue`
  进入每维度掉落队列（`drops.stacksPerTick` 分 tick 生成），并清空仓体/暂存避免重复掉落；
  非服务端回退 `Block.popResource`。
- `BulkSiloBlock.onRemove`：方块变化（非同类替换）时调用 `dropContents`。
- 测试：`BulkSiloGameTests` 新增 `bulk_silo_break_drops_stored_bulk_conserved`（150 沙 → 64+64+22 三堆，
  拆除后掉落合计 150 守恒）；首个用例结束前清空仓内存量，避免 GameTest 区域清理时拆除控制器把 17332 沙
  灌入全局掉落队列干扰并发用例（曾导致 `rack_dismantle_drops_are_queued_per_tick` 偶发/连续失败）。

### 测试 · G3 性能基线补齐：Asrs 20480 库位存档体积与加载耗时
- `PerfBaselineTest` 新增 Asrs 20480 库位（8×40×32×2 双深）基准并写入 `docs/perf-baseline.md`：
  - 与 `AsrsBlockEntity` 相同 NBT 结构（`slots` ListTag，空位空 CompoundTag），75% 占用（沙/砾石单托）；
  - 记录序列化 gzip 字节数、每库位平均字节、反序列化+恢复平均/最快耗时、单次 extract/insert 模拟耗时；
  - 本次实测：gzip 10180 字节（0.50 字节/库位），反序列化+恢复平均 92 ms（最快 31 ms），
    extract 模拟约 1.3 ms、insert 模拟约 0.65 ms（O(库位数) 扫描，仍在毫秒级以下）。

### 新增 · S3 规格补齐：球罐超压损毁（RUPTURED）与修复
- `logic.SphereTank`：
  - 来料压力 > 设计压力上限（1.6 bar）时：本次来料拒收（留在来源侧），罐内现有存量全部泄放并计入
    `vented`，罐体进入 `ruptured` 损毁态；模拟模式只拒收、不损毁；
  - 损毁态拒收一切来料、无料可出；`repair()` 修复后恢复可用（未损毁返回 false）；
  - 存读档保留 `ruptured` 与累计 `vented`；安全阀（>1.3 bar 且 ≤1.6 bar 泄放 10%、罐压封顶 1.3 bar）语义不变。
  - 说明：Core 当前 mi-api 未暴露压力损毁/爆炸接口，损毁语义在 Storage 侧实现（拒收 + 罐内泄放 + 损毁态需修复），
    后续 Core 提供规则接口可替换为联动实现。
- `SphereTankBlockEntity`：新增 `ruptured()/repair()`；ControlPoint 新增 `RUPTURED`，DataPoint 新增 `ruptured`；
  超压导致状态变化（泄放/损毁）也会 `setChanged()`。
- 手册 `gen_manual.py` 球罐行同步；`docs/MANUAL.md` 重新生成。
- 测试：`SphereTankTest` 更新为超压损毁/模拟不损毁/损毁拒收与无出料/修复/存读档保留损毁态；
  `SphereTankGameTests` 覆盖模拟超压不损毁、真实超压拒收+泄放 5000+RUPTURED=1、损毁拒收、修复后重新入库与安全阀。

### 新增 · S3 规格补齐：立体仓库 FIFO 任务队列（≤16）+ 出库暂存
- `logic.Asrs` 新增任务队列与出库暂存：
  - `MAX_QUEUE = 16`；`queueStore(stack)` / `queueExtract(template, maxCount)` 入队（FIFO，满队/空堆/非法返回 false）；
  - `tickTasks()` 每 tick 至多推进队首一个动作：
    - STORE：整堆入库完成出队并 `completedTasks++`；放不下则原地等待（不丢货、不阻塞）；
    - EXTRACT：产物进 `output()`（容量 64，异种物品占位时等待）；取到部分则保留余量请求，
      再取不到或无匹配 → 出队并 `failedTasks++`；
  - `takeOutput(maxCount, simulate)` 从暂存取货；`queueSize()/queueFull()/peekTask()/queueSnapshot()/
    clearQueueAndOutput()/restoreQueue()/restoreOutput()/setTaskCounters()`；物品守恒。
- `AsrsBlockEntity`：
  - 新增 `queueStore` / `queueExtract` 方法；`extract` 优先从出库暂存取货再取库位；
  - `AsrsBlock` 注册 ticker（队列空时 `tickTasks` 立即返回，无扫描）；ControlPoint 新增
    `QUEUE / QUEUE_CAPACITY / TASKS_DONE / TASKS_FAILED / OUTPUT`，DataPoint 同步；
  - 存读档持久化队列、暂存与完成/失败计数；拆除时库位 + 暂存 + 队列中未入库货物全部掉落（守恒）。
- 数值：`tools/balance.json` 的 `asrs` 新增 `max_queue=16`，`balance_check.py` 校验 `Asrs.MAX_QUEUE`；
  `gen_manual.py` 与 `docs/MANUAL.md` 重新生成。
- 测试：`AsrsQueueTest` 7 条单测（容量 16 拒第 17、FIFO 每 tick 一个、满库等待不丢货、腾位后完成、
  出库产物/失败计数、暂存异种占位与余量请求、恢复队列/暂存/计数）；`AsrsGameTests` 新增 1 条 GameTest
  覆盖队列 ticker 处理、暂存取出、ControlPoint 与存读档。

### 变更 · S3 规格补齐：料箱穿梭库默认规模 600 料箱（500–5000 范围内）
- `logic.MiniLoad` 默认规模升级：`DEFAULT_AISLES = 2`、`DEFAULT_BAYS = 20`、`DEFAULT_LEVELS = 15`、
  `DEFAULT_BIN_CAPACITY = 16` → 600 只料箱（规格 500–5000 料箱），仍支持自定义到更大规模；
  每巷道独立穿梭车 + 提升机，第二只料箱优先落在另一条巷道原地（距离 0），符合调度规则。
- 数值：`tools/balance.json` 的 `miniload` 更新为 `aisles=2 / bays=20 / levels=15 / bin_capacity=16`，
  `balance_check.py` 校验通过；`gen_manual.py` 与 `docs/MANUAL.md` 重新生成。
- 测试：`MiniLoadTest.defaultDimensionsAndBinCapacity` 更新为 2/20/15/600；`MiniLoadGameTests` 更新
  SLOTS=600、AISLES=2、BAYS=20、LEVELS=15、接口槽位 2，以及双巷道下料箱落位（巷道 0 原地 16 沙、
  巷道 1 原地 4 沙、砾石进巷道 0 下一空箱）与跨箱出库断言。

### 变更 · S3 规格补齐：立体仓库默认规模 1000/2000 库位 + 堆垛机磨损
- `logic.Asrs` 默认规模升级到规格范围（巷道 1–8、长 8–40、高 6–32，1000–20000 库位）：
  `DEFAULT_LANES = 2`、`DEFAULT_BAYS = 20`、`DEFAULT_LEVELS = 25` → 单深 1000 / 双深 2000 库位
  （仍支持自定义到 8×40×32×2 = 20480）。
- **堆垛机磨损**（按存取次数）：
  - `Asrs.WEAR_CAPACITY_STEPS = 200000`；每次真实入库/出库/移库操作 `wearSteps + 1`，模拟不计；
  - `wearSteps()/wearCapacity()/wornOut()/wearRemaining()`；`restore` 不清零磨损（读档保留），`totalSteps` 仍归零；
  - `AsrsBlockEntity` 实现 `WearView.Provider`（`wearParts()` 返回 `stacker`，`damage = wearSteps`，
    `capacity = WEAR_CAPACITY_STEPS`）；`ControlPoint` 新增 `WEAR_STEPS / WEAR_REMAINING / WORN_OUT`；
    `DataPoint` 新增 `wear_steps / wear_remaining / worn_out`；NBT 持久化 `wear`。
- 数值：`tools/balance.json` 的 `asrs` 更新为 `lanes=2/bays=20/levels=25/wear_capacity_steps=200000`，
  `balance_check.py` 校验 `WEAR_CAPACITY_STEPS`；`gen_manual.py` 与 `docs/MANUAL.md` 重新生成。
- 测试：`AsrsTest` 新增 2 条（磨损累计/模拟不计/磨完边界；移库计磨损、restore 保留磨损）；
  `AsrsGameTests` 更新 SLOTS=1000/2000 并新增磨损与 `WearView.Provider`、读档保留磨损断言。

### 测试 · G3 放行证据：2 万库位性能、双深移库无死锁、物品守恒
- `logic.Asrs` 新增 `relocate(filter, targetLane, targetBay, targetLevel, targetDepth, simulate)`：
  - 把匹配的最优（代价最小）库位整托移到指定空库位；目标越界/占用/无匹配返回 false；
  - 双深规则：源/目标为后排且前排有货各计 2 步倒库代价；计步 = 源代价 + 取 1 + 移库行程 + 目标代价 + 放 1；
  - 模拟不改库位、堆垛机位置与步数。
- 新增 `AsrsGateTest` 3 条单测：
  - **2 万库位性能**：最大规格 `8 巷道 × 40 列 × 32 层 × 双深 2 = 20480 库位`，300 次入库 + 300 次出库
    守恒且总耗时 < 5s（实测远低于阈值）；
  - **双深移库无死锁**：2×2×2 双深满库（16 托）反复「取一托 → 再入库」50 轮全部成功、沙/砾石数量守恒；
    腾空一位后 `relocate` 移库成功且占用数不变；剩余 15 托全部可取出、最终空库；
  - **relocate 边界**：目标占用/越界/无匹配拒绝；模拟不计步不改库位；真实移库源清空、目标有货、守恒。
- 空闲休眠说明：Asrs / MiniLoad 方块无 ticker（无逐 tick 工作）；ColdRoom 到达目标温度后 `tick()` 返回 false
  不再 `setChanged`；CryoTank 空罐 `tick()` 返回 0；RackLogic 成型后 `ctx.idle()`（已有单测 `onFormedActivatesAndIdles`）。

### 新增 · S3：AGV（实体 + 地面导引标记 + PLC 路线任务）
- 纯逻辑 `logic.Agv`：
  - 网格路线：航点 `(x,z)` 有序列表，相邻航点须同 x 或同 z（轴向直线段），首航点须与当前位置同行/同列；
    空路线/斜向段/未对齐首航点拒绝；
  - 移动：每 tick 沿当前目标航点走 1 格；到达后切下一航点，走完最后航点回到 `IDLE` 并清空路线；
  - 载货：仅 `IDLE` 可装卸；单堆单物品、容量 64；行驶中装卸返回原堆/空；模拟不改变状态；
  - 存读档保留位置、路线/进度与载货（需注册表访问）。
- 实体 `mi_storage:agv`（`AgvEntity`）：
  - 逻辑坐标同步到实体位置；实现 `ItemEndpoint`（仅停稳可装卸）；
  - 拆除时载货掉落（守恒）；空渲染器 `AgvRenderer`（占位，同叉车）；
  - `dispatchNearest`：在 PLC 位置 32 格内找最近存活 AGV，目标格下方须为 `guide_marker`，
    按 L 形轴向路线 `[(agvX,targetZ),(targetX,targetZ)]` 下达任务，返回实体 id。
- 新方块 `mi_storage:guide_marker`（AGV 地面导引标记）。
- PLC 路线任务：新指令 `mi_storage:agv_dispatch`（`X`/`Z` 目标格）经逻辑模块的 `plc.AgvTasks` 派发桥
  调用加载器注入的 `AgvEntity::dispatchNearest`；已注册到 `MiStorage.init()`。
- 数值核对：`tools/balance.json` 新增 `agv.cargo_capacity`（64），`balance_check.py` 校验 `Agv.CARGO_CAPACITY`；
  `gen_manual.py` 与占位资产脚本同步（含 `entity.mi_storage.agv` 与导引标记），`docs/MANUAL.md` 重新生成。
- 测试：`AgvTest` 7 条单测；`AgvGameTests` 1 条 GameTest 覆盖实体生成、停稳装货、经 `AgvTasks` 派发到目标导引标记格、
  行驶中拒装卸、每 tick 走 1 格并到达同步、载货保留、停稳卸货、无标记目标派发失败。

### 新增 · S3：料箱穿梭库（miniload，料箱 + 穿梭车/提升机）
- 纯逻辑 `logic.MiniLoad`：
  - 巷道 × 列（bay） × 层（level）库位，每库位一只料箱（单物品、容量上限 16 件）；默认 1 × 8 × 4 = 32 只料箱；
  - 每巷道一套穿梭车（水平）+ 提升机（垂直），初始 bay=0 / level=0；
  - 入库可跨多只料箱拆分（同物品未满箱或空箱），每次放箱计 `|Δbay|+|Δlevel|+1` 步；
  - 出库按过滤条件从最近料箱开始取，可跨多只同物品料箱拼满请求数量，每取一箱计步；
  - 同分依次偏好巷道小 → 列小 → 层低；模拟存取不改库位/位置/步数；快照/恢复（读档步数归零）；
    非法维度拒绝。
- 新方块 `mi_storage:miniload`：
  - `MiniLoadBlockEntity` 实现 `ItemEndpoint`、`ControlPoint`（`SLOTS / OCCUPIED / FREE / AISLES / BAYS /
    LEVELS / BIN_CAPACITY / STEPS`）、`DataPointProvider` 与标签；真实存取推 `STORE` / `RETRIEVE` 事件；
  - `Capabilities.ItemHandler.BLOCK` → `MiniLoadItemHandler`（每巷道一个接口槽位，交由穿梭车/提升机调度）；
  - 存读档恢复全部料箱与标签（步数/位置归零）；拆除时料箱内物品全部掉落。
- 数值核对：`tools/balance.json` 新增 `miniload.aisles/bays/levels/bin_capacity`（1/8/4/16），
  `balance_check.py` 校验 `MiniLoad.DEFAULT_*` 常量；`gen_manual.py` 与占位资产脚本同步，
  `docs/MANUAL.md` 重新生成。
- 测试：`MiniLoadTest` 9 条单测；`MiniLoadGameTests` 1 条 GameTest 覆盖 32 箱/16 容量、20 件拆成 16+4、
  异种物品不混装、跨箱拼满出库 5 件、ControlPoint 与存读档。

### 新增 · S3：冷库 / 危险品库（围护封闭空间，洪水填充 ≤16384 格）
- 纯逻辑 `logic.EnclosedZone`：
  - 从控制器格出发 6 邻域洪水填充，围护方块（shell）不算内部，其余格视为可通行内部；
  - 上限 `MAX_INTERIOR_CELLS = 16384`（超过即不成型/过大），下限 `MIN_INTERIOR_CELLS = 8`；
  - 遇到未加载格/越界返回 `null`（视为漏气/未封闭）；返回内部格数与包围盒；
  - 仅成型时与围护方块变化时重算，不逐 tick 扫描。
- 纯逻辑 `logic.ColdRoom`（冷库）：
  - 目标温度 -30.0–10.0°C（默认 -5.0°C），以 0.1°C 定点保存；环境 20.0°C；
  - 每 tick 向目标（成型）或环境（未成型）移动 0.1°C；
  - 成型且库温 ≤ 4.0°C 时 `spoilFactor = 0.25`（腐烂延缓），否则 1.0（供 Food 等可选联动）；
  - 存读档保留目标/当前温度。
- 纯逻辑 `logic.HazardRoom`（危险品库）：封闭空间成型 + 危险品分类标记（默认 `general`，
  去空白/非空回退/最长 32 字符）；存读档保留分类。
- 新方块：
  - `mi_storage:cold_room`（冷库控制器）+ `mi_storage:cold_panel`（冷库围护板）；
    `ColdRoomBlockEntity` 实现 `ControlPoint`（`FORMED / CELLS / VOLUME / TARGET_C / CURRENT_C /
    SPOIL_FACTOR`）、`DataPointProvider` 与标签，ticker 每 tick 推进温度；
  - `mi_storage:hazard_store`（危险品库控制器）+ `mi_storage:haz_wall`（危险品库围护墙）；
    `HazardStoreBlockEntity` 实现 `ControlPoint`（`FORMED / CELLS / VOLUME`）、`DataPointProvider` 与标签；
  - 围护方块增删时通过各控制器活跃登记表（同维度、弱引用）通知重算；控制器放置/邻居变化也触发重算；
    读档后按现成围护重新识别成型。
- 数值核对：`tools/balance.json` 新增 `zone_room.max_interior_cells/min_interior_cells`（16384/8），
  `balance_check.py` 校验 `EnclosedZone` 常量；`gen_manual.py` 与占位资产脚本同步，
  `docs/MANUAL.md` 重新生成。
- 测试：`EnclosedZoneTest` 4 条 + `ColdRoomTest` 5 条 + `HazardRoomTest` 3 条单测；
  `ZoneRoomGameTests` 2 条 GameTest 覆盖 5×5×5 围护成型（内部 27 格）、拆补围护失效/恢复、
  冷库 30 tick 降温与 ≤4°C 腐烂系数 0.25、危险品分类、ControlPoint 与存读档。

### 新增 · S3：立体仓库（AS/RS，堆垛机 + 单深/双深）
- 纯逻辑 `logic.Asrs`：
  - 巷道 × 列（bay） × 层（level） × 深（单深 1 / 双深 2），每库位存一整堆；默认 2 × 8 × 4：
    单深 64 库位、双深 128 库位；
  - **双深**：每对库位分前排（depth=0）/后排（depth=1），入库优先后排以保持前排可用；
    取后排且前排有货时按双伸位倒库处理（额外计 2 步，前排物品保持不变）；
  - **堆垛机调度**：每巷道独立堆垛机（初始 bay=0/level=0）；存取选总代价
    （移动距离 `|Δbay|+|Δlevel|` + 倒库代价）最小的库位，同分依次偏好巷道号小 → 列小 → 层低
    → 入库偏深/出库偏前；每次操作累计 `代价 + 1（取放）` 到 `totalSteps`；
  - 支持过滤出库、部分取出、模拟存取；库位快照/恢复（存档用）；非法维度拒绝。
- 新方块 `mi_storage:asrs_single`（单深）/ `mi_storage:asrs_double`（双深），共用方块实体类型 `asrs`：
  - `AsrsBlockEntity` 实现 `ItemEndpoint`、`ControlPoint`（`SLOTS / OCCUPIED / FREE / LANES / BAYS /
    LEVELS / DEEP / STEPS`）、`DataPointProvider` 与标签；真实存取推 `STORE` / `RETRIEVE` 存储事件；
  - `Capabilities.ItemHandler.BLOCK` → `AsrsItemHandler`（每巷道一个接口槽位，交由堆垛机调度）；
  - 存读档恢复全部库位与标签（堆垛机步数/位置归零）；拆除时库内托盘全部掉落。
- 数值核对：`tools/balance.json` 新增 `asrs.lanes/bays/levels`（2/8/4），`balance_check.py` 校验
  `Asrs.DEFAULT_LANES/BAYS/LEVELS`；`gen_manual.py` 与占位资产脚本同步，`docs/MANUAL.md` 重新生成。
- 测试：`AsrsTest` 7 条单测；`AsrsGameTests` 1 条 GameTest 覆盖单/双深容量与能力存取、双深后排优先与
  倒库步数、ControlPoint 读数与存读档。

### 新增 · S3：球罐（球壳成型 + 设计压力上限 + 安全阀）
- 纯逻辑 `logic.SphereGeometry`：外径 9–15（仅奇数，半径 `R=(d-1)/2`）的球壳几何；
  - 外壳格：`(R-1)² < dx²+dy²+dz² ≤ R²`（d=9 → 134 格，d=11 → 258，d=13 → 410，d=15 → 494）；
  - 净容积：`dx²+dy²+dz² ≤ (R-1)²` 的格数（d=9 → 123 m³，d=11 → 257，d=13 → 515，d=15 → 925）；
  - `detect` 由大到小尝试外径（15→13→11→9），缺任一外壳格即不成型。
- 纯逻辑 `logic.SphereTank`（`FluidEndpoint`）：
  - 容量 = 净容积 m³ × 1000 mB（`capacityOf`）；
  - 单罐单液、满罐溢出记 `overflowed`、温度按存量加权/纯度取低；
  - **设计压力上限** `MAX_PRESSURE_BAR = 1.6`：来料压力超过上限直接拒收（返回 0）；
  - **安全阀** `SAFETY_VALVE_BAR = 1.3`：来料压力高于设定压力时阀起跳，按 `VENT_PERMILLE = 100`
    （10%）泄放本次进料量并累计 `vented`，罐压封顶在安全阀设定压力；
  - 出库按罐内记录压力；存读档保留存量/温度/纯度/压力/泄放与溢出计数。
- 新方块 `mi_storage:sphere_tank`（控制器，球心）+ `mi_storage:sphere_shell`（球壳方块）：
  - `SphereTankBlockEntity` 实现 `FluidEndpoint`、`ControlPoint`（`AMOUNT / CAPACITY / FILL /
    PRESSURE_BAR / TEMPERATURE / VENTED / OVERFLOWED / MAX_PRESSURE_BAR / SAFETY_VALVE_BAR /
    FORMED / DIAMETER / VOLUME`）、`DataPointProvider` 与标签；
  - 控制器放置/邻居变化、球壳方块增删时触发一次几何重校验；未成型拒收新料、容量 0、保留存量且仍可出料；
    成型后按新容积重建罐体并保留存量；读档按现成球壳重建；
  - `Capabilities.FluidHandler.BLOCK` → `SphereTankFluidHandler`（单槽，常温常压进料、按罐压出料）。
- 数值核对：`tools/balance.json` 新增 `sphere_tank`（外径 9–15、压力上限 1.6 bar、安全阀 1.3 bar），
  `balance_check.py` 校验 `SphereGeometry` / `SphereTank` 常量；`gen_manual.py` 与占位资产脚本同步，
  `docs/MANUAL.md` 重新生成。
- 测试：`SphereGeometryTest` 6 条 + `SphereTankTest` 7 条单测；`SphereTankGameTests` 1 条 GameTest 覆盖
  外径 9 球壳成型（123 m³ / 123000 mB）、拆补球壳失效/恢复且存量保留、超压拒收、安全阀泄放 10%
  与罐压封顶、ControlPoint 与存读档。

### 新增 · S3：低温储罐（大容量 + 持续蒸发损耗）
- 纯逻辑 `logic.CryoTank`（`FluidEndpoint`）：
  - 容量：体积夹在 200–2000 m³（`capacityOf` × 1000 mB），默认 500 m³；
  - 单罐单液：不同流体拒收；满罐超出记 `overflowed`；温度按存量加权、纯度取低；
  - **蒸发损耗（boil-off）**：每 tick 按 `存量 × 蒸发率`（‰/秒，默认 1.0 ‰/s）定点累加蒸发，
    不足 1 mB 的余量进累加器不丢失；损耗累计 `boiledOff`，存量归零后罐体清空；
  - 出库按常压 `Units.ATMOSPHERE_PA`；支持模拟入库/出库；存读档保留存量、温度、纯度、
    `boiledOff / overflowed` 与蒸发累加器（读档后蒸发轨迹一致）。
- 新方块 `mi_storage:cryo_tank`：
  - `CryoTankBlockEntity` 实现 `FluidEndpoint`、`ControlPoint`（`AMOUNT / CAPACITY / FILL /
    TEMPERATURE / BOILED_OFF / OVERFLOWED / BOIL_RATE`）、`DataPointProvider` 与标签；
  - 每 tick 由方块实体 ticker 驱动蒸发损耗（`setChanged` 仅在发生损耗时）；
  - `Capabilities.FluidHandler.BLOCK` → `CryoTankFluidHandler`（单槽，常温常压默认纯度包装）。
- 配置与数值：`BalancePreset` 扩到 17 参（`cryo_tank_capacity_cubic_meters`：raw/balanced 500；
  `cryo_tank_boil_off_permille_per_second`：raw 2.0 / balanced 1.0）；`MiStorageConfig` 新增
  `cryo_tank` 段（`capacityCubicMeters` 200–2000 默认 500、`boilOffPermillePerSecond` 0–100 默认 1.0）；
  `tools/balance.json` 新增 `cryo_tank` 范围与预设键，`balance_check.py` 校验预设/配置/Java 常量；
  `gen_manual.py` 与占位资产脚本同步，`docs/MANUAL.md` 重新生成。
- 测试：`CryoTankTest` 9 条单测；`CryoTankGameTests` 1 条 GameTest 覆盖能力入库/不同流体拒收/
  模拟出库/40 tick 蒸发守恒（存量 + 蒸发量 = 初始）/ControlPoint/存读档/真实出库。

### 测试 · G2a 闭环：基础控制器规则「读库存 → 调节设施」
- 新增 `BasicControllerRuleGameTests` 1 条 GameTest（不 import Core 实现包）：
  在真实世界中放置 Core `mi:basic_controller` 与 `mi:valve`，相邻放置 Storage 货架控制器
  （`ControlPoint` + `DataLabeled`，标签 `rackg2a`）；写入规则
  `IF rackg2a.OCCUPIED > 0 THEN VALVE valveg2a 100 ELSE VALVE valveg2a 0`：
  - 货架有库存（100 铁）→ 控制器下一轮扫描读到 `OCCUPIED>0` → 阀门开度被置 100；
  - 清空货架 → 下一轮扫描读到 `OCCUPIED=0` → 阀门开度关回 0。
- 证明 G2a「基础控制器规则读库存→启停/调节设施」闭环与 Storage `ControlPoint` 接入成立。

### 新增 · S2b：LOC_* 写指令与存储事件推送
- 新 PLC 写指令（世界内执行，带 `PlcCall` schema，目标支持 `X/Y/Z`、`POS`、`LABEL` 或缺省 `plcPos()`）：
  - `mi_storage:loc_put`：向目标仓库/容器写入 `ITEM × QTY`，可选 `SIMULATE` 只试算；
    输出 `ok / inserted / leftover`（`ok=1` 表示全部入库）；按整堆分批写入；
  - `mi_storage:loc_take`：从目标仓库/容器取出 `ITEM × QTY`，可选 `SIMULATE` 只试算；
    输出 `ok / taken / leftover`（`ok=1` 表示取满）。
- 写侧句柄：
  - `port.ContainerInventoryHandle`：原版 `Container`（工业箱等）的 `InventoryHandle` 适配
    （先并入同类未满堆再占空槽、过滤+上限取货、模拟不改容器）；
  - `port.EventFiringHandle`：装饰写侧句柄，非模拟存取成功后向 `MiApi.storage().fire`
    推送 `StorageEvent(STORE/RETRIEVE, level, pos, stack)`；
  - `StorageInventoryProvider.handle` 自动包一层事件推送；`LocSupport.handleAt` 统一解析
    货架宿主（整库）或原版容器目标。
- 存储事件源：货架整库经 `EventFiringHandle` 推事件；`BulkSiloBlockEntity` / `SiloBlockEntity` /
  `LaneRackBlockEntity` 在真实入库/出库成功后也推送 `STORE` / `RETRIEVE` 事件。
- 测试：`ContainerInventoryHandleTest` 4 条单测；`LocWriteCommandGameTests` 1 条 GameTest 覆盖
  `loc_put`/`loc_take` 注册、按标签读写货架、`SIMULATE` 不改库存不推事件、超量取出返回 `leftover`、
  工业箱容器目标读写、不可写目标 `FAILED`、STORE/RETRIEVE 事件（含驶入式货架能力读写）。
- 手册同步：`gen_manual.py` 更新 LOC 指令族行，`docs/MANUAL.md` 重新生成。

### 新增 · S2a：驶入式 / 重力货架（高密度巷道，FIFO/LIFO 由结构决定）
- 纯逻辑 `logic.LaneRack`：多巷道 × 单巷道深度（默认 4 × 8 = 32 托盘库位），每库位放一整堆；
  - **驶入式（`Mode.LIFO`）**：新托盘从入口推进到队首，取货从队首拿 → 后进先出；
  - **重力式（`Mode.FIFO`）**：新托盘从后端滚入，取货从队首拿 → 先进先出；
  - 多巷道独立：入库选第一条有空位巷道，出库选第一条非空且队首匹配巷道；
  - 支持模拟存取、按过滤条件出库、部分取出、按巷道队首快照/恢复（存档用）。
- 新方块 `mi_storage:drive_in_rack`（驶入式，LIFO）与 `mi_storage:gravity_rack`（重力式，FIFO），
  共用方块实体类型 `lane_rack`：
  - `LaneRackBlockEntity` 实现 `ItemEndpoint`、`ControlPoint`（`SLOTS / OCCUPIED / FREE / MODE /
    LANES / DEPTH`）、`DataPointProvider` 与标签；
  - `Capabilities.ItemHandler.BLOCK` → `LaneRackItemHandler`（每条巷道一个槽位，槽位内容为巷道队首）；
  - 存读档按巷道顺序恢复托盘与数量；拆除时各巷道托盘全部掉落。
- 数值核对：`tools/balance.json` 新增 `lane_rack.lanes/depth`（4/8），`balance_check.py` 校验
  `LaneRack.DEFAULT_LANES/DEFAULT_DEPTH`；`gen_manual.py` / 占位资产脚本同步，`docs/MANUAL.md` 重新生成。
- 测试：`LaneRackTest` 7 条单测；`LaneRackGameTests` 2 条 GameTest 覆盖驶入式 LIFO + 32 库位容量上限、
  重力式 FIFO + 能力槽位 + ControlPoint + 存读档恢复顺序。

### 新增 · S2a：大型筒仓（圆柱外壳几何成型）
- 纯逻辑 `bulk.SiloGeometry`：外径 5–9、高 8–24 的圆柱筒仓几何；每层为 `diameter × diameter`
  外框边界环（`4d-4` 格，四角保留），净截面 `(diameter-2)²`，容积 = 净截面 × 高度（m³），
  容量 = 容积 × 每 m³ 堆数 × 64；`detect` 优先匹配更大外径、再匹配更高层数，缺任一外壳格即不成型。
- 新方块 `mi_storage:bulk_silo`（控制器，底面中心）+ `mi_storage:silo_shell`（外壳方块）：
  - `BulkSiloBlockEntity` 实现 `ItemEndpoint`、`ControlPoint`（`ITEMS / STACKS / CAPACITY / JAMMED /
    FORMED / DIAMETER / HEIGHT / VOLUME`）、`DataPointProvider` 与标签；
  - 控制器放置/邻居变化、外壳方块增删时触发一次几何重校验（不每 tick 扫描）；
  - 未成型时拒收新料、保留存量且仍可出料；成型后按新外壳容量重建仓容；
  - `Capabilities.ItemHandler.BLOCK` → `BulkSiloItemHandler`（顶进底出，只收散料）。
- 数值核对：`tools/balance.json` 新增 `silo_tower.*`（外径/高度范围），`balance_check.py` 校验
  `SiloGeometry` 常量一致；`gen_manual.py` / 占位资产脚本同步，`docs/MANUAL.md` 重新生成。
- 测试：`SiloGeometryTest` 7 条单测；`BulkSiloGameTests` 1 条 GameTest 覆盖外壳成型（d=5,h=8 → 72 m³
  → 18432 容量）、拆补外壳即时失效/恢复且存量保留、顶进底出方向限制、ControlPoint 与存读档。

### 新增 · S2a：气柜（恒压削峰）
- 纯逻辑 `logic.GasHolder`：单柜单气（异气拒收）、容量 500–5000 m³（默认 1000 m³，×1000 mB）、
  恒压设定（默认 1.0 bar）：柜内/输出压力恒定；来气低于设定压力拒收并计 `lowPressureRejects`；
  高于等于设定压力进柜削峰；满柜超出部分记 `vented`（放散）；加权温度/取低纯度、存读档；实现 `FluidEndpoint`。
- 新方块 `mi_storage:gas_holder`（`GasHolderBlock` / `GasHolderBlockEntity` / `GasHolderFluidHandler`）：
  实现 `FluidEndpoint`、`ControlPoint`（`AMOUNT / CAPACITY / FILL / PRESSURE / PRESSURE_PA /
  TEMPERATURE / VENTED / LOW_PRESSURE`）、`DataPointProvider` 与标签；
  通过 `Capabilities.FluidHandler.BLOCK` 暴露流体能力，Core 管道/泵可直接对接。
- 数值三档扩展：`tools/balance.json` 新增 `gas_holder.*` 与预设键 `gas_holder_capacity_cubic_meters`（1000）、
  `gas_holder_pressure_bar`（1.0）；`BalancePreset` / `MiStorageConfig`（`gas_holder.capacityCubicMeters`
  范围 500–5000、`pressureBar` 范围 0.5–5）/ `balance_check.py` / `gen_manual.py` / 占位资产脚本同步；
  `docs/MANUAL.md` 重新生成。
- 测试：`GasHolderTest` 8 条单测；`GasHolderGameTests` 1 条 GameTest 覆盖流体能力进出、异气/低压拒收、
  高压进柜恒压输出、满柜放散、ControlPoint 与存读档。

### 新增 · S2a：常压立式储罐 + 防火堤
- 纯逻辑 `logic.AtmosphericTank`：单罐单液（异液拒收）、容量按 m³ 换算并夹在 100–3000 m³、
  常压 1 atm、来料超额定压力拒收并计超压、满罐溢流记 `overflowed`（有堤计入 `containedSpills`、
  无堤计入 `spilled`）、加权温度/取低纯度、存读档往返；实现 `FluidEndpoint`。
- 纯逻辑 `logic.BermCheck`：以储罐为中心逐圈（半径 ≤ 8，对应最大 17×17）校验矩形防火堤环，
  支持同层或下一层（y-1）成环，返回是否有效/半径/缺口数；仅在成型与变动时调用，不每 tick 扫描。
- 新方块 `mi_storage:atm_tank`（常压立式储罐）与 `mi_storage:berm`（防火堤）：
  - 储罐方块实体实现 `FluidEndpoint`、`ControlPoint`（`AMOUNT / CAPACITY / FILL / TEMPERATURE /
    CONTAINED / SPILLED / OVERFLOW / OVERPRESSURE`）、`DataPointProvider` 与标签；
  - 通过 `Capabilities.FluidHandler.BLOCK` 暴露 `AtmTankFluidHandler`（Core 管道/泵可按能力对接）；
  - 满罐溢流且无堤时把待外泄量落到罐周围空气（每格 1000 mB 源，最多 8 格）；有堤则拦下不外泄；
  - 放置/邻居变化/防火堤方块增删时触发围护重新校验（`onPlace / neighborChanged / BermBlock.notifyNearbyTanks`）。
- 数值三档扩展：`tools/balance.json` 新增 `atm_tank.*` 与预设键 `atm_tank_capacity_cubic_meters`（500）、
  `atm_tank_max_pressure_bar`（1.2）；`BalancePreset` / `MiStorageConfig`（`atm_tank.capacityCubicMeters`
  范围 100–3000、`maxPressureBar` 范围 0.5–10）/ `balance_check.py` / `gen_manual.py` / 占位资产脚本同步；
  `docs/MANUAL.md` 重新生成（含 S2a 设施与 LOC_* 说明）。
- 测试：`AtmosphericTankTest` 7 条 + `BermCheckTest` 6 条单测；`AtmTankGameTests` 1 条 GameTest 覆盖
  流体能力进出、异液/超压拒收、同层与下一层防火堤、拆补堤块即时失效/恢复、有堤拦截与无堤外泄落水、
  ControlPoint 与存读档。

### 变更
- 包名 / groupId 前缀与 Core 对齐：`io.github.wblnn.mistorage` → `io.github.muxue1230.mi.storage`
  （命名空间仍为 `mi_storage`，注册 id 不变）。
- mi-api 0.6.0 → 0.8.0，Maven 仓库指向 `https://raw.githubusercontent.com/MuXue1230-owo/IndustrialContinuum/maven`。
- 运行期 Core 发布包换为 `industrial-continuum-neoforge-0.8.1.jar`，`neoforge.mods.toml` 依赖下限 `[0.8.0,)`，
  `syncMiJar` 同时匹配 `industrial-continuum-neoforge-*.jar` 与旧的 `modern-industry-neoforge-*.jar`。
- `tools/upgrade-core.ps1` 默认 Core 仓库与资产名同步到新仓库；`tools/test-modules.ps1` 默认使用
  `D:\6\dependency\jdk-21` / `D:\6\dependency\gradle-home`。

### 新增 · S1 末补齐：数值三档 + 平衡核对/手册生成工具链
- 纯逻辑 `logic.BalancePreset`：`raw`（原始，辊筒/分拣器 0.1 格/tick、掉落限速 16 堆/tick）/
  `balanced`（MI 平衡默认，0.05 格/tick、8 堆/tick）/ `custom`（自定义读独立配置键）；
  覆盖容量（工业箱槽数、料仓容积）、吞吐（存取口）、速度（辊筒/分拣器）、掉落限速与散料湿度，
  耗能参数留待 S2。
- `MiStorageConfig` 新增 `balance.preset` 与 `crates.ironSlots/steelSlots/stainlessSlots` 配置键，
  所有数值 getter 经预设路由；`CrateTier.slots()` 改为读配置（默认值不变，旧用例全绿）。
- 工具链：`tools/balance.json`（数值唯一来源）、`tools/gen_storage.py`（结构/研究 JSON 生成，
  `pallet_rack.json` 改为生成物）、`tools/gen_manual.py`（生成 `docs/MANUAL.md`）、
  `tools/balance_check.py`（校验 balance.json / BalancePreset / MiStorageConfig / Java 常量 / 生成文件一致）。
- 测试：`BalancePresetTest` 5 条单测；README 补充工具链与三档说明。

### 变更 · G1 收尾：拆除掉落分 tick + 存取口测试去遗留 + 整库提供者 GameTest
- 新增纯逻辑 `logic.DropQueue`（FIFO、整堆不拆、位置随行、NBT 存读档）与每维度
  `QueuedDrops`（SavedData，`LevelTickEvent.Post` 每 tick 最多生成
  `drops.stacksPerTick` 堆，默认 8）；货架控制器拆除改为入队分 tick 掉落
  （瞬间不再喷出掉落物，登记簿记录保留，守恒）。
- 删除已废弃的 `port.AccessPortEndpoint`（编译警告清零）；G0 `access_port_rate_limit`
  改用真实 `AccessPortBlockEntity`（未绑定拒绝 / 邻接绑定 / TokenBucket 限速 / 跨库出料）。
- 新增 `InventoryProviderGameTests`：真实货架宿主上 `StorageInventoryProvider.view`（占用库位快照、
  `get` 返回副本）与 `handle.insert/extract`（跨托累计、三表同步、守恒），非宿主返回 null。
- 测试：`DropQueueTest` 5 条单测；`QueuedDropGameTests` 1 条 GameTest。

### 新增 · S1 标签物品（仓储信息系统）
- 纯逻辑 `logic.LabelText`：标签文本清洗（去控制字符、去首尾空白、截断到 64 字符）。
- 物品 `mi_storage:label`（`LabelItem`）：文本来源为 `mi_storage:label_text` 组件，
  无组件时退回物品自定义名（铁砧重命名即可）；提示栏显示标签文本或空白提示。
- 右键贴标签：`DataLabeled`（工业箱、货架控制器）写入 label；`PalletBlockEntity`
  更新 `PalletRegistry` 里该托的 `PalletRecord.label`（供分拣器 / 扫描门按 `label:<子串>` 识别）；
  空白标签表示清除；成功消耗 1 个（创造模式不消耗）。
- 占位资源：`models/item/label.json` + `textures/item/label.png` + 语言键，`tools/gen-placeholder-assets.ps1` 同步。
- 测试：`LabelTextTest` 4 条单测；`LabelGameTests` 2 条 GameTest
  （工业箱/货架控制器/托盘贴标签与空白清除 / 文本来源与扫描门读取标签发脉冲）。

### 新增 · S1 码垛 / 拆垛（散件 ↔ 整托）
- 纯逻辑 `logic.PalletPacking`：一托 16 堆 × 64 = 1024 个、只收标准 64 堆叠散件、
  散件计数/扣除/分配（先补同类堆再填空槽，分配数量不超槽容量），守恒可单测。
- 方块 `mi_storage:palletizer`（码垛机）：16 个散件槽 + 1 个托盘槽，一托一物；
  凑满 1024 个且托盘槽空时扣料、在 `PalletRegistry` 建记录并产出带 UUID 的整托。
- 方块 `mi_storage:depalletizer`（拆垛机）：托盘槽收带 UUID 的整托（托盘/物料笼），
  每 tick 把记录里的散件放进 16 个散件槽；跨 tick 增量拆（料笼 27 堆可分批拆完），
  拆完移除登记簿记录并把托盘槽原位换成空托/空笼（可回收）。
- 两机均有界面（`PalletMachineMenu` / `PalletMachineScreen`，17 槽 9 列网格）与
  `Capabilities.ItemHandler.BLOCK`（`InvWrapper`，槽位进出限制由 `canPlaceItem` 决定）；
  破坏时内容全掉落（创造模式玩家破坏不掉内容，沿用工业箱约定）。
- 占位资源与语言键（`palletizer` / `depalletizer`），`tools/gen-placeholder-assets.ps1` 同步。
- 测试：`PalletPackingTest` 6 条单测；`PalletMachineGameTests` 3 条 GameTest
  （码垛 16 堆→整托与一托一物 / 拆垛回收空托与料笼跨 tick / 存读档与破坏掉落守恒）。

### 新增 · S1 散料：散料堆场（标桩圈地）
- 纯逻辑 `bulk.YardGeometry`（两根同高对角标桩圈出矩形，含角格，每格 1 m³，单边上限 64 格）
  与 `bulk.YardStore`（单一散料、面积动态换算容量、只按湿度结块、受潮不出料且守恒、存档恢复）；
  `ArchState.updateMoisture` 新增「受潮结块、变干自动晾干」语义（不涉及粒度结拱）。
- 方块 `mi_storage:yard_stake`（放置时就近与未配对标桩配对；坐标较小者为主桩持有存量，从桩委托；
  顶面倒料、水平侧面铲出、一堆场一料、`ItemHandler` 两根标桩共享同一份存量；
  破坏任一根标桩存量全掉落并解除配对；数据点 `items/stacks/area/jammed`）。
- 配置 `yard.rainHumidityPercent=0`（默认关闭）：开启并 > 60 时，露天的湿度敏感散料受潮结块，
  遮雨/停雨后自动晾干恢复（只在读写操作时判定，不 tick）。
- 占位资源与语言键（`yard_stake`），`tools/gen-placeholder-assets.ps1` 同步。
- 测试：`YardGeometryTest` 5 条 + `YardStoreTest` 6 条单测，`YardGameTests` 3 条 GameTest
  （配对圈地容量与顶倒侧铲 / 配对迁移存量与破坏掉落守恒 / 存读档）。

### 新增 · S1 散料：料仓 + 振动器
- 纯逻辑 `bulk.SiloStore`（容量按体积×每 m³ 堆数换算、1 堆 = 64 个、结拱不出料、守恒、存档恢复）
  与 `bulk.DefaultBulkMaterials`（沙/砾/土/黏土/小麦/糖/火药默认登记）。
- 方块 `mi_storage:silo`（单方块料仓，`ItemHandler` 顶进底出、一仓一料、只收散料、结拱挡出料，
  容量与湿度走服务端配置 `silo.capacityCubicMeters=200` / `silo.humidityPercent=0`，数据点 `items/stacks/jammed`）。
- 方块 `mi_storage:vibrator`（通电时事件驱动疏通邻接料仓结拱，不 tick）。
- 占位资源与语言键（`silo` / `vibrator`），`tools/gen-placeholder-assets.ps1` 同步。
- 测试：`SiloStoreTest` 7 条单测 + `SiloGameTests` 4 条 GameTest（顶进底出守恒 / 拒非散料与混装 / 结拱与振动器 / 存读档）。

### 回归
- 单测 86 绿、GameTest 58 绿、`balance_check.py` 通过（Core 0.8.1 / mi-api 0.8.0）。

## 0.0.1-s0

### 解阻
- 从 Core fat jar `modern-industry-neoforge-0.0.1-mvp.jar` 抽取 `libs/mi-api-0.2.0.jar`；
  `javap -constants` 确认 `MiConstants.API_VERSION = "0.2.0"`，`jar tf` 确认条目全部位于
  `io/github/muxue1230/mi/api/`（另有 `META-INF/MANIFEST.MF`）。
- 构建改用 `compileOnly rootProject.files('libs/mi-api-0.2.0.jar')`，不再依赖 mavenLocal。
- `syncMiJar` 改为从 `libs/` 同步 Core fat jar。

### WP0
- 两模块骨架：`mi-storage`（vanilla 逻辑）+ `mi-storage-neoforge`（胶水）。
- **版本偏离**：本机 `maven.neoforged.net` 不可达，只能使用本地 Gradle 缓存中已有的
  `neo_version=21.1.251` 与 `net.neoforged.moddev=2.0.148`（计划书原为 21.1.268 / 2.0.149）。
  `neoform_version` 与计划一致（`1.21.1-20240808.144430`）。
- `MiStorage.init()` 注册：`mi_storage:rack` 逻辑类型、InventoryProvider(10)、
  `mi_storage:frozen` 条件、`mi_storage:loc_query` PLC 指令。
- `neoforge.mods.toml` 硬依赖 `mi`（required, ordering=AFTER）。

### 已知阻塞（未解）
- `runClient` / `runGameTestServer` 无法启动：MDG 需要
  `net.neoforged:neoforge:21.1.251:moddev-config` 这个 artifact，本地缓存没有，
  而 `maven.neoforged.net`（195.181.172.3/6）在 TCP 层被 reset，取不到。
  待办：恢复该域名可达，或用本地 maven 镜像伪造该 artifact（见 `docs/PREP-NOTES.md`）。

## G0 验收记录（2026-12-10）

`gradlew :mi-storage-neoforge:runGameTestServer` → **All 6 required tests passed :)**

```
[22:26:17] [Server thread/INFO] [minecraft/GameTestServer]: 6 tests are now running at position 9945956, -59, -5618363!
[22:26:17] [Server thread/INFO] [minecraft/GameTestServer]: ========= 6 GAME TESTS COMPLETE IN 846.8 ms ======================
[22:26:17] [Server thread/INFO] [minecraft/GameTestServer]: All 6 required tests passed :)
BUILD SUCCESSFUL in 3m 58s
```

环境：NeoForge 21.1.268（dev 工具链），Core `modern-industry-neoforge-0.0.1-mvp.jar`，
mi-api 0.2.0（从 Core fat jar 抽取）。

测试落点：`@GameTestHolder("mi_storage")` + `@PrefixGameTestTemplate(false)`，
模板 `mi_storage:empty`（`NbtIo.writeCompressed` 生成的 1×1×1 全空气结构）。

`access_port` 已用 `DeferredRegister.Blocks` 正式注册，测试取注册实例的 BlockState；
`PortRateLimit.perTick(2)` 的 burst 实为 40（n*20），W1 据此断言「投入 50 吃 40 退 10」。
## WP0 收尾：gradlew runClient 取证（2026-12-11）

`gradlew syncMiJar :mi-storage-neoforge:runClient` 经 Gradle 路径启动客户端并进入世界：

```
[01:44:26] [modloading-worker-0/INFO] [mi_storage/]: [mi_storage] Core API 可用性: structures=true inventory=true plc=true materials=true
[01:44:26] [modloading-worker-0/INFO] [mi_storage/]: [mi_storage] 注册完成, storage().installed()=true
[01:45:15] [Server thread/INFO] [MinecraftServer/]: Preparing start region for dimension minecraft:overworld
[01:45:16] [Server thread/INFO] [MinecraftServer/]: Dev joined the game
```

进世界用的是 `--quickPlaySingleplayer smoke`，世界由同一次开发会话的服务端存档复制到
`run/saves/smoke`；取证完成后已把临时 programArgument 撤回，仓库里不留这个开关。

已知无害告警：`mi_storage:access_port` 没有 blockstate/model，客户端只打印
`missing model for variant` 警告，不会崩。占位资产按计划留到 WP3/WP4。