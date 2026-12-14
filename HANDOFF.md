# HANDOFF · 未推送状态

> 本文件由 agent 在**本机代理中断、无法 push** 时写入。代理恢复后应删除。

## 待推送

```
本地 HEAD     1ce2def8c0d85e1ce14e0ca52193063dff16c37c  feat(s1-1): 辊筒输送线
origin/main   b589e189893b80d54730e340cea641168b58b108  feat(c2b)
差距          1 个提交（可能更多，取决于后续是否有新提交）
```

## 为什么推不上去

```
代理 127.0.0.1:7897   监听消失（Test-NetConnection False）
直连 github.com       DNS 解析失败
```

本机 DNS 无法解析 github.com / services.gradle.org / maven.neoforged.net，
所有 HTTPS 必须走本地代理。代理进程退出后一切外网操作不可用。

推送前的过程值得记：先 12 次 `curl 52 Empty reply` / `curl 35 schannel`，
后 15 次变成 `Failed to connect to github`，最后确认代理端口已无监听。

## 恢复后怎么做

```powershell
# 1. 确认代理活着
Test-NetConnection -ComputerName 127.0.0.1 -Port 7897 -InformationLevel Quiet

# 2. 设置环境（工具链都在 D 盘，跨轮存活）
$env:HTTPS_PROXY='http://127.0.0.1:7897'
$env:HTTP_PROXY='http://127.0.0.1:7897'
$env:GH_CONFIG_DIR='D:\toolchain\gh-config'
$env:JAVA_HOME='D:\toolchain\jdk21'
$env:GRADLE_USER_HOME='D:\toolchain\gradle-home'
$env:Path = "D:\toolchain\gh\bin;D:\toolchain\jdk21\bin;D:\toolchain\git\cmd;" + $env:Path

# 3. 重试循环（单次成功概率不高，必须循环）
$git = 'D:\toolchain\git\cmd\git.exe'
$repo = 'D:\MI\ModernIndustry-Storage'
for ($i=1; $i -le 15; $i++) {
  & $git -C $repo push origin main
  if ($LASTEXITCODE -eq 0) { "PUSH OK 第 $i 次"; break }
  Start-Sleep -Seconds 8
}

# 4. 校验
& $git -C $repo rev-parse HEAD origin/main
```

## 本机环境备忘（都是踩过的坑）

| 项 | 值 |
|---|---|
| 工具链根 | `D:\toolchain`（**C 盘的程序目录会在轮次间被清空**） |
| JDK | `D:\toolchain\jdk21`（Microsoft OpenJDK 21.0.13.1） |
| git | `D:\toolchain\git\cmd\git.exe`（PortableGit） |
| gh | `D:\toolchain\gh\bin\gh.exe`，`GH_CONFIG_DIR=D:\toolchain\gh-config` |
| Gradle 缓存 | `GRADLE_USER_HOME=D:\toolchain\gradle-home`（含代理 systemProp） |
| token scope | 必须含 `workflow`（历史里有 `.github/workflows/ci.yml`） |

## 提交时的注意事项

- **`$repo` 必须先定义再用于 `& $git -C $repo ...`**：否则 git 会把 `add` 当目录名，
  提交静默失败，而 `rev-parse HEAD` 返回旧 SHA 看起来正常 —— 这坑踩过一次。
- **`.ps1` 必须 UTF8 带 BOM**：Windows PowerShell 5.1 读无 BOM 的 UTF-8 脚本会把中文
  注释解成乱码并报语法错。`tools/gen-placeholder-assets.ps1` 每次被编辑后都要补 BOM。
- `syncMiJar` 是 Copy 任务**只拷不删**：换 Core jar 版本后必须手动清
  `mi-storage-neoforge/run/mods/modern-industry-neoforge-*.jar`，否则双 jar 导致
  `NoClassDefFoundError`（曾误判成 Core 0.1.0 也有问题）。

## 推送前的最后验证状态

```
:mi-storage:test                      37 条，失败 0
runGameTestServer                     27 条全绿（All 27 required tests passed）
:mi-storage-neoforge:build            BUILD SUCCESSFUL
```
