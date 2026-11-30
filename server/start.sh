#!/usr/bin/env bash
# ISHS RPG 서버 실행 (Linux / macOS).  ./server/start.sh [--dir 경로]
# 메모리는 MEMORY 환경변수로 바꿉니다. 예) MEMORY=6G ./server/start.sh
set -euo pipefail
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
RUN="$HERE/run"
[ "${1:-}" = "--dir" ] && RUN="$2"
MEMORY="${MEMORY:-4G}"
[ -f "$RUN/paper.jar" ] || { echo "[오류] $RUN/paper.jar 가 없습니다. 먼저 ./server/setup.sh 를 실행하세요." >&2; exit 1; }
cd "$RUN"
# Aikar 플래그 (Paper 권장 GC 설정)
exec java -Xms"$MEMORY" -Xmx"$MEMORY" \
  -XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=200 -XX:+UnlockExperimentalVMOptions \
  -XX:+DisableExplicitGC -XX:+AlwaysPreTouch -XX:G1NewSizePercent=30 -XX:G1MaxNewSizePercent=40 \
  -XX:G1HeapRegionSize=8M -XX:G1ReservePercent=20 -XX:G1HeapWastePercent=5 -XX:G1MixedGCCountTarget=4 \
  -XX:InitiatingHeapOccupancyPercent=15 -XX:G1MixedGCLiveThresholdPercent=90 \
  -XX:G1RSetUpdatingPauseIntervalPercent=5 -XX:SurvivorRatio=32 -XX:+PerfDisableSharedMem \
  -XX:MaxTenuringThreshold=1 -Dusing.aikars.flags=https://mcflags.emc.gs -Daikars.new.flags=true \
  -jar paper.jar --nogui
