#!/usr/bin/env bash
set -euo pipefail
ROOT=$(cd "$(dirname "$0")" && pwd)
JAVA_HOME=${JAVA_HOME:-/home/nikita/dev/tools/jdk/17}
: "${BEDWARS:=$ROOT/.deps/BedWars1058.jar}"
test -f "$BEDWARS"
mkdir -p "$ROOT/target/classes"
find "$ROOT/target/classes" -type f -name '*.class' -delete
find "$ROOT/src/main/java" -name '*.java' -print > "$ROOT/target/sources.txt"
"$JAVA_HOME/bin/javac" --release 8 -encoding UTF-8 -cp "$ROOT/.deps/Spigot.jar:$ROOT/.deps/TAB.jar:$ROOT/.deps/LuckPerms.jar:$BEDWARS" -d "$ROOT/target/classes" @"$ROOT/target/sources.txt"
cp "$ROOT/src/main/resources/plugin.yml" "$ROOT/target/classes/plugin.yml"
"$JAVA_HOME/bin/jar" cf "$ROOT/target/ApexTab.jar" -C "$ROOT/target/classes" .
echo 'Built ApexTab.jar'
