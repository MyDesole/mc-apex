#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
jdk=$(printenv JAVA_HOME || true)
[ -n "$jdk" ] || jdk="$HOME/dev/tools/jdk/17"
server=$(realpath "$1")
out=$(realpath -m "$2")
protocol=$(printenv PROTOCOL_JAR || true)
[ -n "$protocol" ] || protocol="../pvp-audit/.deps/ProtocolLib.jar"
asm="$HOME/.m2/repository/org/ow2/asm/asm/9.7/asm-9.7.jar"
mkdir -p target/core target/tools target/classes
"$jdk/bin/javac" --release 8 -proc:none -cp "$server" -d target/core core/apex/diagnostics/CoreProbe.java
"$jdk/bin/javac" -cp "$asm" -d target/tools tools/PatchDiagnostics.java
"$jdk/bin/java" -cp "$asm:target/tools" PatchDiagnostics "$server" "$out" target/core
"$jdk/bin/javac" --release 8 -proc:none -cp "$server:$protocol:target/core" -d target/classes src/main/java/ru/mcapex/diagnostics/*.java
cp src/main/resources/plugin.yml target/classes/plugin.yml
"$jdk/bin/jar" cf target/ApexCombatDiagnostics.jar -C target/classes .
