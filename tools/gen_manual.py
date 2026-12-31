#!/usr/bin/env python3
"""MI: Storage 手册生成器（docs/MANUAL.md）。

依据 tools/balance.json 生成，勿手改 docs/MANUAL.md。
"""

from __future__ import annotations

import json
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
BALANCE_PATH = ROOT / "tools" / "balance.json"
MANUAL_PATH = ROOT / "docs" / "MANUAL.md"


def load_balance() -> dict:
    with open(BALANCE_PATH, "r", encoding="utf-8") as fh:
        return json.load(fh)


def render_manual(balance: dict) -> str:
    stack = balance["stack_size"]
    crates = balance["crates"]
    pallet_stacks = balance["pallet"]["stacks"]
    cage_stacks = balance["cage"]["stacks"]
    rack = balance["rack"]
    raw = balance["presets"]["raw"]
    bal = balance["presets"]["balanced"]
    silo_m3 = bal["silo_capacity_cubic_meters"]
    spm = balance["silo"]["default_stacks_per_m3"]
    yard_side = balance["yard"]["max_side"]
    atm_cap = bal["atm_tank_capacity_cubic_meters"]
    atm_bar = bal["atm_tank_max_pressure_bar"]
    atm_min = balance["atm_tank"]["min_cubic_meters"]
    atm_max = balance["atm_tank"]["max_cubic_meters"]
    berm_radius = balance["atm_tank"]["berm_max_radius"]
    gas_cap = bal["gas_holder_capacity_cubic_meters"]
    gas_bar = bal["gas_holder_pressure_bar"]
    gas_min = balance["gas_holder"]["min_cubic_meters"]
    gas_max = balance["gas_holder"]["max_cubic_meters"]
    tower = balance["silo_tower"]
    lane_rack = balance["lane_rack"]
    cryo_cap = bal["cryo_tank_capacity_cubic_meters"]
    cryo_boil = bal["cryo_tank_boil_off_permille_per_second"]
    cryo_cooling_watts = bal["cryo_tank_cooling_power_watts"]
    cryo_cooling_j_tick = cryo_cooling_watts // 20
    cryo_energy_cap_j = balance["cryo_tank"]["energy_capacity_joules"]
    cryo_min = balance["cryo_tank"]["min_cubic_meters"]
    cryo_max = balance["cryo_tank"]["max_cubic_meters"]
    sphere = balance["sphere_tank"]
    asrs = balance["asrs"]
    asrs_single_slots = asrs["lanes"] * asrs["bays"] * asrs["levels"]
    asrs_double_slots = asrs_single_slots * 2
    asrs_wear = asrs["wear_capacity_steps"]
    zone_max = balance["zone_room"]["max_interior_cells"]
    zone_min = balance["zone_room"]["min_interior_cells"]
    miniload = balance["miniload"]
    miniload_slots = miniload["aisles"] * miniload["bays"] * miniload["levels"]
    agv_cargo = balance["agv"]["cargo_capacity"]

    lines = [
        "# MI: Storage 手册（S1–S3）",
        "",
        "> 本文件由 `tools/gen_manual.py` 依据 `tools/balance.json` 生成，**勿手改**；",
        "> 改数值请改 `tools/balance.json` 后依次重跑 `gen_storage.py`、`gen_manual.py`、`balance_check.py`。",
        "",
        "## 1. 设施一览（S1–S3）",
        "",
        "| 设施 | 方块 / 物品 ID | 关键行为 |",
        "|---|---|---|",
        "| 工业箱（铁/钢/不锈钢） | `mi_storage:industrial_crate_iron` / `_steel` / `_stainless` | "
        f"{crates['iron_slots']} / {crates['steel_slots']} / {crates['stainless_slots']} 槽；单物品锁定格；`DataLabeled` |",
        "| 托盘 / 物料笼 | `mi_storage:pallet` / `mi_storage:cage` | "
        f"可放置；托盘 {pallet_stacks} 堆 / 笼 {cage_stacks} 堆；一托一物，满托带 `pallet_id` UUID 组件；"
        "人工：手持散件右键方块装货、空手右键卸一组、潜行空手右键收回成物品（保留 pallet_id） |",
        "| 托盘货架 | `mi_storage:rack_controller` + `mi_storage:rack_bay` | "
        f"多方块（1–{rack['max_segments']} 段，每段 {rack['slots_per_segment']} 库位；`rack_bay` 为结构段占位）；"
        "库位索引在控制器；当前 interim 控制器固定 128 库位（保留至 `mi-api` 为 `newController` 开放 `ControlPoint`/自定义 GUI 钩子），"
        "同时通过 `MultiblockRackLookup`（`StructureApi.structureAt`/`logicAt`）按成员或控制器解析已成型多方块 `RackLogic`（支持 `rack_bay` 右键整托/散件入库及叉车整托取放）；整库经 `InventoryProvider`(10) 暴露 |",
        "| 存取口 | `mi_storage:access_port` | 邻接拉取货架；未绑定关闭；整托/散件分流；`TokenBucket` 限速；"
        "人工：手持物品右键送入相邻宿主、空手右键取出一组、潜行空手右键切换进料口/出料口 |",
        "| 辊筒输送线 | `mi_storage:roller` | 单方块单元级输送：每 tick 前进配置格数，朝前推给相邻辊筒/分拣器/存取口/称重台/扫描门，空位从后侧上游拉取；"
        "人工：手持整托右键放上、空手右键取回 |",
        "| 分拣器 | `mi_storage:sorter` | 按 `label:<子串>` / 物品 id 分向；界面配置规则；"
        "人工：手持整托右键放上、潜行空手右键取回 |",
        "| 称重台 / 扫描门 | `mi_storage:weigh_scale` / `mi_storage:scan_gate` | 称重台红石=填充比例；"
        "扫描门读内容/标签，命中过滤发红石脉冲并经 `PlcApi.postEvent` 推送 PLC 事件（`EVENT_SCAN_MATCH=10`）；"
        "人工：手持整托右键放上、空手右键取回（扫描门潜行空手右键） |",
        "| 料仓 + 振动器 | `mi_storage:silo` / `mi_storage:vibrator` | "
        f"顶进底出；{silo_m3} m³ × {spm} 堆/m³；结拱堵塞，通电振动器疏通（料仓与大型筒仓）；"
        "人工：手持散料右键倒入、空手右键铲出一组 |",
        "| 散料堆场标桩 | `mi_storage:yard_stake` | "
        f"两根同高对角标桩圈地（单边 ≤ {yard_side} 格，每格 1 m³ = {spm} 堆）；顶倒侧铲；雨淋湿度默认关；"
        "人工：手持散料右键倒入、空手右键铲出一组 |",
        "| 码垛机 / 拆垛机 | `mi_storage:palletizer` / `mi_storage:depalletizer` | "
        f"16 散件槽 + 1 托盘槽；{pallet_stacks} 堆 = {pallet_stacks * stack} 个 ↔ 整托；拆完回收空托 |",
        "| 标签物品 | `mi_storage:label` | "
        "`label_text` 组件或铁砧重命名；右键贴到工业箱 / 货架控制器 / 托盘记录；空白清除 |",
        "| 仓储信息系统（S2a/S2b） | `mi_storage:loc_query` / `loc_summary` / `loc_count` / `loc_find` / `loc_reserve` / `loc_commit` / `loc_release` / `loc_put` / `loc_take` | "
        "PLC 指令族（带 schema，支持 X/Y/Z、`pos` 或 `LABEL` 经库位数据库解析）；`loc_put`/`loc_take` 为世界内写指令"
        "（支持 `SIMULATE` 试算）；真实存取推送 `StorageEvent(STORE/RETRIEVE)` 并自动转发为 PLC 事件（支持 `StorageApi.removeListener` 注销）；货架/料仓/堆场等实现 `ControlPoint` |",
        "| 常压储罐 + 防火堤（S2a） | `mi_storage:atm_tank` / `mi_storage:berm` | "
        f"单罐单液；容积 {atm_cap} m³（范围 {atm_min}–{atm_max}）；常压 1 atm，额定 {atm_bar} bar 超压拒收；"
        f"满罐溢流无堤外泄、成环防火堤拦截（半径 ≤ {berm_radius}，同层或下一层）；生存拆除外泄至多 8 格流体源（不足 1 桶余量损失），创造拆除零外泄；`ControlPoint` |",
        "| 气柜（S2a） | `mi_storage:gas_holder` | "
        f"单柜单气；容积 {gas_cap} m³（范围 {gas_min}–{gas_max}）；恒压 {gas_bar} bar 削峰，"
        "低于设定压力拒收、满柜超出放散；生存拆除气体直接放散（不放液体方块）并清空，创造拆除零放散；`ControlPoint` |",
        "| 大型筒仓（S2a） | `mi_storage:bulk_silo` / `mi_storage:silo_shell` | "
        f"控制器 + 外壳围成圆柱筒仓：外径 {tower['min_diameter']}–{tower['max_diameter']}、"
        f"高 {tower['min_height']}–{tower['max_height']}；容量 = 净截面 × 高度 × 每 m³ 堆数 × 64；"
        "外壳增删时校验成型；细粉结拱由邻接通电振动器疏通；人工：成型后手持散料右键倒入、空手右键铲出一组；`ControlPoint` |",
        "| 驶入式 / 重力货架（S2a） | `mi_storage:drive_in_rack` / `mi_storage:gravity_rack` | "
        f"多巷道高密度：{lane_rack['lanes']} 巷道 × 深度 {lane_rack['depth']} = {lane_rack['lanes'] * lane_rack['depth']} 托盘库位；"
        "FIFO/LIFO 由结构（方块类型）决定：驶入式后进先出、重力式先进先出；人工：手持整托右键入库、空手右键出库；`ControlPoint` |",
        "| 低温储罐（S3） | `mi_storage:cryo_tank` | "
        f"大容量单液：容积 {cryo_cap} m³（范围 {cryo_min}–{cryo_max}）；接入 MI 原生 `EnergyPort` 保冷"
        f"（LV 400 V、`CurrentType.ANY`，缓冲 {cryo_energy_cap_j} J，有液时消耗 {cryo_cooling_watts} W / "
        f"{cryo_cooling_j_tick} J/tick 主动保冷抑制蒸发，空罐不耗能；不暴露 FE，外部 FE 互通由主模组并网变流器负责）；"
        f"无电时按 {cryo_boil} ‰/s 持续蒸发（累计 BOILED_OFF）；"
        "生存拆除外泄至多 8 格流体源（不足 1 桶余量损失），创造拆除零外泄；`ControlPoint` |",
        "| 球罐（S3） | `mi_storage:sphere_tank` / `mi_storage:sphere_shell` | "
        f"球心控制器 + 球壳：外径 {sphere['min_diameter']}–{sphere['max_diameter']}，"
        "容量 = 净容积 m³ × 1000 mB；接入 `VesselSafety`：来料压力 > 安全阀设定压力泄放 10%（VENTED）；"
        "> 设计压力上限则本次拒收 + 罐内全部泄放 + 损毁态（RUPTURED，拒收一切来料，手持扳手 `mi:wrench` 右键控制器修复）；"
        "生存拆除（含未成型 pending-NBT 存量）外泄至多 8 格流体源并清空，创造拆除零外泄；`ControlPoint` |",
        "| 立体仓库（S3） | `mi_storage:asrs_single` / `mi_storage:asrs_double` | "
        f"堆垛机调度 {asrs['lanes']} 巷道 × {asrs['bays']} 列 × {asrs['levels']} 层："
        f"单深 {asrs_single_slots} 库位 / 双深 {asrs_double_slots} 库位；双深优先后排、取后排倒库额外计 2 步；"
        f"堆垛机磨损容量 {asrs_wear} 次存取（`WearView.Provider`），磨完后暂停入/出/移库与队列推进（保留队列不丢货），手持 `mi:wrench` 右键修复；"
        f"FIFO 任务队列 ≤{asrs['max_queue']}（出库产物进暂存）；人工：手持物品右键入库、空手右键出库；`ControlPoint` |",
        "| 冷库（S3） | `mi_storage:cold_room` / `mi_storage:cold_panel` | "
        f"围护封闭空间（洪水填充 ≤{zone_max} 格，最少 {zone_min} 格），成型/围护变动时校验；"
        "目标温度 -30–10°C（默认 -5°C），每 tick 变 0.1°C；≤4°C 腐烂延缓 0.25 倍；`ControlPoint` |",
        "| 危险品库（S3） | `mi_storage:hazard_store` / `mi_storage:haz_wall` | "
        f"围护封闭空间（洪水填充 ≤{zone_max} 格，最少 {zone_min} 格），成型/围护变动时校验；"
        "记录危险品分类标记供可选联动；`ControlPoint` |",
        "| 料箱穿梭库（S3） | `mi_storage:miniload` | "
        f"{miniload['aisles']} 巷道 × {miniload['bays']} 列 × {miniload['levels']} 层 = {miniload_slots} 只料箱"
        "（规格 500–5000 料箱），"
        f"每箱 {miniload['bin_capacity']} 件；穿梭车 + 提升机按距离调度，可跨箱拆分入库/拼箱出库；"
        "人工：手持散件右键入库、空手右键取出一组；`ControlPoint` |",
        "| 叉车（S1） | 实体 `mi_storage:forklift` | "
        "汽车式骑乘驾驶（W 前进 / S 刹车与倒车 / A·D 转向，不跟鼠标视角乱转；具备重力、墙体阻挡与 0.6 格爬半砖）；"
        "单槽载 1 托；骑乘时按 R 取放车头前方 1–2 格整托（按当前门架层高优先搜索），按 V 循环升降门架（0/+1/+2 格，动态伸缩渲染）；"
        "下车潜行+右键仍可从紧邻方块取放整托；非骑乘左键敲拆回收叉车（生存返还生成物品，所载整托一律守恒掉落） |",
        "| AGV（S3） | 实体 `mi_storage:agv` + `mi_storage:guide_marker` | "
        f"实体沿地面网格路线每 tick 走 1 格（相邻航点须同 x 或同 z，车体随行进方向自动转向）；单堆载货 {agv_cargo} 件、仅停稳可装卸，顶部举升平台实时渲染同步载货；"
        "PLC `mi_storage:agv_dispatch` 向最近 AGV 下达前往导引标记格的路线任务；玩家左键敲拆可回收（生存返还生成物品，无论是否行驶中载货一律守恒掉落） |",
        "",
        "> 挖掘工具：全部机器与结构方块带 `mineable/pickaxe` 标签（镐加速），木托盘带 `mineable/axe`（斧加速）。",
        "",
        "## 2. 数值总表",
        "",
        "### 容量与换算",
        "",
        "| 项 | 数值 |",
        "|---|---|",
        f"| 标准堆叠 | {stack} 个/堆 |",
        f"| 铁 / 钢 / 不锈钢工业箱 | {crates['iron_slots']} / {crates['steel_slots']} / {crates['stainless_slots']} 槽 |",
        f"| 托盘容量 | {pallet_stacks} 堆 = {pallet_stacks * stack} 个 |",
        f"| 物料笼容量 | {cage_stacks} 堆 = {cage_stacks * stack} 个 |",
        f"| 货架每段库位 / 最大段数 | {rack['slots_per_segment']} / {rack['max_segments']} |",
        f"| 料仓容积 / 每 m³ 堆数 | {silo_m3} m³ / {spm} 堆/m³ |",
        f"| 常压储罐容积 / 额定压力 | {atm_cap} m³（{atm_min}–{atm_max}）/ {atm_bar} bar |",
        f"| 气柜容积 / 设定压力 | {gas_cap} m³（{gas_min}–{gas_max}）/ {gas_bar} bar |",
        f"| 低温储罐容积 / 蒸发率 / 保冷功率 | {cryo_cap} m³（{cryo_min}–{cryo_max}）/ {cryo_boil} ‰/s / {cryo_cooling_watts} W（{cryo_cooling_j_tick} J/tick，缓冲 {cryo_energy_cap_j} J） |",
        f"| 球罐外径 / 压力上限 / 安全阀 | {sphere['min_diameter']}–{sphere['max_diameter']} 格 / "
        f"{sphere['max_pressure_bar']} bar / {sphere['safety_valve_bar']} bar |",
        f"| 立体仓库巷道 / 列 / 层 | {asrs['lanes']} / {asrs['bays']} / {asrs['levels']}"
        f"（单深 {asrs_single_slots} 库位，双深 {asrs_double_slots} 库位） |",
        f"| 立体仓库堆垛机磨损容量 | {asrs_wear} 次存取（每次真实入库/出库/移库 +1，模拟不计） |",
        f"| 立体仓库任务 FIFO 队列 | 上限 {asrs['max_queue']} 个任务（每 tick 处理一个，出库产物暂存 64 件） |",
        f"| 冷库 / 危险品库洪水填充 | 上限 {zone_max} 格 / 下限 {zone_min} 格（仅成型/围护变动时校验） |",
        f"| 料箱穿梭库巷道 / 列 / 层 / 箱容量 | {miniload['aisles']} / {miniload['bays']} / {miniload['levels']} / "
        f"{miniload['bin_capacity']} 件（共 {miniload_slots} 箱） |",
        f"| AGV 载货容量 / 派发搜索半径 | {agv_cargo} 件 / 32 格 |",
        f"| 大型筒仓外径 / 高度 | {tower['min_diameter']}–{tower['max_diameter']} 格 / "
        f"{tower['min_height']}–{tower['max_height']} 层（容量随净截面 × 高度） |",
        f"| 驶入式/重力货架 | {lane_rack['lanes']} 巷道 × 深度 {lane_rack['depth']}"
        f"（{lane_rack['lanes'] * lane_rack['depth']} 托盘库位，LIFO/FIFO 由方块类型决定） |",
        f"| 堆场单边上限 | {yard_side} 格（{yard_side}×{yard_side} = {yard_side * yard_side} m³） |",
        f"| 货架单次存取耗时（`access_ticks`） | {rack['access_ticks']} tick |",
        "",
        "### 物流与环境",
        "",
        "| 项 | 原始（raw） | MI 平衡（balanced，默认） |",
        "|---|---|---|",
        f"| 辊筒速度（格/tick） | {raw['roller_blocks_per_tick']} | {bal['roller_blocks_per_tick']} |",
        f"| 分拣器速度（格/tick） | {raw['sorter_blocks_per_tick']} | {bal['sorter_blocks_per_tick']} |",
        f"| 存取口散件吞吐（个/tick） | {raw['ports_items_per_tick']} | {bal['ports_items_per_tick']} |",
        f"| 存取口整托吞吐（托/tick） | {raw['ports_pallets_per_tick']} | {bal['ports_pallets_per_tick']} |",
        f"| 拆除掉落限速（堆/tick） | {raw['drops_stacks_per_tick']} | {bal['drops_stacks_per_tick']} |",
        f"| 料仓环境湿度（%） | {raw['silo_humidity_percent']} | {bal['silo_humidity_percent']} |",
        f"| 堆场雨淋湿度（%） | {raw['yard_rain_humidity_percent']} | {bal['yard_rain_humidity_percent']} |",
        f"| 低温储罐蒸发率（‰/s） | {raw['cryo_tank_boil_off_permille_per_second']} | {bal['cryo_tank_boil_off_permille_per_second']} |",
        f"| 低温储罐保冷功率（W） | {raw['cryo_tank_cooling_power_watts']} | {bal['cryo_tank_cooling_power_watts']} |",
        "",
        "> 耗能：S1 设施无耗能设备；S3 低温储罐接入 MI 原生 `EnergyPort`（J / W，LV 400 V，`CurrentType.ANY`，空罐休眠不耗能）；不暴露 FE，外部 FE 互通由主模组 `mi:grid_tie_converter` 负责。",
        "",
        "## 3. 数值三档预设",
        "",
        "配置键 `balance.preset`：",
        "",
        "- `raw`（原始）：未做 MI 平衡折减的设计值（物流更快、掉落限速更宽）；",
        "- `balanced`（MI 平衡，**默认**）：辊筒/分拣器折半、拆除掉落限速折半，对齐 Core 慢速档与 tick 预算；",
        "- `custom`（自定义）：忽略内置表，读取下列独立配置键。",
        "",
        "| 配置键（`serverconfig/mi_storage-server.toml`） | 默认 | 说明 |",
        "|---|---|---|",
        f"| `balance.preset` | `balanced` | 数值三档：`raw` / `balanced` / `custom` |",
        f"| `crates.ironSlots` / `steelSlots` / `stainlessSlots` | {crates['iron_slots']} / {crates['steel_slots']} / {crates['stainless_slots']} | 工业箱槽数（仅 custom） |",
        f"| `roller.blocksPerTick` | {bal['roller_blocks_per_tick']} | 辊筒每 tick 格数（仅 custom） |",
        f"| `sorter.blocksPerTick` | {bal['sorter_blocks_per_tick']} | 分拣器每 tick 格数（仅 custom） |",
        f"| `ports.itemsPerTick` / `palletsPerTick` | {bal['ports_items_per_tick']} / {bal['ports_pallets_per_tick']} | 存取口吞吐（仅 custom） |",
        f"| `silo.capacityCubicMeters` / `humidityPercent` | {bal['silo_capacity_cubic_meters']} / {bal['silo_humidity_percent']} | 料仓容积与湿度（仅 custom） |",
        f"| `yard.rainHumidityPercent` | {bal['yard_rain_humidity_percent']} | 堆场雨淋湿度，0=关（仅 custom） |",
        f"| `drops.stacksPerTick` | {bal['drops_stacks_per_tick']} | 拆除掉落每 tick 最多堆数（仅 custom） |",
        f"| `atm_tank.capacityCubicMeters` / `maxPressureBar` | {atm_cap} / {atm_bar} | 常压储罐容积与额定压力（仅 custom） |",
        f"| `gas_holder.capacityCubicMeters` / `pressureBar` | {gas_cap} / {gas_bar} | 气柜容积与恒压设定（仅 custom） |",
        f"| `cryo_tank.capacityCubicMeters` / `boilOffPermillePerSecond` / `coolingPowerWatts` | {cryo_cap} / {cryo_boil} / {cryo_cooling_watts} | 低温储罐容积、蒸发率与保冷功率（仅 custom） |",
        "",
        "## 4. 交互与界面（S1–S3）",
        "",
        "| 对象 | 操作 |",
        "|---|---|",
        "| 工业箱 | 右键打开；仓储区最多显示 6 行（54 槽），钢箱（9 行）/不锈钢箱（12 行）在右侧显示**滚动条**，滚轮或拖动滑块查看其余行；"
        "空手点击槽位切换**单物品锁定**（锁定格只收同种物品，界面金框标示）；锁定表随方块更新包同步客户端 |",
        "| 托盘货架控制器 / 货架段 | 控制器右键打开：左侧插入槽放满托物品顺库位序入库（或手持整托直接右键控制器入库）；"
        "右侧 54 格/页只读网格点击取出；上一页/下一页按钮翻页；背包放不下时拒绝取出；"
        "已成型多方块 `rack_bay` 支持直接右键入库：手持带 `pallet_id` 整托整托上架，手持散件经 `ManualIO` 填充同种托盘 |",
        f"| 托盘 / 物料笼物品 | 物品提示显示容量（托盘 {pallet_stacks} 堆 / {pallet_stacks * stack} 个，"
        f"物料笼 {cage_stacks} 堆 / {cage_stacks * stack} 个）与人工操作提示；"
        "带 `pallet_id` 的满托额外显示金色「已装载货物（不可堆叠）」 |",
        "| 托盘方块（人工装货） | 放置空托盘/物料笼后：手持标准 64 堆叠散件右键装货（一托一物，托盘 16 堆 / 物料笼 27 堆，"
        "满托拒收不吞物品）；空手右键取回一组（≤64，取空回到空托并移除记录）；潜行 + 空手右键把托盘连货收回成物品"
        "（保留 pallet_id，创造模式也能拿整托物品）；潜行 + 手持物品仍是默认放方块 |",
        "| 分拣器 | 右键打开规则界面：直前/左/右三个输出面各一条规则（`label:<子串>` 或 `item:<命名空间:id>`，空串清除）；"
        "Enter 或 apply 提交，服务端校验 ≤128 字符且玩家距分拣器 ≤8 格；被拒时动作栏提示并保留旧规则 |",
        "| 扫描门 | 右键打开过滤规则界面（格式同分拣器）；Enter 或 apply 提交，命中过滤时输出脉冲；"
        "被拒时动作栏提示并保留旧过滤 |",
        "| 冷库控制器 | 右键打开目标温度界面：输入 -30..10°C，Enter 或 apply 提交；越界/非有限值被拒、"
        "保留旧目标并在动作栏提示 |",
        "| 危险品库控制器 | 右键打开分类界面：输入 ≤32 字符危险品分类标记（空串回落 `general`），"
        "Enter 或 apply 提交；超长被拒、保留旧分类并在动作栏提示 |",
        "| 码垛机 / 拆垛机 | 右键打开 17 格界面（16 散件槽 + 1 托盘槽）：码垛机散件槽攒满同物品 "
        f"{pallet_stacks * stack} 个自动压成整托放入托盘槽（托盘槽可预先放一个空托盘/空物料笼原位换成整托，"
        "否则自动产出托盘；整托与散件不收，可用界面或叉车取出）；"
        "拆垛机托盘槽放整托（或物料笼）自动拆回散件槽，拆完原位换成空容器回收 |",
        "| 存取口 | 无界面：自动绑定相邻托盘货架，未绑定不工作；整托与散件分别按各自吞吐限速；"
        "人工：手持物品右键送入相邻宿主、空手右键取出一组、潜行空手右键切换进料口/出料口 |",
        "| 称重台 | 无界面：红石比较器输出随所载托盘填充比例变化；人工：手持整托右键放上、空手右键取回 |",
        "| 人工取放（无管道/PLC 也能玩） | 托盘/物料笼方块：手持散件右键装货、空手右键卸一组、潜行空手右键收回整托物品；"
        "辊筒/分拣器/称重台/扫描门/存取口/货架控制器：手持带 `pallet_id` 的整托右键放入（散件拒收）；"
        "料仓/堆场/大型筒仓：手持散料（沙/砾/土/黏土/小麦/糖/火药）右键倒入，空手右键铲出一组；"
        "驶入式/重力货架/立体仓库：手持整托右键入库，空手右键出库；料箱穿梭库：手持散件右键入库，空手右键取出一组；"
        "分拣器/扫描门空手不潜行仍是打开界面 |",
        "| 储罐（常压 / 气柜 / 低温 / 球罐） | 空手右键读取当前状态（动作栏显示流体名、存量/容量 mB、液位百分比、温度 °C 与压力 bar，或空罐/未成型/损毁提示）；"
        "空桶右键装满 1000 mB 得流体桶；流体桶右键倒入 1000 mB 得空桶（走同一 `FluidHandler`，受容量/单液/压力/纯度约束）；"
        "生存拆除液体罐（含未成型球罐）在周围外泄至多 8 格流体源并清空（不足 1000 mB 余量损失），气柜直接放散不放液体方块；创造模式拆除均零外泄 |",
        "| 球罐（损毁态） | 手持 Core 扳手 `mi:wrench` 右键球罐控制器清除 `RUPTURED` 损毁态并恢复收料；非扳手物品不生效 |",
        "| 立体仓库（磨损维护） | 堆垛机磨损达到上限（`WORN_OUT`）后停止入库/出库/移库并暂停队列推进（队列与暂存不丢货，暂存可继续取出）；手持 `mi:wrench` 右键控制器清零磨损恢复运行 |",
        "| 叉车 / AGV 生成 | 创造页签 `mi_storage:storage` 内 `mi_storage:forklift_spawn_egg` / `mi_storage:agv_spawn_egg`，"
        "右键地面生成；世界内以多部件 3D 模型（64×64 UV 图集）显示 |",
        "| 叉车 | 普通右键上车：汽车式操控（W 加速前进、S 刹车并倒车、A/D 转向，倒车反向转向、松手滑行刹停；具备重力、碰撞与 0.6 格爬半砖）；"
        "骑乘中按 R 取放前方 1–2 格整托（优先货架/机器/端点，无合适目标放回地面空位）、按 V 循环切换门架高度（0/+1/+2 格）；"
        "下车潜行 + 右键叉车沿紧邻方块取放整托（优先玩家朝向侧，跳过被实体占着的空位）；"
        "下车左键敲拆回收叉车（生存模式掉出生成物品，无论模式所载整托守恒掉落；骑乘自身时禁止误拆） |",
        "| AGV | 普通右键 AGV：手持物品时装货（仅停稳、单堆同物品、上限 64 且不超过物品堆叠上限），"
        "空手时把载货卸进背包（背包满则掉在车旁）；行驶中不装卸 |",
        "| 标签物品 | 右键贴到工业箱 / 货架控制器 / 托盘记录；空白清除 |",
        "",
        "## 5. 生存合成、研究进度与世界内渲染",
        "",
        "- **生存合成与 MI 研究进度（覆盖全部 38 个注册物品）**：`data/mi_storage/recipe/*.json` 提供全 38 项方块与工具/生成物（35 方块 + `label`、`forklift_spawn_egg`、`agv_spawn_egg`）的标准工作台有序/无序配方；`data/mi_storage/mi/research/*.json` 按 11 个阶段主题（`unit_load`、`bulk_handling`、`wms_data`、`pallet_automation`、`bulk_yards_and_silos`、`fluid_and_gas_vessels`、`high_density_racks`、`automated_warehousing`、`cryo_and_sphere_vessels`、`controlled_zones`、`mobile_logistics`）组织完整 MI 研究解锁树，并配齐中英文 `research.mi_storage.<topic>` 与 `.desc` 本地化键。",
        "- **世界内货物 / 液位 / 堆垛机渲染（客户端同步，不污染存档）**：",
        "  - **单元载荷与输送线（`UnitLoadBlockEntityRenderer`）**：放置的托盘/物料笼上方按填充度分层渲染货物堆叠；辊筒输送线与分拣器在客户端按 `facing()` 与 `progress` 平滑插值推进整托；称重台与扫描门直接展示台面所载整托及货物。",
        "  - **储罐液位视镜（`TankGaugeRenderer`）**：常压罐、气柜、低温罐与球罐四面渲染工业视镜与液位柱（按流体/气体/深冷/损毁态着色），球罐额外带成型/损毁状态 LED。",
        "  - **立体仓库堆垛机（`AsrsStackerRenderer`）**：控制器表面渲染库容填充柱、由步数与任务队列驱动的动态堆垛车滑块以及就绪/繁忙/磨损状态 LED。",
        "  - **移动物流载货（`ForkliftRenderer` / `AgvRenderer`）**：叉车通过同步数据在货叉前端渲染所载整托与货物堆叠；AGV 在顶部举升平台渲染所载散件堆。",
        "",
        "## 6. 构建与验证",
        "",
        "```powershell",
        "$env:JAVA_HOME = \"<JDK21>\"",
        "$env:GRADLE_USER_HOME = \"<gradle-home>\"",
        ".\\gradlew.bat :mi-storage:test",
        ".\\gradlew.bat :mi-storage-neoforge:build",
        ".\\gradlew.bat syncMiJar :mi-storage-neoforge:runGameTestServer",
        "python tools/gen_storage.py",
        "python tools/gen_assets.py --all",
        "python tools/gen_manual.py",
        "python tools/balance_check.py",
        "python tools/ci_check.py --static",
        "```",
        "",
    ]
    return "\n".join(lines)


def generated_files(balance: dict | None = None) -> dict[Path, str]:
    if balance is None:
        balance = load_balance()
    return {MANUAL_PATH: render_manual(balance)}


def write_all() -> list[Path]:
    written: list[Path] = []
    for path, text in generated_files().items():
        path.parent.mkdir(parents=True, exist_ok=True)
        with open(path, "w", encoding="utf-8", newline="\n") as fh:
            fh.write(text)
        written.append(path)
    return written


def main() -> None:
    written = write_all()
    print("已生成手册:")
    for path in written:
        print(f"  - {path.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
