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


def render_research() -> dict[str, str]:
    return {
        "bulk_handling.json": dumps({
            "field": "bulk_handling",
            "icon": "mi_storage:cage",
            "unlocks": [
                "mi_storage:industrial_crate_stainless",
                "mi_storage:rack_controller",
                "mi_storage:rack_bay",
                "mi_storage:access_port",
            ],
        }),
        "unit_load.json": dumps({
            "field": "unit_load",
            "icon": "mi_storage:pallet",
            "unlocks": [
                "mi_storage:pallet",
                "mi_storage:cage",
                "mi_storage:industrial_crate_iron",
                "mi_storage:industrial_crate_steel",
            ],
        }),
        "wms_data.json": dumps({
            "field": "wms_data",
            "icon": "mi_storage:access_port",
            "unlocks": [
                "mi_storage:access_port",
            ],
        }),
    }


def generated_files(balance: dict | None = None) -> dict[Path, str]:
    if balance is None:
        balance = load_balance()
    files = {STRUCTURE_DIR / "pallet_rack.json": render_pallet_rack(balance)}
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
    print(f"已生成 {len(written)} 个数据文件（结构/研究 JSON）:")
    for path in written:
        print(f"  - {path.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
