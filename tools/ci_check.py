#!/usr/bin/env python3
"""MI: Storage 全项目 CI 校验工具（文档除外）。

支持四个阶段：
  --static                 平衡/配置/生成 JSON 一致性 + 架构边界 + 资源/模型/贴图/语言/战利品/标签完整性 + Python 语法
  --unit-reports <dir>     校验 :mi-storage:test JUnit XML 报告（所有 *Test 类均执行、用例数 >= @Test 数、0 失败/错误/跳过）
  --jar <dir_or_jar>       校验发布 JAR（mods.toml 占位符已展开、双模块类完整、未打入 gametest/empty.nbt）
  --gametest-log <file>    校验 GameTest 日志（加载 Core+Storage、通过数 == 源码 @GameTest 数、无 mi_storage 错误）
"""

from __future__ import annotations

import argparse
import json
import py_compile
import re
import sys
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(Path(__file__).resolve().parent))

import balance_check  # noqa: E402
import gen_storage  # noqa: E402

RES_ROOT = ROOT / "mi-storage-neoforge" / "src" / "main" / "resources"
ASSETS_ROOT = RES_ROOT / "assets" / "mi_storage"
DATA_ROOT = RES_ROOT / "data" / "mi_storage"
MINECRAFT_TAGS_ROOT = RES_ROOT / "data" / "minecraft" / "tags" / "block" / "mineable"
# 全部 NeoForge 源码目录（用于扫描全仓 @GameTest，不局限于 gametest/ 子目录）
NEOFORGE_JAVA_DIR = ROOT / "mi-storage-neoforge" / "src" / "main" / "java"
UNIT_TEST_DIR = ROOT / "mi-storage" / "src" / "test" / "java"

# 托盘与物料笼走自定义 BlockEntity 掉落语义，不走方块自身战利品表
CUSTOM_DROP_BLOCKS = {"pallet", "cage"}

VERIFIED_VANILLA_ITEMS = {
    "minecraft:oak_planks",
    "minecraft:stick",
    "minecraft:chest",
    "minecraft:barrel",
    "minecraft:hopper",
    "minecraft:comparator",
    "minecraft:observer",
    "minecraft:redstone",
    "minecraft:piston",
    "minecraft:paper",
    "minecraft:leather",
    "minecraft:smooth_stone",
    "minecraft:bricks",
    "minecraft:iron_bars",
    "minecraft:glass",
    "minecraft:bucket",
    "minecraft:ice",
    "minecraft:packed_ice",
    "minecraft:minecart",
    "minecraft:chest_minecart",
    "minecraft:iron_ingot",
    "minecraft:copper_ingot",
    "minecraft:gold_ingot",
    "minecraft:quartz",
}

VERIFIED_VANILLA_TAGS = {
    "minecraft:planks",
    "minecraft:logs",
    "minecraft:wool",
}

VERIFIED_MI_ITEMS = {
    "mi:machine_casing",
    "mi:steel_frame",
    "mi:conveyor",
    "mi:fast_conveyor",
    "mi:sorter",
    "mi:robotic_arm",
    "mi:electric_motor",
    "mi:gearbox",
    "mi:insulation",
    "mi:cooling_coil",
    "mi:inventory_sensor",
    "mi:level_sensor",
    "mi:pressure_sensor",
    "mi:control_board",
    "mi:advanced_control_board",
    "mi:circuit_board",
    "mi:copper_fluid_pipe",
    "mi:steel_fluid_pipe",
    "mi:stainless_steel_fluid_pipe",
    "mi:insulated_steel_fluid_pipe",
    "mi:high_pressure_pipe",
    "mi:industrial_glass",
    "mi:clean_glass",
    "mi:data_cable",
    "mi:lv_cable",
    "mi:mv_cable",
    "mi:galvanized_steel_plate",
    "mi:synthetic_rubber",
    "mi:basic_controller",
}

VERIFIED_C_TAGS = {
    "c:ingots/steel",
    "c:plates/iron",
    "c:plates/steel",
    "c:plates/stainless_steel",
    "c:plates/aluminum",
    "c:plates/copper",
    "c:plates/bronze",
    "c:gears/steel",
    "c:rods/steel",
    "c:wires/copper",
    "c:rubbers",
    "c:plastics",
}


def _load_core_jar_catalog() -> tuple[set[str] | None, set[str] | None]:
    """若 libs/industrial-continuum-neoforge-*.jar 存在，则加载其中的 mi:* 物品与 c:* 物品标签。"""
    libs_dir = ROOT / "libs"
    if not libs_dir.is_dir():
        return None, None
    jars = sorted(libs_dir.glob("industrial-continuum-neoforge-*.jar"))
    if not jars:
        return None, None
    mi_items: set[str] = set()
    c_tags: set[str] = set()
    with zipfile.ZipFile(jars[-1], "r") as zf:
        for name in zf.namelist():
            if name.startswith("assets/mi/models/item/") and name.endswith(".json"):
                mi_items.add("mi:" + name[len("assets/mi/models/item/"):-5])
            elif name.startswith("data/c/tags/item/") and name.endswith(".json"):
                c_tags.add("c:" + name[len("data/c/tags/item/"):-5])
        if "assets/mi/lang/en_us.json" in zf.namelist():
            lang = json.loads(zf.read("assets/mi/lang/en_us.json").decode("utf-8"))
            for key in lang:
                if key.startswith(("item.mi.", "block.mi.")):
                    parts = key.split(".", 2)
                    if len(parts) == 3 and "/" not in parts[2]:
                        mi_items.add("mi:" + parts[2])
    return mi_items, c_tags


def _validate_item_id(
    item_id: object,
    context: str,
    registered_items: set[str],
    core_mi_items: set[str] | None,
    errors: list[str],
) -> bool:
    if not isinstance(item_id, str) or ":" not in item_id:
        errors.append(f"{context} 物品 ID 无效: {item_id!r}")
        return False
    ns, path = item_id.split(":", 1)
    if not ns or not path:
        errors.append(f"{context} 物品 ID 无效: {item_id!r}")
        return False
    if ns == "mi_storage":
        if path not in registered_items:
            errors.append(f"{context} 引用未注册 mi_storage 物品: {item_id}")
            return False
        return True
    if ns == "mi":
        if item_id not in VERIFIED_MI_ITEMS or (core_mi_items is not None and item_id not in core_mi_items):
            errors.append(f"{context} 引用未在 Core 核验列表/JAR 中的物品: {item_id}")
            return False
        return True
    if ns == "minecraft":
        if item_id not in VERIFIED_VANILLA_ITEMS:
            errors.append(f"{context} 引用未在原版核验白名单中的物品: {item_id}")
            return False
        return True
    errors.append(f"{context} 引用未核验命名空间物品: {item_id}")
    return False


def _validate_ingredient_obj(
    ing: object,
    context: str,
    registered_items: set[str],
    core_mi_items: set[str] | None,
    core_c_tags: set[str] | None,
    errors: list[str],
) -> None:
    if not isinstance(ing, dict):
        errors.append(f"{context} 配方原料必须为对象: {ing!r}")
        return
    has_item = "item" in ing
    has_tag = "tag" in ing
    if has_item == has_tag or set(ing.keys()) - {"item", "tag"}:
        errors.append(f"{context} 配方原料必须仅包含 item 或 tag 之一: {ing!r}")
        return
    if has_item:
        _validate_item_id(ing["item"], context, registered_items, core_mi_items, errors)
        return
    tag_id = ing["tag"]
    if not isinstance(tag_id, str) or ":" not in tag_id:
        errors.append(f"{context} 标签 ID 无效: {tag_id!r}")
        return
    ns, _ = tag_id.split(":", 1)
    if ns == "c":
        if tag_id not in VERIFIED_C_TAGS or (core_c_tags is not None and tag_id not in core_c_tags):
            errors.append(f"{context} 引用未在 Core 核验列表/JAR 中的 c:* 标签: #{tag_id}")
    elif ns == "minecraft":
        if tag_id not in VERIFIED_VANILLA_TAGS:
            errors.append(f"{context} 引用未在原版核验白名单中的标签: #{tag_id}")
    else:
        errors.append(f"{context} 引用未核验命名空间标签: #{tag_id}")


_LANG_PLACEHOLDER_RE = re.compile(r"%%|(%(?:\d+\$)?[sd])")


def _extract_lang_placeholders(text: str) -> list[str]:
    return [m.group(1) for m in _LANG_PLACEHOLDER_RE.finditer(text) if m.group(1)]


def _check_lang_placeholders(
    en: dict[str, object],
    zh: dict[str, object],
    context: str,
    errors: list[str],
) -> None:
    for key in sorted(set(en) & set(zh)):
        ev = en[key]
        zv = zh[key]
        if isinstance(ev, str) and isinstance(zv, str):
            ep = _extract_lang_placeholders(ev)
            zp = _extract_lang_placeholders(zv)
            if ep != zp:
                errors.append(f"{context} 语言键占位符不一致 {key}: en_us={ep}, zh_cn={zp}")


def _extract_recipe_mi_storage_deps(rdata: dict) -> set[str]:
    deps: set[str] = set()
    rtype = rdata.get("type")
    ingredients: list[object] = []
    if rtype == "minecraft:crafting_shaped":
        key = rdata.get("key")
        if isinstance(key, dict):
            ingredients.extend(key.values())
    elif rtype == "minecraft:crafting_shapeless":
        ings = rdata.get("ingredients")
        if isinstance(ings, list):
            ingredients.extend(ings)
    for ing in ingredients:
        if isinstance(ing, dict):
            item_id = ing.get("item")
            if isinstance(item_id, str) and item_id.startswith("mi_storage:"):
                deps.add(item_id.split(":", 1)[1])
    return deps


def _check_recipe_graph_grounded(
    recipes_by_result: dict[str, list[set[str]]],
    context: str,
    errors: list[str],
) -> None:
    grounded: set[str] = set()
    changed = True
    while changed:
        changed = False
        for item_id, dep_sets in recipes_by_result.items():
            if item_id in grounded:
                continue
            if any(deps <= grounded for deps in dep_sets):
                grounded.add(item_id)
                changed = True
    for ungrounded in sorted(set(recipes_by_result) - grounded):
        errors.append(f"{context} 合成配方存在循环依赖（无法从外部原料合成）: mi_storage:{ungrounded}")


def _validate_recipe_payload(
    rdata: object,
    rrel: object,
    registered_items: set[str],
    core_mi_items: set[str] | None,
    core_c_tags: set[str] | None,
    errors: list[str],
) -> str | None:
    if not isinstance(rdata, dict):
        errors.append(f"[recipe] {rrel} 根对象必须为 JSON Object")
        return None
    rtype = rdata.get("type")
    if rtype not in {"minecraft:crafting_shaped", "minecraft:crafting_shapeless"}:
        errors.append(f"[recipe] {rrel} type 非法: {rtype!r}")

    result = rdata.get("result")
    result_short: str | None = None
    if not isinstance(result, dict):
        errors.append(f"[recipe] {rrel} 缺少 result 对象")
    else:
        rid = result.get("id")
        rcount = result.get("count")
        if not isinstance(rid, str) or not rid.startswith("mi_storage:") or rid.split(":", 1)[1] not in registered_items:
            errors.append(f"[recipe] {rrel} result.id 未指向已注册 mi_storage 物品: {rid!r}")
        else:
            result_short = rid.split(":", 1)[1]
        if isinstance(rcount, bool) or not isinstance(rcount, int) or rcount < 1:
            errors.append(f"[recipe] {rrel} result.count 必须为 >= 1 的整数: {rcount!r}")

    if rtype == "minecraft:crafting_shaped":
        pattern = rdata.get("pattern")
        key = rdata.get("key")
        used_syms: set[str] = set()
        if not isinstance(pattern, list) or not (1 <= len(pattern) <= 3):
            errors.append(f"[recipe] {rrel} shaped pattern 须为 1..3 行列表")
        else:
            widths = set()
            for row in pattern:
                if not isinstance(row, str) or not (1 <= len(row) <= 3):
                    errors.append(f"[recipe] {rrel} shaped pattern 行无效: {row!r}")
                else:
                    widths.add(len(row))
                    used_syms.update(ch for ch in row if ch != " ")
            if len(widths) > 1:
                errors.append(f"[recipe] {rrel} shaped pattern 各行长度不一致: {pattern!r}")
            if not used_syms:
                errors.append(f"[recipe] {rrel} shaped pattern 不含任何原料符号")
        if not isinstance(key, dict) or not key:
            errors.append(f"[recipe] {rrel} shaped 缺少 key 映射")
        else:
            for sym in sorted(used_syms):
                if sym not in key:
                    errors.append(f"[recipe] {rrel} pattern 符号 {sym!r} 未在 key 中定义")
            for sym, ing in key.items():
                if not isinstance(sym, str) or len(sym) != 1 or sym == " ":
                    errors.append(f"[recipe] {rrel} key 符号非法: {sym!r}")
                if sym not in used_syms:
                    errors.append(f"[recipe] {rrel} key 符号 {sym!r} 未在 pattern 中使用")
                _validate_ingredient_obj(ing, f"[recipe] {rrel} key[{sym!r}]", registered_items, core_mi_items, core_c_tags, errors)
    elif rtype == "minecraft:crafting_shapeless":
        ingredients = rdata.get("ingredients")
        if not isinstance(ingredients, list) or not (1 <= len(ingredients) <= 9):
            errors.append(f"[recipe] {rrel} shapeless ingredients 须为 1..9 个元素")
        else:
            for idx, ing in enumerate(ingredients):
                _validate_ingredient_obj(ing, f"[recipe] {rrel} ingredients[{idx}]", registered_items, core_mi_items, core_c_tags, errors)

    return result_short


def _validate_research_payload(
    rdata: object,
    rrel: object,
    registered_items: set[str],
    core_mi_items: set[str] | None,
    errors: list[str],
) -> set[str]:
    unlocked: set[str] = set()
    if not isinstance(rdata, dict):
        errors.append(f"[research] {rrel} 根对象必须为 JSON Object")
        return unlocked
    field = rdata.get("field")
    if not isinstance(field, str) or not field.strip():
        errors.append(f"[research] {rrel} 缺少有效 field 字段")
    icon = rdata.get("icon")
    if not isinstance(icon, str) or not icon.startswith("mi_storage:") or icon.split(":", 1)[1] not in registered_items:
        errors.append(f"[research] {rrel} icon 未指向已注册 mi_storage 物品/方块: {icon!r}")
    unlocks = rdata.get("unlocks")
    if not isinstance(unlocks, list) or not unlocks:
        errors.append(f"[research] {rrel} unlocks 为空")
    else:
        for u in unlocks:
            if not isinstance(u, str) or not u.startswith("mi_storage:") or u.split(":", 1)[1] not in registered_items:
                errors.append(f"[research] {rrel} unlocks 引用未注册 mi_storage 物品/方块: {u!r}")
            else:
                unlocked.add(u.split(":", 1)[1])
    if "sample" in rdata:
        _validate_item_id(rdata["sample"], f"[research] {rrel} sample", registered_items, core_mi_items, errors)
    if "trial" in rdata:
        trial = rdata["trial"]
        if not isinstance(trial, dict) or not (1 <= len(trial) <= 9):
            errors.append(f"[research] {rrel} trial 须为含 1..9 项的对象")
        else:
            for item_id, count in trial.items():
                _validate_item_id(item_id, f"[research] {rrel} trial", registered_items, core_mi_items, errors)
                if isinstance(count, bool) or not isinstance(count, int) or not (1 <= count <= 21):
                    errors.append(f"[research] {rrel} trial[{item_id!r}] 数量须为 1..21 整数: {count!r}")
    return unlocked


def check_balance_non_doc(errors: list[str]) -> None:
    """复核 tools/balance.json 与 Java 常量、配置及生成的 JSON（文档 docs/MANUAL.md 除外）。"""
    balance_check.ERRORS.clear()
    balance = gen_storage.load_balance()
    balance_check.check_preset_enum(balance)
    balance_check.check_config(balance)
    balance_check.check_java_constants(balance)
    for path, expected in gen_storage.generated_files(balance).items():
        rel = path.relative_to(ROOT)
        if not path.exists():
            balance_check.ERRORS.append(f"生成文件缺失: {rel}（运行 python tools/gen_storage.py）")
            continue
        actual = path.read_text(encoding="utf-8")
        if actual != expected:
            balance_check.ERRORS.append(f"生成文件与 balance.json 不同步: {rel}（重跑 gen_storage.py）")
    errors.extend(f"[balance] {e}" for e in balance_check.ERRORS)


def check_architecture_boundaries(errors: list[str]) -> None:
    """强制架构边界：
    1) mi-storage 禁止 import NeoForge；
    2) 全仓禁止 import Core 实现包；
    3) 非 client 包代码禁止 import 客户端类（防止专用服务器 ClassNotFoundException）；
    4) 所有 Menu / Entity / Payload 均已注册对应 Screen / Renderer / Network Handler。
    """
    neoforge_import = re.compile(r"^\s*import\s+net\.neoforged\.", re.M)
    core_impl_import = re.compile(r"^\s*import\s+io\.github\.muxue1230\.mi\.(?!api\.|storage\.)", re.M)
    client_import = re.compile(
        r"^\s*import\s+(?:net\.minecraft\.client\.|net\.neoforged\.neoforge\.client\.|io\.github\.muxue1230\.mi\.storage\.neoforge\.client\.)[^\n;]+;",
        re.M,
    )

    for java_file in (ROOT / "mi-storage" / "src").rglob("*.java"):
        text = java_file.read_text(encoding="utf-8")
        rel = java_file.relative_to(ROOT)
        for m in neoforge_import.finditer(text):
            errors.append(f"[arch] vanilla 逻辑模块禁止 import NeoForge: {rel}: {m.group(0).strip()}")
        for m in core_impl_import.finditer(text):
            errors.append(f"[arch] 禁止 import Core 实现包: {rel}: {m.group(0).strip()}")
        for m in client_import.finditer(text):
            errors.append(f"[arch] 逻辑模块禁止 import 客户端类: {rel}: {m.group(0).strip()}")

    neoforge_java_root = ROOT / "mi-storage-neoforge" / "src" / "main" / "java" / "io" / "github" / "muxue1230" / "mi" / "storage" / "neoforge"
    client_pkg_dir = neoforge_java_root / "client"
    entrypoint_file = neoforge_java_root / "MiStorageNeoForge.java"

    for java_file in (ROOT / "mi-storage-neoforge" / "src").rglob("*.java"):
        text = java_file.read_text(encoding="utf-8")
        rel = java_file.relative_to(ROOT)
        for m in core_impl_import.finditer(text):
            errors.append(f"[arch] 禁止 import Core 实现包: {rel}: {m.group(0).strip()}")
        if not java_file.is_relative_to(client_pkg_dir):
            for m in client_import.finditer(text):
                # 允许 MiStorageNeoForge 仅在 Dist.CLIENT 保护下引用 MiStorageClient
                if java_file == entrypoint_file and m.group(0).strip().endswith(".MiStorageClient;"):
                    continue
                errors.append(f"[server-safety] 非 client 包禁止 import 客户端类: {rel}: {m.group(0).strip()}")
        # 任何重写 handleUpdateTag 的 BlockEntity 必须同时重写 onDataPacket，防止增量数据包走 loadAdditional 覆盖持久状态
        if (
            re.search(r"\bclass\s+\w+\s+extends\s+\w*BlockEntity\b", text)
            and re.search(r"\bvoid\s+handleUpdateTag\s*\(", text)
            and not re.search(r"\bvoid\s+onDataPacket\s*\(", text)
        ):
            errors.append(f"[sync] BlockEntity 重写了 handleUpdateTag 但未重写 onDataPacket: {rel}")

    # 客户端 Screen / Renderer 与网络 Payload 注册闭环校验（服务端 GameTest 不会跑客户端注册）
    menus_src = (neoforge_java_root / "MiStorageMenus.java").read_text(encoding="utf-8")
    entities_src = (neoforge_java_root / "MiStorageEntities.java").read_text(encoding="utf-8")
    client_src = (client_pkg_dir / "MiStorageClient.java").read_text(encoding="utf-8")
    entry_src = entrypoint_file.read_text(encoding="utf-8")

    menu_consts = re.findall(r"public static final DeferredHolder<MenuType<\?>,\s*MenuType<[^>]+>>\s+([A-Z0-9_]+)\s*=", menus_src)
    if not menu_consts:
        errors.append("[client-reg] 未能从 MiStorageMenus.java 解析到任何菜单常量")
    for mc in menu_consts:
        if f"MiStorageMenus.{mc}.get()" not in client_src:
            errors.append(f"[client-reg] 菜单 MiStorageMenus.{mc} 未在 MiStorageClient.onScreens 注册对应 Screen")

    entity_consts = re.findall(r"public static final DeferredHolder<EntityType<\?>,\s*EntityType<[^>]+>>\s+([A-Z0-9_]+)\s*=", entities_src)
    if not entity_consts:
        errors.append("[client-reg] 未能从 MiStorageEntities.java 解析到任何实体常量")
    for ec in entity_consts:
        if f"MiStorageEntities.{ec}.get()" not in client_src:
            errors.append(f"[client-reg] 实体 MiStorageEntities.{ec} 未在 MiStorageClient.onRenderers 注册对应 Renderer")

    net_dir = neoforge_java_root / "net"
    if net_dir.is_dir():
        for payload_file in sorted(net_dir.glob("*Payload.java")):
            cls = payload_file.stem
            if f"{cls}.TYPE" not in entry_src:
                errors.append(f"[net-reg] 网络包 {cls} 未在 MiStorageNeoForge.onRegisterPayloads 注册")


def check_python_tools(errors: list[str]) -> None:
    """确保 tools/*.py 均无语法错误。"""
    for py_file in sorted((ROOT / "tools").glob("*.py")):
        try:
            py_compile.compile(str(py_file), doraise=True)
        except py_compile.PyCompileError as exc:
            errors.append(f"[python] 语法错误 {py_file.relative_to(ROOT)}: {exc}")


def _extract_registered_ids() -> tuple[set[str], set[str], set[str], dict[str, str], set[str]]:
    """从 MiStorageBlocks.java 与 MiStorageEntities.java 解析全部注册的方块/物品/实体 id。

    返回：(blocks, standalone_items, entities, block_const_to_id, registered_items)
    """
    blocks_src = (
        ROOT / "mi-storage-neoforge" / "src" / "main" / "java"
        / "io" / "github" / "muxue1230" / "mi" / "storage" / "neoforge" / "MiStorageBlocks.java"
    ).read_text(encoding="utf-8")
    entities_src = (
        ROOT / "mi-storage-neoforge" / "src" / "main" / "java"
        / "io" / "github" / "muxue1230" / "mi" / "storage" / "neoforge" / "MiStorageEntities.java"
    ).read_text(encoding="utf-8")

    block_const_to_id: dict[str, str] = {}
    for const, bid in re.findall(
        r'public\s+static\s+final\s+DeferredBlock<[^>]+>\s+([A-Z0-9_]+)\s*=\s*'
        r'(?:BLOCKS\.register|registerCrate)\(\s*"([a-z0-9_]+)"',
        blocks_src,
        re.S,
    ):
        block_const_to_id[const] = bid

    blocks = set(re.findall(r'BLOCKS\.register\(\s*"([a-z0-9_]+)"', blocks_src))
    crate_blocks = set(re.findall(r'registerCrate\(\s*"([a-z0-9_]+)"', blocks_src))
    blocks |= crate_blocks

    registered_items: set[str] = set()
    if "ITEMS.registerSimpleBlockItem(block)" in blocks_src:
        registered_items |= crate_blocks
    for const in re.findall(r'ITEMS\.registerSimpleBlockItem\(\s*([A-Z0-9_]+)\s*\)', blocks_src):
        if const in block_const_to_id:
            registered_items.add(block_const_to_id[const])
    registered_items |= set(re.findall(r'ITEMS\.register(?:Item)?\(\s*"([a-z0-9_]+)"', blocks_src))

    standalone_items = registered_items - blocks
    entities = set(re.findall(r'ENTITIES\.register\(\s*"([a-z0-9_]+)"', entities_src))
    return blocks, standalone_items, entities, block_const_to_id, registered_items


def _resolve_model_textures(model_path: Path, parsed_json: dict[Path, object]) -> dict[str, str]:
    """沿着 mi_storage: parent 链合并 textures 定义。"""
    merged: dict[str, str] = {}
    visited: set[Path] = set()
    cur: Path | None = model_path
    chain: list[dict] = []
    while cur is not None and cur not in visited:
        visited.add(cur)
        data = parsed_json.get(cur)
        if not isinstance(data, dict):
            break
        chain.append(data)
        parent = data.get("parent")
        if isinstance(parent, str) and parent.startswith("mi_storage:"):
            cur = ASSETS_ROOT / "models" / f"{parent.split(':', 1)[1]}.json"
        else:
            cur = None
    for data in reversed(chain):
        textures = data.get("textures")
        if isinstance(textures, dict):
            for k, v in textures.items():
                if isinstance(v, str):
                    merged[k] = v
    return merged


def _check_model_refs(model_path: Path, data: dict, parsed_json: dict[Path, object], errors: list[str]) -> None:
    rel = model_path.relative_to(ROOT)
    parent = data.get("parent")
    if isinstance(parent, str) and parent.startswith("mi_storage:"):
        target = ASSETS_ROOT / "models" / f"{parent.split(':', 1)[1]}.json"
        if not target.exists():
            errors.append(f"[asset] 模型父级缺失: {rel} -> {parent}")

    textures = data.get("textures")
    if isinstance(textures, dict):
        for tex_key, tex_val in textures.items():
            if isinstance(tex_val, str) and tex_val.startswith("mi_storage:"):
                tex_file = ASSETS_ROOT / "textures" / f"{tex_val.split(':', 1)[1]}.png"
                if not tex_file.exists():
                    errors.append(f"[asset] 贴图缺失: {rel} ({tex_key}) -> {tex_val}")

    resolved_textures = _resolve_model_textures(model_path, parsed_json)

    if parent == "minecraft:block/cube_all":
        if "all" not in resolved_textures:
            errors.append(f"[asset] cube_all 模型缺少 textures.all: {rel}")
    elif parent == "minecraft:block/cube_bottom_top":
        for req_key in ("top", "bottom", "side"):
            if req_key not in resolved_textures:
                errors.append(f"[asset] cube_bottom_top 模型缺少 textures.{req_key}: {rel}")
    elif parent == "minecraft:item/generated":
        if "layer0" not in resolved_textures:
            errors.append(f"[asset] item/generated 模型缺少 textures.layer0: {rel}")

    elements = data.get("elements")
    if isinstance(elements, list):
        for idx, element in enumerate(elements):
            if not isinstance(element, dict):
                continue
            faces = element.get("faces")
            if not isinstance(faces, dict):
                continue
            for face_name, face_data in faces.items():
                if not isinstance(face_data, dict):
                    continue
                tex_ref = face_data.get("texture")
                if not isinstance(tex_ref, str) or not tex_ref:
                    errors.append(f"[asset] 模型元素缺少 face texture: {rel} element[{idx}].{face_name}")
                elif tex_ref.startswith("#"):
                    key = tex_ref[1:]
                    if key not in resolved_textures:
                        errors.append(f"[asset] 模型元素贴图引用未定义: {rel} element[{idx}].{face_name} -> {tex_ref}")
                elif tex_ref.startswith("mi_storage:"):
                    tex_file = ASSETS_ROOT / "textures" / f"{tex_ref.split(':', 1)[1]}.png"
                    if not tex_file.exists():
                        errors.append(f"[asset] 模型元素直接贴图缺失: {rel} element[{idx}].{face_name} -> {tex_ref}")


def _collect_blockstate_models(obj: object, out: list[str]) -> None:
    if isinstance(obj, dict):
        if "model" in obj and isinstance(obj["model"], str):
            out.append(obj["model"])
        for val in obj.values():
            _collect_blockstate_models(val, out)
    elif isinstance(obj, list):
        for item in obj:
            _collect_blockstate_models(item, out)


def check_resources_and_assets(errors: list[str]) -> None:
    """校验全部资源 JSON、模型/贴图引用、双语语言键、战利品表与挖掘标签完整性。"""
    # 1. 所有资源 JSON 均为合法无 BOM UTF-8
    parsed_json: dict[Path, object] = {}
    for res_dir in (ROOT / "mi-storage" / "src" / "main" / "resources", RES_ROOT):
        if not res_dir.exists():
            continue
        for json_file in sorted(res_dir.rglob("*.json")):
            rel = json_file.relative_to(ROOT)
            raw = json_file.read_bytes()
            if raw.startswith(b"\xef\xbb\xbf"):
                errors.append(f"[json] 含 UTF-8 BOM: {rel}")
            try:
                parsed_json[json_file] = json.loads(raw.decode("utf-8"))
            except Exception as exc:
                errors.append(f"[json] 解析失败 {rel}: {exc}")

    # 2. blockstate -> model 交叉校验
    bs_dir = ASSETS_ROOT / "blockstates"
    for bs_file in sorted(bs_dir.glob("*.json")):
        data = parsed_json.get(bs_file)
        if not isinstance(data, dict):
            continue
        models: list[str] = []
        _collect_blockstate_models(data, models)
        if not models:
            errors.append(f"[asset] blockstate 未声明任何 model: {bs_file.relative_to(ROOT)}")
        for ref in models:
            if ref.startswith("mi_storage:"):
                target = ASSETS_ROOT / "models" / f"{ref.split(':', 1)[1]}.json"
                if not target.exists():
                    errors.append(f"[asset] blockstate 引用模型缺失: {bs_file.relative_to(ROOT)} -> {ref}")

    # 3. model -> parent & texture 交叉校验
    models_dir = ASSETS_ROOT / "models"
    for model_file in sorted(models_dir.rglob("*.json")):
        data = parsed_json.get(model_file)
        if isinstance(data, dict):
            _check_model_refs(model_file, data, parsed_json, errors)

    # 4. 中英文语言文件键集合一致且无空值
    en_path = ASSETS_ROOT / "lang" / "en_us.json"
    zh_path = ASSETS_ROOT / "lang" / "zh_cn.json"
    en = parsed_json.get(en_path)
    zh = parsed_json.get(zh_path)
    if not isinstance(en, dict) or not isinstance(zh, dict):
        errors.append("[lang] 缺少 en_us.json 或 zh_cn.json")
        return
    for key in sorted(set(en) - set(zh)):
        errors.append(f"[lang] zh_cn.json 缺少键: {key}")
    for key in sorted(set(zh) - set(en)):
        errors.append(f"[lang] en_us.json 缺少键: {key}")
    for lang_name, table in (("en_us.json", en), ("zh_cn.json", zh)):
        for k, v in table.items():
            if not isinstance(v, str) or not v.strip():
                errors.append(f"[lang] {lang_name} 键值为空: {k}")
    _check_lang_placeholders(en, zh, "[lang]", errors)

    # 5. 已注册方块 / 独立物品 / 实体 / 方块实体注册完整性与资产完整性
    blocks, standalone_items, entities, block_const_to_id, registered_items = _extract_registered_ids()
    if not blocks:
        errors.append("[registry] 未能从 MiStorageBlocks.java 解析到任何方块")
        return

    for bid in sorted(blocks - registered_items):
        errors.append(f"[registry] 方块 mi_storage:{bid} 未在 MiStorageBlocks.ITEMS 注册对应方块物品")

    be_src = (
        ROOT / "mi-storage-neoforge" / "src" / "main" / "java"
        / "io" / "github" / "muxue1230" / "mi" / "storage" / "neoforge" / "MiStorageBlockEntities.java"
    ).read_text(encoding="utf-8")
    be_ids = re.findall(r'BLOCK_ENTITIES\.register\(\s*"([a-z0-9_]+)"', be_src)
    if not be_ids:
        errors.append("[registry] 未能从 MiStorageBlockEntities.java 解析到任何方块实体")
    if len(be_ids) != len(set(be_ids)):
        errors.append("[registry] MiStorageBlockEntities.java 存在重复注册 ID")
    for block_const in re.findall(r'MiStorageBlocks\.([A-Z0-9_]+)\.get\(\)', be_src):
        if block_const not in block_const_to_id:
            errors.append(f"[registry] MiStorageBlockEntities 引用了未知方块常量 MiStorageBlocks.{block_const}")

    mineable_blocks: set[str] = set()
    for tag_name in ("pickaxe.json", "axe.json", "shovel.json", "hoe.json"):
        tag_data = parsed_json.get(MINECRAFT_TAGS_ROOT / tag_name)
        if isinstance(tag_data, dict):
            for entry in tag_data.get("values", []):
                if isinstance(entry, str) and entry.startswith("mi_storage:"):
                    mineable_blocks.add(entry.split(":", 1)[1])

    for bid in sorted(blocks):
        if not (bs_dir / f"{bid}.json").exists():
            errors.append(f"[block] 缺少 blockstate: {bid}")
        if not (models_dir / "block" / f"{bid}.json").exists():
            errors.append(f"[block] 缺少方块模型: {bid}")
        if not (models_dir / "item" / f"{bid}.json").exists():
            errors.append(f"[block] 缺少方块物品模型: {bid}")
        lang_key = f"block.mi_storage.{bid}"
        if lang_key not in en or lang_key not in zh:
            errors.append(f"[block] 缺少语言键: {lang_key}")
        if bid not in CUSTOM_DROP_BLOCKS:
            loot = DATA_ROOT / "loot_table" / "blocks" / f"{bid}.json"
            if not loot.exists():
                errors.append(f"[block] 缺少战利品表: {loot.relative_to(ROOT)}")
            else:
                loot_data = parsed_json.get(loot)
                expected_drop = f"mi_storage:{bid}"
                dropped_items: set[str] = set()
                if isinstance(loot_data, dict):
                    for pool in loot_data.get("pools", []):
                        if isinstance(pool, dict):
                            for entry in pool.get("entries", []):
                                if isinstance(entry, dict) and isinstance(entry.get("name"), str):
                                    dropped_items.add(entry["name"])
                if expected_drop not in dropped_items:
                    errors.append(f"[loot] 战利品表 {loot.relative_to(ROOT)} 未配置掉落 {expected_drop}")
        if bid not in mineable_blocks:
            errors.append(f"[block] 未加入任何 mineable 挖掘标签: mi_storage:{bid}")

    for iid in sorted(standalone_items):
        if not (models_dir / "item" / f"{iid}.json").exists():
            errors.append(f"[item] 缺少物品模型: {iid}")
        lang_key = f"item.mi_storage.{iid}"
        if lang_key not in en or lang_key not in zh:
            errors.append(f"[item] 缺少语言键: {lang_key}")

    for eid in sorted(entities):
        lang_key = f"entity.mi_storage.{eid}"
        if lang_key not in en or lang_key not in zh:
            errors.append(f"[entity] 缺少语言键: {lang_key}")
        tex = ASSETS_ROOT / "textures" / "entity" / f"{eid}.png"
        if not tex.exists():
            errors.append(f"[entity] 缺少实体贴图: {tex.relative_to(ROOT)}")

    # 6. 结构 JSON (data/mi_storage/mi/structure/*.json) 方块 ID 校验
    structure_dir = DATA_ROOT / "mi" / "structure"
    structure_files = sorted(structure_dir.glob("*.json")) if structure_dir.is_dir() else []
    if not structure_files:
        errors.append("[structure] 未找到任何结构 JSON")
    valid_id_re = re.compile(r"^[a-z0-9_]+:[a-z0-9_/]+$")
    for sf in structure_files:
        sdata = parsed_json.get(sf)
        srel = sf.relative_to(ROOT)
        if not isinstance(sdata, dict):
            continue
        ctrl = sdata.get("controller")
        if not isinstance(ctrl, str) or not valid_id_re.match(ctrl):
            errors.append(f"[structure] {srel} controller 无效: {ctrl!r}")
        elif ctrl.startswith("mi_storage:") and ctrl.split(":", 1)[1] not in blocks:
            errors.append(f"[structure] {srel} controller 引用未注册方块: {ctrl}")
        keys = sdata.get("keys")
        if not isinstance(keys, dict) or not keys:
            errors.append(f"[structure] {srel} 缺少 keys 映射")
        else:
            for ksym, kval in keys.items():
                vals = kval if isinstance(kval, list) else [kval]
                for v in vals:
                    if not isinstance(v, str) or not valid_id_re.match(v):
                        errors.append(f"[structure] {srel} keys[{ksym!r}] 方块 ID 无效: {v!r}")
                    elif v.startswith("mi_storage:") and v.split(":", 1)[1] not in blocks:
                        errors.append(f"[structure] {srel} keys[{ksym!r}] 引用未注册方块: {v}")
            allowed_syms = set(keys.keys()) | {"@", " "}
            for section_name in ("head", "tail"):
                for layer in sdata.get(section_name, []):
                    for row in layer:
                        for row_str in (row if isinstance(row, list) else [row]):
                            if isinstance(row_str, str):
                                for ch in row_str:
                                    if ch not in allowed_syms:
                                        errors.append(f"[structure] {srel} {section_name} 含未定义符号 {ch!r}")
            for seg in sdata.get("segments", []):
                if isinstance(seg, dict):
                    for layer in seg.get("layers", []):
                        for row in layer:
                            for row_str in (row if isinstance(row, list) else [row]):
                                if isinstance(row_str, str):
                                    for ch in row_str:
                                        if ch not in allowed_syms:
                                            errors.append(f"[structure] {srel} segment 含未定义符号 {ch!r}")

    # 7. 研究 JSON (data/mi_storage/mi/research/*.json) 校验与全物品覆盖
    core_mi_items, core_c_tags = _load_core_jar_catalog()
    research_dir = DATA_ROOT / "mi" / "research"
    research_files = sorted(research_dir.glob("*.json")) if research_dir.is_dir() else []
    if not research_files:
        errors.append("[research] 未找到任何研究 JSON")
    all_registered_items = blocks | registered_items
    researched_items: set[str] = set()
    for rf in research_files:
        topic = rf.stem
        for rkey in (f"research.mi_storage.{topic}", f"research.mi_storage.{topic}.desc"):
            if rkey not in en or rkey not in zh:
                errors.append(f"[research] 缺少语言键: {rkey}")
        rdata = parsed_json.get(rf)
        rrel = rf.relative_to(ROOT)
        if rdata is None:
            continue
        researched_items |= _validate_research_payload(rdata, rrel, all_registered_items, core_mi_items, errors)
    for iid in sorted(registered_items - researched_items):
        errors.append(f"[research] 注册物品未在任何研究主题 unlocks 中出现: mi_storage:{iid}")

    # 8. 合成配方 JSON (data/mi_storage/recipe/**/*.json) 校验与全物品覆盖
    recipe_dir = DATA_ROOT / "recipe"
    recipe_files = sorted(recipe_dir.rglob("*.json")) if recipe_dir.is_dir() else []
    if not recipe_files:
        errors.append("[recipe] 未找到任何合成配方 JSON")
    crafted_items: set[str] = set()
    recipes_by_result: dict[str, list[set[str]]] = {}
    for rcf in recipe_files:
        rdata = parsed_json.get(rcf)
        rrel = rcf.relative_to(ROOT)
        if rdata is None:
            continue
        result_short = _validate_recipe_payload(rdata, rrel, all_registered_items, core_mi_items, core_c_tags, errors)
        if result_short is not None and isinstance(rdata, dict):
            crafted_items.add(result_short)
            recipes_by_result.setdefault(result_short, []).append(_extract_recipe_mi_storage_deps(rdata))
    for iid in sorted(registered_items - crafted_items):
        errors.append(f"[recipe] 注册物品缺少合成配方: mi_storage:{iid}")
    _check_recipe_graph_grounded(recipes_by_result, "[recipe]", errors)


def run_static_checks() -> int:
    errors: list[str] = []
    check_balance_non_doc(errors)
    check_architecture_boundaries(errors)
    check_python_tools(errors)
    check_resources_and_assets(errors)

    if errors:
        print(f"静态检查失败（{len(errors)} 项）:")
        for err in errors:
            print(f"  - {err}")
        return 1

    blocks, standalone_items, entities, _, registered_items = _extract_registered_ids()
    recipe_count = len(list((DATA_ROOT / "recipe").rglob("*.json"))) if (DATA_ROOT / "recipe").is_dir() else 0
    research_count = len(list((DATA_ROOT / "mi" / "research").glob("*.json"))) if (DATA_ROOT / "mi" / "research").is_dir() else 0
    print(
        f"静态检查通过: balance/配置/生成JSON一致, 架构边界干净, "
        f"{len(blocks)} 方块 + {len(standalone_items)} 独立物品 ({len(registered_items)} 注册物品) + {len(entities)} 实体资产完整, "
        f"{recipe_count} 配方 + {research_count} 研究主题覆盖 100%"
    )
    return 0


def check_unit_reports(reports_dir: Path) -> int:
    errors: list[str] = []
    if not reports_dir.is_dir():
        print(f"单元测试报告目录不存在: {reports_dir}")
        return 1

    # 统计源码中所有含 @Test/@ParameterizedTest/@RepeatedTest 注解的 .java 文件（不限文件名后缀）
    expected_classes: set[str] = set()
    annotated_tests = 0
    for test_file in sorted(UNIT_TEST_DIR.rglob("*.java")):
        text = test_file.read_text(encoding="utf-8")
        count = len(re.findall(r"@(?:Test|ParameterizedTest|RepeatedTest)\b", text))
        if count > 0:
            rel_class = test_file.relative_to(UNIT_TEST_DIR).with_suffix("").as_posix().replace("/", ".")
            expected_classes.add(rel_class)
            annotated_tests += count

    xml_files = sorted(reports_dir.glob("TEST-*.xml"))
    if not xml_files:
        print(f"未找到任何 JUnit XML 报告: {reports_dir}")
        return 1

    executed_classes: set[str] = set()
    total_tests = 0
    total_failures = 0
    total_errors = 0
    total_skipped = 0

    for xf in xml_files:
        suite = ET.parse(xf).getroot()
        name = suite.attrib.get("name", "")
        executed_classes.add(name)
        total_tests += int(suite.attrib.get("tests", "0"))
        total_failures += int(suite.attrib.get("failures", "0"))
        total_errors += int(suite.attrib.get("errors", "0"))
        total_skipped += int(suite.attrib.get("skipped", "0"))

    missing_classes = sorted(expected_classes - executed_classes)
    for cls in missing_classes:
        errors.append(f"测试类未被执行: {cls}")
    if total_tests < annotated_tests:
        errors.append(f"执行用例数 ({total_tests}) 少于源码 @Test 注解数 ({annotated_tests})")
    if total_failures > 0 or total_errors > 0:
        errors.append(f"存在失败/错误用例: failures={total_failures}, errors={total_errors}")
    if total_skipped > 0:
        errors.append(f"存在被跳过的单元测试: skipped={total_skipped}")

    if errors:
        print(f"单元测试覆盖校验失败（{len(errors)} 项）:")
        for err in errors:
            print(f"  - {err}")
        return 1

    print(
        f"单元测试覆盖校验通过: {len(executed_classes)}/{len(expected_classes)} 测试类, "
        f"{total_tests} 用例全绿 (0 失败 / 0 错误 / 0 跳过)"
    )
    return 0


def check_jar(jar_arg: Path) -> int:
    errors: list[str] = []
    if jar_arg.is_dir():
        candidates = sorted(
            p for p in jar_arg.glob("mi-storage-neoforge-*.jar")
            if not p.name.endswith(("-sources.jar", "-javadoc.jar"))
        )
        if len(candidates) != 1:
            print(f"期望恰好 1 个发布 JAR，实际找到 {len(candidates)} 个: {[p.name for p in candidates]}")
            return 1
        jar_path = candidates[0]
    else:
        jar_path = jar_arg

    if not jar_path.is_file() or jar_path.stat().st_size == 0:
        print(f"JAR 文件不存在或为空: {jar_path}")
        return 1

    with zipfile.ZipFile(jar_path, "r") as zf:
        names = set(zf.namelist())

        # 1. mods.toml 存在且无未展开占位符
        toml_entry = "META-INF/neoforge.mods.toml"
        if toml_entry not in names:
            errors.append(f"缺少 {toml_entry}")
        else:
            toml_text = zf.read(toml_entry).decode("utf-8")
            if 'modId="mi_storage"' not in toml_text:
                errors.append("neoforge.mods.toml 缺少 modId=\"mi_storage\"")
            unexpanded = re.findall(r"\$\{[^}]+\}", toml_text)
            if unexpanded:
                errors.append(f"neoforge.mods.toml 存在未展开占位符: {unexpanded}")

        # 2. 必须同时包含逻辑模块、加载器模块、客户端入口与核心资源
        required_entries = [
            "io/github/muxue1230/mi/storage/MiStorage.class",
            "io/github/muxue1230/mi/storage/logic/RackLogic.class",
            "io/github/muxue1230/mi/storage/neoforge/MiStorageNeoForge.class",
            "io/github/muxue1230/mi/storage/neoforge/MiStorageBlocks.class",
            "io/github/muxue1230/mi/storage/neoforge/MiStorageBlockEntities.class",
            "io/github/muxue1230/mi/storage/neoforge/MiStorageMenus.class",
            "io/github/muxue1230/mi/storage/neoforge/MiStorageCreativeTab.class",
            "io/github/muxue1230/mi/storage/neoforge/MiStorageDataComponents.class",
            "io/github/muxue1230/mi/storage/neoforge/MiStorageEntities.class",
            "io/github/muxue1230/mi/storage/neoforge/client/MiStorageClient.class",
            "assets/mi_storage/lang/en_us.json",
            "assets/mi_storage/lang/zh_cn.json",
            "data/minecraft/tags/block/mineable/pickaxe.json",
            "data/minecraft/tags/block/mineable/axe.json",
        ]
        blocks, standalone_items, entities, _, registered_items = _extract_registered_ids()
        for bid in sorted(blocks):
            required_entries.append(f"assets/mi_storage/blockstates/{bid}.json")
            required_entries.append(f"assets/mi_storage/models/block/{bid}.json")
            required_entries.append(f"assets/mi_storage/models/item/{bid}.json")
            if bid not in CUSTOM_DROP_BLOCKS:
                required_entries.append(f"data/mi_storage/loot_table/blocks/{bid}.json")
        for iid in sorted(standalone_items):
            required_entries.append(f"assets/mi_storage/models/item/{iid}.json")
        for eid in sorted(entities):
            required_entries.append(f"assets/mi_storage/textures/entity/{eid}.png")
        for rf in sorted((DATA_ROOT / "mi" / "research").glob("*.json")):
            required_entries.append(f"data/mi_storage/mi/research/{rf.name}")
        for sf in sorted((DATA_ROOT / "mi" / "structure").glob("*.json")):
            required_entries.append(f"data/mi_storage/mi/structure/{sf.name}")
        if (DATA_ROOT / "recipe").is_dir():
            for rcf in sorted((DATA_ROOT / "recipe").rglob("*.json")):
                required_entries.append(rcf.relative_to(RES_ROOT).as_posix())

        for entry in required_entries:
            if entry not in names:
                errors.append(f"发布 JAR 缺少必要条目: {entry}")

        jar_en: dict[str, object] = {}
        jar_zh: dict[str, object] = {}
        if "assets/mi_storage/lang/en_us.json" in names:
            jar_en = json.loads(zf.read("assets/mi_storage/lang/en_us.json").decode("utf-8"))
        if "assets/mi_storage/lang/zh_cn.json" in names:
            jar_zh = json.loads(zf.read("assets/mi_storage/lang/zh_cn.json").decode("utf-8"))
        if isinstance(jar_en, dict) and isinstance(jar_zh, dict) and jar_en and jar_zh:
            _check_lang_placeholders(jar_en, jar_zh, "发布 JAR", errors)

        # 校验发布 JAR 内的配方与研究 JSON 合法且覆盖 100% 注册物品
        core_mi_items, core_c_tags = _load_core_jar_catalog()
        all_registered_items = blocks | registered_items
        jar_crafted: set[str] = set()
        jar_recipes_by_result: dict[str, list[set[str]]] = {}
        jar_researched: set[str] = set()
        for entry in sorted(names):
            if entry.startswith("data/mi_storage/recipe/") and entry.endswith(".json"):
                try:
                    rdata = json.loads(zf.read(entry).decode("utf-8"))
                except Exception as exc:
                    errors.append(f"发布 JAR 配方解析失败 {entry}: {exc}")
                    continue
                res = _validate_recipe_payload(rdata, entry, all_registered_items, core_mi_items, core_c_tags, errors)
                if res is not None and isinstance(rdata, dict):
                    jar_crafted.add(res)
                    jar_recipes_by_result.setdefault(res, []).append(_extract_recipe_mi_storage_deps(rdata))
            elif entry.startswith("data/mi_storage/mi/research/") and entry.endswith(".json"):
                topic = Path(entry).stem
                for rkey in (f"research.mi_storage.{topic}", f"research.mi_storage.{topic}.desc"):
                    if not isinstance(jar_en.get(rkey), str) or not jar_en[rkey].strip():
                        errors.append(f"发布 JAR en_us.json 缺少研究语言键: {rkey}")
                    if not isinstance(jar_zh.get(rkey), str) or not jar_zh[rkey].strip():
                        errors.append(f"发布 JAR zh_cn.json 缺少研究语言键: {rkey}")
                try:
                    rdata = json.loads(zf.read(entry).decode("utf-8"))
                except Exception as exc:
                    errors.append(f"发布 JAR 研究主题解析失败 {entry}: {exc}")
                    continue
                jar_researched |= _validate_research_payload(rdata, entry, all_registered_items, core_mi_items, errors)
        for iid in sorted(registered_items - jar_crafted):
            errors.append(f"发布 JAR 缺少合成配方: mi_storage:{iid}")
        _check_recipe_graph_grounded(jar_recipes_by_result, "发布 JAR", errors)
        for iid in sorted(registered_items - jar_researched):
            errors.append(f"发布 JAR 研究解锁缺少物品: mi_storage:{iid}")

        # 校验证书 JAR 内的 mineable 标签覆盖全部注册方块
        jar_mineable: set[str] = set()
        for tag_name in ("pickaxe.json", "axe.json"):
            tag_entry = f"data/minecraft/tags/block/mineable/{tag_name}"
            if tag_entry in names:
                tag_obj = json.loads(zf.read(tag_entry).decode("utf-8"))
                for v in tag_obj.get("values", []):
                    if isinstance(v, str) and v.startswith("mi_storage:"):
                        jar_mineable.add(v.split(":", 1)[1])
        for bid in sorted(blocks - jar_mineable):
            errors.append(f"发布 JAR mineable 标签缺少方块: mi_storage:{bid}")

        # 3. 禁止把 GameTest 类、测试结构模板或 Core 实现类打进发布 JAR
        forbidden_prefixes = (
            "io/github/muxue1230/mi/storage/gametest/",
            "io/github/muxue1230/mi/core/",
            "io/github/muxue1230/mi/logistics/",
            "io/github/muxue1230/mi/machines/",
        )
        for name in sorted(names):
            if name == "data/mi_storage/structure/empty.nbt":
                errors.append(f"发布 JAR 不应包含测试模板: {name}")
            elif name.startswith(forbidden_prefixes):
                errors.append(f"发布 JAR 包含禁止条目: {name}")
                break

    if errors:
        print(f"发布 JAR 校验失败（{len(errors)} 项）:")
        for err in errors:
            print(f"  - {err}")
        return 1

    print(f"发布 JAR 校验通过: {jar_path.name} ({jar_path.stat().st_size} bytes, {len(names)} 条目)")
    return 0


def check_gametest_log(log_path: Path) -> int:
    errors: list[str] = []
    if not log_path.is_file():
        print(f"GameTest 日志不存在: {log_path}")
        return 1

    expected_tests = 0
    for java_file in sorted(NEOFORGE_JAVA_DIR.rglob("*.java")):
        text = java_file.read_text(encoding="utf-8")
        expected_tests += len(re.findall(r"@GameTest\b", text))

    raw_log = log_path.read_bytes()
    if raw_log.startswith((b"\xff\xfe", b"\xfe\xff")):
        log_text = raw_log.decode("utf-16", errors="replace")
    else:
        log_text = raw_log.decode("utf-8", errors="replace")

    if "Industrial Continuum" not in log_text:
        errors.append("日志未检测到前置模组 Industrial Continuum 加载")
    if "MI: Storage" not in log_text or "storage().installed()=true" not in log_text:
        errors.append("日志未检测到 MI: Storage 正常初始化（storage().installed()=true）")

    m = re.search(r"All (\d+) required tests passed", log_text)
    if not m:
        errors.append("日志未找到 'All <N> required tests passed'")
        passed = 0
    else:
        passed = int(m.group(1))
        if passed != expected_tests:
            errors.append(f"GameTest 通过数 ({passed}) 与源码 @GameTest 数 ({expected_tests}) 不一致（可能有未注册或漏跑）")

    # 检查是否存在 mi_storage 相关的 ERROR / FATAL、异常堆栈或模型/贴图/blockstate/数据加载失败
    bad_patterns = [
        re.compile(r"\[(ERROR|FATAL)\].*mi_storage", re.I),
        re.compile(r"Couldn't parse.*mi_storage", re.I),
        re.compile(r"Failed to load.*mi_storage", re.I),
        re.compile(r"Error loading.*mi_storage", re.I),
        re.compile(r"(?:Exception|Error|Throwable|Caused by:|\[[^\]]*(?:ERROR|FATAL)[^\]]*\]).*io\.github\.muxue1230\.mi\.storage", re.I),
        re.compile(r"io\.github\.muxue1230\.mi\.storage.*(?:Exception|Error)", re.I),
        re.compile(r"(?:Unable to load|Missing|Exception loading|Failed to load|Couldn't load|Unknown|Invalid|Error loading).*(?:model|texture|blockstate|variant|loot.?table|tag).*mi_storage", re.I),
        re.compile(r"mi_storage.*(?:missing model|missing texture|unknown blockstate|unable to resolve texture)", re.I),
    ]
    for line in log_text.splitlines():
        for pat in bad_patterns:
            if pat.search(line):
                errors.append(f"日志出现异常: {line.strip()[:200]}")
                break

    if errors:
        print(f"GameTest 日志校验失败（{len(errors)} 项）:")
        for err in errors:
            print(f"  - {err}")
        return 1

    print(f"GameTest 日志校验通过: {passed}/{expected_tests} 全部通过，Core 与 MI: Storage 正常加载且无错误")
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description="MI: Storage CI 全项目校验")
    parser.add_argument("--static", action="store_true", help="运行静态、平衡、架构与资源资产检查（文档除外）")
    parser.add_argument("--unit-reports", type=Path, help="校验单元测试 JUnit XML 目录")
    parser.add_argument("--jar", type=Path, help="校验打包产出的发布 JAR 文件或目录")
    parser.add_argument("--gametest-log", type=Path, help="校验 GameTest 服务端日志")
    args = parser.parse_args()

    ran = False
    rc = 0
    if args.static:
        ran = True
        rc |= run_static_checks()
    if args.unit_reports:
        ran = True
        rc |= check_unit_reports(args.unit_reports)
    if args.jar:
        ran = True
        rc |= check_jar(args.jar)
    if args.gametest_log:
        ran = True
        rc |= check_gametest_log(args.gametest_log)

    if not ran:
        parser.print_help()
        return 2
    return 1 if rc else 0


if __name__ == "__main__":
    raise SystemExit(main())
