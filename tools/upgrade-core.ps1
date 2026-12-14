# upgrade-core.ps1 — 把本仓库的 mi-api / Core 运行期 jar 升到指定版本（带闸门）。
#
# 用法：
#   .\tools\upgrade-core.ps1 -ApiVersion 0.6.0 -ModTag v0.3.0
#
# 闸门（两件都「已发布」才继续，否则打印「未发布 abort」并以退出码 2 结束）：
#   1) maven 分支存在 io/github/muxue1230/mi/mi-api/<ApiVersion>/
#   2) releases 存在 tag=<ModTag>，且带 modern-industry-neoforge-*.jar 资产
#
# 闸门通过后依次做：
#   - 下 mi-api 三件套（jar / pom / module）进 gradle/local-repo
#   - 下 release jar → libs/（先删旧 jar，单 jar 纪律；再清 run/mods）
#   - bump gradle.properties 的 mi_api_version
#   - --offline 跑 :mi-storage:test 与 runGameTestServer
#
# 注意：本机 DNS 解析不了 github.com，gh 与 gradle 都走本地代理，
# 所以调用前需要先把 HTTPS_PROXY / HTTP_PROXY 指向代理，且 gradle 的
# 代理写在 GRADLE_USER_HOME/gradle.properties 里（systemProp.*）。
param(
    [Parameter(Mandatory = $true)][string]$ApiVersion,
    [Parameter(Mandatory = $true)][string]$ModTag,
    [string]$CoreRepo = 'Nexa-MC/ModernIndustry',
    [string]$Proxy = 'http://127.0.0.1:7897',
    [switch]$SkipRegression
)

$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent

function Get-Gh {
    $candidates = @(
        'D:\toolchain\gh\bin\gh.exe',
        (Join-Path $env:ProgramFiles 'GitHub CLI\gh.exe')
    )
    foreach ($c in $candidates) {
        if (Test-Path $c) { return $c }
    }
    $onPath = (Get-Command gh -ErrorAction SilentlyContinue)
    if ($onPath) { return $onPath.Source }
    throw "找不到 gh CLI。装了 gh 后重试，或给 -Proxy 指向可用代理。"
}

function Invoke-GhJson {
    param([string]$Gh, [string]$Path)
    $env:HTTPS_PROXY = $Proxy
    $env:HTTP_PROXY = $Proxy
    try {
        $out = & $Gh api $Path 2>&1 | Out-String
        if ($LASTEXITCODE -ne 0) { return $null }
        return ($out | ConvertFrom-Json)
    } catch {
        return $null
    }
}

$gh = Get-Gh
Write-Output "闸门检查：mi-api=$ApiVersion  Core=$ModTag  （repo=$CoreRepo）"

# ---------------- 闸门 1：maven 分支上有没有这个 mi-api 版本 ----------------
$apiDir = "io/github/muxue1230/mi/mi-api/$ApiVersion"
$apiListing = Invoke-GhJson -Gh $gh -Path "repos/$CoreRepo/contents/$apiDir`?ref=maven"
$apiFiles = @()
if ($apiListing -and $apiListing -isnot [string]) {
    $apiFiles = @($apiListing | ForEach-Object { $_.name })
}
$apiOk = $apiFiles.Count -gt 0

# ---------------- 闸门 2：有没有这个 Core release + jar 资产 ----------------
$rel = Invoke-GhJson -Gh $gh -Path "repos/$CoreRepo/releases/tags/$ModTag"
$asset = $null
if ($rel -and $rel.assets) {
    $asset = $rel.assets | Where-Object { $_.name -like 'modern-industry-neoforge-*.jar' } | Select-Object -First 1
}
$modOk = ($null -ne $asset)

Write-Output ("  maven mi-api/{0} : {1}" -f $ApiVersion, $(if ($apiOk) { "存在（" + $apiFiles.Count + " 个文件）" } else { "不存在" }))
Write-Output ("  release {0}      : {1}" -f $ModTag, $(if ($modOk) { "存在（" + $asset.name + "）" } else { "不存在" }))

if (-not $apiOk -or -not $modOk) {
    $missing = @()
    if (-not $apiOk) { $missing += "mi-api $ApiVersion（maven 分支无该目录）" }
    if (-not $modOk) { $missing += "Core release $ModTag（无该 tag 或没有 jar 资产）" }
    Write-Output ("未发布 abort: " + ($missing -join '；'))
    exit 2
}

Write-Output "闸门通过，开始升级。"

# ---------------- 1. mi-api 三件套 → gradle/local-repo ----------------
$localRepo = Join-Path $repo "gradle/local-repo/io/github/muxue1230/mi/mi-api/$ApiVersion"
New-Item -ItemType Directory -Force -Path $localRepo | Out-Null
$rawBase = "https://raw.githubusercontent.com/$CoreRepo/maven/$apiDir"
foreach ($f in @("mi-api-$ApiVersion.jar", "mi-api-$ApiVersion.pom", "mi-api-$ApiVersion.module")) {
    $dest = Join-Path $localRepo $f
    try {
        Invoke-WebRequest "$rawBase/$f" -Proxy $Proxy -OutFile $dest -UseBasicParsing -TimeoutSec 120
        Write-Output "  mi-api: $f"
    } catch {
        Write-Output "  失败 mi-api $f : $($_.Exception.Message)"
        exit 3
    }
}

# ---------------- 2. release jar → libs/（单 jar 纪律） ----------------
$libs = Join-Path $repo 'libs'
New-Item -ItemType Directory -Force -Path $libs | Out-Null
Get-ChildItem $libs -Filter 'modern-industry-neoforge-*.jar' -ErrorAction SilentlyContinue |
    ForEach-Object { Remove-Item $_.FullName -Force; Write-Output "  删旧 jar: $($_.Name)" }
Invoke-WebRequest $asset.browser_download_url -Proxy $Proxy -OutFile (Join-Path $libs $asset.name) -UseBasicParsing -TimeoutSec 300
Write-Output "  libs/: $($asset.name)"

# syncMiJar 只拷不删，不手动清会双 jar 崩
$runMods = Join-Path $repo 'mi-storage-neoforge/run/mods'
if (Test-Path $runMods) {
    Get-ChildItem $runMods -Filter 'modern-industry-neoforge-*.jar' -ErrorAction SilentlyContinue |
        ForEach-Object { Remove-Item $_.FullName -Force }
    Write-Output "  清 run/mods 旧 Core jar"
}

# ---------------- 3. bump gradle.properties ----------------
$gp = Join-Path $repo 'gradle.properties'
$text = [System.IO.File]::ReadAllText($gp, [System.Text.Encoding]::UTF8)
if ($text -notmatch '(?m)^mi_api_version=') { Write-Output "  gradle.properties 里没有 mi_api_version"; exit 4 }
$text = [regex]::Replace($text, '(?m)^mi_api_version=.*$', "mi_api_version=$ApiVersion")
[System.IO.File]::WriteAllText($gp, $text, (New-Object System.Text.UTF8Encoding($false)))
Write-Output "  gradle.properties: mi_api_version=$ApiVersion"

# ---------------- 4. --offline 回归 ----------------
if ($SkipRegression) {
    Write-Output "跳过回归（-SkipRegression）。"
    exit 0
}
$env:JAVA_HOME = 'D:\toolchain\jdk21'
$env:GRADLE_USER_HOME = 'D:\toolchain\gradle-home'
$env:Path = "D:\toolchain\jdk21\bin;D:\toolchain\git\cmd;" + $env:Path
Set-Location $repo
& .\gradlew.bat :mi-storage:test --offline --console=plain
if ($LASTEXITCODE -ne 0) { Write-Output "回归失败：:mi-storage:test"; exit 5 }
& .\gradlew.bat syncMiJar :mi-storage-neoforge:runGameTestServer --offline --console=plain
if ($LASTEXITCODE -ne 0) { Write-Output "回归失败：runGameTestServer"; exit 6 }
Write-Output "升级完成，回归全绿。"
