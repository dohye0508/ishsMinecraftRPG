#!/bin/sh
# Java 25, 마인크래프트 26.2 클라이언트와 Fabric Loader의 Mixin 라이브러리로 빌드한다.
set -eu
cd "$(dirname "$0")"
if [ "$#" -ne 2 ]; then
    echo "사용법: $0 <26.2.jar> <sponge-mixin.jar>" >&2
    exit 1
fi
mkdir -p build/classes
javac -proc:none --release 25 -encoding UTF-8 -cp "$1:$2" -d build/classes BroadcastToastMixin.java
jar cf build/ishsrpg-display.jar -C build/classes . fabric.mod.json ishsrpg-display.mixins.json
