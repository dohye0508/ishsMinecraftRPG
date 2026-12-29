#!/bin/sh
# Java 25로 빌드한다. 마인크래프트 26.2, Fabric Loader, Fabric API, 소듐, 아이리스가 있는 폴더를 모두 넘긴다.
set -eu
if [ "$#" -eq 0 ]; then
    echo "사용법: $0 <마인크래프트 폴더> <mods 폴더>" >&2
    exit 1
fi
out="$(cd "$(dirname "$0")" && pwd)/build"
rm -rf "$out"
mkdir -p "$out/classes" "$out/libs"
find "$@" -name '*.jar' ! -path '*/versions/*' ! -name 'ishsrpg-display.jar' >"$out/jars"
find "$@" -path '*/versions/26.2/26.2.jar' >>"$out/jars"
# Fabric API와 Fabric Loader는 필요한 모듈을 JAR 안에 넣어 둔다.
grep -E '/fabric-(api|loader)-[^/]*\.jar$' "$out/jars" | while read -r jar; do
    unzip -qjo "$jar" 'META-INF/jars/*.jar' -d "$out/libs"
done
cp="$(tr '\n' ':' <"$out/jars")$(find "$out/libs" -name '*.jar' | tr '\n' ':')"
cd "$out/.."
javac -proc:none --release 25 -encoding UTF-8 -cp "$cp" -d build/classes ./*.java
jar cf build/ishsrpg-display.jar -C build/classes . fabric.mod.json ishsrpg-display.mixins.json ishsrpg-display.iris.mixins.json
rm -r "$out/libs" "$out/jars"
