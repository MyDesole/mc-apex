#!/usr/bin/env bash
set -euo pipefail
ROOT=$(cd "$(dirname "$0")" && pwd)
JAVA_HOME=${JAVA_HOME:-/home/nikita/dev/tools/jdk/17}
bash "$ROOT/build.sh"
mkdir -p "$ROOT/target/test-classes"
"$JAVA_HOME/bin/javac" --release 8 -encoding UTF-8 -cp "$ROOT/target/classes" -d "$ROOT/target/test-classes" "$ROOT/src/test/java/ru/mcapex/tab/TabFormatTest.java"
"$JAVA_HOME/bin/java" -cp "$ROOT/target/classes:$ROOT/target/test-classes" ru.mcapex.tab.TabFormatTest
