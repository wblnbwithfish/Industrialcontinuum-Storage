<#
  gen-placeholder-assets.ps1 — 生成数据资产（loot_table / mineable tags / lang），可选生成占位美术资源。
  默认不覆盖现有的 16x16 像素材质、3D 模型与状态变体 blockstate（需显式传 -ForcePlaceholders）。
  重跑安全（覆盖写）。
#>
param(
    [switch]$ForcePlaceholders
)
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
$assets = Join-Path $repo 'mi-storage-neoforge\src\main\resources\assets\mi_storage'
New-Item -ItemType Directory -Force (Join-Path $assets 'lang') | Out-Null
$utf8 = New-Object System.Text.UTF8Encoding($false)

function Write-Json($relPath, $obj) {
    [System.IO.File]::WriteAllText((Join-Path $assets $relPath), ($obj | ConvertTo-Json -Depth 8), $utf8)
}

$blocks = @(
    @{ name = 'access_port'; tex = 'access_port' },
    @{ name = 'industrial_crate_iron'; tex = 'industrial_crate_iron' },
    @{ name = 'industrial_crate_steel'; tex = 'industrial_crate_steel' },
    @{ name = 'industrial_crate_stainless'; tex = 'industrial_crate_stainless' },
    @{ name = 'pallet'; tex = 'pallet' },
    @{ name = 'cage'; tex = 'cage' },
    @{ name = 'rack_controller'; tex = 'rack_controller' },
    @{ name = 'rack_bay'; tex = 'rack_bay' },
    @{ name = 'roller'; tex = 'roller' },
    @{ name = 'sorter'; tex = 'sorter' },
    @{ name = 'weigh_scale'; tex = 'weigh_scale' },
    @{ name = 'scan_gate'; tex = 'scan_gate' },
    @{ name = 'silo'; tex = 'silo' },
    @{ name = 'vibrator'; tex = 'vibrator' },
    @{ name = 'yard_stake'; tex = 'yard_stake' },
    @{ name = 'palletizer'; tex = 'palletizer' },
    @{ name = 'depalletizer'; tex = 'depalletizer' },
    @{ name = 'atm_tank'; tex = 'atm_tank' },
    @{ name = 'berm'; tex = 'berm' },
    @{ name = 'gas_holder'; tex = 'gas_holder' },
    @{ name = 'bulk_silo'; tex = 'bulk_silo' },
    @{ name = 'silo_shell'; tex = 'silo_shell' },
    @{ name = 'drive_in_rack'; tex = 'drive_in_rack' },
    @{ name = 'gravity_rack'; tex = 'gravity_rack' },
    @{ name = 'cryo_tank'; tex = 'cryo_tank' },
    @{ name = 'sphere_tank'; tex = 'sphere_tank' },
    @{ name = 'sphere_shell'; tex = 'sphere_shell' },
    @{ name = 'asrs_single'; tex = 'asrs_single' },
    @{ name = 'asrs_double'; tex = 'asrs_double' },
    @{ name = 'cold_room'; tex = 'cold_room' },
    @{ name = 'cold_panel'; tex = 'cold_panel' },
    @{ name = 'hazard_store'; tex = 'hazard_store' },
    @{ name = 'haz_wall'; tex = 'haz_wall' },
    @{ name = 'miniload'; tex = 'miniload' },
    @{ name = 'guide_marker'; tex = 'guide_marker' }
)

if ($ForcePlaceholders) {
    foreach ($d in 'blockstates', 'models\block', 'models\item', 'textures\block', 'textures\item', 'textures\entity') {
        New-Item -ItemType Directory -Force (Join-Path $assets $d) | Out-Null
    }

    # ---------- 贴图 ----------
    Add-Type -AssemblyName System.Drawing

    function New-PlaceholderTexture($file, $baseColor, $accentColor, $dir = 'block') {
        $bmp = New-Object System.Drawing.Bitmap 16, 16
        $g = [System.Drawing.Graphics]::FromImage($bmp)
        $g.Clear([System.Drawing.ColorTranslator]::FromHtml($baseColor))
        $accent = [System.Drawing.ColorTranslator]::FromHtml($accentColor)
        $pen = New-Object System.Drawing.Pen($accent, 1)
        $g.DrawRectangle($pen, 0, 0, 15, 15)
        $g.DrawLine($pen, 3, 3, 12, 12)
        $g.DrawLine($pen, 12, 3, 3, 12)
        $g.Dispose()
        $pen.Dispose()
        $bmp.Save((Join-Path $assets "textures\$dir\$file"), [System.Drawing.Imaging.ImageFormat]::Png)
        $bmp.Dispose()
    }

    New-PlaceholderTexture 'access_port.png' '#4A6B8A' '#9FC2E0'
    New-PlaceholderTexture 'industrial_crate_iron.png' '#8A8A8A' '#D8D8D8'
    New-PlaceholderTexture 'industrial_crate_steel.png' '#6E7B85' '#C3D2DC'
    New-PlaceholderTexture 'industrial_crate_stainless.png' '#A8B4BC' '#F0F6FA'
    New-PlaceholderTexture 'pallet.png' '#8B6B4A' '#D9B98C'
    New-PlaceholderTexture 'cage.png' '#5E6B52' '#B7C9A5'
    New-PlaceholderTexture 'rack_controller.png' '#4F5B66' '#B8C6D2'
    New-PlaceholderTexture 'rack_bay.png' '#5A6570' '#C7D3DE'
    New-PlaceholderTexture 'roller.png' '#6B6F74' '#C9CDD2'
    New-PlaceholderTexture 'sorter.png' '#6F7B5E' '#CBD8B8'
    New-PlaceholderTexture 'weigh_scale.png' '#7A7468' '#D6CFC0'
    New-PlaceholderTexture 'scan_gate.png' '#5E6B7A' '#C2D0DE'
    New-PlaceholderTexture 'silo.png' '#7C7F84' '#D5D9DE'
    New-PlaceholderTexture 'vibrator.png' '#6E6A5E' '#D6CFC0'
    New-PlaceholderTexture 'yard_stake.png' '#7E7A6E' '#D8D2C2'
    New-PlaceholderTexture 'palletizer.png' '#6F7E6A' '#C9D8C2'
    New-PlaceholderTexture 'depalletizer.png' '#7E6F6A' '#D8C9C2'
    New-PlaceholderTexture 'label.png' '#D8C87A' '#5A4E2A' 'item'
    New-PlaceholderTexture 'forklift_spawn_egg.png' '#D9C24A' '#5A4E2A' 'item'
    New-PlaceholderTexture 'agv_spawn_egg.png' '#6FA8B8' '#2A4E5A' 'item'
    New-PlaceholderTexture 'atm_tank.png' '#8A8F96' '#D8DEE6'
    New-PlaceholderTexture 'berm.png' '#7A7468' '#CFC8B8'
    New-PlaceholderTexture 'gas_holder.png' '#7E8A8A' '#CFE0E0'
    New-PlaceholderTexture 'bulk_silo.png' '#9AA3A8' '#E2E8EC'
    New-PlaceholderTexture 'silo_shell.png' '#8C959B' '#D2DAE0'
    New-PlaceholderTexture 'drive_in_rack.png' '#6E7B85' '#C7D3DB'
    New-PlaceholderTexture 'gravity_rack.png' '#7A6E5A' '#D8CBB0'
    New-PlaceholderTexture 'cryo_tank.png' '#6FA8B8' '#D6EEF5'
    New-PlaceholderTexture 'sphere_tank.png' '#A39A86' '#EFE8D8'
    New-PlaceholderTexture 'sphere_shell.png' '#938B79' '#DED5C0'
    New-PlaceholderTexture 'asrs_single.png' '#6F7F8E' '#CBD7E2'
    New-PlaceholderTexture 'asrs_double.png' '#5E6F80' '#BAC9D8'
    New-PlaceholderTexture 'cold_room.png' '#8CC6D8' '#E0F4FA'
    New-PlaceholderTexture 'cold_panel.png' '#B6D8E4' '#F0FAFD'
    New-PlaceholderTexture 'hazard_store.png' '#C9A24A' '#F5E6BC'
    New-PlaceholderTexture 'haz_wall.png' '#9A8B6A' '#DDD2B8'
    New-PlaceholderTexture 'miniload.png' '#7E8FA0' '#D3DEE8'
    New-PlaceholderTexture 'guide_marker.png' '#D9C24A' '#F7EFC2'
    New-PlaceholderTexture 'forklift.png' '#D9C24A' '#5A4E2A' 'entity'
    New-PlaceholderTexture 'agv.png' '#6FA8B8' '#2A4E5A' 'entity'

    # ---------- 模型 ----------
    foreach ($b in $blocks) {
        Write-Json "models\block\$($b.name).json" ([ordered]@{
            parent   = 'minecraft:block/cube_all'
            textures = [ordered]@{ all = "mi_storage:block/$($b.tex)" }
        })
        Write-Json "models\item\$($b.name).json" ([ordered]@{
            parent = "mi_storage:block/$($b.name)"
        })
    }

    # 纯物品（无方块）：标签
    Write-Json 'models\item\label.json' ([ordered]@{
        parent   = 'minecraft:item/generated'
        textures = [ordered]@{ layer0 = 'mi_storage:item/label' }
    })
    # 叉车 / AGV 生成物品
    Write-Json 'models\item\forklift_spawn_egg.json' ([ordered]@{
        parent   = 'minecraft:item/generated'
        textures = [ordered]@{ layer0 = 'mi_storage:item/forklift_spawn_egg' }
    })
    Write-Json 'models\item\agv_spawn_egg.json' ([ordered]@{
        parent   = 'minecraft:item/generated'
        textures = [ordered]@{ layer0 = 'mi_storage:item/agv_spawn_egg' }
    })

    # ---------- blockstate ----------
    # 存取口有 input 布尔变体
    Write-Json 'blockstates\access_port.json' ([ordered]@{
        variants = [ordered]@{
            'input=true'  = [ordered]@{ model = 'mi_storage:block/access_port' }
            'input=false' = [ordered]@{ model = 'mi_storage:block/access_port' }
        }
    })

    foreach ($name in 'industrial_crate_iron', 'industrial_crate_steel', 'industrial_crate_stainless', 'pallet', 'cage', 'rack_controller', 'rack_bay', 'silo', 'yard_stake', 'palletizer', 'depalletizer', 'atm_tank', 'berm', 'gas_holder', 'bulk_silo', 'silo_shell', 'drive_in_rack', 'gravity_rack', 'cryo_tank', 'sphere_tank', 'sphere_shell', 'asrs_single', 'asrs_double', 'cold_room', 'cold_panel', 'hazard_store', 'haz_wall', 'miniload', 'guide_marker') {
        Write-Json "blockstates\$name.json" ([ordered]@{
            variants = [ordered]@{ '' = [ordered]@{ model = "mi_storage:block/$name" } }
        })
    }

    # 振动器有 powered 布尔变体
    Write-Json 'blockstates\vibrator.json' ([ordered]@{
        variants = [ordered]@{
            'powered=true'  = [ordered]@{ model = 'mi_storage:block/vibrator' }
            'powered=false' = [ordered]@{ model = 'mi_storage:block/vibrator' }
        }
    })
} else {
    Write-Output "跳过占位贴图/模型/blockstate（保留现有美术资产；如需强制生成占位资源请传 -ForcePlaceholders）"
}

# ---------- 战利品表（挖掘掉落自身；托盘/物料笼由 PalletBlock.getDrops 自定义掉落，不生成） ----------
$lootDir = Join-Path $repo 'mi-storage-neoforge\src\main\resources\data\mi_storage\loot_table\blocks'
New-Item -ItemType Directory -Force $lootDir | Out-Null
$lootBlocks = @()
foreach ($b in $blocks) {
    if ($b.name -in 'pallet', 'cage') { continue }
    $lootBlocks += $b.name
}
foreach ($name in $lootBlocks) {
    $loot = [ordered]@{
        type            = 'minecraft:block'
        pools           = @(
            [ordered]@{
                rolls       = 1
                bonus_rolls = 0
                entries     = @(
                    [ordered]@{ type = 'minecraft:item'; name = "mi_storage:$name" }
                )
                conditions  = @(
                    [ordered]@{ condition = 'minecraft:survives_explosion' }
                )
            }
        )
        random_sequence = "mi_storage:blocks/$name"
    }
    [System.IO.File]::WriteAllText((Join-Path $lootDir "$name.json"), ($loot | ConvertTo-Json -Depth 10), $utf8)
}

# ---------- 挖掘工具标签（金属/石质机器 → 镐；木托盘 → 斧；否则工具不给提速） ----------
$tagDir = Join-Path $repo 'mi-storage-neoforge\src\main\resources\data\minecraft\tags\block\mineable'
New-Item -ItemType Directory -Force $tagDir | Out-Null
$pickaxeBlocks = @()
$axeBlocks = @()
foreach ($b in $blocks) {
    if ($b.name -eq 'pallet') { $axeBlocks += "mi_storage:$($b.name)" } else { $pickaxeBlocks += "mi_storage:$($b.name)" }
}
function Write-Tag($file, $values) {
    $tag = [ordered]@{ replace = $false; values = @($values) }
    [System.IO.File]::WriteAllText($file, ($tag | ConvertTo-Json -Depth 5), $utf8)
}
Write-Tag (Join-Path $tagDir 'pickaxe.json') $pickaxeBlocks
Write-Tag (Join-Path $tagDir 'axe.json') $axeBlocks

# ---------- lang ----------
$en = [ordered]@{
    'block.mi_storage.access_port'               = 'Access Port'
    'block.mi_storage.industrial_crate_iron'      = 'Industrial Crate (Iron)'
    'block.mi_storage.industrial_crate_steel'     = 'Industrial Crate (Steel)'
    'block.mi_storage.industrial_crate_stainless' = 'Industrial Crate (Stainless)'
    'container.mi_storage.industrial_crate'       = 'Industrial Crate'
    'mi_storage.lock.hint'                        = 'Empty-hand click a slot to lock/unlock it'
    'block.mi_storage.pallet'                     = 'Pallet'
    'block.mi_storage.cage'                       = 'Material Cage'
    'block.mi_storage.rack_controller'            = 'Pallet Rack Controller'
    'block.mi_storage.rack_bay'                   = 'Pallet Rack Bay'
    'item.mi_storage.pallet.filled'               = 'Pallet (%s)'
    'reason.mi_storage.structure_broken'          = 'Structure broken'
    'gui.mi_storage.rack.summary'                 = 'Occupied %s  Free %s  Page %s/%s'
    'gui.mi_storage.rack.frozen'                  = 'Structure invalid - repair with a wrench'
    'block.mi_storage.roller'                     = 'Roller Conveyor'
    'block.mi_storage.sorter'                     = 'Sorter'
    'block.mi_storage.weigh_scale'                = 'Weigh Scale'
    'block.mi_storage.scan_gate'                  = 'Scan Gate'
    'entity.mi_storage.forklift'                  = 'Pallet Forklift'
    'item.mi_storage.forklift_spawn_egg'          = 'Pallet Forklift Spawn Egg'
    'item.mi_storage.agv_spawn_egg'               = 'AGV Spawn Egg'
    'itemGroup.mi_storage.storage'                = 'Modern Industry: Storage'
    'entity.mi_storage.agv'                       = 'AGV'
    'block.mi_storage.guide_marker'               = 'AGV Guide Marker'
    'block.mi_storage.silo'                       = 'Silo'
    'block.mi_storage.vibrator'                   = 'Silo Vibrator'
    'block.mi_storage.yard_stake'                 = 'Bulk Yard Stake'
    'block.mi_storage.palletizer'                 = 'Palletizer'
    'block.mi_storage.depalletizer'               = 'Depalletizer'
    'block.mi_storage.atm_tank'                   = 'Atmospheric Storage Tank'
    'block.mi_storage.berm'                       = 'Fire Berm'
    'block.mi_storage.gas_holder'                 = 'Gas Holder'
    'block.mi_storage.bulk_silo'                  = 'Bulk Silo'
    'block.mi_storage.silo_shell'                 = 'Silo Shell'
    'block.mi_storage.drive_in_rack'              = 'Drive-In Rack'
    'block.mi_storage.gravity_rack'               = 'Gravity Flow Rack'
    'block.mi_storage.cryo_tank'                  = 'Cryogenic Tank'
    'block.mi_storage.sphere_tank'                = 'Spherical Tank'
    'block.mi_storage.sphere_shell'               = 'Sphere Shell'
    'block.mi_storage.asrs_single'                = 'Single-Deep AS/RS'
    'block.mi_storage.asrs_double'                = 'Double-Deep AS/RS'
    'block.mi_storage.cold_room'                  = 'Cold Room Controller'
    'block.mi_storage.cold_panel'                 = 'Cold Insulation Panel'
    'block.mi_storage.hazard_store'               = 'Hazardous Goods Store'
    'block.mi_storage.haz_wall'                   = 'Hazard Containment Wall'
    'block.mi_storage.miniload'                   = 'Bin Shuttle Rack (Miniload)'
    'item.mi_storage.label'                       = 'Label'
    'tooltip.mi_storage.label.text'               = 'Label: %s'
    'tooltip.mi_storage.label.empty'              = 'Blank label (rename in an anvil to set text)'
    'tooltip.mi_storage.pallet.capacity'          = 'Capacity: %s stacks (%s items)'
    'tooltip.mi_storage.pallet.loaded'            = 'Loaded with cargo (unstackable)'
    'tooltip.mi_storage.pallet.hand'              = 'Right-click pallet block with items to load; empty-hand right-click to unload; sneak + empty-hand right-click to pick up'
    'message.mi_storage.setting_rejected'         = 'Invalid value - previous setting kept'
    'gui.mi_storage.apply'                        = 'Apply'
    'gui.mi_storage.sorter.rule'                  = 'Rule: %s'
    'gui.mi_storage.sorter.face.straight'         = 'Straight'
    'gui.mi_storage.sorter.face.left'             = 'Left'
    'gui.mi_storage.sorter.face.right'            = 'Right'
    'gui.mi_storage.scan_gate.filter'             = 'Filter'
    'gui.mi_storage.cold_room.target'             = 'Target °C (-30..10)'
    'gui.mi_storage.hazard_store.class'           = 'Hazard class'
}
$zh = [ordered]@{
    'block.mi_storage.access_port'               = '存取口'
    'block.mi_storage.industrial_crate_iron'      = '工业箱（铁）'
    'block.mi_storage.industrial_crate_steel'     = '工业箱（钢）'
    'block.mi_storage.industrial_crate_stainless' = '工业箱（不锈钢）'
    'container.mi_storage.industrial_crate'       = '工业箱'
    'mi_storage.lock.hint'                        = '空手点击槽位可锁定/解锁该格'
    'block.mi_storage.pallet'                     = '托盘'
    'block.mi_storage.cage'                       = '物料笼'
    'block.mi_storage.rack_controller'            = '托盘货架控制器'
    'block.mi_storage.rack_bay'                   = '托盘货架段'
    'item.mi_storage.pallet.filled'               = '托盘（%s）'
    'reason.mi_storage.structure_broken'          = '结构已损坏'
    'gui.mi_storage.rack.summary'                 = '占用 %s  空闲 %s  第 %s/%s 页'
    'gui.mi_storage.rack.frozen'                  = '结构失效 —— 需用扳手修复'
    'block.mi_storage.roller'                     = '辊筒输送线'
    'block.mi_storage.sorter'                     = '分拣器'
    'block.mi_storage.weigh_scale'                = '称重台'
    'block.mi_storage.scan_gate'                  = '扫描门'
    'entity.mi_storage.forklift'                  = '托盘叉车'
    'item.mi_storage.forklift_spawn_egg'          = '托盘叉车刷怪蛋'
    'item.mi_storage.agv_spawn_egg'               = 'AGV 生成物品'
    'itemGroup.mi_storage.storage'                = '现代工业：仓储'
    'entity.mi_storage.agv'                       = 'AGV'
    'block.mi_storage.guide_marker'               = 'AGV 地面导引标记'
    'block.mi_storage.silo'                       = '料仓'
    'block.mi_storage.vibrator'                   = '料仓振动器'
    'block.mi_storage.yard_stake'                 = '散料堆场标桩'
    'block.mi_storage.palletizer'                 = '码垛机'
    'block.mi_storage.depalletizer'               = '拆垛机'
    'block.mi_storage.atm_tank'                   = '常压立式储罐'
    'block.mi_storage.berm'                       = '防火堤'
    'block.mi_storage.gas_holder'                 = '气柜'
    'block.mi_storage.bulk_silo'                  = '大型筒仓'
    'block.mi_storage.silo_shell'                 = '筒仓外壳'
    'block.mi_storage.drive_in_rack'              = '驶入式货架'
    'block.mi_storage.gravity_rack'               = '重力货架'
    'block.mi_storage.cryo_tank'                  = '低温储罐'
    'block.mi_storage.sphere_tank'                = '球罐'
    'block.mi_storage.sphere_shell'               = '球罐外壳'
    'block.mi_storage.asrs_single'                = '立体仓库（单深）'
    'block.mi_storage.asrs_double'                = '立体仓库（双深）'
    'block.mi_storage.cold_room'                  = '冷库控制器'
    'block.mi_storage.cold_panel'                 = '冷库围护板'
    'block.mi_storage.hazard_store'               = '危险品库控制器'
    'block.mi_storage.haz_wall'                   = '危险品库围护墙'
    'block.mi_storage.miniload'                   = '料箱穿梭库'
    'item.mi_storage.label'                       = '标签'
    'tooltip.mi_storage.label.text'               = '标签文本：%s'
    'tooltip.mi_storage.label.empty'              = '空白标签（可在铁砧中重命名设置文本）'
    'tooltip.mi_storage.pallet.capacity'          = '容量：%s 堆（%s 个）'
    'tooltip.mi_storage.pallet.loaded'            = '已装载货物（不可堆叠）'
    'tooltip.mi_storage.pallet.hand'              = '手持散件右键托盘方块装货；空手右键卸货；潜行+空手右键收回整托'
    'message.mi_storage.setting_rejected'         = '输入无效，已保留原设置'
    'gui.mi_storage.apply'                        = '应用'
    'gui.mi_storage.sorter.rule'                  = '规则：%s'
    'gui.mi_storage.sorter.face.straight'         = '直行'
    'gui.mi_storage.sorter.face.left'             = '左转'
    'gui.mi_storage.sorter.face.right'            = '右转'
    'gui.mi_storage.scan_gate.filter'             = '过滤规则'
    'gui.mi_storage.cold_room.target'             = '目标温度 °C（-30..10）'
    'gui.mi_storage.hazard_store.class'           = '危险品分类'
}
Write-Json 'lang\en_us.json' $en
Write-Json 'lang\zh_cn.json' $zh

Write-Output "占位资产已生成: $assets"
Get-ChildItem $assets -Recurse -File | Select-Object @{n='rel';e={$_.FullName.Replace($assets + '\','')}},Length | Format-Table -AutoSize