#!/usr/bin/env bash
set -euo pipefail
ROOT=$(cd "$(dirname "$0")" && pwd)
JAVA_HOME=${JAVA_HOME:-/home/nikita/dev/tools/jdk/17}
DEPS=${DEPS:-$ROOT/../minecraft-tab-plugin/.deps}
mkdir -p "$ROOT/target/classes"
find "$ROOT/target/classes" -type f -name '*.class' -delete
"$JAVA_HOME/bin/javac" --release 8 -encoding UTF-8 -cp "$DEPS/Spigot.jar:$DEPS/LuckPerms.jar" -d "$ROOT/target/classes" "$ROOT/src/main/java/ru/mcapex/reports/ApexReports.java"
cp "$ROOT/src/main/resources/plugin.yml" "$ROOT/target/classes/plugin.yml"
"$JAVA_HOME/bin/jar" cf "$ROOT/target/ApexReports.jar" -C "$ROOT/target/classes" .
echo 'Built ApexReports.jar'
