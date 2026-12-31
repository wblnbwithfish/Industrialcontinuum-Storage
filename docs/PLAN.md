# MI: Storage 总体开发计划

> 版本 1.0 · 2026-12-09 · 依据《MI: Storage 仓储设计稿》与 MI Core MVP 完成状态
> 配套文件：`docs/PLAN-NOW.md`（立即开工工作包 WP0–WP4）

## 1. 定位与边界

MI: Storage 是 MI Core 的**独立衍生模组**（独立仓库 / jar，硬前置 `mi`），覆盖专业物品仓储与大型流体气体储存。
让仓储成为需要设计的工业系统：**容量、吞吐、存取时间**三项指标相互制约。

**不做**：无限存储网络、一键全局搜索、自动合成请求、内置 WMS 策略（入库分配/拣选路径/补货规则全部由玩家用物流布局或 PLC 程序决定）。
**归属划分**：Core 保留原版容器 + 单体流体储罐 + 库存读取接口；Storage 负责工业箱体、货架、立体仓库、料仓/筒仓、堆场、仓储物流设备、仓储信息系统、储罐场/球罐/低温罐/气柜。

## 2. 基线与依赖状态

| 项 | 状态 |
|---|---|
| 技术栈 | MC 1.21.1 · NeoForge 21.1.268 · Java 21 · Mojmap+Parchment 2024.11.17 · MDG 2.0.149 · Gradle 9.2.1 |
| mi-api | **0.10.0**，走 Core 公开 Maven（`https://raw.githubusercontent.com/MuXue1230-owo/IndustrialContinuum/maven`） |
| Core 运行期 | **0.8.3**（`libs/industrial-continuum-neoforge-0.8.3.jar`，mod_id `mi`，`mods.toml` 要求 `[0.8.3,)`）：全设施、发电/电网/传动（含公开 `EnergyPort` 适配）、管道泵阀、基础控制器+传感器+数据线缆、传送带/分拣器/机械臂、PLC 运行时（`PlcBlock` / `PlcRequests` / `PlcApi` 事件转发）等 |
| S0 / 0.9.0 / 0.10.0 接口 | ✅ inventory / plc（`postEvent` / `subscribe`）/ storage（含 `removeListener`）/ port 契约与限速（含 `MiApi.ports()` 端口查询）/ `EnergyPort` 电网直连 / 流体状态(压力·纯度·`VesselSafety`) / 排队掉落 / `DropSink.fluid(TemperedFluid)` / `StructureApi` 查询（`structureAt` / `membersAt` / `logicAt` / `onFluidSpill` / `spilledFluidAt`） / 单位常量 / `WearView` / `DataLabeled` / `ControlPoint` |
| PLC 本体 | ✅ Core 0.8.2 已带 PLC 运行时：注册的 `PlcCommand` 由 `WorldIo` 世界内分发，带预算与 PENDING state 重试；`StorageApi.fire` 自动转发至 PLC 事件；`ScanGateBlockEntity` 命中过滤经 `PlcApi.postEvent` 推送自定义事件 → S2b 阻塞解除 |
| GUI 框架 / 控制器外部扩展钩子 / 网络包同步 | ❌ `StructureApi.newController` 的 Core `ControllerBlockEntity` 未实现 `ControlPoint`/`DataPointProvider` 且无自定义 GUI 钩子 → Storage 自建 GUI/payload 同步，并暂保留 `RackControllerBlockEntity`（同时通过 `MultiblockRackLookup` 经 `StructureApi.structureAt`/`logicAt` 兼容多方块 `RackLogic`） |
| 管网压差流量 / 保温·加热 | ❌ 压力仅用于耐压判定 → 罐体物理自算；**低温流体走 Core 普通管道会冻结堵管** |

## 3. 里程碑与放行条件

| 阶段 | 范围 | 放行条件 |
|---|---|---|
| **S0** | 仓库骨架、S0 验收测试、核心数据模型 | **G0**：仅凭发布构件编译通过；五件套 GameTest 全绿；数据模型单测过 |
| **S1**（T1–T2，**可独立发布**） | 工业箱、托盘/物料笼、托盘货架、叉车、辊筒线、堆场、料仓+振动器、码垛/拆垛、分拣器、称重扫描、标签 | **G1**：无 PLC 完整出入库闭环；货架满载性能达标；存读档一致；拆除掉落风暴分 tick 不卡 |
| **S2a**（T3+信息） | 筒仓、驶入式/重力货架、常压罐+防火堤、气柜、库位数据库/汇总表、DataLabeled/传感器接入、LOC_* 注册+单测 | **G2a**：基础控制器规则「读库存→启停设施」闭环；罐区规则仅成型/变动校验 |
| **S2b** | LOC_* 世界内执行、事件推 PLC | **G2b**：Core 0.8.1 PLC 执行器已到位（LOC_* 世界内执行可跑）；待补事件推 PLC / 写指令 |
| **S3**（T4–T5） | 立体仓库（堆垛机/单双深）、料箱穿梭库、冷库、危险品库、球罐、低温罐、AGV | **G3**：2 万库位性能；空闲休眠验证；双深移库无死锁；物品守恒 |

> S2 拆 a/b 的原因：PLC 本体未开工，但数据网络+传感器+InventoryApi 已能支撑规则级自动化，避免整阶段被卡死。
> 进度（S2a）：库位数据库 `WarehouseDirectory` + `LOC_*` 指令族（`loc_query/loc_summary/loc_count/loc_find/loc_reserve/loc_commit/loc_release`）+ 货架/料仓/堆场 `ControlPoint` 接入已完成；
> 常压立式储罐 + 防火堤（`mi_storage:atm_tank` / `mi_storage:berm`，`AtmosphericTank` / `BermCheck`，100–3000 m³、常压 1 atm、超压拒收、满罐溢流有堤拦截/无堤外泄、成型/变动时围护校验）已完成；
> 气柜（`mi_storage:gas_holder`，`GasHolder`，500–5000 m³、恒压 1.0 bar 削峰、低压拒收、满柜放散）已完成；
> 大型筒仓（`mi_storage:bulk_silo` / `mi_storage:silo_shell`，`SiloGeometry`，外径 5–9、高 8–24 圆柱外壳成型、净截面×高×4 堆/m³×64 容量）已完成；
> 驶入式/重力货架（`mi_storage:drive_in_rack` / `mi_storage:gravity_rack`，`LaneRack`，4 巷道 × 深度 8 = 32 库位，驶入式 LIFO / 重力式 FIFO 由方块类型决定）已完成；
> S2a 设施清单已全部落地；G2a 已由 `BasicControllerRuleGameTests` 验证闭环：Core `mi:basic_controller`
> 规则读 Storage 货架 `OCCUPIED` → 控制 Core 阀门开度（有库存开 100、清空关 0）。
> S2b 进展：`loc_put` / `loc_take` 世界内写指令（支持 `SIMULATE`）已完成；真实存取经写侧句柄
> 推送 `StorageEvent(STORE/RETRIEVE)`（货架整库 / 工业箱容器 / 料仓 / 大型筒仓 / 驶入式货架），
> 已由 `LocWriteCommandGameTests` 验证；升级 `mi-api 0.9.0` / Core `0.8.2` 后，`StorageApi.fire(...)`
> 已由 Core 自动转发为 `PlcEvent`，`StorageApi.removeListener` 支持精确注销，扫描门命中过滤 via
> `PlcApi.postEvent(EVENT_SCAN_MATCH = 10)` 与 `PlcApi.subscribe` 闭环已由 `Api090IntegrationGameTests` 验证。
> S3 进展：低温储罐（`mi_storage:cryo_tank`，`CryoTank`，200–2000 m³、默认 500 m³、蒸发损耗 1.0 ‰/s 每 tick 按存量蒸发、
> 不足 1 mB 余量累加器保留、累计 BOILED_OFF、存读档含累加器）已完成；球罐（`mi_storage:sphere_tank` / `sphere_shell`，
> `SphereGeometry` 外径 9–15 奇数球壳、`SphereTank` 接入 `mi-api 0.9.0` `VesselSafety`（`FixedValve(1.6 bar, 1.3 bar, 100‰)`）：
> 安全阀 1.3 bar 泄放 10% 封顶罐压、超压 1.6 bar 拒收并全部泄放进入 `RUPTURED` 损毁态、手持 `mi:wrench` 修复）已完成；
> 立体仓库（`mi_storage:asrs_single` / `asrs_double`，`Asrs`，2 巷道 × 8 列 × 4 层：单深 64 / 双深 128 库位，
> 堆垛机按移动距离 + 倒库代价调度、双深优先后排/倒库额外 2 步、存取推存储事件）已完成；
> 冷库（`mi_storage:cold_room` / `cold_panel`，`ColdRoom`：围护封闭空间洪水填充 ≤16384 格、目标温度 -30–10°C 默认 -5°C、
> 每 tick 变 0.1°C、≤4°C 腐烂延缓 0.25 倍）与危险品库（`mi_storage:hazard_store` / `haz_wall`，`HazardRoom`：同围护规则 +
> 危险品分类标记）已完成；料箱穿梭库（`mi_storage:miniload`，`MiniLoad`，1 巷道 × 8 列 × 4 层 = 32 只料箱、
> 每箱 16 件；穿梭车 + 提升机按 `|Δbay|+|Δlevel|` 调度；可跨箱拆分入库/拼箱出库，存取推存储事件）已完成；
> AGV（实体 `mi_storage:agv` + `mi_storage:guide_marker` + PLC `mi_storage:agv_dispatch`：网格轴向路线每 tick 1 格、
> 单堆载货 64 件仅停稳可装卸、32 格内最近 AGV、目标须有导引标记、L 形路线）已完成；S3 清单全部落地。
> G3 证据（`AsrsGateTest`）：20480 库位（8×40×32×2）300 入 + 300 出耗时远低于 5s 且守恒；双深满库 16 托
> 反复取放 50 轮无死锁、`relocate` 移库守恒、剩余全部可取出；空闲休眠：Asrs/MiniLoad 无 ticker、冷库达温后
> 不 dirty、低温空罐 tick=0、RackLogic 成型后 `ctx.idle()`。
> S3 规格补齐：立体仓库默认升级为 2 巷道 × 20 列 × 25 层（单深 1000 / 双深 2000 库位，仍可配至 20480）；
> 堆垛机磨损按存取次数累计（容量 200000，`WearView.Provider` 暴露 `stacker`，模拟不计、读档保留）；
> 已补齐磨损强制停机与扳手维护：`Asrs.wornOut()` 阻断 `insert`/`extract`/`relocate`/`tickTasks`（多格拆分入库在 `WEAR_CAPACITY_STEPS` 精确截断并返还余量，FIFO 队列与暂存保持守恒，`cancelQueue`/`takeOutput` 仍可取出），新增 `Asrs.repair()` + `AsrsBlock` 手持 `mi:wrench` 右键维修并同步 `DisplayRepairable`；`StorageHost.extractableCount` 对齐 `LocTakeCommand` `SIMULATE=1` 与真实取出（磨损/堵塞返回 0 或仅计暂存）。
> 料箱穿梭库默认升级为 2 巷道 × 20 列 × 15 层 = 600 只料箱（规格 500–5000 料箱），每箱 16 件。
> 低温储罐主动保冷（MI 原生 `EnergyPort` 接入）已完成：`CryoTank` 与 `CryoTankBlockEntity` 直接实现公开 `io.github.muxue1230.mi.api.energy.EnergyPort`（`EnergyMedium.ELECTRIC`、`VoltageTier.LV` 400 V、`CurrentType.ANY`），缓冲 `25000 J`、默认保冷功率 `2000 W`（`100 J/tick`），**不暴露 NeoForge FE**（FE 转换由主模组 `mi:grid_tie_converter` 负责）；罐内有液且能量足够时耗焦耳抑制蒸发（`ACTIVE_COOLING=1`），空罐不耗能，能量不足或 `coolingPowerWatts=0` 恢复蒸发；`ControlPoint`/`DataPointProvider` 暴露 `ENERGY`/`ENERGY_CAPACITY`/`COOLING_POWER`/`ACTIVE_COOLING`，`DisplayCooling` 同步驱动 `TankGaugeRenderer` 保冷状态灯，参数进 `tools/balance.json` / `BalancePreset` / `MiStorageConfig`（`cryo_tank.coolingPowerWatts`）。Core `0.8.3` 已直接识别 `EnergyPort`，`CryoTankGameTests` 已通过 `mi:creative_generator → mi:lv_cable → mi_storage:cryo_tank` 真电网联测。
> 立体仓库 FIFO 任务队列 ≤16（`queueStore/queueExtract/tickTasks`，每 tick 处理一个任务，出库产物进 64 件暂存；
  满库入库等待不丢货；存读档/拆除守恒）已完成。
> 球罐超压损毁（来料压力 > 1.6 bar：本次拒收 + 罐内全部泄放计入 VENTED + RUPTURED 损毁态拒收一切来料，
> `repair()` 修复；模拟不损毁；存读档保留）已完成（Core mi-api 暂无压力损毁接口，损毁语义在 Storage 侧实现）。
> G3 性能基线补齐：`docs/perf-baseline.md` 已含 Asrs 20480 库位存档体积（gzip ~10 KB）与反序列化+恢复耗时（~92 ms 平均）
> 及单次存取代理耗时。
> 守恒补齐：大型筒仓控制器拆除时仓内散料按 64/堆经 `QueuedDrops` 分 tick 掉落（`BulkSiloBlock.onRemove` →
> `dropContents`），新增 GameTest 验证 150 沙拆除掉落守恒。
> Asrs / MiniLoad / 驶入式货架拆除掉落同样改走 `QueuedDrops` 分 tick 队列，并各补 1 条拆除掉落守恒 GameTest。
> 料仓（`silo`）与散料堆场（`yard_stake`）拆除掉落同样改走 `QueuedDrops` 分 tick 队列并补守恒 GameTest；
> AS/RS 任务取消守恒：`Asrs.cancelQueue()` 清空队列与暂存并返还其中持有的货物（PLAN 5.5「任务取消」路径），
> `AsrsBlockEntity.cancelQueue()` 暴露；编译期 `-Xlint:deprecation` 0 警告。
> 统一整库宿主：`port.StorageHost` 收敛 Asrs / MiniLoad / LaneRack / BulkSilo / Silo / YardStake 的整库查询与读写，
> 接入 `StorageInventoryProvider`（view/handle）、`WarehouseDirectory` 标签登记/注销与 `LOC_*` 指令族；
> `StorageHostTest` 3 单测 + `StorageHostGameTests` 5 条 GameTest 覆盖。
> 拆除掉落统一：工业箱 / 码垛机服务端掉落也改走 `QueuedDrops` 分 tick 队列（性能红线 7）。
> 单托盘单元设施守恒：分拣器 / 辊筒 / 称重台 / 扫描门拆除时槽内整托经 `QueuedDrops.drop` 掉落；
> 称重台 / 扫描门补注册 `Capabilities.ItemHandler.BLOCK`（`PalletUnitItemHandler`）；`UnitMachineGameTests` 2 条覆盖。
> 工业箱接入库位数据库：`CrateBlockEntity` 登记/注销 `WarehouseDirectory`，`LocSupport` 标签解析增加容器兜底，
> 按标签的 `LOC_*` 指令对工业箱生效；`StorageHostGameTests` 增 1 条覆盖。
> 预留闭环：`StorageHostGameTests.storage_host_reserve_commit_flow` 验证 Core 预留体系
> （reserve/commit/release）经 `StorageInventoryProvider` 对 `StorageHost` 完整生效。
> 货架并入统一宿主：`RackHost extends StorageHost`，货架控制器实现整库接口并推存储事件；
> provider / LocSupport 收敛为单一 `StorageHost` 判定（保留货架 O(1) 快路径）；`StorageHostGameTests` 增 1 条覆盖。
> 数据网络补齐：工业箱/码垛机/分拣器/辊筒/存取口补 `DataPointProvider`，码垛机/分拣器/辊筒/存取口/称重台/扫描门
> 补 `DataLabeled`（标签持久化、LabelItem 可贴）；`DataNetworkGameTests` 1 条覆盖。
> 创造破坏修复：工业箱/码垛机/货架控制器 `playerWillDestroy` 创造模式打 `markContentsDropped()`，
> 修复 onRemove 兜底仍掉内容；`CreativeBreakGameTests` 1 条覆盖（含生存对照）。
> 工业箱端口限速：`CrateBlockEntity implements PortRateLimit.Limited`，新增 `CrateItemHandler` 包 `InvWrapper`
> 按 `ports.itemsPerTick` 限速；`CrateGameTests` 增 1 条覆盖。
> 存取口绑定任意整库宿主：`AccessPortBlockEntity` 邻接拉取从仅 `RackHost` 扩展到 `RackHost` 优先 +
> 任意 `StorageHost`（通用整托/散件入库分支）；`AccessPortGameTests` 增 1 条覆盖。
> 存取口存储事件：货架快路径补推 STORE/RETRIEVE（仓库坐标 = 邻接宿主坐标，模拟不耗令牌）；
> `AccessPortGameTests` 增 1 条覆盖。
> 工业箱满载存读档：`CrateGameTests.crate_full_load_roundtrip` 覆盖 54 槽满载 + 逐槽锁定 + 标签。
> 工业箱漏斗对接：`CrateGameTests.crate_hopper_compat` 覆盖上漏斗推入与下漏斗拉取；
> 新增 `DropProbe` 近邻掉落探针并替换多处宽 AABB 扫描，消除并行用例掉落物串区。
> `loc_summary` 通用容器分支：`LocSummaryCommand` 对 `Container` 目标给出真实容量与 `free`。
> `loc_count` 通用分支：输出 `slots` 统一为占用库位数（与货架/StorageHost 分支口径一致）。
> Asrs / LaneRack 部分入库按实际接受量推 STORE 事件；超堆（>64）按堆上限拆多库位入库并补 `totalCount()`；
> `AsrsTest` / `LaneRackTest` 增拆堆单测，`StorageHostGameTests` 增 `asrs_partial_insert_fires_store_event`。
> 存取口被拒入库不耗令牌：`insertLoose` / `insertPalletUnit` / `insertLooseGeneric` / `insertPalletGeneric`
> 先模拟确认可接受量再扣令牌（无同种托盘、未知 pallet_id、货架/宿主满均不扣）；
> `AccessPortGameTests` 增 `port_rejected_insert_does_not_burn_tokens`。
> 存储事件载荷按单堆上限拆分：新增 `port.StorageEvents`，各宿主与 `EventFiringHandle` 事件推送统一收口；
> `StorageHostGameTests` 增 `silo_large_event_stack_is_split_to_max_stack`。
> ControlPoint 读键统一：新增 `port.StorageControl`（SLOTS/OCCUPIED/FREE/TOTAL/KINDS/COUNT:<item>），
> 各整库宿主补齐 TOTAL/KINDS/COUNT，工业箱与码垛/拆垛机实现 ControlPoint（MODE/LOOSE/PALLET），
> 分拣器/辊筒/称重台/扫描门/存取口补 ControlPoint 数值读键，货架控制器 `countItem/kinds` 走增量汇总表 O(1)；
> `StorageHostTest` 增控制点读键单测；
> G2a 补工业箱闭环：`BasicControllerRuleGameTests` 增 `basic_controller_rule_reads_crate_and_drives_valve`；
> `StorageHostTest` 增 `containerControlKeysReadUniformly`；
> 工业箱能力路径补推存储事件：`CrateItemHandler` 真实入库/出库推 STORE/RETRIEVE（仓库坐标=工业箱），
> `CrateGameTests.crate_hopper_compat` 补事件守恒断言；
> 修复 `RackStorage.extract` 部分取货后 `SummaryTable.locations` 丢失原托库位，`RackStorageTest` 补断言；
> 修复 `MiniLoad` 料箱容量按 `min(binCapacity, item maxStack)` 截断（入库拆箱 + 读档），`MiniLoadTest` 补断言；
> 修复叉车与货架 GUI 上下架绕过事件：新增 `RackControllerBlockEntity.extractPallet/insertPallet`，
> `ForkliftGameTests.forklift_rack_roundtrip` / `RackMenuGameTests` 补 RETRIEVE/STORE 断言；
> 存取口货架快路径补置脏邻接宿主（`markBoundChanged`）；
> `LaneRack.restoreLane` 对超堆栈按堆上限拆槽；`MiniLoad` 增 `countItem/kinds` 直扫料箱，
> `MiniLoad.restore` 超堆栈拆到后续空箱；`Asrs.restore` 超堆栈按堆上限拆到后续空库位；
> 散料 ItemHandler/拆除掉落按物品实际堆叠上限拆分；`Asrs` 任务队列/出库暂存按物品堆叠上限，
> 队列入库任务实际入库补推 STORE 事件（暂存取货由 extract 推 RETRIEVE 不双推）；
> 工业箱 LOC 写指令补事件闭环断言；工业箱 `setItem` 按物品 maxStack 截断；
> 工业箱 GUI 人工点击 / Shift 搬运按容器净变化补推 STORE/RETRIEVE（仅切换锁定不推），
> `CrateGameTests.crate_gui_manual_move_fires_storage_events` 覆盖；
> 码垛/拆垛机能力路径改用 `PalletMachineItemHandler`（托盘槽上限 1，插入按实际可容纳量返回余量，
> 避免同 UUID 多托被 `setItem` 截断吞货），`PalletMachineGameTests.pallet_machine_capability_clamps_pallet_slot` 覆盖；
> 存取口通用宿主整托入库改为按「每次 1 托」扣整托令牌（同 UUID 多托不再绕过整托节流），
> `AccessPortGameTests` 补断言；`loc_put`/`loc_take` SIMULATE 改为一次试算（不再循环重复计入
> 同一份容量/库存），`ContainerInventoryHandle` 空槽按物品 maxStack 填充，`RackStorage.insert`
> 模拟不再重复占用同一空位；`RackStorage` 每托容量改按 `16 × max(1, 物品 maxStack)` 计算
> （`insert`/`topUp` 同口径）；存取口 `count` 邻接 `StorageHost` 时走宿主 `count(filter)`
> （修复 Asrs/驶入式货架跨库位计数漏计）；堆场出料 simulate 改为 `ArchState.predictMoisture`
> 只读预测受潮态（模拟不再改动堵塞状态）；`PalletItem.withPallet` 写入 `MAX_STACK_SIZE=1`
> （满托不可堆叠、空托仍 64）；工业箱 GUI 锁定格判定改用本菜单 `getCarried()`
> （手持物品点击不再被误判空手切锁）；`balance_check.py` 对齐货架每托容量新公式并恢复通过；
> `loc_find` 延迟到首次扫到库位才取整库快照；工业箱 GUI 放置/Shift 搬入超堆物品守恒断言
> （`crate_gui_clamps_to_item_max_stack`）；散料能力 `extractItem` 单次按槽位上限与物品 maxStack
> 截断（料仓/大型筒仓/堆场）；料箱穿梭库能力 `extractItem` 同样按槽位上限与物品 maxStack 截断
> （`MiniLoad.firstStoredItem()`）；存取口能力 `extractItem` 按声明槽位上限截断；称重台红石填充
> 比例按当前托物品满载容量（`PALLET_STACKS × 物品 maxStack`）换算；其余带内容设施
> （立体仓库/料箱库/驶入式与重力货架/料仓/大型筒仓/堆场/称重台/扫描门/辊筒/分拣器）
> 补齐创造模式破坏不掉内容（`contentsDropped` 标记 + 方块 `playerWillDestroy` 判定），
> `CreativeBreakGameTests` 新增 8 类设施创造破坏零掉落断言；大型筒仓拆外壳缩容不再丢存量
> （`SiloStore.restoreKeepingOverflow`，超容量只出不进，新增单测 + `BulkSiloGameTests`
> `bulk_silo_shell_shrink_preserves_contents`）；`SiloBlock`/`BulkSiloBlock` onRemove 补客户端判断；
> 球罐拆外层球壳缩容同样不丢存量（`SphereTank.loadKeepingOverflow`、`receive` room 下限 0，
> 新增单测 + `SphereTankGameTests.sphere_tank_shell_shrink_preserves_contents`）；
> AGV 载货上限改为 `min(64, 物品 maxStack)`（末影珍珠一车 16，读档同口径），新增单测与
> `AgvGameTests` 断言；存取口 `extract` 先模拟探明物品并按物品单堆上限截断（货架/料箱库
> 跨库位不再拼出超堆），`AccessPortGameTests` 补末影珍珠断言；料仓读档改用
> `restoreKeepingOverflow`（容量配置调小后读档不吞存量），`SiloGameTests` 补断言；
> 常压罐/气柜/低温罐补 `loadKeepingOverflow` 与 `receive` 的 `room≥0` 保护（超容量只出不进），
> 三份单测 + `AtmTankGameTests` 补断言；储罐/气柜/球罐 `receive` 统计变化（拒收/溢流/放散）
> 同样置脏，新增 `AtmTankGameTests.atm_tank_rejection_and_contained_overflow_mark_changed`；
> 辊筒/分拣器接入称重台与扫描门（整托可沿辊筒线串过称重台、扫描门），新增 GameTest
> `UnitMachineGameTests.roller_line_passes_through_weigh_and_scan`；
> 冷库/危险品库跨区块围护在区块未加载中止后每 20 tick 重试成型（`EnclosedZone.floodDetailed`，
> 危险品库补 ticker），新增单测；冷库/危险品库接入 Core `RoomApi`（类型登记、成型发布、
> 失效/移除撤回，冷库暴露开尔文温度属性），`ZoneRoomGameTests` 补断言；
> 料仓/大型筒仓结拱时模拟出料与真实一致返回空，新增 `BulkSiloGameTests` 断言；
> 称重台红石比例按台面单元实际容量（托盘 16 堆 / 物料笼 27 堆）换算；
> `PalletRecord` 记录承载容器（托盘/物料笼）与堆数，货架/叉车/存取口/GUI 取放与补货保留
> 物料笼身份及 27 堆容量；存取口整托入库模拟不再改写登记簿容器字段；
> 货架 `insertPallet` 拒绝同 UUID 重复上架（`hasPallet`），存取口重复 UUID 整份退回且
> 不耗整托令牌，登记簿 `update` 移到插入成功后；货架 GUI 网格客户端同步显示、按记录容器物化
> （物料笼显示笼）、客户端汇总/页数同步；分拣规则长度/距离校验、货架取货先取后发原子化；
> 分拣器右键打开 GUI 且规则/标签经更新包同步客户端；工业箱/码垛机打开菜单补写附加坐标；
> 工业箱锁定格经更新包同步客户端（`getUpdateTag` 携带锁定表与槽内容，`setLock` 触发更新包）
> 且 `CrateScreen` 对锁定槽位描金色边框；辊筒从上游辊筒拉取要求其 `progress >= 1.0`
> （修复辊筒链被下游空辊筒即时拉走、慢速档在途时间失效）；扫描门过滤规则 GUI
> （`ScanGateRuleHandler` / `SetScanFilterPayload` / `ScanGateMenu` / `ScanGateScreen`，
> 右键打开、服务端校验、更新包同步规则）；冷库 `ControlPoint.writeControl("TARGET_C", …)`
> 支持 -30..10°C 设定目标温度；四类储罐方块支持空桶装罐 / 流体桶倒入（`TankBucketInteraction`）；
> 危险品库分类 GUI（`HazardClassHandler` / `SetHazardClassPayload` / `HazardStoreMenu` / `HazardStoreScreen`，
> 右键打开、更新包同步、数据点 `hazard_class`）；消除两条 GameTest 跨运行残留抖动
> （托盘方块实体先清空气再放、分拣器/辊筒摆前清残留单元、用例自清掉落物；连续两次 123 全绿）；
> 冷库目标温度 GUI（`ColdRoomTargetHandler` / `SetColdRoomTargetPayload` / `ColdRoomMenu` / `ColdRoomScreen`）；
> 创造页签 `mi_storage:storage` + AGV 生成物品 `mi_storage:agv_spawn_egg`（含生成物品贴图/模型）；
> 33 个可放置方块战利品表（破坏掉落自身，托盘/物料笼走自定义掉落）；
> 叉车/AGV 占位实体渲染（`PlaceholderBoxRenderer`）+ `agv.png`；GameTest 每次跑前清 `run/world`、
> 清理跨用例/跨运行残留（`CreativeBreakGameTests`/`MiniLoadGameTests`/`LootTableGameTests`）；
> 叉车骑乘改为真实断言 `forklift_player_can_ride`（mock 玩家，`FakePlayer` 不能骑乘）；
> 四个配置界面打开即聚焦输入框 + Enter 提交；冷库/危险品库待区块加载重试改指数退避；
> `gen_manual.py` 新增「交互与界面」章节并重新生成 `docs/MANUAL.md`；
> 托盘/物料笼物品提示（容量 + 满托金色已装载），`PalletGameTests.pallet_tooltip_shows_capacity_and_loaded`；
> 球罐损毁态玩家修复路径（手持 Core 扳手 `mi:wrench` 右键控制器清除 RUPTURED），
> `SphereTankGameTests.sphere_tank_wrench_repairs_rupture`；
> 冷库/危险品库 `Room.contains` 改为按洪水填充逐格成员精确判定（`EnclosedZone.Result.interior`），
> 新增单测 `interiorObstacleExcludedFromContains` 与 GameTest `cold_room_room_view_contains_only_interior_cells`；
> 数据点补齐（储罐温度/压力参数、散料容量、立体库维度、存取口速率、称重/扫描门状态）并新增
> `DataNetworkGameTests.tanks_and_bulk_hosts_expose_control_parity_data_points`；
> 大型筒仓结拱可由邻接通电振动器疏通（`BulkSiloBlockEntity.vibrate()`），
> 新增 GameTest `bulk_silo_vibrator_clears_jam`；
> 大型筒仓/球罐读档遇未加载区块改指数退避重试（`awaitingChunks` + `getTicker`，与冷库/危险品库同策略）；
> 常压储罐防火堤校验同样补 `awaitingChunks` 退避重试（`AtmTankBlockEntity.revalidateBerm` + `getTicker`），
> 且扫描不完整时不改写存档的 `contained` 判定；
> 四个设置类 payload 被拒时动作栏提示 `message.mi_storage.setting_rejected`，新增设置校验 GameTest；
> 四个设置界面按钮/标签改为 `gui.mi_storage.*` 语言键（en/zh_cn 均有）；
> 贴标签与部分拆垛重建 `PalletRecord` 时保留物料笼的 `container` / `capacityStacks`；
> 称重台/扫描门补红石端到端 GameTest（相邻比较器实读模拟输出），AGV 路线用例改条件等待；
> 叉车可拾放地面上的托盘/物料笼方块（`pickFrom`/`placeInto` 新增 `PalletBlockEntity` 与空位分支，保留 `pallet_id`）
> 及码垛机/拆垛机托盘槽（拆垛机可放可取、码垛机只出不进），新增 GameTest `forklift_picks_and_places_ground_pallet_blocks`
> 与 `forklift_picks_and_places_pallet_machine_slot`，手册补叉车行与交互说明；
> 叉车/AGV 覆写 `isPickable()` 可被右键选中，叉车普通右键骑乘、潜行+右键上下架，AGV 右键人工装卸
> （新增 GameTest `forklift_interact_rides_and_sneak_uses_blocks`、`agv_player_interact_loads_and_unloads_cargo`）；
> 生成 `mineable/pickaxe`（全部机器/结构方块）与 `mineable/axe`（木托盘）方块标签，
> 新增 GameTest `all_storage_blocks_have_mining_tool_tag`；
> 新增 GameTest `forklift_rides_along_rider_facing`（骑乘驱动实际位移验证）；
> 新增叉车/AGV 存读档保留载货与生成物品 GameTest（`forklift_save_load_keeps_pallet`、
> `forklift_spawn_item_spawns_entity`、`agv_save_load_keeps_cargo_and_position`）；
> 手册交互表补码垛机/拆垛机、存取口、称重台并重生成；手册辊筒行对齐实际输送行为；
> 修复 GUI 槽位规则被原版 `Slot.mayPlace` 绕过（`AbstractStorageMenu.addStorageSlots` 委托 `canPlaceItem`），
> 新增 GameTest `pallet_machine_gui_quickmove_and_slot_rules`、`crate_gui_locked_slot_rejects_other_items`；
> 修复 `RackMenu` 取整托只查主背包 36 格（不占盔甲/副手槽）；
> 新增 `GuiOpenGameTests` 覆盖 10 个 GUI 方块空手右键入口与 MenuProvider `createMenu` 槽数；AGV 路线测试显式 tick 去抖动；
> 新增 `pallet_block_save_load_keeps_id_and_record`；10 处拆除/破坏掉落断言改 `waitUntil` 去抖动；手册补挖掘工具标签说明；
> 新增 `rack_menu_paging_maps_grid_and_clamps`（货架界面翻页映射与夹取）；手册货架行注明 interim 128 库位现状；
> `mi-api 0.9.0` / Core `0.8.2` 集成与清理收口：
> 四类储罐（`atm_tank`/`gas_holder`/`cryo_tank`/`sphere_tank`）逻辑层 `dismantle(DropSink)` 经 `DropSink.fluid(TemperedFluid)`
> 移交流体并在加载器侧接入 `TankDropSink`（液体罐生存破坏外泄至多 8 格流体源并清空，含 `SphereTankBlockEntity`
> 未成型 pending-NBT 存量物化拆除与 `FluidState.createLegacyBlock().isAir()` 护栏；气柜生存拆除仅放散；
> 四类储罐创造破坏零外泄；`TankDismantleGameTests` 3 条全过）；
> 多方块货架通过 `MultiblockRackLookup`（`StructureApi.structureAt`/`logicAt`）按成员或控制器解析已成型 `RackLogic`，
> `RackLogic` 补 `onResumed`（不调 `markDirty`）与 `writeDataPoints`（未成型发射 5 个 `0L`），
> `newController` 换型继续延后至 `mi-api` 为控制器开放 `ControlPoint`/`DataPointProvider`/自定义 GUI 钩子（避免破坏现有控制器/菜单/存读档兼容）；
> 16x16 工业风像素材质 + 3D 方块/实体模型（`tools/gen_assets.py --art/--data/--all`、受 `-ForcePlaceholders` 保护的 `gen-placeholder-assets.ps1`）、
> 全项目四阶段 CI 加固（`tools/ci_check.py`）、GameTest 15 处 `StorageApi.removeListener` 与 15 个文件 `rel 1..5`/纵向分层隔离全部收口；
> 绿基线 234 单测（40 类）+ 172 GameTest + `balance_check.py` + 四阶段 `ci_check.py`。
> 最新轮次（Survival 配方/研究树、世界内渲染/客户端同步、`mi-api 0.9.0` 多方块交互与储罐状态读数、CI 加固）：
> - 生存合成配方与完整 11 主题 MI 研究树：`tools/gen_storage.py` 生成全部 38/38 个注册物品的 `data/mi_storage/recipe/*.json` 与 11 个阶段研究主题 `data/mi_storage/mi/research/*.json`（覆盖全部 38 物品、0 重复解锁，`RecipeAndResearchGameTests` 2 条覆盖）；
> - 世界内货物 / 液位 / 堆垛机渲染与客户端实时同步：新增 `UnitLoadBlockEntityRenderer`（`PALLET`/`ROLLER`/`SORTER`/`WEIGH_SCALE`/`SCAN_GATE`）、`TankGaugeRenderer`（四类储罐四面工业视镜 + 球罐成型/损毁 LED）、`AsrsStackerRenderer`（库容条、动态堆垛车滑块、磨损/队列 LED），升级 `ForkliftRenderer`/`AgvRenderer` 渲染载货；10 个 BE 实现轻量纯展示 `getUpdateTag` + `handleUpdateTag` + `onDataPacket`（`CryoTank` 节流、`Asrs` 变更检测、不污染存档 NBT、清标签/称重台清单元正确复位）；`ForkliftEntity`（`DATA_CARGO`/`DATA_CARGO_ITEM`/`DATA_CARGO_FILL`）与 `AgvEntity`（`DATA_CARGO`）同步实体数据（`ClientSyncGameTests` 3 条覆盖）；
> - `mi-api 0.9.0` 多方块货架与储罐体验对齐：`MultiblockRackLookup.extractPallet`/`insertPallet` 接入 `ForkliftEntity` 与 `RackBayBlock.useItemOn`（支持多方块 `rack_bay` 直接整托/散件入库及叉车取放），新增 `TankStatusHelper` 接入四类储罐方块空手右键动作栏状态读数（`TankStatusAndMultiblockGameTests` 2 条 + `MultiblockRackLookupTest` 1 条新增单测覆盖）；
> - 生成器与 CI 加固：`tools/gen_assets.py` 补齐 11 个研究主题与 4 个储罐状态本地化键（en/zh 各 87 键），`tools/gen_manual.py` 同步生成 `docs/MANUAL.md`，`tools/ci_check.py` 扩展配方/研究 100% 覆盖、配方环路可接地校验、`%s` 本地化占位符一致校验与 `handleUpdateTag`/`onDataPacket` 配对静态校验。

## 4. 设施与阶段映射

| 设施 | 时代 | 阶段 | 关键约束 |
|---|---|---|---|
| 工业箱（铁/钢/不锈钢） | T1 | S1 | 单方块 54/81/108 堆；单物品锁定格 |
| 物料笼与托盘 | T1 | S1 | 可放置物品；托盘 16 堆 / 笼 27 堆；**一托一物** |
| 托盘货架 | T1 | S1 | 多方块可加段；每库位 1 托盘；叉车或人工 |
| 散料堆场 | T1 | S1 | 标桩圈地；1 m³ = 4 堆；雨淋湿度**配置默认关** |
| 料仓 + 振动器 | T2 | S1 | 3×3×6 ≈200 m³；顶进底出；结拱堵塞 |
| 辊筒输送线 / 托盘叉车 | T1 | S1 | 单方块输送（LINK 站链）；叉车为可驾驶实体 |
| 码垛机/拆垛机、分拣器、称重台/扫描门 | T2 | S1 | 散件↔整托；托盘级分拣；读内容与标签产信号 |
| 筒仓 | T3 | S2a | 直径 5–9、高 8–24；通风（Food 可选） |
| 驶入式/重力货架 | T3 | S2a | 高密度；FIFO/LIFO 由结构决定 |
| 常压立式储罐 | T2 | S2a | 100–3000 m³；**防火堤**否则泄漏外溢 |
| 气柜 | T3 | S2a | 500–5000 m³；恒压削峰 |
| 仓储信息系统 | T2–T5 | S1→S2a | 标签/扫描器→库位数据库/汇总表 |
| 自动化立体仓库 | T4 | S3 | 1000–20000 库位；巷道 1–8、长 8–40、高 6–32；堆垛机为**控制器渲染动件非实体**，按存取次数磨损（磨完停机、手持 `mi:wrench` 维修）；FIFO 队列 ≤16 |
| 料箱穿梭库 | T4 | S3 | 500–5000 料箱；穿梭车+提升机 |
| 冷库 / 危险品库 | T4 | S3 | 围护封闭空间；成型时**洪水填充 ≤16384 格**，之后只监听围护变化 |
| 球罐 | T4 | S3 | 直径 9–15；压力上限+安全阀，超压按 Core 规则损毁 |
| 低温储罐 | T4 | S3 | 200–2000 m³；接入 FE（10000 FE 缓冲、`40 FE/t` 主动保冷抑制蒸发，空罐休眠），无电持续蒸发损耗 |
| AGV | T5 | S3 | 实体+地面导引标记；路线任务由 PLC 下达 |

## 5. 架构与工程规约

### 5.1 仓库与模块
```
mi-storage/            独立仓库
├─ mi-storage/         vanilla-only 逻辑模块（只 import mi-api + 原版 MC）
└─ mi-storage-neoforge/ 加载器胶水：注册、能力、payload、BER、GUI、GameTest、打包
```
依赖单向；逻辑模块用 MDG Vanilla 模式（`neoFormVersion`），为二期 Fabric 留路。
**禁止 import 任何 Core 实现包**（`mi.core` / `mi.logistics` / `mi.machines` …）。

### 5.2 API 接入点（经 `MiApi` 取实现）
| 用途 | 入口 |
|---|---|
| 注册设施逻辑 | `MiApi.structures().registerLogicType(id, factory)` |
| 整库库存暴露 | `MiApi.inventory().registerProvider(priority>0, provider)` |
| PLC 指令 | `MiApi.plc().registerCommand(cmd)`；计费 `PlcApi.inventoryCost(slots)` |
| 存储条件/事件 | `MiApi.storage().registerCondition(...)` / `fire(StorageEvent)` |
| 装模标记 | `MiApi.Internal.markStorageInstalled()` |
| 端口识别 | 方块实现 `PortBlock`；BE 实现 `ItemEndpoint`/`FluidEndpoint` + `PortRateLimit.Limited` |
| 数据网络 | BE 实现 `DataLabeled` + `DataPointProvider` |
| 磨损 | 逻辑实现 `WearView.Provider` |
| 拆除掉落 | `DropSink.itemQueued(stack)` |

### 5.3 数据与数值规约
- 内部整数定点：**0.1 K / Pa / J / mB / tick**；JSON 写摄氏、bar。换算走 `Units`（`CUBIC_METER_MB=1000`、`STANDARD_STACK=64`、`INGOT_MB=144`、`ATMOSPHERE_PA`）。
- 结构定义 `data/mi_storage/mi/structure/*.json`，容量/吞吐/速度/耗能写 `parameters`；配方 `mi:process`。
- **数值改生成脚本再重跑，不手改生成的 JSON**（照 Core `gen_mvp.py`/`balance_check.py`/`gen_manual.py` 规约）。
- 数值三档（原始 / MI 平衡 / 自定义）覆盖容量、吞吐、存取速度与 S3 低温罐保冷额定功率（`cryo_tank.coolingPowerWatts`，写进 `tools/balance.json` / `BalancePreset` / `MiStorageConfig`）。
- 复用 Core 配置键，不另起一套：`ports.itemsPerTick=64`、`ports.fluidPerTick=1000`、`drops.stacksPerTick=8`、`plc.scanPeriodTicks=10`、`plc.budgetPerScan=1024`。
- 批次存托盘登记簿，**不写进所含物品 NBT/组件**；满托物品只带托盘 UUID。

### 5.4 性能红线
1. 库位内容存控制器索引，**不为每库位建方块实体**；2 万库位仍只有 1 个控制器 tick。
2. 控制器只在有任务时 tick，空闲 `ctx.idle()` 休眠，由端口或 PLC 唤醒。
3. 不做每 tick 全扫描：结构校验仅成型/成员变动；库房体积校验仅围护变动。
4. 保留物品→数量+库位列表的**汇总表**，存取时增量更新。
5. 客户端只同步视野内库位/单元轻量展示摘要（`DisplayItem`/`DisplayFill`/`DisplayFluid`/`DisplayFormed`/`DisplayRuptured`/`DisplayQueue`/`DisplayWorn`/`DisplayStep`/`DisplayCooling`/`DisplayRepairable`），不同步数量批次进物品 NBT、不将展示字段写入磁盘 `saveAdditional`，远距离/大库仅传汇总与动画状态。
6. 区块未加载不运行、库存不变；跨区块以控制器所在区块为准。
7. 拆除库存全掉，合并满堆 + 分 tick 生成。

### 5.5 守恒与安全
**守恒不变量**：任意操作序列下「库位 + 在途 + 端口」总量不变。
必须覆盖四条路径：双深移库、任务取消、结构失效、控制器破坏。

## 6. 兼容与联动
- 存取端口经 `Capabilities.ItemHandler.BLOCK` / `FluidHandler.BLOCK` 暴露（**C0**），其他模组物流可直接对接，吞吐受端口上限约束。
- 与 AE2 / Refined Storage 只做 C0/C1 端口对接，**不做网络互通**，不限制共存。
- 可选联动（对方安装才启用）：Food（冷库/筒仓温控通风）、Chemistry（危险品分区、危险流体类别）、Nuclear（屏蔽库位）、Guns/Artillery（弹药库）、Infrastructure（大型机械存取堆场）、Aviation/Aerospace（料箱配送）。

## 7. 风险与待决

| # | 项 | 处理 |
|---|---|---|
| 1 | PLC 事件与执行器（S2b） | ✅ Core `0.8.2` + `mi-api 0.9.0` 已打通：`PlcCommand` 由 `WorldIo` 分发，`StorageApi.fire` 自动转发为 `PlcEvent`，扫描门经 `PlcApi.postEvent` 推自定义事件 |
| 2 | `DropSink.fluid` 压力/纯度与储罐拆除清理 | ✅ `mi-api 0.9.0` 已提供 `DropSink.fluid(TemperedFluid)`；四类储罐已接入 `dismantle(DropSink)` + `TankDropSink`（液体封顶 8 格外泄、气柜放散、创造零外泄） |
| 3 | 低温流体走 Core 管道冻结 | 低温罐直连端口或自带保温输送（S3 设计约束） |
| 4 | GUI 全自建 | S1 工作量已计入；已收口 `AbstractStorageScreen`/`AbstractStorageMenu` 基类复用 |
| 5 | 2 万库位上限（设计稿待确认 #6） | `AsrsGateTest` 与 `docs/perf-baseline.md` 已实测 20480 库位达标 |
| 6 | 满托物品数据载体 | 按 UUID 组件 + 中央登记簿实现；边界封装于 `PalletRegistry` |
| 7 | API pre-1.0 演进与 `newController` 差异 | 当前锁 `mi-api 0.10.0` / Core `0.8.3`；`StructureApi.newController` 尚缺 `ControlPoint`/`DataPointProvider`/自定义 GUI 钩子，C1 通过 `MultiblockRackLookup`（`structureAt`/`logicAt`）+ `RackLogic.onResumed`/`writeDataPoints` 先行集成，保留 `RackControllerBlockEntity` 直到 `mi-api` 补齐钩子 |

## 8. 派发与验收规约（dsh）
- **粒度**：一个工作包 WP = 一个 PR；WP 内「测试先行 → 实现 → 验收」三步回报。
- **DoD**：代码合并 + 对应测试全绿 + 不破坏既有测试 + 更新 CHANGELOG/README + 数值经生成脚本。
- **验证**：逐模块 `gradlew :mi-storage:test`、`:mi-storage-neoforge:runGameTestServer`（Gradle 9.2.1 全量 test 会卡，用 `tools/test-modules.ps1`）。
- **禁止**：改 Core 仓库；import Core 实现包；手改生成 JSON；每库位建 BE；内置 WMS 策略；混装托盘。

## 9. 文档与工具链
`docs/PLAN.md`（本件）、`docs/PLAN-NOW.md`、`CHANGELOG.md`、`tools/gen_storage.py`（结构/配方生成）、`tools/gen_assets.py`（16x16 美术/3D 模型与战利品/标签/语言生成）、`tools/gen_manual.py`、`tools/balance_check.py`、`tools/ci_check.py`（四阶段全项目 CI 校验）、`tools/test-modules.ps1`。