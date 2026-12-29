#!/usr/bin/env bash
# ============================================================
#  ISHS RPG 테스트/축제 서버 준비 (Linux / macOS)
#    ./server/setup.sh [--accept-eula] [--dir 경로]
#
#  하는 일
#   1. Java 25 확인
#   2. server/plugins.txt 의 Paper 와 플러그인을 내려받고 SHA-256 확인 (이미 있으면 건너뜀)
#   3. 이 저장소의 플러그인을 빌드해서 넣기
#   4. server/manual-plugins/ 의 jar(Citizens 등)를 넣기
#   5. configs/ 의 기획 설정을 plugins/ 로 복사 (저장소가 기준 원본), server/defaults/ 의 서버 설정 넣기
#   6. server.properties 기본값 (베드락 채팅에 필요한 enforce-secure-profile=false 포함)
#
#  서버 폴더 기본값: server/run (Git 에 올라가지 않음)
# ============================================================
set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO="$(dirname "$HERE")"
RUN="$HERE/run"
ACCEPT_EULA=0

while [ $# -gt 0 ]; do
  case "$1" in
    --accept-eula) ACCEPT_EULA=1 ;;
    --dir) shift; RUN="$1" ;;
    -h|--help) sed -n '2,16p' "$0"; exit 0 ;;
    *) echo "알 수 없는 옵션: $1" >&2; exit 1 ;;
  esac
  shift
done

say()  { printf '\033[1;36m[setup]\033[0m %s\n' "$*"; }
warn() { printf '\033[1;33m[주의]\033[0m %s\n' "$*"; }
die()  { printf '\033[1;31m[오류]\033[0m %s\n' "$*" >&2; exit 1; }

# ---------- 1. Java ----------
command -v java >/dev/null || die "java 가 없습니다. Java 25 (예: Temurin 25)를 설치하세요."
JV=$(java -version 2>&1 | head -1 | sed -E 's/.*version "([0-9]+).*/\1/')
[ "${JV:-0}" -ge 25 ] 2>/dev/null || die "Java $JV 입니다. EduGeyser 는 Java 25 이상이 필요합니다."
say "Java $JV 확인"

sha256() {
  if command -v sha256sum >/dev/null; then sha256sum "$1" | cut -d' ' -f1
  else shasum -a 256 "$1" | cut -d' ' -f1; fi
}

mkdir -p "$RUN/plugins" "$HERE/manual-plugins"

# ---------- 2. 내려받기 ----------
while IFS='|' read -r file url hash; do
  case "$file" in ''|\#*) continue ;; esac
  if [ -f "$HERE/manual-plugins/$file" ]; then say "$file 은(는) manual-plugins 의 것을 씁니다"; continue; fi
  if [ "$file" = "paper.jar" ]; then dest="$RUN/paper.jar"; else dest="$RUN/plugins/$file"; fi
  if [ -f "$dest" ] && [ "$(sha256 "$dest")" = "$hash" ]; then
    say "$file 이미 있음"
    continue
  fi
  say "$file 내려받는 중..."
  tmp="$dest.part"
  curl -fsSL --retry 3 -A "ishsrpg-server-setup" -o "$tmp" "$url" || die "$file 을(를) 받지 못했습니다: $url"
  got=$(sha256 "$tmp")
  [ "$got" = "$hash" ] || { rm -f "$tmp"; die "$file SHA-256 불일치 (받은 값 $got). plugins.txt 를 확인하세요."; }
  mv "$tmp" "$dest"
done < "$HERE/plugins.txt"
rm -f "$RUN"/plugins/BetonQuest-*.jar   # 예전 자동 업데이트가 남긴 jar (BetonQuest.jar 와 겹침)

# ---------- 3. 이 플러그인 빌드 ----------
say "ishsMinecraftRpg 빌드 중..."
(cd "$REPO" && ./gradlew build -q)
JAR=$(ls -t "$REPO"/build/libs/ishsMinecraftRpg-*.jar | grep -v -- '-plain' | head -1)
[ -n "$JAR" ] || die "빌드 결과 jar 가 없습니다."
rm -f "$RUN"/plugins/ishsMinecraftRpg-*.jar
cp "$JAR" "$RUN/plugins/"
say "$(basename "$JAR") 설치"

# ---------- 4. 직접 넣는 플러그인 ----------
shopt -s nullglob
manual=("$HERE"/manual-plugins/*.jar)
if [ ${#manual[@]} -eq 0 ]; then
  warn "server/manual-plugins/ 가 비어 있습니다. Citizens 를 받아 넣고 다시 실행하세요. (server/README.md 참고)"
else
  for f in "${manual[@]}"; do cp "$f" "$RUN/plugins/"; say "$(basename "$f") 설치 (manual-plugins)"; done
fi
ls "$RUN"/plugins/Citizens*.jar >/dev/null 2>&1 || warn "Citizens 가 없습니다. NPC 와 학교 의뢰가 동작하지 않습니다."

# ---------- 5. 기획 설정 복사 (configs -> plugins) ----------
copy_tree() { # $1 저장소 폴더, $2 서버 폴더, $3 find 조건...
  local src="$REPO/configs/$1" dst="$RUN/plugins/$2"; shift 2
  [ -d "$src" ] || return 0
  (cd "$src" && find . -type f "$@" -print0) | while IFS= read -r -d '' f; do
    mkdir -p "$dst/$(dirname "$f")"; cp "$src/$f" "$dst/$f"
  done
}
copy_tree ishsMinecraftRpg ishsMinecraftRpg -maxdepth 1 -name '*.yml' ! -name 'club-scores.yml'
copy_tree BetonQuest BetonQuest -maxdepth 1 -name 'config.yml'
copy_tree BetonQuest/lang BetonQuest/lang -maxdepth 1 -name 'ko-KR.yml'
copy_tree BetonQuest/QuestPackages/default BetonQuest/QuestPackages/default -name '*.yml' ! -name 'npcs_generated.yml'
copy_tree MythicMobs/Mobs MythicMobs/Mobs -maxdepth 1 -name '*.yml'
say "configs/ 설정을 plugins/ 로 복사"

# 서버 설정 기본값: 이미 있으면 건드리지 않는다. 빠진 항목은 서버가 켜질 때 채운다
copy_default() { # $1 server/defaults 의 파일, $2 서버 폴더 안의 위치
  [ -f "$RUN/$2" ] && return 0
  mkdir -p "$(dirname "$RUN/$2")"; cp "$HERE/defaults/$1" "$RUN/$2"; say "$2 기본값 넣음"
}
copy_default paper-global.yml config/paper-global.yml
copy_default viaversion.yml plugins/ViaVersion/config.yml

# ---------- 6. server.properties / eula ----------
PROPS="$RUN/server.properties"
setprop() { # 없을 때만 넣고, 이미 있으면 값을 바꾼다
  if [ -f "$PROPS" ] && grep -q "^$1=" "$PROPS"; then
    sed -i.bak "s|^$1=.*|$1=$2|" "$PROPS" && rm -f "$PROPS.bak"
  else
    echo "$1=$2" >> "$PROPS"
  fi
}
setdefault() { # 없을 때만 기본값을 넣고, 운영자가 바꾼 값은 건드리지 않는다
  if ! [ -f "$PROPS" ] || ! grep -q "^$1=" "$PROPS"; then
    echo "$1=$2" >> "$PROPS"
  fi
}
[ -f "$PROPS" ] || { echo "motd=ISHS RPG" > "$PROPS"; setprop server-port 25565; }
setprop online-mode true                 # 자바는 정품 계정, 베드락/교육용은 Floodgate 가 처리
setprop enforce-secure-profile false     # 베드락/교육용 플레이어 채팅(리로스쿨 채팅 입력 포함)에 필요
setdefault max-players 200
setdefault view-distance 7
setdefault simulation-distance 5
setdefault network-compression-threshold 512
say "server.properties 확인 (online-mode=true, enforce-secure-profile=false, 대규모 동시접속 기본값)"

if [ "$ACCEPT_EULA" -eq 1 ]; then
  echo "eula=true" > "$RUN/eula.txt"
  say "Minecraft EULA 동의 기록 (https://aka.ms/MinecraftEULA)"
elif ! grep -q "eula=true" "$RUN/eula.txt" 2>/dev/null; then
  warn "Minecraft EULA(https://aka.ms/MinecraftEULA)에 동의해야 서버가 켜집니다: ./server/setup.sh --accept-eula"
fi

say "준비 끝. 서버 폴더: $RUN"
say "실행: ./server/start.sh   (포트: 자바 25565/TCP, 베드락·교육용 19132/TCP+UDP)"
