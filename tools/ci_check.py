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

    # 7. 研究 JSON (data/mi_storage/mi/research/*.json) 图标与解锁条目校验
    research_dir = DATA_ROOT / "mi" / "research"
    research_files = sorted(research_dir.glob("*.json")) if research_dir.is_dir() else []
    if not research_files:
        errors.append("[research] 未找到任何研究 JSON")
    all_registered_items = blocks | registered_items
    for rf in research_files:
        rdata = parsed_json.get(rf)
        rrel = rf.relative_to(ROOT)
        if not isinstance(rdata, dict):
            continue
        icon = rdata.get("icon")
        if not isinstance(icon, str) or not icon.startswith("mi_storage:") or icon.split(":", 1)[1] not in all_registered_items:
            errors.append(f"[research] {rrel} icon 未指向已注册 mi_storage 物品/方块: {icon!r}")
        unlocks = rdata.get("unlocks")
        if not isinstance(unlocks, list) or not unlocks:
            errors.append(f"[research] {rrel} unlocks 为空")
        else:
            for u in unlocks:
                if not isinstance(u, str) or not u.startswith("mi_storage:") or u.split(":", 1)[1] not in all_registered_items:
                    errors.append(f"[research] {rrel} unlocks 引用未注册 mi_storage 物品/方块: {u!r}")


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

    blocks, standalone_items, entities, _, _ = _extract_registered_ids()
    print(
        f"静态检查通过: balance/配置/生成JSON一致, 架构边界干净, "
        f"{len(blocks)} 方块 + {len(standalone_items)} 独立物品 + {len(entities)} 实体资产与双语完整"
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
        blocks, standalone_items, entities, _, _ = _extract_registered_ids()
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

        for entry in required_entries:
            if entry not in names:
                errors.append(f"发布 JAR 缺少必要条目: {entry}")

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
