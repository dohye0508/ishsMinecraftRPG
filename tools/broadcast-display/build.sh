#!/bin/sh
# Java 25와 로컬 마인크래프트 26.2, Fabric Loader의 라이브러리로 빌드한다.
set -eu
if [ "$#" -ne 2 ]; then
    echo "사용법: $0 <마인크래프트 폴더> <sponge-mixin.jar>" >&2
    exit 1
fi
cp="$1/versions/26.2/26.2.jar:$2"
for lib in "$1"/libraries/org/joml/joml/*/*.jar "$1"/libraries/com/mojang/brigadier/*/*.jar "$1"/libraries/org/jspecify/jspecify/*/*.jar "$1"/libraries/it/unimi/dsi/fastutil/*/*.jar; do
    cp="$cp:$lib"
done
cd "$(dirname "$0")"
mkdir -p build/classes
javac -proc:none --release 25 -encoding UTF-8 -cp "$cp" -d build/classes ./*.java
jar cf build/ishsrpg-display.jar -C build/classes . fabric.mod.json ishsrpg-display.mixins.json
