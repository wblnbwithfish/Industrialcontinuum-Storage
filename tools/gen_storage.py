#!/usr/bin/env python3
"""MI: Storage 数据生成器（结构 / 研究 JSON）。

数值唯一来源：tools/balance.json。改数值后先改 balance.json，再重跑本脚本；
不要手改生成的 JSON（tools/balance_check.py 会校验是否同步）。
"""

from __future__ import annotations

import json
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
BALANCE_PATH = ROOT / "tools" / "balance.json"
STRUCTURE_DIR = ROOT / "mi-storage-neoforge" / "src" / "main" / "resources" / "data" / "mi_storage" / "mi" / "structure"
RESEARCH_DIR = ROOT / "mi-storage-neoforge" / "src" / "main" / "resources" / "data" / "mi_storage" / "mi" / "research"
RECIPE_DIR = ROOT / "mi-storage-neoforge" / "src" / "main" / "resources" / "data" / "mi_storage" / "recipe"


def load_balance() -> dict:
    with open(BALANCE_PATH, "r", encoding="utf-8") as fh:
        return json.load(fh)


def dumps(data: object) -> str:
    return json.dumps(data, ensure_ascii=False, indent=2) + "\n"


def render_pallet_rack(balance: dict) -> str:
    rack = balance["rack"]
    structure = {
        "kind": "modular",
        "controller": "mi_storage:rack_controller",
        "keys": {
            "B": "mi_storage:rack_bay",
        },
        "head": [
            ["B@B"],
            ["BBB"],
            ["BBB"],
        ],
        "segments": [
            {
                "name": "bay",
                "layers": [
                    ["BBB"],
                    ["BBB"],
                    ["BBB"],
                ],
                "min": 1,
                "max": rack["max_segments"],
            }
        ],
        "tail": [
            ["BBB"],
            ["BBB"],
            ["BBB"],
        ],
        "logic": "mi_storage:rack",
        "parameters": {
            "slots_per_segment": rack["slots_per_segment"],
            "access_ticks": rack["access_ticks"],
        },
    }
    return dumps(structure)


def _ingredient(spec: str) -> dict[str, str]:
    if spec.startswith("#"):
        return {"tag": spec[1:]}
    return {"item": spec}


def _shaped(
    result_id: str,
    pattern: list[str],
    key: dict[str, str],
    count: int = 1,
    category: str = "misc",
) -> str:
    return dumps({
        "type": "minecraft:crafting_shaped",
        "category": category,
        "pattern": pattern,
        "key": {k: _ingredient(v) for k, v in key.items()},
        "result": {
            "id": f"mi_storage:{result_id}",
            "count": count,
        },
    })


def _shapeless(
    result_id: str,
    ingredients: list[str],
    count: int = 1,
    category: str = "misc",
) -> str:
    return dumps({
        "type": "minecraft:crafting_shapeless",
        "category": category,
        "ingredients": [_ingredient(i) for i in ingredients],
        "result": {
            "id": f"mi_storage:{result_id}",
            "count": count,
        },
    })


def render_recipes() -> dict[str, str]:
    return {
        # T1 Unit Load & Crates
        "pallet.json": _shaped(
            "pallet",
            ["PPP", "S S", "PPP"],
            {"P": "#minecraft:planks", "S": "minecraft:stick"},
            count=2,
        ),
        "cage.json": _shaped(
            "cage",
            ["BBB", "BPB", "BBB"],
            {"B": "minecraft:iron_bars", "P": "mi_storage:pallet"},
        ),
        "industrial_crate_iron.json": _shaped(
            "industrial_crate_iron",
            ["IPI", "PCP", "IPI"],
            {"I": "minecraft:iron_ingot", "P": "#c:plates/iron", "C": "minecraft:chest"},
        ),
        "industrial_crate_steel.json": _shaped(
            "industrial_crate_steel",
            ["SPS", "PCP", "SPS"],
            {"S": "#c:ingots/steel", "P": "#c:plates/steel", "C": "mi_storage:industrial_crate_iron"},
        ),
        "industrial_crate_stainless.json": _shaped(
            "industrial_crate_stainless",
            ["PPP", "PCP", "PRP"],
            {"P": "#c:plates/stainless_steel", "C": "mi_storage:industrial_crate_steel", "R": "#c:rods/steel"},
        ),
        "label.json": _shapeless(
            "label",
            ["minecraft:paper", "minecraft:leather", "minecraft:iron_ingot"],
            count=4,
        ),
        "rack_controller.json": _shaped(
            "rack_controller",
            ["SBS", "FMF", "SCS"],
            {
                "S": "#c:plates/steel",
                "B": "mi:basic_controller",
                "F": "mi:steel_frame",
                "M": "mi:inventory_sensor",
                "C": "mi:data_cable",
            },
        ),
        "rack_bay.json": _shaped(
            "rack_bay",
            ["RSR", "F F", "RSR"],
            {"R": "#c:rods/steel", "S": "#c:plates/steel", "F": "mi:steel_frame"},
            count=2,
        ),
        "access_port.json": _shaped(
            "access_port",
            ["SHS", "CMC", "SDS"],
            {
                "S": "#c:plates/steel",
                "H": "minecraft:hopper",
                "C": "mi:conveyor",
                "M": "mi:machine_casing",
                "D": "mi:data_cable",
            },
        ),
        "roller.json": _shaped(
            "roller",
            ["RRR", "ICI"],
            {"R": "#c:rods/steel", "I": "#c:plates/iron", "C": "mi:conveyor"},
            count=4,
        ),
        "forklift_spawn_egg.json": _shaped(
            "forklift_spawn_egg",
            ["RSP", "MFM", "WGW"],
            {
                "R": "#c:rods/steel",
                "S": "mi:control_board",
                "P": "mi_storage:pallet",
                "M": "mi:electric_motor",
                "F": "mi:steel_frame",
                "W": "mi:synthetic_rubber",
                "G": "mi:gearbox",
            },
        ),

        # T1-T2 Bulk & Packaging
        "silo.json": _shaped(
            "silo",
            ["PHP", "PBP", "PHP"],
            {"P": "#c:plates/steel", "H": "minecraft:hopper", "B": "minecraft:barrel"},
        ),
        "vibrator.json": _shaped(
            "vibrator",
            ["PMP", "GCG", "PWP"],
            {
                "P": "#c:plates/iron",
                "M": "mi:electric_motor",
                "G": "#c:gears/steel",
                "C": "mi:lv_cable",
                "W": "minecraft:redstone",
            },
        ),
        "yard_stake.json": _shaped(
            "yard_stake",
            ["W", "R", "R"],
            {"W": "#minecraft:wool", "R": "#c:rods/steel"},
            count=4,
        ),
        "palletizer.json": _shaped(
            "palletizer",
            ["SAS", "CMC", "SPS"],
            {
                "S": "#c:plates/steel",
                "A": "mi:robotic_arm",
                "C": "mi:conveyor",
                "M": "mi:machine_casing",
                "P": "mi_storage:pallet",
            },
        ),
        "depalletizer.json": _shaped(
            "depalletizer",
            ["SAS", "PMC", "SHS"],
            {
                "S": "#c:plates/steel",
                "A": "mi:robotic_arm",
                "P": "mi_storage:pallet",
                "M": "mi:machine_casing",
                "C": "mi:conveyor",
                "H": "minecraft:hopper",
            },
        ),
        "sorter.json": _shaped(
            "sorter",
            ["SIS", "CRC", "SDS"],
            {
                "S": "#c:plates/steel",
                "I": "mi:sorter",
                "C": "mi:fast_conveyor",
                "R": "mi:control_board",
                "D": "mi:data_cable",
            },
        ),
        "weigh_scale.json": _shaped(
            "weigh_scale",
            ["PQP", "IMI", "PRP"],
            {
                "P": "#c:plates/steel",
                "Q": "minecraft:comparator",
                "I": "mi:inventory_sensor",
                "M": "mi_storage:roller",
                "R": "minecraft:redstone",
            },
        ),
        "scan_gate.json": _shaped(
            "scan_gate",
            ["SGS", "OCO", "SDS"],
            {
                "S": "#c:plates/steel",
                "G": "mi:industrial_glass",
                "O": "minecraft:observer",
                "C": "mi:inventory_sensor",
                "D": "mi:data_cable",
            },
        ),

        # T2-T3 Storage & Vessels
        "atm_tank.json": _shaped(
            "atm_tank",
            ["PLP", "SBS", "PFP"],
            {
                "P": "#c:plates/steel",
                "L": "mi:level_sensor",
                "S": "mi:steel_fluid_pipe",
                "B": "minecraft:bucket",
                "F": "mi:machine_casing",
            },
        ),
        "berm.json": _shaped(
            "berm",
            ["BBB", "SSS"],
            {"B": "minecraft:bricks", "S": "minecraft:smooth_stone"},
            count=4,
        ),
        "gas_holder.json": _shaped(
            "gas_holder",
            ["PRP", "FMF", "PSP"],
            {
                "P": "#c:plates/steel",
                "R": "mi:pressure_sensor",
                "F": "mi:steel_fluid_pipe",
                "M": "mi:machine_casing",
                "S": "mi:synthetic_rubber",
            },
        ),
        "bulk_silo.json": _shaped(
            "bulk_silo",
            ["PBP", "SMS", "PHP"],
            {
                "P": "#c:plates/steel",
                "B": "mi:basic_controller",
                "S": "mi_storage:silo_shell",
                "M": "mi:level_sensor",
                "H": "minecraft:hopper",
            },
        ),
        "silo_shell.json": _shaped(
            "silo_shell",
            ["GSG", "SFS", "GSG"],
            {"G": "mi:galvanized_steel_plate", "S": "#c:plates/steel", "F": "mi:steel_frame"},
            count=4,
        ),
        "drive_in_rack.json": _shaped(
            "drive_in_rack",
            ["BSB", "RFR", "BSB"],
            {
                "B": "mi_storage:rack_bay",
                "S": "#c:plates/steel",
                "R": "#c:rods/steel",
                "F": "mi:steel_frame",
            },
        ),
        "gravity_rack.json": _shaped(
            "gravity_rack",
            ["BLB", "RFR", "BLB"],
            {
                "B": "mi_storage:rack_bay",
                "L": "mi_storage:roller",
                "R": "#c:rods/steel",
                "F": "mi:steel_frame",
            },
        ),

        # T4-T5 High-Density, Vessels, Zones & AGV
        "cryo_tank.json": _shaped(
            "cryo_tank",
            ["SCS", "IPI", "SLS"],
            {
                "S": "#c:plates/stainless_steel",
                "C": "mi:cooling_coil",
                "I": "mi:insulation",
                "P": "mi:insulated_steel_fluid_pipe",
                "L": "mi:level_sensor",
            },
        ),
        "sphere_tank.json": _shaped(
            "sphere_tank",
            ["SPS", "HMH", "SBS"],
            {
                "S": "#c:plates/stainless_steel",
                "P": "mi:pressure_sensor",
                "H": "mi:high_pressure_pipe",
                "M": "mi:machine_casing",
                "B": "mi:advanced_control_board",
            },
        ),
        "sphere_shell.json": _shaped(
            "sphere_shell",
            ["SHS", "HFH", "SHS"],
            {
                "S": "#c:plates/stainless_steel",
                "H": "mi:high_pressure_pipe",
                "F": "mi:steel_frame",
            },
            count=4,
        ),
        "asrs_single.json": _shaped(
            "asrs_single",
            ["BAB", "GCG", "BMB"],
            {
                "B": "mi_storage:rack_bay",
                "A": "mi:robotic_arm",
                "G": "mi:gearbox",
                "C": "mi:advanced_control_board",
                "M": "mi:electric_motor",
            },
        ),
        "asrs_double.json": _shaped(
            "asrs_double",
            ["SGS", "ADA", "SMS"],
            {
                "S": "#c:plates/stainless_steel",
                "G": "mi:gearbox",
                "A": "mi_storage:asrs_single",
                "D": "mi:data_cable",
                "M": "mi:mv_cable",
            },
        ),
        "cold_room.json": _shaped(
            "cold_room",
            ["PCP", "IBI", "PLP"],
            {
                "P": "mi_storage:cold_panel",
                "C": "mi:cooling_coil",
                "I": "mi:insulation",
                "B": "mi:basic_controller",
                "L": "mi:level_sensor",
            },
        ),
        "cold_panel.json": _shaped(
            "cold_panel",
            ["AIA", "IKI", "AIA"],
            {"A": "#c:plates/aluminum", "I": "mi:insulation", "K": "minecraft:packed_ice"},
            count=4,
        ),
        "hazard_store.json": _shaped(
            "hazard_store",
            ["WBW", "PCP", "WDW"],
            {
                "W": "mi_storage:haz_wall",
                "B": "mi:advanced_control_board",
                "P": "mi:pressure_sensor",
                "C": "mi:machine_casing",
                "D": "mi:data_cable",
            },
        ),
        "haz_wall.json": _shaped(
            "haz_wall",
            ["SRS", "GBG", "SRS"],
            {
                "S": "#c:plates/stainless_steel",
                "R": "mi:synthetic_rubber",
                "G": "mi:industrial_glass",
                "B": "minecraft:bricks",
            },
            count=4,
        ),
        "miniload.json": _shaped(
            "miniload",
            ["ARA", "CMC", "ADA"],
            {
                "A": "#c:plates/aluminum",
                "R": "mi:robotic_arm",
                "C": "mi:fast_conveyor",
                "M": "mi:control_board",
                "D": "mi:data_cable",
            },
        ),
        "guide_marker.json": _shaped(
            "guide_marker",
            ["PCP", "DRD"],
            {
                "P": "#c:plastics",
                "C": "minecraft:copper_ingot",
                "D": "mi:data_cable",
                "R": "minecraft:redstone",
            },
            count=4,
        ),
        "agv_spawn_egg.json": _shaped(
            "agv_spawn_egg",
            ["ACA", "MFM", "WDW"],
            {
                "A": "#c:plates/aluminum",
                "C": "mi:advanced_control_board",
                "M": "mi:electric_motor",
                "F": "mi:steel_frame",
                "W": "mi:synthetic_rubber",
                "D": "mi:data_cable",
            },
        ),
    }


def render_research() -> dict[str, str]:
    return {
        "unit_load.json": dumps({
            "field": "unit_load",
            "icon": "mi_storage:pallet",
            "unlocks": [
                "mi_storage:pallet",
                "mi_storage:cage",
                "mi_storage:industrial_crate_iron",
                "mi_storage:label",
            ],
            "sample": "minecraft:chest",
            "trial": {
                "minecraft:oak_planks": 8,
                "minecraft:iron_ingot": 4,
                "minecraft:paper": 2,
                "minecraft:leather": 1,
            },
        }),
        "bulk_handling.json": dumps({
            "field": "bulk_handling",
            "icon": "mi_storage:industrial_crate_steel",
            "unlocks": [
                "mi_storage:industrial_crate_steel",
                "mi_storage:industrial_crate_stainless",
                "mi_storage:rack_controller",
                "mi_storage:rack_bay",
            ],
            "sample": "mi:steel_frame",
            "trial": {
                "mi:steel_frame": 2,
                "mi:basic_controller": 1,
                "mi:inventory_sensor": 1,
                "minecraft:chest": 2,
            },
        }),
        "wms_data.json": dumps({
            "field": "wms_data",
            "icon": "mi_storage:access_port",
            "unlocks": [
                "mi_storage:access_port",
                "mi_storage:weigh_scale",
                "mi_storage:scan_gate",
                "mi_storage:sorter",
            ],
            "sample": "mi:inventory_sensor",
            "trial": {
                "mi:inventory_sensor": 2,
                "mi:data_cable": 4,
                "minecraft:comparator": 2,
                "minecraft:observer": 2,
            },
        }),
        "pallet_automation.json": dumps({
            "field": "automation",
            "icon": "mi_storage:roller",
            "unlocks": [
                "mi_storage:roller",
                "mi_storage:palletizer",
                "mi_storage:depalletizer",
            ],
            "sample": "mi:conveyor",
            "trial": {
                "mi:conveyor": 4,
                "mi:robotic_arm": 1,
                "mi:machine_casing": 1,
                "minecraft:hopper": 2,
            },
        }),
        "bulk_yards_and_silos.json": dumps({
            "field": "bulk_handling",
            "icon": "mi_storage:bulk_silo",
            "unlocks": [
                "mi_storage:silo",
                "mi_storage:vibrator",
                "mi_storage:yard_stake",
                "mi_storage:bulk_silo",
                "mi_storage:silo_shell",
            ],
            "sample": "mi:galvanized_steel_plate",
            "trial": {
                "mi:galvanized_steel_plate": 4,
                "minecraft:barrel": 2,
                "minecraft:hopper": 2,
                "mi:electric_motor": 1,
            },
        }),
        "fluid_and_gas_vessels.json": dumps({
            "field": "fluid_storage",
            "icon": "mi_storage:atm_tank",
            "unlocks": [
                "mi_storage:atm_tank",
                "mi_storage:berm",
                "mi_storage:gas_holder",
            ],
            "sample": "mi:steel_fluid_pipe",
            "trial": {
                "mi:steel_fluid_pipe": 4,
                "mi:level_sensor": 1,
                "mi:pressure_sensor": 1,
                "minecraft:bricks": 6,
            },
        }),
        "high_density_racks.json": dumps({
            "field": "high_density",
            "icon": "mi_storage:drive_in_rack",
            "unlocks": [
                "mi_storage:drive_in_rack",
                "mi_storage:gravity_rack",
            ],
            "sample": "mi:steel_frame",
            "trial": {
                "mi:steel_frame": 4,
                "mi:conveyor": 2,
                "mi:gearbox": 1,
            },
        }),
        "automated_warehousing.json": dumps({
            "field": "automation",
            "icon": "mi_storage:asrs_single",
            "unlocks": [
                "mi_storage:asrs_single",
                "mi_storage:asrs_double",
                "mi_storage:miniload",
            ],
            "sample": "mi:advanced_control_board",
            "trial": {
                "mi:advanced_control_board": 1,
                "mi:robotic_arm": 2,
                "mi:gearbox": 2,
                "mi:fast_conveyor": 2,
            },
        }),
        "cryo_and_sphere_vessels.json": dumps({
            "field": "fluid_storage",
            "icon": "mi_storage:sphere_tank",
            "unlocks": [
                "mi_storage:cryo_tank",
                "mi_storage:sphere_tank",
                "mi_storage:sphere_shell",
            ],
            "sample": "mi:high_pressure_pipe",
            "trial": {
                "mi:high_pressure_pipe": 4,
                "mi:insulated_steel_fluid_pipe": 2,
                "mi:cooling_coil": 1,
                "mi:pressure_sensor": 1,
            },
        }),
        "controlled_zones.json": dumps({
            "field": "zone_control",
            "icon": "mi_storage:cold_room",
            "unlocks": [
                "mi_storage:cold_room",
                "mi_storage:cold_panel",
                "mi_storage:hazard_store",
                "mi_storage:haz_wall",
            ],
            "sample": "mi:insulation",
            "trial": {
                "mi:insulation": 6,
                "mi:cooling_coil": 1,
                "mi:industrial_glass": 2,
                "minecraft:packed_ice": 4,
            },
        }),
        "mobile_logistics.json": dumps({
            "field": "mobility",
            "icon": "mi_storage:forklift_spawn_egg",
            "unlocks": [
                "mi_storage:forklift_spawn_egg",
                "mi_storage:guide_marker",
                "mi_storage:agv_spawn_egg",
            ],
            "sample": "mi:electric_motor",
            "trial": {
                "mi:electric_motor": 2,
                "mi:synthetic_rubber": 4,
                "mi:control_board": 1,
                "mi:data_cable": 4,
            },
        }),
    }


def generated_files(balance: dict | None = None) -> dict[Path, str]:
    if balance is None:
        balance = load_balance()
    files = {STRUCTURE_DIR / "pallet_rack.json": render_pallet_rack(balance)}
    for name, text in render_recipes().items():
        files[RECIPE_DIR / name] = text
    for name, text in render_research().items():
        files[RESEARCH_DIR / name] = text
    return files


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
    print(f"已生成 {len(written)} 个数据文件（结构/配方/研究 JSON）:")
    for path in written:
        print(f"  - {path.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
