#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
: "${SERVER_JAR:?}" "${ALLEY_JAR:?}" "${BEDWARS_JAR:?}" "${GRIM_JAR:?}"
JDK="${JAVA_HOME:-$HOME/dev/tools/jdk/17}/bin"
mkdir -p target/plugin target/agent
"$JDK/javac" --release 17 -cp "$SERVER_JAR:$ALLEY_JAR:$BEDWARS_JAR:$GRIM_JAR" -d target/plugin CombatWindow.java
cp plugin.yml target/plugin/
"$JDK/jar" cf target/ApexCombatTrace.jar -C target/plugin .
"$JDK/javac" --release 17 -cp "$SERVER_JAR" -d target/agent LoadCombatWindow.java
printf 'Manifest-Version: 1.0\nAgent-Class: LoadCombatWindow\n' > target/agent.mf
"$JDK/jar" cfm target/load.jar target/agent.mf -C target/agent .
