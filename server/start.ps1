# ISHS RPG 서버 실행 (Windows).  pwsh -File server\start.ps1 [-Dir 경로] [-Memory 4G]
param([string]$Dir, [string]$Memory = '4G')
$ErrorActionPreference = 'Stop'
$run = if ($Dir) { $Dir } else { Join-Path $PSScriptRoot 'run' }
if (-not (Test-Path (Join-Path $run 'paper.jar'))) {
    Write-Host "[오류] $run\paper.jar 가 없습니다. 먼저 server\setup.ps1 을 실행하세요." -ForegroundColor Red; exit 1
}
Set-Location $run
& java "-Xms$Memory" "-Xmx$Memory" -XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=200 `
    -XX:+UnlockExperimentalVMOptions -XX:+DisableExplicitGC -XX:+AlwaysPreTouch -XX:G1NewSizePercent=30 `
    -XX:G1MaxNewSizePercent=40 -XX:G1HeapRegionSize=8M -XX:G1ReservePercent=20 -XX:G1HeapWastePercent=5 `
    -XX:G1MixedGCCountTarget=4 -XX:InitiatingHeapOccupancyPercent=15 -XX:G1MixedGCLiveThresholdPercent=90 `
    -XX:G1RSetUpdatingPauseIntervalPercent=5 -XX:SurvivorRatio=32 -XX:+PerfDisableSharedMem -XX:MaxTenuringThreshold=1 `
    -jar paper.jar --nogui
