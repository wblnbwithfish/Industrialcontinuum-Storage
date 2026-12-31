#!/usr/bin/env python3
"""MI: Storage 工业风格 16x16 像素材质 + 3D 方块模型 + 实体贴图 + 数据资产生成器。

风格对齐 Industrial Continuum Core 0.8.x：
  - 清晰 16x16 工业像素画（左上高光 / 右下暗边、四角铆钉、拉丝/瓦楞金属质感）
  - 深青灰 HMI 控制屏（#1B2628）+ 高对比图标 + 绿/黄/橙/蓝状态指示灯条
  - 橙色/青蓝接口护角、黄黑工业警示条纹、洁净冰白保温板、防爆装甲墙
  - 为托盘、物料笼、辊筒、分拣器、称重台、扫描门、标桩、存取口生成真实 3D 轮廓模型

运行：
  python tools/gen_assets.py --art    仅生成贴图 / 3D 模型 / blockstates（需 Pillow）
  python tools/gen_assets.py --data   仅生成 lang / loot_table / mineable tags（无需 Pillow）
  python tools/gen_assets.py --all    生成全部资产（默认）
"""

from __future__ import annotations

import argparse
import json
import math
from pathlib import Path
from typing import TYPE_CHECKING

if TYPE_CHECKING:
    from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
RES_ROOT = ROOT / "mi-storage-neoforge" / "src" / "main" / "resources"
ASSETS = RES_ROOT / "assets" / "mi_storage"
DATA = RES_ROOT / "data" / "mi_storage"
TAGS_MINEABLE = RES_ROOT / "data" / "minecraft" / "tags" / "block" / "mineable"
TEX_BLOCK = ASSETS / "textures" / "block"
TEX_ITEM = ASSETS / "textures" / "item"
TEX_ENTITY = ASSETS / "textures" / "entity"
MODELS_BLOCK = ASSETS / "models" / "block"
MODELS_ITEM = ASSETS / "models" / "item"
BLOCKSTATES = ASSETS / "blockstates"
LANG_DIR = ASSETS / "lang"
LOOT_BLOCKS_DIR = DATA / "loot_table" / "blocks"

CUSTOM_DROP_BLOCKS = {"pallet", "cage"}

# 全部 35 个注册方块（顺序与现有 mineable 标签一致）
PICKAXE_BLOCKS = [
    "access_port",
    "industrial_crate_iron",
    "industrial_crate_steel",
    "industrial_crate_stainless",
    "cage",
    "rack_controller",
    "rack_bay",
    "roller",
    "sorter",
    "weigh_scale",
    "scan_gate",
    "silo",
    "vibrator",
    "yard_stake",
    "palletizer",
    "depalletizer",
    "atm_tank",
    "berm",
    "gas_holder",
    "bulk_silo",
    "silo_shell",
    "drive_in_rack",
    "gravity_rack",
    "cryo_tank",
    "sphere_tank",
    "sphere_shell",
    "asrs_single",
    "asrs_double",
    "cold_room",
    "cold_panel",
    "hazard_store",
    "haz_wall",
    "miniload",
    "guide_marker",
]
AXE_BLOCKS = ["pallet"]
ALL_BLOCKS = PICKAXE_BLOCKS[:4] + AXE_BLOCKS + PICKAXE_BLOCKS[4:]

EN_US_LANG: dict[str, str] = {
    "block.mi_storage.access_port": "Access Port",
    "block.mi_storage.industrial_crate_iron": "Industrial Crate (Iron)",
    "block.mi_storage.industrial_crate_steel": "Industrial Crate (Steel)",
    "block.mi_storage.industrial_crate_stainless": "Industrial Crate (Stainless)",
    "container.mi_storage.industrial_crate": "Industrial Crate",
    "mi_storage.lock.hint": "Empty-hand click a slot to lock/unlock it",
    "block.mi_storage.pallet": "Pallet",
    "block.mi_storage.cage": "Material Cage",
    "block.mi_storage.rack_controller": "Pallet Rack Controller",
    "block.mi_storage.rack_bay": "Pallet Rack Bay",
    "item.mi_storage.pallet.filled": "Pallet (%s)",
    "reason.mi_storage.structure_broken": "Structure broken",
    "gui.mi_storage.rack.summary": "Occupied %s  Free %s  Page %s/%s",
    "gui.mi_storage.rack.frozen": "Structure invalid - repair with a wrench",
    "block.mi_storage.roller": "Roller Conveyor",
    "block.mi_storage.sorter": "Sorter",
    "block.mi_storage.weigh_scale": "Weigh Scale",
    "block.mi_storage.scan_gate": "Scan Gate",
    "entity.mi_storage.forklift": "Pallet Forklift",
    "item.mi_storage.forklift_spawn_egg": "Pallet Forklift Spawn Egg",
    "item.mi_storage.agv_spawn_egg": "AGV Spawn Egg",
    "itemGroup.mi_storage.storage": "Modern Industry: Storage",
    "entity.mi_storage.agv": "AGV",
    "block.mi_storage.guide_marker": "AGV Guide Marker",
    "block.mi_storage.silo": "Silo",
    "block.mi_storage.vibrator": "Silo Vibrator",
    "block.mi_storage.yard_stake": "Bulk Yard Stake",
    "block.mi_storage.palletizer": "Palletizer",
    "block.mi_storage.depalletizer": "Depalletizer",
    "block.mi_storage.atm_tank": "Atmospheric Storage Tank",
    "block.mi_storage.berm": "Fire Berm",
    "block.mi_storage.gas_holder": "Gas Holder",
    "block.mi_storage.bulk_silo": "Bulk Silo",
    "block.mi_storage.silo_shell": "Silo Shell",
    "block.mi_storage.drive_in_rack": "Drive-In Rack",
    "block.mi_storage.gravity_rack": "Gravity Flow Rack",
    "block.mi_storage.cryo_tank": "Cryogenic Tank",
    "block.mi_storage.sphere_tank": "Spherical Tank",
    "block.mi_storage.sphere_shell": "Sphere Shell",
    "block.mi_storage.asrs_single": "Single-Deep AS/RS",
    "block.mi_storage.asrs_double": "Double-Deep AS/RS",
    "block.mi_storage.cold_room": "Cold Room Controller",
    "block.mi_storage.cold_panel": "Cold Insulation Panel",
    "block.mi_storage.hazard_store": "Hazardous Goods Store",
    "block.mi_storage.haz_wall": "Hazard Containment Wall",
    "block.mi_storage.miniload": "Bin Shuttle Rack (Miniload)",
    "item.mi_storage.label": "Label",
    "tooltip.mi_storage.label.text": "Label: %s",
    "tooltip.mi_storage.label.empty": "Blank label (rename in an anvil to set text)",
    "tooltip.mi_storage.pallet.capacity": "Capacity: %s stacks (%s items)",
    "tooltip.mi_storage.pallet.loaded": "Loaded with cargo (unstackable)",
    "tooltip.mi_storage.pallet.hand": "Right-click pallet block with items to load; empty-hand right-click to unload; sneak + empty-hand right-click to pick up",
    "message.mi_storage.setting_rejected": "Invalid value - previous setting kept",
    "gui.mi_storage.apply": "Apply",
    "gui.mi_storage.sorter.rule": "Rule: %s",
    "gui.mi_storage.sorter.face.straight": "Straight",
    "gui.mi_storage.sorter.face.left": "Left",
    "gui.mi_storage.sorter.face.right": "Right",
    "gui.mi_storage.scan_gate.filter": "Filter",
    "gui.mi_storage.cold_room.target": "Target °C (-30..10)",
    "gui.mi_storage.hazard_store.class": "Hazard class",
    "message.mi_storage.tank.empty": "Tank empty (Capacity: %s mB)",
    "message.mi_storage.tank.status": "%s: %s / %s mB (%s%%) | %s °C | %s bar",
    "message.mi_storage.tank.unformed": "Spherical tank structure unformed",
    "message.mi_storage.tank.ruptured": "Spherical tank ruptured - repair with a wrench",
    "research.mi_storage.unit_load": "Unit Load & Labeling",
    "research.mi_storage.unit_load.desc": "Standardize unit-load pallets, material cages, iron crates, and inventory labels.",
    "research.mi_storage.bulk_handling": "Modular Pallet Racking & Upgraded Crates",
    "research.mi_storage.bulk_handling.desc": "Unlock steel and stainless industrial crates alongside modular pallet rack bays and controllers.",
    "research.mi_storage.wms_data": "WMS Ports, Weighing & Scanning",
    "research.mi_storage.wms_data.desc": "Deploy access ports, weigh scales, scan gates, and unit-load sorters for warehouse automation.",
    "research.mi_storage.pallet_automation": "Palletization & Roller Conveyors",
    "research.mi_storage.pallet_automation.desc": "Automate palletizing, depalletizing, and powered roller unit-load transport.",
    "research.mi_storage.bulk_yards_and_silos": "Bulk Silos, Yards & Towers",
    "research.mi_storage.bulk_yards_and_silos.desc": "Store loose bulk materials in silos, vibrators, staked yards, and multiblock bulk silo towers.",
    "research.mi_storage.fluid_and_gas_vessels": "Atmospheric Tanks, Berms & Gas Holders",
    "research.mi_storage.fluid_and_gas_vessels.desc": "Contain liquids and constant-pressure gases with atmospheric tanks, fire berms, and gas holders.",
    "research.mi_storage.high_density_racks": "High-Density Lane Racking",
    "research.mi_storage.high_density_racks.desc": "Maximize pallet density with LIFO drive-in racks and FIFO gravity flow racks.",
    "research.mi_storage.automated_warehousing": "Automated AS/RS & Miniload Systems",
    "research.mi_storage.automated_warehousing.desc": "Operate stacker-crane single/double-deep AS/RS units and high-speed bin shuttle miniloads.",
    "research.mi_storage.cryo_and_sphere_vessels": "Cryogenic & Pressurized Sphere Vessels",
    "research.mi_storage.cryo_and_sphere_vessels.desc": "Store cryogenic liquids and high-pressure fluids in cryo tanks and multiblock spherical tanks.",
    "research.mi_storage.controlled_zones": "Controlled Cold & Hazard Zones",
    "research.mi_storage.controlled_zones.desc": "Build enclosed temperature-controlled cold rooms and hazard containment stores.",
    "research.mi_storage.mobile_logistics": "Forklifts & Guided AGV Logistics",
    "research.mi_storage.mobile_logistics.desc": "Deploy rideable pallet forklifts, floor guide markers, and autonomous guided vehicles.",
    "key.categories.mi_storage": "MI: Storage",
    "key.mi_storage.forklift_fork": "Forklift Pick / Place",
    "key.mi_storage.forklift_mast": "Forklift Mast Height",
    "message.mi_storage.forklift.controls": "Forklift: W/S Drive & Reverse | A/D Steer | R Pick/Place | V Mast",
    "message.mi_storage.forklift.picked": "Pallet loaded onto forks",
    "message.mi_storage.forklift.placed": "Pallet placed from forks",
    "message.mi_storage.forklift.no_target": "No pallet found in front of forks",
    "message.mi_storage.forklift.cannot_place": "Cannot place pallet here",
    "message.mi_storage.forklift.mast": "Mast height: +%s",
}

ZH_CN_LANG: dict[str, str] = {
    "block.mi_storage.access_port": "存取口",
    "block.mi_storage.industrial_crate_iron": "工业箱（铁）",
    "block.mi_storage.industrial_crate_steel": "工业箱（钢）",
    "block.mi_storage.industrial_crate_stainless": "工业箱（不锈钢）",
    "container.mi_storage.industrial_crate": "工业箱",
    "mi_storage.lock.hint": "空手点击槽位可锁定/解锁该格",
    "block.mi_storage.pallet": "托盘",
    "block.mi_storage.cage": "物料笼",
    "block.mi_storage.rack_controller": "托盘货架控制器",
    "block.mi_storage.rack_bay": "托盘货架段",
    "item.mi_storage.pallet.filled": "托盘（%s）",
    "reason.mi_storage.structure_broken": "结构已损坏",
    "gui.mi_storage.rack.summary": "占用 %s  空闲 %s  第 %s/%s 页",
    "gui.mi_storage.rack.frozen": "结构失效 —— 需用扳手修复",
    "block.mi_storage.roller": "辊筒输送线",
    "block.mi_storage.sorter": "分拣器",
    "block.mi_storage.weigh_scale": "称重台",
    "block.mi_storage.scan_gate": "扫描门",
    "entity.mi_storage.forklift": "托盘叉车",
    "item.mi_storage.forklift_spawn_egg": "托盘叉车刷怪蛋",
    "item.mi_storage.agv_spawn_egg": "AGV 生成物品",
    "itemGroup.mi_storage.storage": "现代工业：仓储",
    "entity.mi_storage.agv": "AGV",
    "block.mi_storage.guide_marker": "AGV 地面导引标记",
    "block.mi_storage.silo": "料仓",
    "block.mi_storage.vibrator": "料仓振动器",
    "block.mi_storage.yard_stake": "散料堆场标桩",
    "block.mi_storage.palletizer": "码垛机",
    "block.mi_storage.depalletizer": "拆垛机",
    "block.mi_storage.atm_tank": "常压立式储罐",
    "block.mi_storage.berm": "防火堤",
    "block.mi_storage.gas_holder": "气柜",
    "block.mi_storage.bulk_silo": "大型筒仓",
    "block.mi_storage.silo_shell": "筒仓外壳",
    "block.mi_storage.drive_in_rack": "驶入式货架",
    "block.mi_storage.gravity_rack": "重力货架",
    "block.mi_storage.cryo_tank": "低温储罐",
    "block.mi_storage.sphere_tank": "球罐",
    "block.mi_storage.sphere_shell": "球罐外壳",
    "block.mi_storage.asrs_single": "立体仓库（单深）",
    "block.mi_storage.asrs_double": "立体仓库（双深）",
    "block.mi_storage.cold_room": "冷库控制器",
    "block.mi_storage.cold_panel": "冷库围护板",
    "block.mi_storage.hazard_store": "危险品库控制器",
    "block.mi_storage.haz_wall": "危险品库围护墙",
    "block.mi_storage.miniload": "料箱穿梭库",
    "item.mi_storage.label": "标签",
    "tooltip.mi_storage.label.text": "标签文本：%s",
    "tooltip.mi_storage.label.empty": "空白标签（可在铁砧中重命名设置文本）",
    "tooltip.mi_storage.pallet.capacity": "容量：%s 堆（%s 个）",
    "tooltip.mi_storage.pallet.loaded": "已装载货物（不可堆叠）",
    "tooltip.mi_storage.pallet.hand": "手持散件右键托盘方块装货；空手右键卸货；潜行+空手右键收回整托",
    "message.mi_storage.setting_rejected": "输入无效，已保留原设置",
    "gui.mi_storage.apply": "应用",
    "gui.mi_storage.sorter.rule": "规则：%s",
    "gui.mi_storage.sorter.face.straight": "直行",
    "gui.mi_storage.sorter.face.left": "左转",
    "gui.mi_storage.sorter.face.right": "右转",
    "gui.mi_storage.scan_gate.filter": "过滤规则",
    "gui.mi_storage.cold_room.target": "目标温度 °C（-30..10）",
    "gui.mi_storage.hazard_store.class": "危险品分类",
    "message.mi_storage.tank.empty": "储罐空置（容量：%s mB）",
    "message.mi_storage.tank.status": "%s：%s / %s mB（%s%%） | %s °C | %s bar",
    "message.mi_storage.tank.unformed": "球罐结构未成型",
    "message.mi_storage.tank.ruptured": "球罐已损毁 —— 请用扳手修复",
    "research.mi_storage.unit_load": "单元载荷与标签管理",
    "research.mi_storage.unit_load.desc": "建立托盘、物料笼、铁工业箱与仓储标签的单元化基础。",
    "research.mi_storage.bulk_handling": "模块化托盘货架与高阶工业箱",
    "research.mi_storage.bulk_handling.desc": "解锁钢/不锈钢工业箱及多方块托盘货架控制器与货架段。",
    "research.mi_storage.wms_data": "存取接口、称重与扫描识别",
    "research.mi_storage.wms_data.desc": "部署存取口、称重台、扫描门与分拣器以接入仓储信息流。",
    "research.mi_storage.pallet_automation": "码垛自动化与辊筒输送",
    "research.mi_storage.pallet_automation.desc": "实现码垛机、拆垛机与辊筒输送线的整托连续流转。",
    "research.mi_storage.bulk_yards_and_silos": "散料料仓、堆场与大型筒仓",
    "research.mi_storage.bulk_yards_and_silos.desc": "使用料仓、振动器、堆场标桩及大型圆柱筒仓存储大宗散料。",
    "research.mi_storage.fluid_and_gas_vessels": "常压储罐、防火堤与气柜",
    "research.mi_storage.fluid_and_gas_vessels.desc": "部署常压立式储罐、成环防火堤与恒压气柜存储液气介质。",
    "research.mi_storage.high_density_racks": "高密度巷道货架",
    "research.mi_storage.high_density_racks.desc": "通过后进先出驶入式货架与先进先出重力货架提升托盘库容密度。",
    "research.mi_storage.automated_warehousing": "立体仓库与料箱穿梭库",
    "research.mi_storage.automated_warehousing.desc": "启用堆垛机单/双深立体仓库与高频料箱穿梭库（Miniload）。",
    "research.mi_storage.cryo_and_sphere_vessels": "低温储罐与高压球罐",
    "research.mi_storage.cryo_and_sphere_vessels.desc": "建造低温储罐与带安全阀的多方块球罐以存储深冷与高压流体。",
    "research.mi_storage.controlled_zones": "温控冷库与危险品库",
    "research.mi_storage.controlled_zones.desc": "围护封闭空间以运行可调温冷库与危险品隔离库区。",
    "research.mi_storage.mobile_logistics": "叉车与 AGV 移动物流",
    "research.mi_storage.mobile_logistics.desc": "制造可骑乘托盘叉车、地面导引标记与自动导引车（AGV）。",
    "key.categories.mi_storage": "现代工业：仓储",
    "key.mi_storage.forklift_fork": "叉车货叉取放",
    "key.mi_storage.forklift_mast": "叉车门架升降",
    "message.mi_storage.forklift.controls": "叉车：W/S 前进与倒车 | A/D 转向 | R 取放托盘 | V 门架高度",
    "message.mi_storage.forklift.picked": "已挑起整托",
    "message.mi_storage.forklift.placed": "已放下整托",
    "message.mi_storage.forklift.no_target": "前方货叉范围内没有可取整托",
    "message.mi_storage.forklift.cannot_place": "此处无法放下整托",
    "message.mi_storage.forklift.mast": "门架高度：+%s 格",
}

# ==================== 基础调色板（对齐 Core 0.8.2） ====================
C = {
    # 通用工业钢壳
    "steel_rim": (56, 62, 68, 255),
    "steel_dark": (78, 86, 94, 255),
    "steel_mid": (118, 127, 136, 255),
    "steel_light": (150, 160, 170, 255),
    "steel_hi": (184, 194, 204, 255),
    "rivet": (210, 218, 224, 255),
    "rivet_sh": (64, 70, 77, 255),
    # 深炭黑 / 控制屏
    "screen_bg": (24, 34, 37, 255),
    "screen_bg2": (32, 46, 50, 255),
    "bezel_dark": (46, 52, 58, 255),
    "bezel_light": (92, 100, 108, 255),
    # 指示灯 / 工业色
    "led_green": (58, 214, 106, 255),
    "led_green_dim": (36, 96, 54, 255),
    "led_red": (224, 68, 56, 255),
    "led_red_dim": (104, 40, 38, 255),
    "led_amber": (236, 176, 44, 255),
    "led_cyan": (66, 188, 238, 255),
    "led_blue": (64, 132, 224, 255),
    "orange": (226, 114, 28, 255),
    "orange_hi": (246, 150, 58, 255),
    "orange_dk": (164, 74, 18, 255),
    "cyan": (62, 168, 208, 255),
    "cyan_hi": (122, 216, 244, 255),
    "cyan_dk": (38, 104, 134, 255),
    "yellow": (234, 186, 40, 255),
    "yellow_hi": (250, 216, 94, 255),
    "yellow_dk": (168, 126, 24, 255),
    "charcoal": (38, 42, 48, 255),
    "charcoal_hi": (58, 64, 72, 255),
    # 木质（托盘）
    "wood_dk": (108, 74, 42, 255),
    "wood_mid": (146, 104, 62, 255),
    "wood_hi": (176, 132, 82, 255),
    "wood_rim": (78, 52, 28, 255),
    # 洁净 / 冷库冰白
    "ice_rim": (126, 156, 172, 255),
    "ice_dk": (168, 198, 214, 255),
    "ice_mid": (212, 230, 238, 255),
    "ice_hi": (238, 247, 252, 255),
    # 透明
    "clear": (0, 0, 0, 0),
}


def clamp(v: int) -> int:
    return max(0, min(255, v))


def shade(col: tuple[int, int, int, int], delta: int) -> tuple[int, int, int, int]:
    return (clamp(col[0] + delta), clamp(col[1] + delta), clamp(col[2] + delta), col[3])


def new_img(w: int = 16, h: int = 16, bg: tuple[int, int, int, int] = (0, 0, 0, 0)) -> Image.Image:
    from PIL import Image

    return Image.new("RGBA", (w, h), bg)


def px(img: Image.Image, x: int, y: int, col: tuple[int, int, int, int]) -> None:
    if 0 <= x < img.width and 0 <= y < img.height:
        img.putpixel((x, y), col)


def rect(img: Image.Image, x0: int, y0: int, x1: int, y1: int, col: tuple[int, int, int, int]) -> None:
    for y in range(max(0, y0), min(img.height, y1 + 1)):
        for x in range(max(0, x0), min(img.width, x1 + 1)):
            img.putpixel((x, y), col)


def border(img: Image.Image, x0: int, y0: int, x1: int, y1: int,
           top_left: tuple[int, int, int, int], bot_right: tuple[int, int, int, int]) -> None:
    for x in range(x0, x1 + 1):
        px(img, x, y0, top_left)
        px(img, x, y1, bot_right)
    for y in range(y0, y1 + 1):
        px(img, x0, y, top_left)
        px(img, x1, y, bot_right)


def add_noise(img: Image.Image, x0: int, y0: int, x1: int, y1: int, seed: int, amp: int = 6) -> None:
    """确定性微纹理噪声（拉丝/颗粒感），避免平涂塑料感。"""
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            r, g, b, a = img.getpixel((x, y))
            if a == 0:
                continue
            h = ((x * 374761393 + y * 668265263 + seed * 1442695041) ^ 0x5BF03635) & 0xFFFF
            d = (h % (2 * amp + 1)) - amp
            img.putpixel((x, y), (clamp(r + d), clamp(g + d), clamp(b + d), a))


def rivets(img: Image.Image, coords: list[tuple[int, int]],
           hi: tuple[int, int, int, int] = C["rivet"], sh: tuple[int, int, int, int] = C["rivet_sh"]) -> None:
    for x, y in coords:
        px(img, x, y, hi)
        px(img, x + 1, y + 1, sh)


def hazard_strip(img: Image.Image, x0: int, y0: int, x1: int, y1: int, period: int = 4) -> None:
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            if ((x + y) % period) < (period // 2):
                px(img, x, y, C["yellow"] if y == y0 else shade(C["yellow"], -12))
            else:
                px(img, x, y, C["charcoal"])


def base_casing(base: tuple[int, int, int, int] = C["steel_mid"],
                rim: tuple[int, int, int, int] = C["steel_rim"],
                seed: int = 1, with_rivets: bool = True, inner_inset: int = 2) -> Image.Image:
    """Core 风格工业机壳底板：外框 + 斜面高光/阴影 + 中心面板 + 四角铆钉。"""
    img = new_img(16, 16, base)
    border(img, 0, 0, 15, 15, rim, shade(rim, -12))
    border(img, 1, 1, 14, 14, shade(base, 24), shade(base, -22))
    if inner_inset >= 2:
        rect(img, inner_inset, inner_inset, 15 - inner_inset, 15 - inner_inset, shade(base, 4))
        border(img, inner_inset, inner_inset, 15 - inner_inset, 15 - inner_inset,
               shade(base, -18), shade(base, 18))
    add_noise(img, 2, 2, 13, 13, seed=seed, amp=4)
    if with_rivets:
        rivets(img, [(1, 1), (13, 1), (1, 13), (13, 13)],
               hi=shade(base, 54), sh=shade(rim, -6))
    return img


def hmi_front(frame_col: tuple[int, int, int, int] = C["steel_mid"],
              rim_col: tuple[int, int, int, int] = C["steel_rim"],
              led_strip: list[tuple[int, int, int, int]] | None = None,
              seed: int = 10) -> Image.Image:
    """Core 风格控制器正面：金属外框 + 深青灰 CRT 屏幕(2..13, 2..11) + 底部指示灯条(y=13)。"""
    img = new_img(16, 16, frame_col)
    border(img, 0, 0, 15, 15, rim_col, shade(rim_col, -14))
    border(img, 1, 1, 14, 14, shade(frame_col, 24), shade(frame_col, -24))
    # 屏幕凹槽
    rect(img, 2, 2, 13, 11, C["screen_bg"])
    border(img, 2, 2, 13, 11, shade(rim_col, -18), shade(frame_col, 14))
    # 微弱扫描线感
    for y in range(3, 11, 2):
        for x in range(3, 13):
            px(img, x, y, C["screen_bg2"])
    # 底部仪表栏
    rect(img, 2, 12, 13, 14, C["bezel_dark"])
    rect(img, 2, 12, 13, 12, shade(frame_col, -12))
    strip = led_strip or [C["led_green"], C["led_amber"], C["led_cyan"], C["led_cyan"]]
    px(img, 3, 13, strip[0])
    px(img, 5, 13, strip[1])
    px(img, 7, 13, C["bezel_light"])
    px(img, 9, 13, strip[2])
    px(img, 10, 13, strip[2])
    px(img, 11, 13, strip[3])
    px(img, 12, 13, strip[3])
    add_noise(img, 0, 0, 15, 1, seed=seed, amp=3)
    return img


def draw_bitmap(img: Image.Image, x0: int, y0: int, rows: list[str],
                palette: dict[str, tuple[int, int, int, int]]) -> None:
    for dy, row in enumerate(rows):
        for dx, ch in enumerate(row):
            if ch in palette:
                px(img, x0 + dx, y0 + dy, palette[ch])


def save_tex(path: Path, img: Image.Image) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    img.save(path, format="PNG")


def write_json(path: Path, data: object) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as fh:
        fh.write(json.dumps(data, ensure_ascii=False, indent=2) + "\n")


# ==================== 1. 工业箱（铁 / 钢 / 不锈钢） ====================
def make_crates() -> None:
    tiers = [
        ("industrial_crate_iron", (134, 136, 140, 255), (78, 80, 84, 255), (176, 146, 84, 255), 101),
        ("industrial_crate_steel", (92, 104, 114, 255), (48, 56, 64, 255), (226, 140, 42, 255), 102),
        ("industrial_crate_stainless", (174, 188, 198, 255), (96, 110, 120, 255), (72, 188, 232, 255), 103),
    ]
    for name, base, rim, latch, seed in tiers:
        # 侧面（加强筋 + 金属护角 + 锁扣）
        side = base_casing(base, rim, seed=seed, with_rivets=True, inner_inset=2)
        for y in (5, 8, 11):
            rect(side, 3, y, 12, y, shade(base, -20))
            rect(side, 3, y + 1, 12, y + 1, shade(base, 18))
        # 不锈钢斜向拉丝高光
        if "stainless" in name:
            for i in range(3, 12):
                px(side, i, 14 - i, shade(base, 36))
        # 顶部翻盖锁扣
        rect(side, 6, 2, 9, 4, rim)
        rect(side, 7, 3, 8, 4, latch)
        save_tex(TEX_BLOCK / f"{name}.png", side)

        # 顶面（十字加强筋 + 四个角件）
        top = base_casing(shade(base, 8), rim, seed=seed + 10, with_rivets=True, inner_inset=2)
        rect(top, 7, 3, 8, 12, shade(base, -14))
        rect(top, 3, 7, 12, 8, shade(base, -14))
        rect(top, 6, 6, 9, 9, shade(base, 24))
        border(top, 6, 6, 9, 9, rim, shade(base, 34))
        px(top, 7, 7, latch)
        px(top, 8, 8, latch)
        save_tex(TEX_BLOCK / f"{name}_top.png", top)

        write_json(MODELS_BLOCK / f"{name}.json", {
            "parent": "minecraft:block/cube_bottom_top",
            "textures": {
                "top": f"mi_storage:block/{name}_top",
                "bottom": f"mi_storage:block/{name}_top",
                "side": f"mi_storage:block/{name}",
            },
        })
        write_json(MODELS_ITEM / f"{name}.json", {"parent": f"mi_storage:block/{name}"})
        write_json(BLOCKSTATES / f"{name}.json", {"variants": {"": {"model": f"mi_storage:block/{name}"}}})


# ==================== 2. 托盘与物料笼（真 3D 轮廓） ====================
def make_pallet_and_cage() -> None:
    # 木托盘纹理（橡木板条 + 钉眼）
    wood = new_img(16, 16, C["wood_mid"])
    for y in range(16):
        c = C["wood_hi"] if y % 4 == 0 else (C["wood_dk"] if y % 4 == 3 else C["wood_mid"])
        rect(wood, 0, y, 15, y, c)
    border(wood, 0, 0, 15, 15, C["wood_rim"], C["wood_rim"])
    add_noise(wood, 1, 1, 14, 14, seed=201, amp=7)
    for x in (2, 7, 13):
        for y in (2, 7, 13):
            px(wood, x, y, C["steel_rim"])
    save_tex(TEX_BLOCK / "pallet.png", wood)

    # 3D 欧标木托盘模型（3 根底纵梁 + 5 根顶面木板，高 4/16，底部留出叉车插齿槽）
    elements = [
        # 3 根底纵梁
        {"from": [0, 0, 0], "to": [3, 2, 16], "faces": {d: {"texture": "#wood"} for d in ("north", "south", "east", "west", "up", "down")}},
        {"from": [6.5, 0, 0], "to": [9.5, 2, 16], "faces": {d: {"texture": "#wood"} for d in ("north", "south", "east", "west", "up", "down")}},
        {"from": [13, 0, 0], "to": [16, 2, 16], "faces": {d: {"texture": "#wood"} for d in ("north", "south", "east", "west", "up", "down")}},
    ]
    for z0, z1 in [(0, 2.6), (3.3, 5.9), (6.7, 9.3), (10.1, 12.7), (13.4, 16)]:
        elements.append({
            "from": [0, 2, z0], "to": [16, 4, z1],
            "faces": {d: {"texture": "#wood"} for d in ("north", "south", "east", "west", "up", "down")},
        })
    write_json(MODELS_BLOCK / "pallet.json", {
        "parent": "minecraft:block/block",
        "textures": {"wood": "mi_storage:block/pallet", "particle": "mi_storage:block/pallet"},
        "elements": elements,
    })
    write_json(MODELS_ITEM / "pallet.json", {"parent": "mi_storage:block/pallet"})
    write_json(BLOCKSTATES / "pallet.json", {"variants": {"": {"model": "mi_storage:block/pallet"}}})

    # 物料笼贴图（军绿/钢灰金属网格 + 透明镂空）
    cage_frame = (86, 102, 82, 255)
    cage_rim = (48, 58, 46, 255)
    cage_wire = (152, 168, 144, 255)
    cage = new_img(16, 16, C["clear"])
    border(cage, 0, 0, 15, 15, cage_rim, cage_rim)
    border(cage, 1, 1, 14, 14, cage_frame, shade(cage_frame, -14))
    for i in (4, 8, 11):
        for t in range(2, 14):
            px(cage, i, t, cage_wire)
            px(cage, t, i, cage_wire)
    # 底部实心钢托板（底部 3 像素）
    rect(cage, 1, 13, 14, 14, cage_frame)
    rivets(cage, [(1, 1), (13, 1), (1, 13), (13, 13)], hi=cage_wire, sh=cage_rim)
    save_tex(TEX_BLOCK / "cage.png", cage)

    cage_base = base_casing(cage_frame, cage_rim, seed=202, with_rivets=True, inner_inset=2)
    save_tex(TEX_BLOCK / "cage_base.png", cage_base)

    # 3D 物料笼模型（带镂空网格侧壁与 4 根钢立柱 + 底部钢托座）
    cage_els = [
        # 底部钢托盘座
        {"from": [0, 0, 0], "to": [16, 3, 16], "faces": {
            "up": {"texture": "#base"}, "down": {"texture": "#base"},
            "north": {"texture": "#base"}, "south": {"texture": "#base"},
            "east": {"texture": "#base"}, "west": {"texture": "#base"},
        }},
        # 4 根角立柱
        {"from": [0, 3, 0], "to": [2, 16, 2], "faces": {d: {"texture": "#base"} for d in ("north", "south", "east", "west", "up")}},
        {"from": [14, 3, 0], "to": [16, 16, 2], "faces": {d: {"texture": "#base"} for d in ("north", "south", "east", "west", "up")}},
        {"from": [0, 3, 14], "to": [2, 16, 16], "faces": {d: {"texture": "#base"} for d in ("north", "south", "east", "west", "up")}},
        {"from": [14, 3, 14], "to": [16, 16, 16], "faces": {d: {"texture": "#base"} for d in ("north", "south", "east", "west", "up")}},
        # 4 面网格侧壁（cutout）
        {"from": [2, 3, 0.5], "to": [14, 15, 1.5], "faces": {"north": {"texture": "#mesh"}, "south": {"texture": "#mesh"}}},
        {"from": [2, 3, 14.5], "to": [14, 15, 15.5], "faces": {"north": {"texture": "#mesh"}, "south": {"texture": "#mesh"}}},
        {"from": [0.5, 3, 2], "to": [1.5, 15, 14], "faces": {"east": {"texture": "#mesh"}, "west": {"texture": "#mesh"}}},
        {"from": [14.5, 3, 2], "to": [15.5, 15, 14], "faces": {"east": {"texture": "#mesh"}, "west": {"texture": "#mesh"}}},
        # 顶部四边框
        {"from": [2, 14.5, 0], "to": [14, 16, 1.5], "faces": {d: {"texture": "#base"} for d in ("north", "south", "up", "down")}},
        {"from": [2, 14.5, 14.5], "to": [14, 16, 16], "faces": {d: {"texture": "#base"} for d in ("north", "south", "up", "down")}},
        {"from": [0, 14.5, 2], "to": [1.5, 16, 14], "faces": {d: {"texture": "#base"} for d in ("east", "west", "up", "down")}},
        {"from": [14.5, 14.5, 2], "to": [16, 16, 14], "faces": {d: {"texture": "#base"} for d in ("east", "west", "up", "down")}},
    ]
    write_json(MODELS_BLOCK / "cage.json", {
        "parent": "minecraft:block/block",
        "render_type": "minecraft:cutout",
        "textures": {
            "mesh": "mi_storage:block/cage",
            "base": "mi_storage:block/cage_base",
            "particle": "mi_storage:block/cage_base",
        },
        "elements": cage_els,
    })
    write_json(MODELS_ITEM / "cage.json", {"parent": "mi_storage:block/cage"})
    write_json(BLOCKSTATES / "cage.json", {"variants": {"": {"model": "mi_storage:block/cage"}}})


# ==================== 3. 存取口（进料橙 / 出料青蓝 + 凸出接口圈） ====================
def make_access_port() -> None:
    body = base_casing(C["steel_mid"], C["steel_rim"], seed=301)
    save_tex(TEX_BLOCK / "access_port.png", body)

    for suffix, accent, accent_hi, accent_dk, inward in [
        ("in", C["orange"], C["orange_hi"], C["orange_dk"], True),
        ("out", C["cyan"], C["cyan_hi"], C["cyan_dk"], False),
    ]:
        face = base_casing(C["steel_mid"], C["steel_rim"], seed=302, with_rivets=False)
        # 四角 L 形护角（对齐 Core item_input_port）
        for cx, cy in [(0, 0), (13, 0), (0, 13), (13, 13)]:
            rect(face, cx, cy, cx + 2, cy + 2, accent)
            px(face, cx + 1, cy + 1, accent_hi)
        # 中央黑色吞吐口 + 方向箭头
        rect(face, 3, 3, 12, 12, C["charcoal"])
        border(face, 3, 3, 12, 12, accent_dk, accent_hi)
        arrow = [
            "...AA...",
            "..AAAA..",
            ".AA..AA.",
            "...AA...",
            "...AA...",
            "...AA...",
        ] if not inward else [
            "...AA...",
            "...AA...",
            "...AA...",
            ".AA..AA.",
            "..AAAA..",
            "...AA...",
        ]
        draw_bitmap(face, 4, 5, arrow, {"A": accent_hi})
        save_tex(TEX_BLOCK / f"access_port_{suffix}.png", face)

        # 顶面也标色角方便俯视分辨进/出口
        top = base_casing(C["steel_mid"], C["steel_rim"], seed=303, with_rivets=True)
        rect(top, 5, 5, 10, 10, C["charcoal"])
        border(top, 5, 5, 10, 10, accent, accent_dk)
        rect(top, 7, 7, 8, 8, accent_hi)
        save_tex(TEX_BLOCK / f"access_port_{suffix}_top.png", top)

        write_json(MODELS_BLOCK / f"access_port_{suffix}.json", {
            "parent": "minecraft:block/cube_bottom_top",
            "textures": {
                "top": f"mi_storage:block/access_port_{suffix}_top",
                "bottom": "mi_storage:block/access_port",
                "side": f"mi_storage:block/access_port_{suffix}",
            },
        })

    # 默认模型（物品模型 & ci_check 指向 access_port.json）
    write_json(MODELS_BLOCK / "access_port.json", {
        "parent": "mi_storage:block/access_port_in",
    })
    write_json(MODELS_ITEM / "access_port.json", {"parent": "mi_storage:block/access_port_in"})
    write_json(BLOCKSTATES / "access_port.json", {
        "variants": {
            "input=true": {"model": "mi_storage:block/access_port_in"},
            "input=false": {"model": "mi_storage:block/access_port_out"},
        }
    })


# ==================== 4. 物流设备（辊筒 / 分拣器 / 称重台 / 扫描门） ====================
def make_logistics() -> None:
    # 导轨侧边（对齐 Core conveyor_rail：上方黄黑警示带 + 深钢导轨）
    rail = new_img(16, 16, C["steel_dark"])
    hazard_strip(rail, 0, 0, 15, 2, period=4)
    rect(rail, 0, 3, 15, 3, C["steel_rim"])
    rect(rail, 0, 4, 15, 14, C["steel_mid"])
    rect(rail, 0, 15, 15, 15, C["steel_rim"])
    add_noise(rail, 0, 4, 15, 14, seed=401, amp=4)
    save_tex(TEX_BLOCK / "roller_rail.png", rail)

    # 银色金属滚筒材质（圆柱明暗过渡）
    roller_bar = new_img(16, 16, C["steel_light"])
    for y in range(16):
        sh = int(28 * math.sin((y / 15.0) * math.pi)) - 8
        rect(roller_bar, 0, y, 15, y, shade(C["steel_light"], sh))
    rect(roller_bar, 0, 0, 15, 0, C["steel_rim"])
    rect(roller_bar, 0, 15, 15, 15, C["steel_rim"])
    save_tex(TEX_BLOCK / "roller.png", roller_bar)

    # 3D 辊筒输送线模型（两侧钢轨 + 5 根圆柱滚筒 + 支腿底座，面向 north 前进）
    roller_els = [
        # 左/右钢轨
        {"from": [0, 0, 0], "to": [2, 6, 16], "faces": {d: {"texture": "#rail"} for d in ("north", "south", "east", "west", "up", "down")}},
        {"from": [14, 0, 0], "to": [16, 6, 16], "faces": {d: {"texture": "#rail"} for d in ("north", "south", "east", "west", "up", "down")}},
        # 底部承重横梁
        {"from": [2, 1, 1], "to": [14, 3, 15], "faces": {d: {"texture": "#rail"} for d in ("north", "south", "up", "down")}},
    ]
    for z in (1.0, 4.0, 7.0, 10.0, 13.0):
        roller_els.append({
            "from": [2, 3.2, z], "to": [14, 5.4, z + 2.0],
            "faces": {d: {"texture": "#roller"} for d in ("north", "south", "up", "down")},
        })
    write_json(MODELS_BLOCK / "roller.json", {
        "parent": "minecraft:block/block",
        "textures": {
            "rail": "mi_storage:block/roller_rail",
            "roller": "mi_storage:block/roller",
            "particle": "mi_storage:block/roller_rail",
        },
        "elements": roller_els,
    })
    write_json(MODELS_ITEM / "roller.json", {"parent": "mi_storage:block/roller"})
    write_json(BLOCKSTATES / "roller.json", {
        "variants": {
            "facing=north": {"model": "mi_storage:block/roller"},
            "facing=east": {"model": "mi_storage:block/roller", "y": 90},
            "facing=south": {"model": "mi_storage:block/roller", "y": 180},
            "facing=west": {"model": "mi_storage:block/roller", "y": 270},
        }
    })

    # 分拣器顶面（深钢面板 + 三向绿色/橙色分流箭头）
    sorter_top = base_casing((82, 96, 78, 255), C["steel_rim"], seed=402)
    rect(sorter_top, 3, 3, 12, 12, C["charcoal"])
    diverter_bmp = [
        "....GG....",
        "...GGGG...",
        "....GG....",
        ".A..GG..B.",
        "AA.GGGG.BB",
        ".A..GG..B.",
        "....GG....",
        "....GG....",
    ]
    draw_bitmap(sorter_top, 3, 4, diverter_bmp, {
        "G": C["led_green"], "A": C["orange_hi"], "B": C["led_cyan"],
    })
    save_tex(TEX_BLOCK / "sorter.png", sorter_top)

    sorter_els = [
        # 底座主体（高 6/16，与辊筒齐平对接）
        {"from": [0, 0, 0], "to": [16, 6, 16], "faces": {
            "up": {"texture": "#top"}, "down": {"texture": "#rail"},
            "north": {"texture": "#rail"}, "south": {"texture": "#rail"},
            "east": {"texture": "#rail"}, "west": {"texture": "#rail"},
        }},
        # 两侧分拣传感器凸块
        {"from": [0, 6, 5], "to": [2, 9, 11], "faces": {d: {"texture": "#top"} for d in ("north", "south", "east", "west", "up")}},
        {"from": [14, 6, 5], "to": [16, 9, 11], "faces": {d: {"texture": "#top"} for d in ("north", "south", "east", "west", "up")}},
    ]
    write_json(MODELS_BLOCK / "sorter.json", {
        "parent": "minecraft:block/block",
        "textures": {
            "top": "mi_storage:block/sorter",
            "rail": "mi_storage:block/roller_rail",
            "particle": "mi_storage:block/sorter",
        },
        "elements": sorter_els,
    })
    write_json(MODELS_ITEM / "sorter.json", {"parent": "mi_storage:block/sorter"})
    write_json(BLOCKSTATES / "sorter.json", {
        "variants": {
            "facing=north": {"model": "mi_storage:block/sorter"},
            "facing=east": {"model": "mi_storage:block/sorter", "y": 90},
            "facing=south": {"model": "mi_storage:block/sorter", "y": 180},
            "facing=west": {"model": "mi_storage:block/sorter", "y": 270},
        }
    })

    # 称重台：低矮工业地磅平台（黄黑边框 + 防滑花纹钢板 + 电子称重读数栏）
    scale_top = new_img(16, 16, C["steel_dark"])
    hazard_strip(scale_top, 0, 0, 15, 15, period=4)
    rect(scale_top, 2, 2, 13, 13, C["steel_mid"])
    border(scale_top, 2, 2, 13, 13, C["steel_rim"], C["steel_hi"])
    # 防滑花纹菱形点
    for y in range(4, 12, 2):
        for x in range(4 + (y % 4 == 0), 12, 2):
            px(scale_top, x, y, C["steel_hi"])
            px(scale_top, x, y + 1, C["steel_dark"])
    # 中心称重读数槽
    rect(scale_top, 4, 6, 11, 9, C["screen_bg"])
    rect(scale_top, 5, 7, 10, 8, C["led_amber"])
    px(scale_top, 7, 7, C["screen_bg"])
    px(scale_top, 9, 8, C["screen_bg"])
    save_tex(TEX_BLOCK / "weigh_scale.png", scale_top)

    scale_side = new_img(16, 16, C["steel_dark"])
    hazard_strip(scale_side, 0, 10, 15, 12, period=4)
    rect(scale_side, 0, 13, 15, 15, C["steel_rim"])
    rect(scale_side, 4, 11, 11, 14, C["screen_bg"])
    rect(scale_side, 5, 12, 10, 13, C["led_green"])
    save_tex(TEX_BLOCK / "weigh_scale_side.png", scale_side)

    write_json(MODELS_BLOCK / "weigh_scale.json", {
        "parent": "minecraft:block/block",
        "textures": {
            "top": "mi_storage:block/weigh_scale",
            "side": "mi_storage:block/weigh_scale_side",
            "particle": "mi_storage:block/weigh_scale",
        },
        "elements": [
            {"from": [0, 0, 0], "to": [16, 4, 16], "faces": {
                "up": {"texture": "#top"}, "down": {"texture": "#side"},
                "north": {"texture": "#side", "uv": [0, 10, 16, 16]},
                "south": {"texture": "#side", "uv": [0, 10, 16, 16]},
                "east": {"texture": "#side", "uv": [0, 10, 16, 16]},
                "west": {"texture": "#side", "uv": [0, 10, 16, 16]},
            }},
            {"from": [1, 4, 1], "to": [15, 5.2, 15], "faces": {
                "up": {"texture": "#top"},
                "north": {"texture": "#top", "uv": [0, 0, 16, 2]},
                "south": {"texture": "#top", "uv": [0, 0, 16, 2]},
                "east": {"texture": "#top", "uv": [0, 0, 16, 2]},
                "west": {"texture": "#top", "uv": [0, 0, 16, 2]},
            }},
        ],
    })
    write_json(MODELS_ITEM / "weigh_scale.json", {"parent": "mi_storage:block/weigh_scale"})
    write_json(BLOCKSTATES / "weigh_scale.json", {"variants": {"": {"model": "mi_storage:block/weigh_scale"}}})

    # 扫描门：真实 3D 门框龙门架 + 青色激光扫描条 + 顶部状态灯
    gate_body = base_casing((76, 92, 108, 255), C["steel_rim"], seed=405)
    rect(gate_body, 3, 6, 12, 9, C["screen_bg"])
    rect(gate_body, 4, 7, 11, 8, C["led_cyan"])
    px(gate_body, 3, 3, C["led_green"])
    px(gate_body, 12, 3, C["led_amber"])
    save_tex(TEX_BLOCK / "scan_gate.png", gate_body)

    laser = new_img(16, 16, (50, 215, 255, 180))
    rect(laser, 0, 6, 15, 9, (180, 245, 255, 235))
    save_tex(TEX_BLOCK / "scan_gate_laser.png", laser)

    write_json(MODELS_BLOCK / "scan_gate.json", {
        "parent": "minecraft:block/block",
        "render_type": "minecraft:translucent",
        "textures": {
            "body": "mi_storage:block/scan_gate",
            "rail": "mi_storage:block/roller_rail",
            "laser": "mi_storage:block/scan_gate_laser",
            "particle": "mi_storage:block/scan_gate",
        },
        "elements": [
            # 底座托台
            {"from": [0, 0, 0], "to": [16, 4, 16], "faces": {d: {"texture": "#rail"} for d in ("north", "south", "east", "west", "up", "down")}},
            # 左/右立柱
            {"from": [0, 4, 5], "to": [2.5, 16, 11], "faces": {d: {"texture": "#body"} for d in ("north", "south", "east", "west", "up")}},
            {"from": [13.5, 4, 5], "to": [16, 16, 11], "faces": {d: {"texture": "#body"} for d in ("north", "south", "east", "west", "up")}},
            # 顶部龙门横梁
            {"from": [2.5, 13, 5], "to": [13.5, 16, 11], "faces": {d: {"texture": "#body"} for d in ("north", "south", "up", "down")}},
            # 半透明青色扫描光幕
            {"from": [2.5, 4, 7.6], "to": [13.5, 13, 8.4], "faces": {"north": {"texture": "#laser"}, "south": {"texture": "#laser"}}},
        ],
    })
    write_json(MODELS_ITEM / "scan_gate.json", {"parent": "mi_storage:block/scan_gate"})
    write_json(BLOCKSTATES / "scan_gate.json", {"variants": {"": {"model": "mi_storage:block/scan_gate"}}})


# ==================== 5. 货架 / 高密度货架 / 立体库 / 料箱库 ====================
def make_racks_and_asrs() -> None:
    # 托盘货架控制器：深屏货架图标 + 绿/橙指示灯
    rc = hmi_front((76, 88, 100, 255), C["steel_rim"],
                   [C["led_green"], C["orange_hi"], C["led_cyan"], C["led_green"]], seed=501)
    rack_icon = [
        "B........B",
        "B.WW..WW.B",
        "BOOOOOOOOB",
        "B.WW.....B",
        "BOOOOOOOOB",
        "B........B",
    ]
    draw_bitmap(rc, 3, 4, rack_icon, {"B": C["led_blue"], "O": C["orange_hi"], "W": C["wood_hi"]})
    save_tex(TEX_BLOCK / "rack_controller.png", rc)
    rc_side = base_casing((76, 88, 100, 255), C["steel_rim"], seed=502)
    save_tex(TEX_BLOCK / "rack_controller_side.png", rc_side)
    write_json(MODELS_BLOCK / "rack_controller.json", {
        "parent": "minecraft:block/cube_bottom_top",
        "textures": {
            "top": "mi_storage:block/rack_controller_side",
            "bottom": "mi_storage:block/rack_controller_side",
            "side": "mi_storage:block/rack_controller",
        },
    })
    write_json(MODELS_ITEM / "rack_controller.json", {"parent": "mi_storage:block/rack_controller"})
    write_json(BLOCKSTATES / "rack_controller.json", {"variants": {"": {"model": "mi_storage:block/rack_controller"}}})

    # 托盘货架段：经典工业重型货架（蓝色钢立柱 + 橙色横梁 + 交叉斜撑）
    bay = new_img(16, 16, C["charcoal"])
    rect(bay, 0, 0, 2, 15, (48, 86, 134, 255))
    rect(bay, 13, 0, 15, 15, (48, 86, 134, 255))
    rect(bay, 1, 0, 1, 15, (78, 128, 186, 255))
    rect(bay, 14, 0, 14, 15, (78, 128, 186, 255))
    # 两条橙色载重横梁
    for y0 in (1, 8):
        rect(bay, 2, y0, 13, y0 + 1, C["orange"])
        rect(bay, 2, y0, 13, y0, C["orange_hi"])
        rect(bay, 2, y0 + 2, 13, y0 + 2, C["orange_dk"])
    # 背后斜向加强筋
    for i in range(3, 13):
        px(bay, i, i, C["steel_dark"])
        px(bay, 15 - i, i, C["steel_dark"])
    save_tex(TEX_BLOCK / "rack_bay.png", bay)
    write_json(MODELS_BLOCK / "rack_bay.json", {
        "parent": "minecraft:block/cube_all",
        "textures": {"all": "mi_storage:block/rack_bay"},
    })
    write_json(MODELS_ITEM / "rack_bay.json", {"parent": "mi_storage:block/rack_bay"})
    write_json(BLOCKSTATES / "rack_bay.json", {"variants": {"": {"model": "mi_storage:block/rack_bay"}}})

    # 驶入式货架（LIFO 深巷道：蓝色重型立柱 + 堆叠货托 + 进出折返箭头）
    drive = hmi_front((82, 98, 112, 255), C["steel_rim"],
                      [C["led_amber"], C["led_amber"], C["led_blue"], C["led_blue"]], seed=503)
    draw_bitmap(drive, 3, 3, [
        "B.YYYYYY.B",
        "B.OOOOOO.B",
        "B.YYYYYY.B",
        "B........B",
        "B..CCCCC.B",
        "B.CC.....B",
        "B..CCCCC.B",
    ], {"B": C["led_blue"], "Y": C["yellow_hi"], "O": C["orange"], "C": C["led_cyan"]})
    save_tex(TEX_BLOCK / "drive_in_rack.png", drive)
    write_json(MODELS_BLOCK / "drive_in_rack.json", {
        "parent": "minecraft:block/cube_bottom_top",
        "textures": {
            "top": "mi_storage:block/rack_bay",
            "bottom": "mi_storage:block/rack_controller_side",
            "side": "mi_storage:block/drive_in_rack",
        },
    })
    write_json(MODELS_ITEM / "drive_in_rack.json", {"parent": "mi_storage:block/drive_in_rack"})
    write_json(BLOCKSTATES / "drive_in_rack.json", {"variants": {"": {"model": "mi_storage:block/drive_in_rack"}}})

    # 重力货架（FIFO 倾斜流利辊筒 + 绿色前进流向）
    grav = hmi_front((114, 102, 82, 255), C["steel_rim"],
                     [C["led_green"], C["led_green"], C["orange_hi"], C["orange_hi"]], seed=504)
    draw_bitmap(grav, 3, 3, [
        "GG........",
        ".GGG..OOOO",
        "..GGGG..OO",
        "...GGGG.OO",
        "OOOO..GG..",
        "OO.....G..",
        "GGGGGGGGGG",
    ], {"G": C["led_green"], "O": C["orange_hi"]})
    save_tex(TEX_BLOCK / "gravity_rack.png", grav)
    write_json(MODELS_BLOCK / "gravity_rack.json", {
        "parent": "minecraft:block/cube_bottom_top",
        "textures": {
            "top": "mi_storage:block/roller",
            "bottom": "mi_storage:block/rack_controller_side",
            "side": "mi_storage:block/gravity_rack",
        },
    })
    write_json(MODELS_ITEM / "gravity_rack.json", {"parent": "mi_storage:block/gravity_rack"})
    write_json(BLOCKSTATES / "gravity_rack.json", {"variants": {"": {"model": "mi_storage:block/gravity_rack"}}})

    # 立体仓库（单深 / 双深）：T4 堆垛机立柱 + 高密货格矩阵
    for name, frame_col, dual, seed in [
        ("asrs_single", (92, 108, 124, 255), False, 505),
        ("asrs_double", (64, 82, 102, 255), True, 506),
    ]:
        img = hmi_front(frame_col, C["steel_rim"],
                        [C["led_green"], C["led_cyan"], C["led_amber"] if dual else C["led_cyan"], C["led_green"]],
                        seed=seed)
        icon = [
            "C.C.MM.C.C",
            "C.C.MM.C.C",
            "....MM....",
            "C.C.MM.C.C",
            "C.C.MM.C.C",
            "....MM....",
            "GGGGGGGGGG",
        ] if not dual else [
            "CCY.MM.YCC",
            "CCY.MM.YCC",
            "....MM....",
            "CCY.MM.YCC",
            "CCY.MM.YCC",
            "....MM....",
            "YYYYYYYYYY",
        ]
        draw_bitmap(img, 3, 3, icon, {
            "C": C["led_cyan"], "Y": C["yellow_hi"], "M": C["steel_hi"], "G": C["led_green"],
        })
        save_tex(TEX_BLOCK / f"{name}.png", img)
        side = base_casing(frame_col, C["steel_rim"], seed=seed + 10)
        rect(side, 3, 4, 12, 5, C["charcoal"])
        rect(side, 3, 7, 12, 8, C["charcoal"])
        rect(side, 3, 10, 12, 11, C["charcoal"])
        save_tex(TEX_BLOCK / f"{name}_side.png", side)
        write_json(MODELS_BLOCK / f"{name}.json", {
            "parent": "minecraft:block/cube_bottom_top",
            "textures": {
                "top": f"mi_storage:block/{name}_side",
                "bottom": f"mi_storage:block/{name}_side",
                "side": f"mi_storage:block/{name}",
            },
        })
        write_json(MODELS_ITEM / f"{name}.json", {"parent": f"mi_storage:block/{name}"})
        write_json(BLOCKSTATES / f"{name}.json", {"variants": {"": {"model": f"mi_storage:block/{name}"}}})

    # 料箱穿梭库（Miniload）：4x4 密集料箱矩阵 + 青绿穿梭车
    ml = hmi_front((96, 120, 134, 255), C["steel_rim"],
                   [C["led_cyan"], C["led_green"], C["led_cyan"], C["led_cyan"]], seed=507)
    draw_bitmap(ml, 3, 3, [
        "B.B.B.B.B.",
        "..........",
        "B.B.G.B.B.",
        "....GG....",
        "B.B.B.B.B.",
        "..........",
        "CCCCCCCCCC",
    ], {"B": C["cyan_hi"], "G": C["led_green"], "C": C["steel_light"]})
    save_tex(TEX_BLOCK / "miniload.png", ml)
    write_json(MODELS_BLOCK / "miniload.json", {
        "parent": "minecraft:block/cube_bottom_top",
        "textures": {
            "top": "mi_storage:block/asrs_single_side",
            "bottom": "mi_storage:block/asrs_single_side",
            "side": "mi_storage:block/miniload",
        },
    })
    write_json(MODELS_ITEM / "miniload.json", {"parent": "mi_storage:block/miniload"})
    write_json(BLOCKSTATES / "miniload.json", {"variants": {"": {"model": "mi_storage:block/miniload"}}})


# ==================== 6. 散料设施（料仓 / 振动器 / 堆场标桩 / 大型筒仓 / 外壳） ====================
def make_bulk() -> None:
    # 料仓侧壁（垂直瓦楞钢 + 底部锥形出料口标识）
    silo_side = base_casing((118, 124, 132, 255), C["steel_rim"], seed=601, with_rivets=True)
    for x in (4, 7, 10, 12):
        rect(silo_side, x, 3, x, 12, C["steel_dark"])
        rect(silo_side, x + 1, 3, x + 1, 12, C["steel_hi"])
    # 中央料位窗
    rect(silo_side, 6, 4, 9, 11, C["screen_bg"])
    rect(silo_side, 7, 7, 8, 10, C["yellow"])
    save_tex(TEX_BLOCK / "silo.png", silo_side)

    # 料仓顶面（圆形顶部进料人孔）
    silo_top = base_casing((124, 130, 138, 255), C["steel_rim"], seed=602)
    for y in range(4, 12):
        for x in range(4, 12):
            d2 = (x - 7.5) ** 2 + (y - 7.5) ** 2
            if d2 <= 12.5:
                px(silo_top, x, y, C["charcoal"] if d2 <= 7.5 else C["steel_rim"])
    save_tex(TEX_BLOCK / "silo_top.png", silo_top)

    write_json(MODELS_BLOCK / "silo.json", {
        "parent": "minecraft:block/cube_bottom_top",
        "textures": {
            "top": "mi_storage:block/silo_top",
            "bottom": "mi_storage:block/silo_top",
            "side": "mi_storage:block/silo",
        },
    })
    write_json(MODELS_ITEM / "silo.json", {"parent": "mi_storage:block/silo"})
    write_json(BLOCKSTATES / "silo.json", {"variants": {"": {"model": "mi_storage:block/silo"}}})

    # 振动器（powered=false / powered=true 两套视觉状态！）
    for suffix, on in [("off", False), ("on", True)]:
        vib = base_casing((106, 100, 88, 255), C["steel_rim"], seed=603)
        # 铜线圈 + 偏心转子
        rect(vib, 3, 4, 12, 11, C["charcoal"])
        coil_col = C["orange_hi"] if on else (154, 92, 46, 255)
        for x in (4, 6, 8, 10):
            rect(vib, x, 5, x + 1, 10, coil_col)
            rect(vib, x + 1, 5, x + 1, 10, shade(coil_col, -28))
        # 状态指示灯条
        led = C["led_green"] if on else C["led_red_dim"]
        rect(vib, 5, 2, 10, 2, led)
        if on:
            # 振动波纹高光
            px(vib, 2, 7, C["yellow_hi"])
            px(vib, 13, 7, C["yellow_hi"])
            px(vib, 2, 9, C["yellow_hi"])
            px(vib, 13, 9, C["yellow_hi"])
        save_tex(TEX_BLOCK / f"vibrator_{suffix}.png", vib)
        if not on:
            save_tex(TEX_BLOCK / "vibrator.png", vib)
        write_json(MODELS_BLOCK / f"vibrator_{suffix}.json", {
            "parent": "minecraft:block/cube_all",
            "textures": {"all": f"mi_storage:block/vibrator_{suffix}"},
        })
    write_json(MODELS_BLOCK / "vibrator.json", {"parent": "mi_storage:block/vibrator_off"})
    write_json(MODELS_ITEM / "vibrator.json", {"parent": "mi_storage:block/vibrator_off"})
    write_json(BLOCKSTATES / "vibrator.json", {
        "variants": {
            "powered=false": {"model": "mi_storage:block/vibrator_off"},
            "powered=true": {"model": "mi_storage:block/vibrator_on"},
        }
    })

    # 散料堆场标桩：真实 3D 测量界桩（混凝土底座 + 红白反光钢柱 + 黄色警示顶帽）
    stake_tex = new_img(16, 16, C["steel_mid"])
    rect(stake_tex, 0, 0, 15, 3, C["yellow"])
    rect(stake_tex, 0, 4, 15, 6, C["led_red"])
    rect(stake_tex, 0, 7, 15, 9, C["ice_hi"])
    rect(stake_tex, 0, 10, 15, 12, C["led_red"])
    rect(stake_tex, 0, 13, 15, 15, (144, 140, 130, 255))
    add_noise(stake_tex, 0, 0, 15, 15, seed=604, amp=5)
    save_tex(TEX_BLOCK / "yard_stake.png", stake_tex)

    write_json(MODELS_BLOCK / "yard_stake.json", {
        "parent": "minecraft:block/block",
        "textures": {"post": "mi_storage:block/yard_stake", "particle": "mi_storage:block/yard_stake"},
        "elements": [
            # 混凝土底座
            {"from": [4, 0, 4], "to": [12, 3, 12], "faces": {d: {"texture": "#post", "uv": [0, 13, 16, 16]} for d in ("north", "south", "east", "west", "up", "down")}},
            # 红白反光界桩立杆
            {"from": [6.5, 3, 6.5], "to": [9.5, 14, 9.5], "faces": {d: {"texture": "#post", "uv": [4, 4, 12, 13]} for d in ("north", "south", "east", "west")}},
            # 顶部黄色界标帽
            {"from": [5.5, 14, 5.5], "to": [10.5, 16, 10.5], "faces": {d: {"texture": "#post", "uv": [0, 0, 16, 4]} for d in ("north", "south", "east", "west", "up", "down")}},
        ],
    })
    write_json(MODELS_ITEM / "yard_stake.json", {"parent": "mi_storage:block/yard_stake"})
    write_json(BLOCKSTATES / "yard_stake.json", {"variants": {"": {"model": "mi_storage:block/yard_stake"}}})

    # 大型筒仓控制器 + 镀锌瓦楞筒仓外壳
    bs = hmi_front((144, 154, 162, 255), C["steel_rim"],
                   [C["led_green"], C["yellow_hi"], C["led_cyan"], C["led_green"]], seed=605)
    draw_bitmap(bs, 3, 3, [
        "..SSSSSS..",
        ".SYYYYYYS.",
        ".SYYYYYYS.",
        ".SYYYYYYS.",
        "..SYYYY...",
        "...SYY....",
        "....SS....",
    ], {"S": C["steel_hi"], "Y": C["yellow"]})
    save_tex(TEX_BLOCK / "bulk_silo.png", bs)

    shell = new_img(16, 16, (146, 156, 164, 255))
    for y in range(16):
        sh = 16 if y % 4 == 0 else (-16 if y % 4 == 2 else 0)
        rect(shell, 0, y, 15, y, shade((146, 156, 164, 255), sh))
    # 水平螺栓接缝带
    rect(shell, 0, 0, 15, 0, C["steel_rim"])
    rect(shell, 0, 15, 15, 15, C["steel_rim"])
    for x in (2, 7, 13):
        px(shell, x, 1, C["rivet"])
        px(shell, x, 14, C["rivet"])
    add_noise(shell, 0, 1, 15, 14, seed=606, amp=4)
    save_tex(TEX_BLOCK / "silo_shell.png", shell)

    write_json(MODELS_BLOCK / "bulk_silo.json", {
        "parent": "minecraft:block/cube_bottom_top",
        "textures": {
            "top": "mi_storage:block/silo_top",
            "bottom": "mi_storage:block/silo_shell",
            "side": "mi_storage:block/bulk_silo",
        },
    })
    write_json(MODELS_ITEM / "bulk_silo.json", {"parent": "mi_storage:block/bulk_silo"})
    write_json(BLOCKSTATES / "bulk_silo.json", {"variants": {"": {"model": "mi_storage:block/bulk_silo"}}})

    write_json(MODELS_BLOCK / "silo_shell.json", {
        "parent": "minecraft:block/cube_all",
        "textures": {"all": "mi_storage:block/silo_shell"},
    })
    write_json(MODELS_ITEM / "silo_shell.json", {"parent": "mi_storage:block/silo_shell"})
    write_json(BLOCKSTATES / "silo_shell.json", {"variants": {"": {"model": "mi_storage:block/silo_shell"}}})


# ==================== 7. 码垛机 / 拆垛机 ====================
def make_pallet_machines() -> None:
    # 码垛机：绿标 + 散件堆叠成托盘向下箭头
    pal = hmi_front((94, 118, 92, 255), C["steel_rim"],
                    [C["led_green"], C["led_green"], C["yellow_hi"], C["led_green"]], seed=701)
    draw_bitmap(pal, 3, 3, [
        ".BB.GG.BB.",
        "....GG....",
        "...GGGG...",
        "....GG....",
        ".BBBBBBBB.",
        ".WWWWWWWW.",
        ".W..WW..W.",
    ], {"B": C["steel_hi"], "G": C["led_green"], "W": C["wood_hi"]})
    save_tex(TEX_BLOCK / "palletizer.png", pal)

    # 拆垛机：橙红标 + 托盘拆出散件向上箭头
    dep = hmi_front((124, 96, 88, 255), C["steel_rim"],
                    [C["orange_hi"], C["orange_hi"], C["yellow_hi"], C["led_green"]], seed=702)
    draw_bitmap(dep, 3, 3, [
        ".BB.OO.BB.",
        "...OOOO...",
        "....OO....",
        "....OO....",
        ".BBBBBBBB.",
        ".WWWWWWWW.",
        ".W..WW..W.",
    ], {"B": C["steel_hi"], "O": C["orange_hi"], "W": C["wood_hi"]})
    save_tex(TEX_BLOCK / "depalletizer.png", dep)

    for name in ("palletizer", "depalletizer"):
        write_json(MODELS_BLOCK / f"{name}.json", {
            "parent": "minecraft:block/cube_bottom_top",
            "textures": {
                "top": "mi_storage:block/silo_top",
                "bottom": "mi_storage:block/access_port",
                "side": f"mi_storage:block/{name}",
            },
        })
        write_json(MODELS_ITEM / f"{name}.json", {"parent": f"mi_storage:block/{name}"})
        write_json(BLOCKSTATES / f"{name}.json", {"variants": {"": {"model": f"mi_storage:block/{name}"}}})


# ==================== 8. 流体与气体储罐（常压罐 / 防火堤 / 气柜 / 低温罐 / 球罐 / 球壳） ====================
def make_tanks() -> None:
    # 常压立式储罐（白灰焊板 + 垂直液位视镜，对齐 Core fluid_tank_controller）
    atm = hmi_front((148, 156, 166, 255), C["steel_rim"],
                    [C["led_green"], C["led_cyan"], C["led_cyan"], C["led_blue"]], seed=801)
    draw_bitmap(atm, 3, 3, [
        "..SSSSSS..",
        ".S......S.",
        ".S.CCCC.S.",
        ".S.CWWC.S.",
        ".S.CCCC.S.",
        ".S.CCCC.S.",
        "..SSSSSS..",
    ], {"S": C["steel_hi"], "C": C["led_cyan"], "W": C["ice_hi"]})
    save_tex(TEX_BLOCK / "atm_tank.png", atm)
    write_json(MODELS_BLOCK / "atm_tank.json", {
        "parent": "minecraft:block/cube_bottom_top",
        "textures": {
            "top": "mi_storage:block/silo_top",
            "bottom": "mi_storage:block/access_port",
            "side": "mi_storage:block/atm_tank",
        },
    })
    write_json(MODELS_ITEM / "atm_tank.json", {"parent": "mi_storage:block/atm_tank"})
    write_json(BLOCKSTATES / "atm_tank.json", {"variants": {"": {"model": "mi_storage:block/atm_tank"}}})

    # 防火堤（钢筋混凝土墙 + 顶部黄黑警示边缘）
    berm = new_img(16, 16, (132, 128, 118, 255))
    border(berm, 0, 0, 15, 15, (82, 78, 72, 255), (68, 64, 58, 255))
    hazard_strip(berm, 1, 1, 14, 2, period=4)
    rect(berm, 1, 3, 14, 3, (88, 84, 76, 255))
    # 混凝土预制块分缝
    rect(berm, 1, 9, 14, 9, (104, 100, 92, 255))
    rect(berm, 8, 4, 8, 9, (104, 100, 92, 255))
    rect(berm, 4, 10, 4, 14, (104, 100, 92, 255))
    rect(berm, 12, 10, 12, 14, (104, 100, 92, 255))
    add_noise(berm, 1, 4, 14, 14, seed=802, amp=8)
    save_tex(TEX_BLOCK / "berm.png", berm)
    berm_top = base_casing((142, 138, 128, 255), (82, 78, 72, 255), seed=803, with_rivets=False)
    add_noise(berm_top, 1, 1, 14, 14, seed=804, amp=8)
    save_tex(TEX_BLOCK / "berm_top.png", berm_top)
    write_json(MODELS_BLOCK / "berm.json", {
        "parent": "minecraft:block/cube_bottom_top",
        "textures": {
            "top": "mi_storage:block/berm_top",
            "bottom": "mi_storage:block/berm_top",
            "side": "mi_storage:block/berm",
        },
    })
    write_json(MODELS_ITEM / "berm.json", {"parent": "mi_storage:block/berm"})
    write_json(BLOCKSTATES / "berm.json", {"variants": {"": {"model": "mi_storage:block/berm"}}})

    # 气柜（青灰导架 + 恒压压力表）
    gas = hmi_front((104, 128, 128, 255), C["steel_rim"],
                    [C["led_green"], C["led_cyan"], C["led_green"], C["led_green"]], seed=805)
    draw_bitmap(gas, 3, 3, [
        "..CCCCCC..",
        ".C..WW..C.",
        "C..WGGW..C",
        "C..W.RW..C",
        "C...WW...C",
        ".C......C.",
        "..CCCCCC..",
    ], {"C": C["cyan_hi"], "W": C["ice_hi"], "G": C["led_green"], "R": C["orange_hi"]})
    save_tex(TEX_BLOCK / "gas_holder.png", gas)
    write_json(MODELS_BLOCK / "gas_holder.json", {
        "parent": "minecraft:block/cube_bottom_top",
        "textures": {
            "top": "mi_storage:block/silo_top",
            "bottom": "mi_storage:block/access_port",
            "side": "mi_storage:block/gas_holder",
        },
    })
    write_json(MODELS_ITEM / "gas_holder.json", {"parent": "mi_storage:block/gas_holder"})
    write_json(BLOCKSTATES / "gas_holder.json", {"variants": {"": {"model": "mi_storage:block/gas_holder"}}})

    # 低温储罐（冰蓝真空夹层不锈钢 + 雪花/零下温度计）
    cryo = hmi_front((114, 174, 198, 255), C["ice_rim"],
                     [C["led_cyan"], C["led_cyan"], C["ice_hi"], C["led_blue"]], seed=806)
    draw_bitmap(cryo, 3, 3, [
        "....II....",
        ".I..II..I.",
        "..I.II.I..",
        "IIIIIIIIII",
        "..I.II.I..",
        ".I..II..I.",
        "....II....",
    ], {"I": C["cyan_hi"]})
    px(cryo, 7, 6, C["ice_hi"])
    px(cryo, 8, 6, C["ice_hi"])
    save_tex(TEX_BLOCK / "cryo_tank.png", cryo)
    cryo_top = base_casing((154, 206, 224, 255), C["ice_rim"], seed=807)
    rect(cryo_top, 5, 5, 10, 10, C["steel_dark"])
    rect(cryo_top, 6, 6, 9, 9, C["cyan_hi"])
    save_tex(TEX_BLOCK / "cryo_tank_top.png", cryo_top)
    write_json(MODELS_BLOCK / "cryo_tank.json", {
        "parent": "minecraft:block/cube_bottom_top",
        "textures": {
            "top": "mi_storage:block/cryo_tank_top",
            "bottom": "mi_storage:block/cryo_tank_top",
            "side": "mi_storage:block/cryo_tank",
        },
    })
    write_json(MODELS_ITEM / "cryo_tank.json", {"parent": "mi_storage:block/cryo_tank"})
    write_json(BLOCKSTATES / "cryo_tank.json", {"variants": {"": {"model": "mi_storage:block/cryo_tank"}}})

    # 球罐控制器（高压压力表 + 1.3/1.6 bar 红区刻度 + 暖钛白壳）
    st = hmi_front((166, 156, 134, 255), (92, 86, 74, 255),
                   [C["led_green"], C["yellow_hi"], C["led_red"], C["orange_hi"]], seed=808)
    draw_bitmap(st, 3, 3, [
        "..GGGGYR..",
        ".G......R.",
        "G...WW...R",
        "G...W.R..R",
        "G...WW...R",
        ".S......S.",
        "..SSSSSS..",
    ], {"G": C["led_green"], "Y": C["yellow_hi"], "R": C["led_red"], "W": C["ice_hi"], "S": C["steel_light"]})
    save_tex(TEX_BLOCK / "sphere_tank.png", st)

    # 球罐外壳（暖钛白压力容器焊板 + 弧面高光 + 铆钉）
    ss = base_casing((162, 154, 136, 255), (96, 90, 78, 255), seed=809, with_rivets=True, inner_inset=2)
    # 十字焊缝 + 中心微微鼓起的球壳高光
    rect(ss, 7, 2, 8, 13, (124, 118, 104, 255))
    rect(ss, 2, 7, 13, 8, (124, 118, 104, 255))
    rect(ss, 4, 4, 6, 6, (186, 178, 160, 255))
    save_tex(TEX_BLOCK / "sphere_shell.png", ss)

    write_json(MODELS_BLOCK / "sphere_tank.json", {
        "parent": "minecraft:block/cube_bottom_top",
        "textures": {
            "top": "mi_storage:block/sphere_shell",
            "bottom": "mi_storage:block/sphere_shell",
            "side": "mi_storage:block/sphere_tank",
        },
    })
    write_json(MODELS_ITEM / "sphere_tank.json", {"parent": "mi_storage:block/sphere_tank"})
    write_json(BLOCKSTATES / "sphere_tank.json", {"variants": {"": {"model": "mi_storage:block/sphere_tank"}}})

    write_json(MODELS_BLOCK / "sphere_shell.json", {
        "parent": "minecraft:block/cube_all",
        "textures": {"all": "mi_storage:block/sphere_shell"},
    })
    write_json(MODELS_ITEM / "sphere_shell.json", {"parent": "mi_storage:block/sphere_shell"})
    write_json(BLOCKSTATES / "sphere_shell.json", {"variants": {"": {"model": "mi_storage:block/sphere_shell"}}})


# ==================== 9. 冷库 / 危险品库 / AGV 导引标记 ====================
def make_rooms_and_marker() -> None:
    # 冷库控制器（对齐 Core cleanroom_controller 冰白外框 + 对称雪花 + 左侧温度计条）
    cr = hmi_front(C["ice_mid"], C["ice_rim"],
                   [C["led_cyan"], C["led_cyan"], C["led_green"], C["ice_hi"]], seed=901)
    draw_bitmap(cr, 3, 3, [
        "...C....W.",
        ".C.C.C..W.",
        "..CCC...C.",
        "CCCCCCC.C.",
        "..CCC...C.",
        ".C.C.C..B.",
        "...C...BBB",
    ], {"C": C["cyan_hi"], "W": C["ice_hi"], "B": C["led_blue"]})
    save_tex(TEX_BLOCK / "cold_room.png", cr)

    # 冷库围护板（洁净冰白保温夹芯板 + 蓝色隔热密封胶缝）
    cp = base_casing(C["ice_mid"], C["ice_rim"], seed=902, with_rivets=False, inner_inset=2)
    rect(cp, 2, 2, 13, 13, C["ice_hi"])
    border(cp, 2, 2, 13, 13, C["ice_dk"], C["ice_rim"])
    rect(cp, 2, 8, 13, 8, C["ice_dk"])
    px(cp, 3, 3, C["cyan_hi"])
    px(cp, 12, 3, C["cyan_hi"])
    save_tex(TEX_BLOCK / "cold_panel.png", cp)

    write_json(MODELS_BLOCK / "cold_room.json", {
        "parent": "minecraft:block/cube_bottom_top",
        "textures": {
            "top": "mi_storage:block/cold_panel",
            "bottom": "mi_storage:block/cold_panel",
            "side": "mi_storage:block/cold_room",
        },
    })
    write_json(MODELS_ITEM / "cold_room.json", {"parent": "mi_storage:block/cold_room"})
    write_json(BLOCKSTATES / "cold_room.json", {"variants": {"": {"model": "mi_storage:block/cold_room"}}})
    write_json(MODELS_BLOCK / "cold_panel.json", {
        "parent": "minecraft:block/cube_all",
        "textures": {"all": "mi_storage:block/cold_panel"},
    })
    write_json(MODELS_ITEM / "cold_panel.json", {"parent": "mi_storage:block/cold_panel"})
    write_json(BLOCKSTATES / "cold_panel.json", {"variants": {"": {"model": "mi_storage:block/cold_panel"}}})

    # 危险品库控制器（黄黑警示边框 + 危险菱形标 + 红橙报警灯）
    hz = hmi_front((182, 146, 54, 255), C["charcoal"],
                   [C["led_red"], C["led_amber"], C["led_amber"], C["led_red"]], seed=903)
    draw_bitmap(hz, 3, 3, [
        "....YY....",
        "...YYYY...",
        "..YYKKYY..",
        ".YYYKKYYY.",
        "..YYYYYY..",
        "...YKKY...",
        "....YY....",
    ], {"Y": C["yellow_hi"], "K": C["charcoal"]})
    save_tex(TEX_BLOCK / "hazard_store.png", hz)

    # 危险品库围护墙（防爆深军绿装甲板 + 底部黄黑警示条 + 重型螺栓）
    hw = base_casing((112, 108, 86, 255), (56, 54, 44, 255), seed=904, with_rivets=True)
    hazard_strip(hw, 1, 12, 14, 14, period=4)
    rect(hw, 1, 11, 14, 11, C["charcoal"])
    rect(hw, 3, 5, 12, 6, (88, 84, 68, 255))
    save_tex(TEX_BLOCK / "haz_wall.png", hw)

    write_json(MODELS_BLOCK / "hazard_store.json", {
        "parent": "minecraft:block/cube_bottom_top",
        "textures": {
            "top": "mi_storage:block/haz_wall",
            "bottom": "mi_storage:block/haz_wall",
            "side": "mi_storage:block/hazard_store",
        },
    })
    write_json(MODELS_ITEM / "hazard_store.json", {"parent": "mi_storage:block/hazard_store"})
    write_json(BLOCKSTATES / "hazard_store.json", {"variants": {"": {"model": "mi_storage:block/hazard_store"}}})
    write_json(MODELS_BLOCK / "haz_wall.json", {
        "parent": "minecraft:block/cube_all",
        "textures": {"all": "mi_storage:block/haz_wall"},
    })
    write_json(MODELS_ITEM / "haz_wall.json", {"parent": "mi_storage:block/haz_wall"})
    write_json(BLOCKSTATES / "haz_wall.json", {"variants": {"": {"model": "mi_storage:block/haz_wall"}}})

    # AGV 地面导引标记（嵌入式工厂地砖：深钢底 + 亮黄黑警示框 + 青色光学定位十字）
    gm_top = new_img(16, 16, C["charcoal"])
    hazard_strip(gm_top, 0, 0, 15, 15, period=4)
    rect(gm_top, 2, 2, 13, 13, C["charcoal"])
    border(gm_top, 2, 2, 13, 13, C["steel_light"], C["steel_dark"])
    # 青色光学十字靶心
    rect(gm_top, 7, 4, 8, 11, C["led_cyan"])
    rect(gm_top, 4, 7, 11, 8, C["led_cyan"])
    rect(gm_top, 7, 7, 8, 8, C["ice_hi"])
    save_tex(TEX_BLOCK / "guide_marker.png", gm_top)
    gm_side = base_casing(C["steel_dark"], C["steel_rim"], seed=905, with_rivets=False)
    hazard_strip(gm_side, 1, 1, 14, 2, period=4)
    save_tex(TEX_BLOCK / "guide_marker_side.png", gm_side)
    write_json(MODELS_BLOCK / "guide_marker.json", {
        "parent": "minecraft:block/cube_bottom_top",
        "textures": {
            "top": "mi_storage:block/guide_marker",
            "bottom": "mi_storage:block/guide_marker_side",
            "side": "mi_storage:block/guide_marker_side",
        },
    })
    write_json(MODELS_ITEM / "guide_marker.json", {"parent": "mi_storage:block/guide_marker"})
    write_json(BLOCKSTATES / "guide_marker.json", {"variants": {"": {"model": "mi_storage:block/guide_marker"}}})


# ==================== 10. 独立物品 16x16 图标（标签 / 叉车 / AGV） ====================
def make_items() -> None:
    # 1) 物流条码标签（清晰斜向吊牌 + 挂绳 + 穿孔 + 醒目黑白条码）
    lbl = new_img(16, 16, C["clear"])
    draw_bitmap(lbl, 0, 0, [
        "...........SS...",
        "..........S..S..",
        ".........SOO..S.",
        "........SOPPO...",
        ".......SOP.PPO..",
        "......SOPPPPPO..",
        ".....SOPPKKPPPO.",
        "....SOPP.KKPPPO.",
        "...SOPPK.KPPPO..",
        "..SOPPKKKPPPO...",
        "..SOPPPPPPPPO...",
        "...SOPPPPPPO....",
        "....SOPPPPO.....",
        ".....SOOOO......",
        "................",
        "................",
    ], {
        "S": (196, 162, 108, 255),
        "O": (118, 92, 48, 255),
        "P": (248, 238, 198, 255),
        "K": (36, 40, 48, 255),
    })
    save_tex(TEX_ITEM / "label.png", lbl)

    # 2) 托盘叉车生成物品图标（高对比工业黄叉车：亮灰护顶架 + 警示顶灯 + 门架货叉 + 载货木箱 + 车轮）
    fk = new_img(16, 16, C["clear"])
    draw_bitmap(fk, 0, 0, [
        "................",
        "......OO...M....",
        "....SSSSS..M....",
        "...S....S..M....",
        "...S..C.S..M....",
        "...S....S..M....",
        "..SYYYYYYS.M.WW.",
        ".SYYYYYYYYSMLWW.",
        ".SYYHHHHYYSM.WW.",
        ".SYYYYYYYYSM....",
        ".SDDDDDDDDSM....",
        "..KWWKKWWK.MFFFF",
        "..WKW..WKW.M....",
        "...W....W.......",
        "................",
        "................",
    ], {
        "S": C["steel_light"],
        "K": C["charcoal"],
        "O": C["orange_hi"],
        "Y": C["yellow"],
        "H": C["yellow_hi"],
        "D": C["yellow_dk"],
        "M": C["steel_hi"],
        "L": C["steel_mid"],
        "F": C["ice_hi"],
        "W": C["wood_hi"],
        "C": C["led_cyan"],
    })
    # 车轮改深炭灰+浅灰轮毂，避免与木箱 W 混淆
    for wx, wy in [(3, 11), (4, 11), (7, 11), (8, 11), (2, 12), (4, 12), (7, 12), (9, 12), (3, 13), (8, 13)]:
        px(fk, wx, wy, (34, 38, 44, 255))
    px(fk, 3, 12, C["yellow_hi"])
    px(fk, 8, 12, C["yellow_hi"])
    save_tex(TEX_ITEM / "forklift_spawn_egg.png", fk)

    # 3) AGV 生成物品图标（低矮青白自动导引车 + 顶灯 + 警示护杠 + 驱动轮）
    ag = new_img(16, 16, C["clear"])
    draw_bitmap(ag, 0, 0, [
        "................",
        "................",
        "......CCCC......",
        ".....CIIIIC.....",
        "....KKKKKKKK....",
        "...KIIIIIIIIK...",
        "..KIIICCCCIIIK..",
        ".KIIIIIIIIIIIIK.",
        ".KCCCCCCCCCCCCK.",
        ".KYYKKYYKKYYKKK.",
        ".KDDDDDDDDDDDDK.",
        "..KKWWKKKKWWKK..",
        "...WWWW..WWWW...",
        "................",
        "................",
        "................",
    ], {
        "K": C["charcoal"],
        "I": C["ice_hi"],
        "C": C["led_cyan"],
        "Y": C["yellow_hi"],
        "D": C["steel_dark"],
        "W": (30, 34, 38, 255),
    })
    save_tex(TEX_ITEM / "agv_spawn_egg.png", ag)

    for item_name in ("label", "forklift_spawn_egg", "agv_spawn_egg"):
        write_json(MODELS_ITEM / f"{item_name}.json", {
            "parent": "minecraft:item/generated",
            "textures": {"layer0": f"mi_storage:item/{item_name}"},
        })


# ==================== 11. 实体 64x64 分区贴图图集（叉车 / AGV） ====================
def make_entities() -> None:
    """生成 64x64 实体贴图图集（4x4 个 16x16 分区），供 3D 多部件渲染器精确 UV 映射：
      (0,0) 主车身  (1,0) 警示配重/护杠  (2,0) 钢质门架/货叉  (3,0) 橡胶车轮
      (0,1) 驾驶舱/防滚架  (1,1) 状态灯/光学传感器  (2,1) 托盘木纹  (3,1) 深炭底座
    """
    # --- Forklift 64x64 atlas ---
    fk = new_img(64, 64, C["yellow"])
    # (0,0) 工业黄车身钢板
    body = base_casing(C["yellow"], C["yellow_dk"], seed=1001, with_rivets=True)
    rect(body, 3, 6, 12, 9, C["charcoal"])
    rect(body, 4, 7, 11, 8, C["yellow_hi"])
    fk.paste(body, (0, 0))
    # (1,0) 后部黄黑配重警示杠
    bumper = new_img(16, 16, C["charcoal"])
    hazard_strip(bumper, 0, 0, 15, 15, period=4)
    border(bumper, 0, 0, 15, 15, C["charcoal"], C["charcoal"])
    fk.paste(bumper, (16, 0))
    # (2,0) 深钢门架 / 货叉
    mast = base_casing(C["steel_dark"], C["steel_rim"], seed=1002, with_rivets=False)
    rect(mast, 6, 1, 9, 14, C["steel_light"])
    fk.paste(mast, (32, 0))
    # (3,0) 橡胶车轮 + 黄色轮毂
    wheel = new_img(16, 16, (30, 34, 38, 255))
    border(wheel, 0, 0, 15, 15, (20, 22, 26, 255), (46, 50, 56, 255))
    rect(wheel, 4, 4, 11, 11, C["yellow_dk"])
    rect(wheel, 5, 5, 10, 10, C["yellow"])
    rect(wheel, 7, 7, 8, 8, C["charcoal"])
    fk.paste(wheel, (48, 0))
    # (0,1) 驾驶舱 / 防滚架黑钢
    cage_steel = base_casing(C["charcoal_hi"], C["charcoal"], seed=1003, with_rivets=False)
    fk.paste(cage_steel, (0, 16))
    # (1,1) 车顶警示灯（琥珀橙）
    beacon = new_img(16, 16, C["orange_hi"])
    border(beacon, 0, 0, 15, 15, C["orange_dk"], C["yellow_hi"])
    rect(beacon, 4, 4, 11, 11, C["yellow_hi"])
    fk.paste(beacon, (16, 16))
    # (2,1) 座椅/操作台深灰
    seat = base_casing((66, 72, 78, 255), C["charcoal"], seed=1004, with_rivets=False)
    fk.paste(seat, (32, 16))
    # (3,1) 底盘暗钢
    under = base_casing(C["steel_rim"], C["charcoal"], seed=1005, with_rivets=False)
    fk.paste(under, (48, 16))
    save_tex(TEX_ENTITY / "forklift.png", fk)

    # --- AGV 64x64 atlas ---
    ag = new_img(64, 64, C["ice_mid"])
    # (0,0) 洁净冰白-青色车身
    abody = base_casing(C["ice_mid"], C["cyan_dk"], seed=1010, with_rivets=True)
    rect(abody, 2, 6, 13, 9, C["cyan"])
    rect(abody, 3, 7, 12, 8, C["cyan_hi"])
    ag.paste(abody, (0, 0))
    # (1,0) 黄黑安全防撞条
    ag.paste(bumper, (16, 0))
    # (2,0) 顶部举升载货平台（深钢 + 十字定位线）
    deck = base_casing(C["steel_dark"], C["steel_rim"], seed=1011, with_rivets=True)
    rect(deck, 7, 3, 8, 12, C["led_cyan"])
    rect(deck, 3, 7, 12, 8, C["led_cyan"])
    rect(deck, 6, 6, 9, 9, C["ice_hi"])
    ag.paste(deck, (32, 0))
    # (3,0) AGV 驱动轮（深黑 + 青色轮毂）
    awheel = new_img(16, 16, (28, 32, 36, 255))
    border(awheel, 0, 0, 15, 15, (18, 20, 24, 255), (48, 54, 60, 255))
    rect(awheel, 5, 5, 10, 10, C["cyan"])
    rect(awheel, 7, 7, 8, 8, C["ice_hi"])
    ag.paste(awheel, (48, 0))
    # (0,1) 深炭底盘
    ag.paste(under, (0, 16))
    # (1,1) 青绿运行状态灯带
    abeacon = new_img(16, 16, C["led_cyan"])
    border(abeacon, 0, 0, 15, 15, C["cyan_dk"], C["ice_hi"])
    rect(abeacon, 4, 4, 11, 11, C["led_green"])
    ag.paste(abeacon, (16, 16))
    # (2,1) 激光雷达传感器
    lidar = new_img(16, 16, C["charcoal"])
    rect(lidar, 2, 5, 13, 10, C["screen_bg"])
    rect(lidar, 3, 7, 12, 8, C["led_cyan"])
    ag.paste(lidar, (32, 16))
    ag.paste(cage_steel, (48, 16))
    save_tex(TEX_ENTITY / "agv.png", ag)


def make_loot_tables() -> int:
    count = 0
    for name in ALL_BLOCKS:
        if name in CUSTOM_DROP_BLOCKS:
            continue
        loot = {
            "type": "minecraft:block",
            "pools": [
                {
                    "rolls": 1,
                    "bonus_rolls": 0,
                    "entries": [
                        {"type": "minecraft:item", "name": f"mi_storage:{name}"},
                    ],
                    "conditions": [
                        {"condition": "minecraft:survives_explosion"},
                    ],
                }
            ],
            "random_sequence": f"mi_storage:blocks/{name}",
        }
        write_json(LOOT_BLOCKS_DIR / f"{name}.json", loot)
        count += 1
    return count


def make_mineable_tags() -> None:
    write_json(TAGS_MINEABLE / "pickaxe.json", {
        "replace": False,
        "values": [f"mi_storage:{name}" for name in PICKAXE_BLOCKS],
    })
    write_json(TAGS_MINEABLE / "axe.json", {
        "replace": False,
        "values": [f"mi_storage:{name}" for name in AXE_BLOCKS],
    })


def make_lang() -> None:
    write_json(LANG_DIR / "en_us.json", EN_US_LANG)
    write_json(LANG_DIR / "zh_cn.json", ZH_CN_LANG)


def run_art() -> None:
    from PIL import Image  # noqa: F401 - 确保 --art 模式缺少 Pillow 时立即提示

    make_crates()
    make_pallet_and_cage()
    make_access_port()
    make_logistics()
    make_racks_and_asrs()
    make_bulk()
    make_pallet_machines()
    make_tanks()
    make_rooms_and_marker()
    make_items()
    make_entities()

    b_count = len(list(TEX_BLOCK.glob("*.png")))
    i_count = len(list(TEX_ITEM.glob("*.png")))
    e_count = len(list(TEX_ENTITY.glob("*.png")))
    m_count = len(list(MODELS_BLOCK.glob("*.json")))
    print(f"美术资产生成完成: {b_count} 张方块贴图, {i_count} 张物品图标, {e_count} 张实体图集, {m_count} 个方块模型")


def run_data() -> None:
    loot_count = make_loot_tables()
    make_mineable_tags()
    make_lang()
    print(
        f"数据资产生成完成: {loot_count} 个方块战利品表, 2 个挖掘标签 "
        f"(pickaxe={len(PICKAXE_BLOCKS)}, axe={len(AXE_BLOCKS)}), "
        f"2 份语言文件 ({len(EN_US_LANG)} 键)"
    )


def main() -> None:
    parser = argparse.ArgumentParser(description="MI: Storage 美术与数据资产生成器")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--art", action="store_true", help="仅生成贴图、3D 模型与 blockstates（需 Pillow）")
    mode.add_argument("--data", action="store_true", help="仅生成 lang、loot_table 与 mineable 标签（无需 Pillow）")
    mode.add_argument("--all", action="store_true", help="生成全部资产（默认）")
    args = parser.parse_args()

    if args.art:
        run_art()
    elif args.data:
        run_data()
    else:
        run_art()
        run_data()


if __name__ == "__main__":
    main()
