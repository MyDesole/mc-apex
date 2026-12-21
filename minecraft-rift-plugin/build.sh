#!/usr/bin/env bash
set -euo pipefail
ROOT=$(cd "$(dirname "$0")" && pwd)
JDK=/home/nikita/dev/tools/jdk/17
mkdir -p "$ROOT/target/classes"
find "$ROOT/src/main/java" -name '*.java' > "$ROOT/target/sources.txt"
"$JDK/bin/javac" --release 8 -encoding UTF-8 -cp "$ROOT/../minecraft-tab-plugin/.deps/Spigot.jar" -d "$ROOT/target/classes" @"$ROOT/target/sources.txt"
cp "$ROOT/src/main/resources/"{plugin.yml,winter-lobby.blocks.gz} "$ROOT/target/classes/"
"$JDK/bin/jar" cf "$ROOT/target/ApexRift.jar" -C "$ROOT/target/classes" .
