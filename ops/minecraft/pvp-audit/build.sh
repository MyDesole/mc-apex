#!/usr/bin/env bash
set -euo pipefail
ROOT=$(cd "$(dirname "$0")" && pwd)
JAVA_HOME=${JAVA_HOME:-/home/nikita/dev/tools/jdk/17}
mkdir -p "$ROOT/target/classes"
"$JAVA_HOME/bin/javac" --release 17 -encoding UTF-8 -cp "$ROOT/../../../minecraft-tab-plugin/.deps/Spigot.jar:$ROOT/.deps/ProtocolLib.jar:$ROOT/.deps/GrimAC.jar" -d "$ROOT/target/classes" "$ROOT/src/main/java/ru/mcapex/pvpaudit/"*.java
cp "$ROOT/src/main/resources/plugin.yml" "$ROOT/target/classes/plugin.yml"
"$JAVA_HOME/bin/jar" cf "$ROOT/target/ApexPvpAudit.jar" -C "$ROOT/target/classes" .
