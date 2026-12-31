# MI: Storage 手册（S1–S3）

> 本文件由 `tools/gen_manual.py` 依据 `tools/balance.json` 生成，**勿手改**；
> 改数值请改 `tools/balance.json` 后依次重跑 `gen_storage.py`、`gen_manual.py`、`balance_check.py`。

## 1. 设施一览（S1–S3）

| 设施 | 方块 / 物品 ID | 关键行为 |
|---|---|---|
| 工业箱（铁/钢/不锈钢） | `mi_storage:industrial_crate_iron` / `_steel` / `_stainless` | 54 / 81 / 108 槽；单物品锁定格；`DataLabeled` |
| 托盘 / 物料笼 | `mi_storage:pallet` / `mi_storage:cage` | 可放置；托盘 16 堆 / 笼 27 堆；一托一物，满托带 `pallet_id` UUID 组件；人工：手持散件右键方块装货、空手右键卸一组、潜行空手右键收回成物品（保留 pallet_id） |
| 托盘货架 | `mi_storage:rack_controller` + `mi_storage:rack_bay` | 多方块（1–16 段，每段 8 库位；`rack_bay` 为结构段占位）；库位索引在控制器；当前 interim 控制器固定 128 库位（保留至 `mi-api` 为 `newController` 开放 `ControlPoint`/自定义 GUI 钩子），同时通过 `MultiblockRackLookup`（`StructureApi.structureAt`/`logicAt`）按成员或控制器解析已成型多方块 `RackLogic`（支持 `rack_bay` 右键整托/散件入库及叉车整托取放）；整库经 `InventoryProvider`(10) 暴露 |
| 存取口 | `mi_storage:access_port` | 邻接拉取货架；未绑定关闭；整托/散件分流；`TokenBucket` 限速；人工：手持物品右键送入相邻宿主、空手右键取出一组、潜行空手右键切换进料口/出料口 |
| 辊筒输送线 | `mi_storage:roller` | 单方块单元级输送：每 tick 前进配置格数，朝前推给相邻辊筒/分拣器/存取口/称重台/扫描门，空位从后侧上游拉取；人工：手持整托右键放上、空手右键取回 |
| 分拣器 | `mi_storage:sorter` | 按 `label:<子串>` / 物品 id 分向；界面配置规则；人工：手持整托右键放上、潜行空手右键取回 |
| 称重台 / 扫描门 | `mi_storage:weigh_scale` / `mi_storage:scan_gate` | 称重台红石=填充比例；扫描门读内容/标签，命中过滤发红石脉冲并经 `PlcApi.postEvent` 推送 PLC 事件（`EVENT_SCAN_MATCH=10`）；人工：手持整托右键放上、空手右键取回（扫描门潜行空手右键） |
| 料仓 + 振动器 | `mi_storage:silo` / `mi_storage:vibrator` | 顶进底出；200 m³ × 4 堆/m³；结拱堵塞，通电振动器疏通（料仓与大型筒仓）；人工：手持散料右键倒入、空手右键铲出一组 |
| 散料堆场标桩 | `mi_storage:yard_stake` | 两根同高对角标桩圈地（单边 ≤ 64 格，每格 1 m³ = 4 堆）；顶倒侧铲；雨淋湿度默认关；人工：手持散料右键倒入、空手右键铲出一组 |
| 码垛机 / 拆垛机 | `mi_storage:palletizer` / `mi_storage:depalletizer` | 16 散件槽 + 1 托盘槽；16 堆 = 1024 个 ↔ 整托；拆完回收空托 |
| 标签物品 | `mi_storage:label` | `label_text` 组件或铁砧重命名；右键贴到工业箱 / 货架控制器 / 托盘记录；空白清除 |
| 仓储信息系统（S2a/S2b） | `mi_storage:loc_query` / `loc_summary` / `loc_count` / `loc_find` / `loc_reserve` / `loc_commit` / `loc_release` / `loc_put` / `loc_take` | PLC 指令族（带 schema，支持 X/Y/Z、`pos` 或 `LABEL` 经库位数据库解析）；`loc_put`/`loc_take` 为世界内写指令（支持 `SIMULATE` 试算）；真实存取推送 `StorageEvent(STORE/RETRIEVE)` 并自动转发为 PLC 事件（支持 `StorageApi.removeListener` 注销）；货架/料仓/堆场等实现 `ControlPoint` |
| 常压储罐 + 防火堤（S2a） | `mi_storage:atm_tank` / `mi_storage:berm` | 单罐单液；容积 500 m³（范围 100–3000）；常压 1 atm，额定 1.2 bar 超压拒收；满罐溢流无堤外泄、成环防火堤拦截（半径 ≤ 8，同层或下一层）；生存拆除外泄至多 8 格流体源（不足 1 桶余量损失），创造拆除零外泄；`ControlPoint` |
| 气柜（S2a） | `mi_storage:gas_holder` | 单柜单气；容积 1000 m³（范围 500–5000）；恒压 1.0 bar 削峰，低于设定压力拒收、满柜超出放散；生存拆除气体直接放散（不放液体方块）并清空，创造拆除零放散；`ControlPoint` |
| 大型筒仓（S2a） | `mi_storage:bulk_silo` / `mi_storage:silo_shell` | 控制器 + 外壳围成圆柱筒仓：外径 5–9、高 8–24；容量 = 净截面 × 高度 × 每 m³ 堆数 × 64；外壳增删时校验成型；细粉结拱由邻接通电振动器疏通；人工：成型后手持散料右键倒入、空手右键铲出一组；`ControlPoint` |
| 驶入式 / 重力货架（S2a） | `mi_storage:drive_in_rack` / `mi_storage:gravity_rack` | 多巷道高密度：4 巷道 × 深度 8 = 32 托盘库位；FIFO/LIFO 由结构（方块类型）决定：驶入式后进先出、重力式先进先出；人工：手持整托右键入库、空手右键出库；`ControlPoint` |
| 低温储罐（S3） | `mi_storage:cryo_tank` | 大容量单液：容积 500 m³（范围 200–2000）；接入 MI 原生 `EnergyPort` 保冷（LV 400 V、`CurrentType.ANY`，缓冲 25000 J，有液时消耗 2000 W / 100 J/tick 主动保冷抑制蒸发，空罐不耗能；不暴露 FE，外部 FE 互通由主模组并网变流器负责）；无电时按 1.0 ‰/s 持续蒸发（累计 BOILED_OFF）；生存拆除外泄至多 8 格流体源（不足 1 桶余量损失），创造拆除零外泄；`ControlPoint` |
| 球罐（S3） | `mi_storage:sphere_tank` / `mi_storage:sphere_shell` | 球心控制器 + 球壳：外径 9–15，容量 = 净容积 m³ × 1000 mB；接入 `VesselSafety`：来料压力 > 安全阀设定压力泄放 10%（VENTED）；> 设计压力上限则本次拒收 + 罐内全部泄放 + 损毁态（RUPTURED，拒收一切来料，手持扳手 `mi:wrench` 右键控制器修复）；生存拆除（含未成型 pending-NBT 存量）外泄至多 8 格流体源并清空，创造拆除零外泄；`ControlPoint` |
| 立体仓库（S3） | `mi_storage:asrs_single` / `mi_storage:asrs_double` | 堆垛机调度 2 巷道 × 20 列 × 25 层：单深 1000 库位 / 双深 2000 库位；双深优先后排、取后排倒库额外计 2 步；堆垛机磨损容量 200000 次存取（`WearView.Provider`），磨完后暂停入/出/移库与队列推进（保留队列不丢货），手持 `mi:wrench` 右键修复；FIFO 任务队列 ≤16（出库产物进暂存）；人工：手持物品右键入库、空手右键出库；`ControlPoint` |
| 冷库（S3） | `mi_storage:cold_room` / `mi_storage:cold_panel` | 围护封闭空间（洪水填充 ≤16384 格，最少 8 格），成型/围护变动时校验；目标温度 -30–10°C（默认 -5°C），每 tick 变 0.1°C；≤4°C 腐烂延缓 0.25 倍；`ControlPoint` |
| 危险品库（S3） | `mi_storage:hazard_store` / `mi_storage:haz_wall` | 围护封闭空间（洪水填充 ≤16384 格，最少 8 格），成型/围护变动时校验；记录危险品分类标记供可选联动；`ControlPoint` |
| 料箱穿梭库（S3） | `mi_storage:miniload` | 2 巷道 × 20 列 × 15 层 = 600 只料箱（规格 500–5000 料箱），每箱 16 件；穿梭车 + 提升机按距离调度，可跨箱拆分入库/拼箱出库；人工：手持散件右键入库、空手右键取出一组；`ControlPoint` |
| 叉车（S1） | 实体 `mi_storage:forklift` | 汽车式骑乘驾驶（W 前进 / S 刹车与倒车 / A·D 转向，不跟鼠标视角乱转；具备重力、墙体阻挡与 0.6 格爬半砖）；单槽载 1 托；骑乘时按 R 取放车头前方 1–2 格整托（按当前门架层高优先搜索），按 V 循环升降门架（0/+1/+2 格，动态伸缩渲染）；下车潜行+右键仍可从紧邻方块取放整托；非骑乘左键敲拆回收叉车（生存返还生成物品，所载整托一律守恒掉落） |
| AGV（S3） | 实体 `mi_storage:agv` + `mi_storage:guide_marker` | 实体沿地面网格路线每 tick 走 1 格（相邻航点须同 x 或同 z，车体随行进方向自动转向）；单堆载货 64 件、仅停稳可装卸，顶部举升平台实时渲染同步载货；PLC `mi_storage:agv_dispatch` 向最近 AGV 下达前往导引标记格的路线任务；玩家左键敲拆可回收（生存返还生成物品，无论是否行驶中载货一律守恒掉落） |

> 挖掘工具：全部机器与结构方块带 `mineable/pickaxe` 标签（镐加速），木托盘带 `mineable/axe`（斧加速）。

## 2. 数值总表

### 容量与换算

| 项 | 数值 |
|---|---|
| 标准堆叠 | 64 个/堆 |
| 铁 / 钢 / 不锈钢工业箱 | 54 / 81 / 108 槽 |
| 托盘容量 | 16 堆 = 1024 个 |
| 物料笼容量 | 27 堆 = 1728 个 |
| 货架每段库位 / 最大段数 | 8 / 16 |
| 料仓容积 / 每 m³ 堆数 | 200 m³ / 4 堆/m³ |
| 常压储罐容积 / 额定压力 | 500 m³（100–3000）/ 1.2 bar |
| 气柜容积 / 设定压力 | 1000 m³（500–5000）/ 1.0 bar |
| 低温储罐容积 / 蒸发率 / 保冷功率 | 500 m³（200–2000）/ 1.0 ‰/s / 2000 W（100 J/tick，缓冲 25000 J） |
| 球罐外径 / 压力上限 / 安全阀 | 9–15 格 / 1.6 bar / 1.3 bar |
| 立体仓库巷道 / 列 / 层 | 2 / 20 / 25（单深 1000 库位，双深 2000 库位） |
| 立体仓库堆垛机磨损容量 | 200000 次存取（每次真实入库/出库/移库 +1，模拟不计） |
| 立体仓库任务 FIFO 队列 | 上限 16 个任务（每 tick 处理一个，出库产物暂存 64 件） |
| 冷库 / 危险品库洪水填充 | 上限 16384 格 / 下限 8 格（仅成型/围护变动时校验） |
| 料箱穿梭库巷道 / 列 / 层 / 箱容量 | 2 / 20 / 15 / 16 件（共 600 箱） |
| AGV 载货容量 / 派发搜索半径 | 64 件 / 32 格 |
| 大型筒仓外径 / 高度 | 5–9 格 / 8–24 层（容量随净截面 × 高度） |
| 驶入式/重力货架 | 4 巷道 × 深度 8（32 托盘库位，LIFO/FIFO 由方块类型决定） |
| 堆场单边上限 | 64 格（64×64 = 4096 m³） |
| 货架单次存取耗时（`access_ticks`） | 20 tick |

### 物流与环境

| 项 | 原始（raw） | MI 平衡（balanced，默认） |
|---|---|---|
| 辊筒速度（格/tick） | 0.1 | 0.05 |
| 分拣器速度（格/tick） | 0.1 | 0.05 |
| 存取口散件吞吐（个/tick） | 64 | 64 |
| 存取口整托吞吐（托/tick） | 1 | 1 |
| 拆除掉落限速（堆/tick） | 16 | 8 |
| 料仓环境湿度（%） | 0 | 0 |
| 堆场雨淋湿度（%） | 0 | 0 |
| 低温储罐蒸发率（‰/s） | 2.0 | 1.0 |
| 低温储罐保冷功率（W） | 2000 | 2000 |

> 耗能：S1 设施无耗能设备；S3 低温储罐接入 MI 原生 `EnergyPort`（J / W，LV 400 V，`CurrentType.ANY`，空罐休眠不耗能）；不暴露 FE，外部 FE 互通由主模组 `mi:grid_tie_converter` 负责。

## 3. 数值三档预设

配置键 `balance.preset`：

- `raw`（原始）：未做 MI 平衡折减的设计值（物流更快、掉落限速更宽）；
- `balanced`（MI 平衡，**默认**）：辊筒/分拣器折半、拆除掉落限速折半，对齐 Core 慢速档与 tick 预算；
- `custom`（自定义）：忽略内置表，读取下列独立配置键。

| 配置键（`serverconfig/mi_storage-server.toml`） | 默认 | 说明 |
|---|---|---|
| `balance.preset` | `balanced` | 数值三档：`raw` / `balanced` / `custom` |
| `crates.ironSlots` / `steelSlots` / `stainlessSlots` | 54 / 81 / 108 | 工业箱槽数（仅 custom） |
| `roller.blocksPerTick` | 0.05 | 辊筒每 tick 格数（仅 custom） |
| `sorter.blocksPerTick` | 0.05 | 分拣器每 tick 格数（仅 custom） |
| `ports.itemsPerTick` / `palletsPerTick` | 64 / 1 | 存取口吞吐（仅 custom） |
| `silo.capacityCubicMeters` / `humidityPercent` | 200 / 0 | 料仓容积与湿度（仅 custom） |
| `yard.rainHumidityPercent` | 0 | 堆场雨淋湿度，0=关（仅 custom） |
| `drops.stacksPerTick` | 8 | 拆除掉落每 tick 最多堆数（仅 custom） |
| `atm_tank.capacityCubicMeters` / `maxPressureBar` | 500 / 1.2 | 常压储罐容积与额定压力（仅 custom） |
| `gas_holder.capacityCubicMeters` / `pressureBar` | 1000 / 1.0 | 气柜容积与恒压设定（仅 custom） |
| `cryo_tank.capacityCubicMeters` / `boilOffPermillePerSecond` / `coolingPowerWatts` | 500 / 1.0 / 2000 | 低温储罐容积、蒸发率与保冷功率（仅 custom） |

## 4. 交互与界面（S1–S3）

| 对象 | 操作 |
|---|---|
| 工业箱 | 右键打开；仓储区最多显示 6 行（54 槽），钢箱（9 行）/不锈钢箱（12 行）在右侧显示**滚动条**，滚轮或拖动滑块查看其余行；空手点击槽位切换**单物品锁定**（锁定格只收同种物品，界面金框标示）；锁定表随方块更新包同步客户端 |
| 托盘货架控制器 / 货架段 | 控制器右键打开：左侧插入槽放满托物品顺库位序入库（或手持整托直接右键控制器入库）；右侧 54 格/页只读网格点击取出；上一页/下一页按钮翻页；背包放不下时拒绝取出；已成型多方块 `rack_bay` 支持直接右键入库：手持带 `pallet_id` 整托整托上架，手持散件经 `ManualIO` 填充同种托盘 |
| 托盘 / 物料笼物品 | 物品提示显示容量（托盘 16 堆 / 1024 个，物料笼 27 堆 / 1728 个）与人工操作提示；带 `pallet_id` 的满托额外显示金色「已装载货物（不可堆叠）」 |
| 托盘方块（人工装货） | 放置空托盘/物料笼后：手持标准 64 堆叠散件右键装货（一托一物，托盘 16 堆 / 物料笼 27 堆，满托拒收不吞物品）；空手右键取回一组（≤64，取空回到空托并移除记录）；潜行 + 空手右键把托盘连货收回成物品（保留 pallet_id，创造模式也能拿整托物品）；潜行 + 手持物品仍是默认放方块 |
| 分拣器 | 右键打开规则界面：直前/左/右三个输出面各一条规则（`label:<子串>` 或 `item:<命名空间:id>`，空串清除）；Enter 或 apply 提交，服务端校验 ≤128 字符且玩家距分拣器 ≤8 格；被拒时动作栏提示并保留旧规则 |
| 扫描门 | 右键打开过滤规则界面（格式同分拣器）；Enter 或 apply 提交，命中过滤时输出脉冲；被拒时动作栏提示并保留旧过滤 |
| 冷库控制器 | 右键打开目标温度界面：输入 -30..10°C，Enter 或 apply 提交；越界/非有限值被拒、保留旧目标并在动作栏提示 |
| 危险品库控制器 | 右键打开分类界面：输入 ≤32 字符危险品分类标记（空串回落 `general`），Enter 或 apply 提交；超长被拒、保留旧分类并在动作栏提示 |
| 码垛机 / 拆垛机 | 右键打开 17 格界面（16 散件槽 + 1 托盘槽）：码垛机散件槽攒满同物品 1024 个自动压成整托放入托盘槽（托盘槽可预先放一个空托盘/空物料笼原位换成整托，否则自动产出托盘；整托与散件不收，可用界面或叉车取出）；拆垛机托盘槽放整托（或物料笼）自动拆回散件槽，拆完原位换成空容器回收 |
| 存取口 | 无界面：自动绑定相邻托盘货架，未绑定不工作；整托与散件分别按各自吞吐限速；人工：手持物品右键送入相邻宿主、空手右键取出一组、潜行空手右键切换进料口/出料口 |
| 称重台 | 无界面：红石比较器输出随所载托盘填充比例变化；人工：手持整托右键放上、空手右键取回 |
| 人工取放（无管道/PLC 也能玩） | 托盘/物料笼方块：手持散件右键装货、空手右键卸一组、潜行空手右键收回整托物品；辊筒/分拣器/称重台/扫描门/存取口/货架控制器：手持带 `pallet_id` 的整托右键放入（散件拒收）；料仓/堆场/大型筒仓：手持散料（沙/砾/土/黏土/小麦/糖/火药）右键倒入，空手右键铲出一组；驶入式/重力货架/立体仓库：手持整托右键入库，空手右键出库；料箱穿梭库：手持散件右键入库，空手右键取出一组；分拣器/扫描门空手不潜行仍是打开界面 |
| 储罐（常压 / 气柜 / 低温 / 球罐） | 空手右键读取当前状态（动作栏显示流体名、存量/容量 mB、液位百分比、温度 °C 与压力 bar，或空罐/未成型/损毁提示）；空桶右键装满 1000 mB 得流体桶；流体桶右键倒入 1000 mB 得空桶（走同一 `FluidHandler`，受容量/单液/压力/纯度约束）；生存拆除液体罐（含未成型球罐）在周围外泄至多 8 格流体源并清空（不足 1000 mB 余量损失），气柜直接放散不放液体方块；创造模式拆除均零外泄 |
| 球罐（损毁态） | 手持 Core 扳手 `mi:wrench` 右键球罐控制器清除 `RUPTURED` 损毁态并恢复收料；非扳手物品不生效 |
| 立体仓库（磨损维护） | 堆垛机磨损达到上限（`WORN_OUT`）后停止入库/出库/移库并暂停队列推进（队列与暂存不丢货，暂存可继续取出）；手持 `mi:wrench` 右键控制器清零磨损恢复运行 |
| 叉车 / AGV 生成 | 创造页签 `mi_storage:storage` 内 `mi_storage:forklift_spawn_egg` / `mi_storage:agv_spawn_egg`，右键地面生成；世界内以多部件 3D 模型（64×64 UV 图集）显示 |
| 叉车 | 普通右键上车：汽车式操控（W 加速前进、S 刹车并倒车、A/D 转向，倒车反向转向、松手滑行刹停；具备重力、碰撞与 0.6 格爬半砖）；骑乘中按 R 取放前方 1–2 格整托（优先货架/机器/端点，无合适目标放回地面空位）、按 V 循环切换门架高度（0/+1/+2 格）；下车潜行 + 右键叉车沿紧邻方块取放整托（优先玩家朝向侧，跳过被实体占着的空位）；下车左键敲拆回收叉车（生存模式掉出生成物品，无论模式所载整托守恒掉落；骑乘自身时禁止误拆） |
| AGV | 普通右键 AGV：手持物品时装货（仅停稳、单堆同物品、上限 64 且不超过物品堆叠上限），空手时把载货卸进背包（背包满则掉在车旁）；行驶中不装卸 |
| 标签物品 | 右键贴到工业箱 / 货架控制器 / 托盘记录；空白清除 |

## 5. 生存合成、研究进度与世界内渲染

- **生存合成与 MI 研究进度（覆盖全部 38 个注册物品）**：`data/mi_storage/recipe/*.json` 提供全 38 项方块与工具/生成物（35 方块 + `label`、`forklift_spawn_egg`、`agv_spawn_egg`）的标准工作台有序/无序配方；`data/mi_storage/mi/research/*.json` 按 11 个阶段主题（`unit_load`、`bulk_handling`、`wms_data`、`pallet_automation`、`bulk_yards_and_silos`、`fluid_and_gas_vessels`、`high_density_racks`、`automated_warehousing`、`cryo_and_sphere_vessels`、`controlled_zones`、`mobile_logistics`）组织完整 MI 研究解锁树，并配齐中英文 `research.mi_storage.<topic>` 与 `.desc` 本地化键。
- **世界内货物 / 液位 / 堆垛机渲染（客户端同步，不污染存档）**：
  - **单元载荷与输送线（`UnitLoadBlockEntityRenderer`）**：放置的托盘/物料笼上方按填充度分层渲染货物堆叠；辊筒输送线与分拣器在客户端按 `facing()` 与 `progress` 平滑插值推进整托；称重台与扫描门直接展示台面所载整托及货物。
  - **储罐液位视镜（`TankGaugeRenderer`）**：常压罐、气柜、低温罐与球罐四面渲染工业视镜与液位柱（按流体/气体/深冷/损毁态着色），球罐额外带成型/损毁状态 LED。
  - **立体仓库堆垛机（`AsrsStackerRenderer`）**：控制器表面渲染库容填充柱、由步数与任务队列驱动的动态堆垛车滑块以及就绪/繁忙/磨损状态 LED。
  - **移动物流载货（`ForkliftRenderer` / `AgvRenderer`）**：叉车通过同步数据在货叉前端渲染所载整托与货物堆叠；AGV 在顶部举升平台渲染所载散件堆。

## 6. 构建与验证

```powershell
$env:JAVA_HOME = "<JDK21>"
$env:GRADLE_USER_HOME = "<gradle-home>"
.\gradlew.bat :mi-storage:test
.\gradlew.bat :mi-storage-neoforge:build
.\gradlew.bat syncMiJar :mi-storage-neoforge:runGameTestServer
python tools/gen_storage.py
python tools/gen_assets.py --all
python tools/gen_manual.py
python tools/balance_check.py
python tools/ci_check.py --static
```
