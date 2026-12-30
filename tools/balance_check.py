#!/usr/bin/env python3
"""MI: Storage 平衡核对：tools/balance.json 与 Java 常量 / 配置默认值 / 生成文件一致性。

运行：python tools/balance_check.py（全部一致退出 0，否则打印差异并退出 1）。
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(Path(__file__).resolve().parent))

import gen_manual  # noqa: E402
import gen_storage  # noqa: E402

ERRORS: list[str] = []


def check(cond: bool, message: str) -> None:
    if not cond:
        ERRORS.append(message)


def read(rel: str) -> str:
    return (ROOT / rel).read_text(encoding="utf-8")


def check_preset_enum(balance: dict) -> None:
    text = read("mi-storage/src/main/java/io/github/muxue1230/mi/storage/logic/BalancePreset.java")
    match = re.search(r"public enum BalancePreset \{(.*?);", text, re.S)
    check(match is not None, "BalancePreset.java 未找到枚举常量段")
    if not match:
        return
    entries = re.findall(r"([A-Z]+)\(\"([a-z]+)\",([^)]*)\)", match.group(1))
    check(len(entries) == 3, f"BalancePreset 应有 3 个档位，实际 {len(entries)}")
    crates = balance["crates"]
    for name, preset_id, args_raw in entries:
        args = [a.strip() for a in args_raw.split(",")]
        check(len(args) == 18, f"BalancePreset.{name} 参数个数应为 18，实际 {len(args)}")
        if len(args) != 18:
            continue
        iron, steel, stainless = int(args[0]), int(args[1]), int(args[2])
        silo_m3 = int(args[3])
        items_tick, pallets_tick = int(args[4]), int(args[5])
        roller, sorter = float(args[6].rstrip("Dd")), float(args[7].rstrip("Dd"))
        drops = int(args[8])
        silo_hum, yard_rain = int(args[9]), int(args[10])
        atm_cap = int(args[11])
        atm_bar = float(args[12].rstrip("Dd"))
        gas_cap = int(args[13])
        gas_bar = float(args[14].rstrip("Dd"))
        cryo_cap = int(args[15])
        cryo_boil = float(args[16].rstrip("Dd"))
        cryo_cooling = int(args[17].rstrip("Ll"))

        check((iron, steel, stainless) == (crates["iron_slots"], crates["steel_slots"], crates["stainless_slots"]),
              f"BalancePreset.{name} 工业箱槽数与 balance.json 不一致: {(iron, steel, stainless)}")
        key = preset_id if preset_id in balance["presets"] else "balanced"
        expected = balance["presets"][key]
        check(silo_m3 == expected["silo_capacity_cubic_meters"], f"BalancePreset.{name} 料仓容积不一致")
        check(items_tick == expected["ports_items_per_tick"], f"BalancePreset.{name} ports_items_per_tick 不一致")
        check(pallets_tick == expected["ports_pallets_per_tick"], f"BalancePreset.{name} ports_pallets_per_tick 不一致")
        check(abs(roller - expected["roller_blocks_per_tick"]) < 1e-9, f"BalancePreset.{name} 辊筒速度不一致")
        check(abs(sorter - expected["sorter_blocks_per_tick"]) < 1e-9, f"BalancePreset.{name} 分拣器速度不一致")
        check(drops == expected["drops_stacks_per_tick"], f"BalancePreset.{name} 掉落限速不一致")
        check(silo_hum == expected["silo_humidity_percent"], f"BalancePreset.{name} 料仓湿度不一致")
        check(yard_rain == expected["yard_rain_humidity_percent"], f"BalancePreset.{name} 堆场雨淋湿度不一致")
        check(atm_cap == expected["atm_tank_capacity_cubic_meters"], f"BalancePreset.{name} 常压罐容积不一致")
        check(abs(atm_bar - expected["atm_tank_max_pressure_bar"]) < 1e-9,
              f"BalancePreset.{name} 常压罐额定压力不一致")
        check(gas_cap == expected["gas_holder_capacity_cubic_meters"], f"BalancePreset.{name} 气柜容积不一致")
        check(abs(gas_bar - expected["gas_holder_pressure_bar"]) < 1e-9,
              f"BalancePreset.{name} 气柜设定压力不一致")
        check(cryo_cap == expected["cryo_tank_capacity_cubic_meters"], f"BalancePreset.{name} 低温储罐容积不一致")
        check(abs(cryo_boil - expected["cryo_tank_boil_off_permille_per_second"]) < 1e-9,
              f"BalancePreset.{name} 低温储罐蒸发率不一致")
        check(cryo_cooling == expected["cryo_tank_cooling_power_watts"],
              f"BalancePreset.{name} 低温储罐保冷功率不一致")


def parse_config_sections(text: str) -> dict[str, dict[str, str]]:
    sections: dict[str, dict[str, str]] = {}
    for section, body in re.findall(r'builder\.push\("([a-z_]+)"\);(.*?)builder\.pop\(\);', text, re.S):
        entries: dict[str, str] = {}
        for key, default in re.findall(r'\.defineInRange\("([A-Za-z_]+)",\s*([0-9_]+(?:\.[0-9]+)?)[DdLl]?', body):
            entries[key] = default
        for key, default in re.findall(r'\.defineInList\("([A-Za-z_]+)",\s*"([^"]+)"', body):
            entries[key] = default
        for key, default in re.findall(r'\.define\("([A-Za-z_]+)",\s*"([^"]+)"', body):
            entries[key] = default
        sections[section] = entries
    return sections


def check_config(balance: dict) -> None:
    text = read("mi-storage-neoforge/src/main/java/io/github/muxue1230/mi/storage/neoforge/MiStorageConfig.java")
    sections = parse_config_sections(text)
    bal = balance["presets"]["balanced"]
    crates = balance["crates"]

    def num(section: str, key: str) -> float | None:
        raw = sections.get(section, {}).get(key)
        if raw is None:
            ERRORS.append(f"MiStorageConfig 缺少配置 {section}.{key}")
            return None
        return float(raw.replace("_", ""))

    check(sections.get("balance", {}).get("preset") == "balanced",
          "MiStorageConfig balance.preset 默认值应为 balanced")
    pairs = [
        ("crates", "ironSlots", crates["iron_slots"]),
        ("crates", "steelSlots", crates["steel_slots"]),
        ("crates", "stainlessSlots", crates["stainless_slots"]),
        ("silo", "capacityCubicMeters", bal["silo_capacity_cubic_meters"]),
        ("silo", "humidityPercent", bal["silo_humidity_percent"]),
        ("yard", "rainHumidityPercent", bal["yard_rain_humidity_percent"]),
        ("roller", "blocksPerTick", bal["roller_blocks_per_tick"]),
        ("sorter", "blocksPerTick", bal["sorter_blocks_per_tick"]),
        ("ports", "itemsPerTick", bal["ports_items_per_tick"]),
        ("ports", "palletsPerTick", bal["ports_pallets_per_tick"]),
        ("drops", "stacksPerTick", bal["drops_stacks_per_tick"]),
        ("atm_tank", "capacityCubicMeters", bal["atm_tank_capacity_cubic_meters"]),
        ("atm_tank", "maxPressureBar", bal["atm_tank_max_pressure_bar"]),
        ("gas_holder", "capacityCubicMeters", bal["gas_holder_capacity_cubic_meters"]),
        ("gas_holder", "pressureBar", bal["gas_holder_pressure_bar"]),
        ("cryo_tank", "capacityCubicMeters", bal["cryo_tank_capacity_cubic_meters"]),
        ("cryo_tank", "boilOffPermillePerSecond", bal["cryo_tank_boil_off_permille_per_second"]),
        ("cryo_tank", "coolingPowerWatts", bal["cryo_tank_cooling_power_watts"]),
    ]
    for section, key, expected in pairs:
        actual = num(section, key)
        if actual is not None:
            check(abs(actual - float(expected)) < 1e-9,
                  f"配置默认 {section}.{key}={actual} 与 balance.json={expected} 不一致")


def check_java_constants(balance: dict) -> None:
    stack = balance["stack_size"]
    pallet = balance["pallet"]["stacks"]
    cage = balance["cage"]["stacks"]
    rack = balance["rack"]

    packing = read("mi-storage/src/main/java/io/github/muxue1230/mi/storage/logic/PalletPacking.java")
    m = re.search(r"int STACK_SIZE = (\d+);", packing)
    check(m is not None and int(m.group(1)) == stack, "PalletPacking.STACK_SIZE 与 balance.json stack_size 不一致")
    m = re.search(r"int PALLET_STACKS = (\d+);", packing)
    check(m is not None and int(m.group(1)) == pallet, "PalletPacking.PALLET_STACKS 与 balance.json pallet.stacks 不一致")
    check("PALLET_CAPACITY = PALLET_STACKS * STACK_SIZE" in packing, "PalletPacking.PALLET_CAPACITY 公式应保持 STACKS*SIZE")

    blocks = read("mi-storage-neoforge/src/main/java/io/github/muxue1230/mi/storage/neoforge/MiStorageBlocks.java")
    m = re.search(r"new PalletItem\(PALLET\.get\(\), props, (\d+)\)", blocks)
    check(m is not None and int(m.group(1)) == pallet, "MiStorageBlocks 托盘容量与 balance.json 不一致")
    m = re.search(r"new PalletItem\(CAGE\.get\(\), props, (\d+)\)", blocks)
    check(m is not None and int(m.group(1)) == cage, "MiStorageBlocks 料笼容量与 balance.json 不一致")

    weigh = read("mi-storage-neoforge/src/main/java/io/github/muxue1230/mi/storage/neoforge/weigh/WeighScaleBlockEntity.java")
    m = re.search(r"PALLET_CAPACITY = (\d+) \* (\d+)", weigh)
    check(m is not None and int(m.group(1)) * int(m.group(2)) == pallet * stack,
          "WeighScaleBlockEntity.PALLET_CAPACITY 与 balance.json 不一致")

    rack_storage = read("mi-storage/src/main/java/io/github/muxue1230/mi/storage/data/RackStorage.java")
    check("PalletPacking.PALLET_STACKS * Math.max(1, new ItemStack(item).getMaxStackSize())" in rack_storage,
          "RackStorage 托盘容量应按 PalletPacking.PALLET_STACKS × 物品 maxStack 计算（与 balance.json 一致）")

    controller = read("mi-storage-neoforge/src/main/java/io/github/muxue1230/mi/storage/neoforge/rack/RackControllerBlockEntity.java")
    m = re.search(r"INTERIM_SEGMENTS = (\d+)", controller)
    check(m is not None and int(m.group(1)) == rack["max_segments"], "RackControllerBlockEntity.INTERIM_SEGMENTS 不一致")
    m = re.search(r"INTERIM_SLOTS_PER_SEGMENT = (\d+)", controller)
    check(m is not None and int(m.group(1)) == rack["slots_per_segment"],
          "RackControllerBlockEntity.INTERIM_SLOTS_PER_SEGMENT 不一致")

    logic = read("mi-storage/src/main/java/io/github/muxue1230/mi/storage/logic/RackLogic.java")
    m = re.search(r"DEFAULT_SLOTS_PER_SEGMENT = (\d+)", logic)
    check(m is not None and int(m.group(1)) == rack["slots_per_segment"], "RackLogic.DEFAULT_SLOTS_PER_SEGMENT 不一致")

    yard = read("mi-storage/src/main/java/io/github/muxue1230/mi/storage/bulk/YardGeometry.java")
    m = re.search(r"MAX_SIDE = (\d+)", yard)
    check(m is not None and int(m.group(1)) == balance["yard"]["max_side"], "YardGeometry.MAX_SIDE 不一致")

    bulk = read("mi-storage/src/main/java/io/github/muxue1230/mi/storage/bulk/BulkMaterial.java")
    m = re.search(r"DEFAULT_STACKS_PER_M3 = (\d+)", bulk)
    check(m is not None and int(m.group(1)) == balance["silo"]["default_stacks_per_m3"],
          "BulkMaterial.DEFAULT_STACKS_PER_M3 不一致")

    atm = read("mi-storage/src/main/java/io/github/muxue1230/mi/storage/logic/AtmosphericTank.java")
    atm_spec = balance["atm_tank"]
    m = re.search(r"MIN_VOLUME_M3 = (\d+);", atm)
    check(m is not None and int(m.group(1)) == atm_spec["min_cubic_meters"],
          "AtmosphericTank.MIN_VOLUME_M3 不一致")
    m = re.search(r"MAX_VOLUME_M3 = (\d+);", atm)
    check(m is not None and int(m.group(1)) == atm_spec["max_cubic_meters"],
          "AtmosphericTank.MAX_VOLUME_M3 不一致")
    m = re.search(r"DEFAULT_VOLUME_M3 = (\d+);", atm)
    check(m is not None and int(m.group(1)) == balance["presets"]["balanced"]["atm_tank_capacity_cubic_meters"],
          "AtmosphericTank.DEFAULT_VOLUME_M3 不一致")
    m = re.search(r"DEFAULT_MAX_PRESSURE_BAR = ([0-9.]+);", atm)
    check(m is not None and abs(float(m.group(1)) - balance["presets"]["balanced"]["atm_tank_max_pressure_bar"]) < 1e-9,
          "AtmosphericTank.DEFAULT_MAX_PRESSURE_BAR 不一致")

    berm = read("mi-storage/src/main/java/io/github/muxue1230/mi/storage/logic/BermCheck.java")
    m = re.search(r"MAX_RADIUS = (\d+);", berm)
    check(m is not None and int(m.group(1)) == atm_spec["berm_max_radius"],
          "BermCheck.MAX_RADIUS 不一致")

    gas = read("mi-storage/src/main/java/io/github/muxue1230/mi/storage/logic/GasHolder.java")
    gas_spec = balance["gas_holder"]
    m = re.search(r"MIN_VOLUME_M3 = (\d+);", gas)
    check(m is not None and int(m.group(1)) == gas_spec["min_cubic_meters"],
          "GasHolder.MIN_VOLUME_M3 不一致")
    m = re.search(r"MAX_VOLUME_M3 = (\d+);", gas)
    check(m is not None and int(m.group(1)) == gas_spec["max_cubic_meters"],
          "GasHolder.MAX_VOLUME_M3 不一致")
    m = re.search(r"DEFAULT_VOLUME_M3 = (\d+);", gas)
    check(m is not None and int(m.group(1)) == balance["presets"]["balanced"]["gas_holder_capacity_cubic_meters"],
          "GasHolder.DEFAULT_VOLUME_M3 不一致")
    m = re.search(r"DEFAULT_PRESSURE_BAR = ([0-9.]+);", gas)
    check(m is not None and abs(float(m.group(1)) - balance["presets"]["balanced"]["gas_holder_pressure_bar"]) < 1e-9,
          "GasHolder.DEFAULT_PRESSURE_BAR 不一致")

    silo_geo = read("mi-storage/src/main/java/io/github/muxue1230/mi/storage/bulk/SiloGeometry.java")
    tower = balance["silo_tower"]
    for key, const in (("min_diameter", "MIN_DIAMETER"), ("max_diameter", "MAX_DIAMETER"),
                       ("min_height", "MIN_HEIGHT"), ("max_height", "MAX_HEIGHT")):
        m = re.search(const + r" = (\d+);", silo_geo)
        check(m is not None and int(m.group(1)) == tower[key], f"SiloGeometry.{const} 不一致")

    lane_rack = read("mi-storage/src/main/java/io/github/muxue1230/mi/storage/logic/LaneRack.java")
    lane_spec = balance["lane_rack"]
    m = re.search(r"DEFAULT_LANES = (\d+);", lane_rack)
    check(m is not None and int(m.group(1)) == lane_spec["lanes"], "LaneRack.DEFAULT_LANES 不一致")
    m = re.search(r"DEFAULT_DEPTH = (\d+);", lane_rack)
    check(m is not None and int(m.group(1)) == lane_spec["depth"], "LaneRack.DEFAULT_DEPTH 不一致")

    agv = read("mi-storage/src/main/java/io/github/muxue1230/mi/storage/logic/Agv.java")
    m = re.search(r"CARGO_CAPACITY = (\d+);", agv)
    check(m is not None and int(m.group(1)) == balance["agv"]["cargo_capacity"],
          "Agv.CARGO_CAPACITY 不一致")

    miniload = read("mi-storage/src/main/java/io/github/muxue1230/mi/storage/logic/MiniLoad.java")
    miniload_spec = balance["miniload"]
    for key, const in (("aisles", "DEFAULT_AISLES"), ("bays", "DEFAULT_BAYS"),
                       ("levels", "DEFAULT_LEVELS"), ("bin_capacity", "DEFAULT_BIN_CAPACITY")):
        m = re.search(const + r" = (\d+);", miniload)
        check(m is not None and int(m.group(1)) == miniload_spec[key], f"MiniLoad.{const} 不一致")

    zone = read("mi-storage/src/main/java/io/github/muxue1230/mi/storage/logic/EnclosedZone.java")
    zone_spec = balance["zone_room"]
    m = re.search(r"MAX_INTERIOR_CELLS = (\d+);", zone)
    check(m is not None and int(m.group(1)) == zone_spec["max_interior_cells"], "EnclosedZone.MAX_INTERIOR_CELLS 不一致")
    m = re.search(r"MIN_INTERIOR_CELLS = (\d+);", zone)
    check(m is not None and int(m.group(1)) == zone_spec["min_interior_cells"], "EnclosedZone.MIN_INTERIOR_CELLS 不一致")

    asrs = read("mi-storage/src/main/java/io/github/muxue1230/mi/storage/logic/Asrs.java")
    asrs_spec = balance["asrs"]
    for key, const in (("lanes", "DEFAULT_LANES"), ("bays", "DEFAULT_BAYS"), ("levels", "DEFAULT_LEVELS")):
        m = re.search(const + r" = (\d+);", asrs)
        check(m is not None and int(m.group(1)) == asrs_spec[key], f"Asrs.{const} 不一致")
    m = re.search(r"WEAR_CAPACITY_STEPS = (\d+)L;", asrs)
    check(m is not None and int(m.group(1)) == asrs_spec["wear_capacity_steps"],
          "Asrs.WEAR_CAPACITY_STEPS 不一致")
    m = re.search(r"MAX_QUEUE = (\d+);", asrs)
    check(m is not None and int(m.group(1)) == asrs_spec["max_queue"], "Asrs.MAX_QUEUE 不一致")

    sphere_geo = read("mi-storage/src/main/java/io/github/muxue1230/mi/storage/logic/SphereGeometry.java")
    sphere_tank = read("mi-storage/src/main/java/io/github/muxue1230/mi/storage/logic/SphereTank.java")
    sphere_spec = balance["sphere_tank"]
    for key, const in (("min_diameter", "MIN_DIAMETER"), ("max_diameter", "MAX_DIAMETER")):
        m = re.search(const + r" = (\d+);", sphere_geo)
        check(m is not None and int(m.group(1)) == sphere_spec[key], f"SphereGeometry.{const} 不一致")
    for key, const in (("max_pressure_bar", "MAX_PRESSURE_BAR"),
                       ("safety_valve_bar", "SAFETY_VALVE_BAR")):
        m = re.search(const + r" = ([0-9.]+);", sphere_tank)
        check(m is not None and abs(float(m.group(1)) - sphere_spec[key]) < 1e-9,
              f"SphereTank.{const} 不一致")

    cryo = read("mi-storage/src/main/java/io/github/muxue1230/mi/storage/logic/CryoTank.java")
    cryo_spec = balance["cryo_tank"]
    m = re.search(r"MIN_VOLUME_M3 = (\d+);", cryo)
    check(m is not None and int(m.group(1)) == cryo_spec["min_cubic_meters"],
          "CryoTank.MIN_VOLUME_M3 不一致")
    m = re.search(r"MAX_VOLUME_M3 = (\d+);", cryo)
    check(m is not None and int(m.group(1)) == cryo_spec["max_cubic_meters"],
          "CryoTank.MAX_VOLUME_M3 不一致")
    m = re.search(r"DEFAULT_VOLUME_M3 = (\d+);", cryo)
    check(m is not None and int(m.group(1)) == balance["presets"]["balanced"]["cryo_tank_capacity_cubic_meters"],
          "CryoTank.DEFAULT_VOLUME_M3 不一致")
    m = re.search(r"DEFAULT_BOIL_OFF_PERMILLE_PER_SECOND = ([0-9.]+);", cryo)
    check(m is not None and abs(float(m.group(1))
                                 - balance["presets"]["balanced"]["cryo_tank_boil_off_permille_per_second"]) < 1e-9,
          "CryoTank.DEFAULT_BOIL_OFF_PERMILLE_PER_SECOND 不一致")
    m = re.search(r"DEFAULT_ENERGY_CAPACITY_JOULES = (\d+)L;", cryo)
    check(m is not None and int(m.group(1)) == cryo_spec["energy_capacity_joules"],
          "CryoTank.DEFAULT_ENERGY_CAPACITY_JOULES 不一致")
    m = re.search(r"DEFAULT_COOLING_POWER_WATTS = (\d+)L;", cryo)
    check(m is not None and int(m.group(1)) == balance["presets"]["balanced"]["cryo_tank_cooling_power_watts"],
          "CryoTank.DEFAULT_COOLING_POWER_WATTS 不一致")


def check_generated_files(balance: dict) -> None:
    for path, expected in gen_storage.generated_files(balance).items():
        rel = path.relative_to(ROOT)
        if not path.exists():
            ERRORS.append(f"生成文件缺失: {rel}（运行 python tools/gen_storage.py）")
            continue
        actual = path.read_text(encoding="utf-8")
        check(actual == expected, f"生成文件与 balance.json 不同步: {rel}（重跑 gen_storage.py）")
    for path, expected in gen_manual.generated_files(balance).items():
        rel = path.relative_to(ROOT)
        if not path.exists():
            ERRORS.append(f"手册缺失: {rel}（运行 python tools/gen_manual.py）")
            continue
        actual = path.read_text(encoding="utf-8")
        check(actual == expected, f"手册与 balance.json 不同步: {rel}（重跑 gen_manual.py）")


def main() -> int:
    balance = gen_storage.load_balance()
    check_preset_enum(balance)
    check_config(balance)
    check_java_constants(balance)
    check_generated_files(balance)
    if ERRORS:
        print(f"平衡核对失败（{len(ERRORS)} 项）:")
        for err in ERRORS:
            print(f"  - {err}")
        return 1
    print("平衡核对通过: balance.json / BalancePreset / MiStorageConfig / Java 常量 / 生成文件一致")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
