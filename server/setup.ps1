# ============================================================
#  ISHS RPG 테스트/축제 서버 준비 (Windows, PowerShell 7 권장)
#    pwsh -File server\setup.ps1 [-AcceptEula] [-Dir 경로]
#
#  하는 일은 setup.sh 와 같습니다.
#   1. Java 25 확인
#   2. server\plugins.txt 의 Paper 와 플러그인 내려받기 + SHA-256 확인
#   3. 이 저장소의 플러그인 빌드 후 넣기
#   4. server\manual-plugins\ 의 jar(Citizens 등) 넣기
#   5. configs\ 의 기획 설정을 plugins\ 로 복사
#   6. server.properties 기본값 (enforce-secure-profile=false 포함)
#  서버 폴더 기본값: server\run (Git 에 올라가지 않음)
# ============================================================
param(
    [switch]$AcceptEula,
    [string]$Dir
)
$ErrorActionPreference = 'Stop'
$here = $PSScriptRoot
$repo = Split-Path $here -Parent
$run = if ($Dir) { $Dir } else { Join-Path $here 'run' }

function Say($m)  { Write-Host "[setup] $m" -ForegroundColor Cyan }
function Warn($m) { Write-Host "[주의] $m" -ForegroundColor Yellow }
function Die($m)  { Write-Host "[오류] $m" -ForegroundColor Red; exit 1 }

# ---------- 1. Java ----------
$java = Get-Command java -ErrorAction SilentlyContinue
if (-not $java) { Die 'java 가 없습니다. Java 25 (예: Temurin 25)를 설치하세요.' }
$verLine = (& java -version 2>&1 | Select-Object -First 1).ToString()
if ($verLine -notmatch 'version "(\d+)') { Die "Java 버전을 알 수 없습니다: $verLine" }
$jv = [int]$Matches[1]
if ($jv -lt 25) { Die "Java $jv 입니다. EduGeyser 는 Java 25 이상이 필요합니다." }
Say "Java $jv 확인"

New-Item -ItemType Directory -Force (Join-Path $run 'plugins'), (Join-Path $here 'manual-plugins') | Out-Null

# ---------- 2. 내려받기 ----------
foreach ($line in Get-Content (Join-Path $here 'plugins.txt') -Encoding UTF8) {
    if (-not $line.Trim() -or $line.TrimStart().StartsWith('#')) { continue }
    $file, $url, $hash = $line.Split('|')
    if (Test-Path (Join-Path $here "manual-plugins\$file")) { Say "$file 은(는) manual-plugins 의 것을 씁니다"; continue }
    $dest = if ($file -eq 'paper.jar') { Join-Path $run 'paper.jar' } else { Join-Path $run "plugins\$file" }
    if ((Test-Path $dest) -and ((Get-FileHash $dest -Algorithm SHA256).Hash.ToLower() -eq $hash)) {
        Say "$file 이미 있음"; continue
    }
    Say "$file 내려받는 중..."
    $tmp = "$dest.part"
    Invoke-WebRequest -Uri $url -OutFile $tmp -UserAgent 'ishsrpg-server-setup' -MaximumRetryCount 3
    $got = (Get-FileHash $tmp -Algorithm SHA256).Hash.ToLower()
    if ($got -ne $hash) { Remove-Item $tmp; Die "$file SHA-256 불일치 (받은 값 $got). plugins.txt 를 확인하세요." }
    Move-Item -Force $tmp $dest
}

# 예전 자동 업데이트가 남긴 jar (BetonQuest.jar 와 겹침)
Get-ChildItem (Join-Path $run 'plugins') -Filter 'BetonQuest-*.jar' | Remove-Item

# ---------- 3. 이 플러그인 빌드 ----------
Say 'ishsMinecraftRpg 빌드 중...'
Push-Location $repo
try { & .\gradlew.bat build -q; if ($LASTEXITCODE -ne 0) { Die '빌드 실패' } } finally { Pop-Location }
$jar = Get-ChildItem (Join-Path $repo 'build\libs') -Filter 'ishsMinecraftRpg-*.jar' |
    Where-Object { $_.Name -notlike '*-plain*' } | Sort-Object LastWriteTime -Descending | Select-Object -First 1
if (-not $jar) { Die '빌드 결과 jar 가 없습니다.' }
Get-ChildItem (Join-Path $run 'plugins') -Filter 'ishsMinecraftRpg-*.jar' | Remove-Item
Copy-Item $jar.FullName (Join-Path $run 'plugins')
Say "$($jar.Name) 설치"

# ---------- 4. 직접 넣는 플러그인 ----------
$manual = Get-ChildItem (Join-Path $here 'manual-plugins') -Filter '*.jar' -ErrorAction SilentlyContinue
if (-not $manual) { Warn 'server\manual-plugins\ 가 비어 있습니다. Citizens 를 받아 넣고 다시 실행하세요. (server\README.md 참고)' }
foreach ($f in $manual) { Copy-Item $f.FullName (Join-Path $run 'plugins'); Say "$($f.Name) 설치 (manual-plugins)" }
if (-not (Get-ChildItem (Join-Path $run 'plugins') -Filter 'Citizens*.jar')) { Warn 'Citizens 가 없습니다. NPC 와 학교 의뢰가 동작하지 않습니다.' }

# ---------- 5. 기획 설정 복사 ----------
function Copy-Tree($repoDir, $serverDir, $filter, [switch]$Recurse, $exclude = @()) {
    $src = Join-Path $repo "configs\$repoDir"
    if (-not (Test-Path $src)) { return }
    $dst = Join-Path $run "plugins\$serverDir"
    Get-ChildItem $src -Filter $filter -File -Recurse:$Recurse | Where-Object { $exclude -notcontains $_.Name } | ForEach-Object {
        $rel = $_.FullName.Substring($src.Length).TrimStart('\')
        $target = Join-Path $dst $rel
        New-Item -ItemType Directory -Force (Split-Path $target -Parent) | Out-Null
        Copy-Item $_.FullName $target -Force
    }
}
Copy-Tree 'ishsMinecraftRpg' 'ishsMinecraftRpg' '*.yml' -exclude @('club-scores.yml')
Copy-Tree 'BetonQuest' 'BetonQuest' 'config.yml'
Copy-Tree 'BetonQuest\lang' 'BetonQuest\lang' 'ko-KR.yml'
Copy-Tree 'BetonQuest\QuestPackages\default' 'BetonQuest\QuestPackages\default' '*.yml' -Recurse -exclude @('npcs_generated.yml')
Copy-Tree 'MythicMobs\Mobs' 'MythicMobs\Mobs' '*.yml'
Say 'configs\ 설정을 plugins\ 로 복사'

# 서버 설정 기본값: 이미 있으면 건드리지 않는다. 빠진 항목은 서버가 켜질 때 채운다
function Copy-Default($name, $relative) {
    $target = Join-Path $run $relative
    if (Test-Path $target) { return }
    New-Item -ItemType Directory -Force (Split-Path $target -Parent) | Out-Null
    Copy-Item (Join-Path $here "defaults\$name") $target
    Say "$relative 기본값 넣음"
}
Copy-Default 'paper-global.yml' 'config\paper-global.yml'
Copy-Default 'viaversion.yml' 'plugins\ViaVersion\config.yml'

# ---------- 6. server.properties / eula ----------
$props = Join-Path $run 'server.properties'
[System.Collections.Generic.List[string]]$lines = @(if (Test-Path $props) { Get-Content $props -Encoding UTF8 } else { 'motd=ISHS RPG', 'server-port=25565' })
function Set-Prop($key, $value) {
    $i = $lines.FindIndex({ param($l) $l.StartsWith("$key=") })
    if ($i -ge 0) { $lines[$i] = "$key=$value" } else { $lines.Add("$key=$value") }
}
function Set-DefaultProp($key, $value) {
    if ($lines.FindIndex({ param($l) $l.StartsWith("$key=") }) -lt 0) { $lines.Add("$key=$value") }
}
Set-Prop 'online-mode' 'true'
Set-Prop 'enforce-secure-profile' 'false'
Set-DefaultProp 'max-players' '200'
Set-DefaultProp 'view-distance' '7'
Set-DefaultProp 'simulation-distance' '5'
Set-DefaultProp 'network-compression-threshold' '512'
[System.IO.File]::WriteAllLines($props, $lines, (New-Object System.Text.UTF8Encoding($false)))
Say 'server.properties 확인 (online-mode=true, enforce-secure-profile=false, 대규모 동시접속 기본값)'

$eula = Join-Path $run 'eula.txt'
if ($AcceptEula) {
    Set-Content $eula 'eula=true' -Encoding ascii
    Say 'Minecraft EULA 동의 기록 (https://aka.ms/MinecraftEULA)'
} elseif (-not ((Test-Path $eula) -and (Select-String -Path $eula -Pattern 'eula=true' -Quiet))) {
    Warn 'Minecraft EULA(https://aka.ms/MinecraftEULA)에 동의해야 서버가 켜집니다: pwsh -File server\setup.ps1 -AcceptEula'
}

Say "준비 끝. 서버 폴더: $run"
Say '실행: pwsh -File server\start.ps1   (포트: 자바 25565/TCP, 베드락·교육용 19132/TCP+UDP)'
