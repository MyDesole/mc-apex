#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
JAVA_HOME=${JAVA_HOME:-$HOME/.local/temurin-jdk}
ALLEY_JAR=${ALLEY_JAR:-$HOME/work/build-modes/Alley.jar}
SERVER_JAR=${SERVER_JAR:-$HOME/work/alley/Spigot.jar}
BEDWARS_JAR=${BEDWARS_JAR:-../bedwars-rejoin/.deps/BedWars1058.jar}
mkdir -p target/classes
find target/classes -type f -delete
"$JAVA_HOME/bin/javac" --release 8 -encoding UTF-8 -proc:none -cp "$ALLEY_JAR:$SERVER_JAR:$BEDWARS_JAR" -d target/classes $(find src/main/java -name '*.java')
cp src/main/resources/* target/classes/
"$JAVA_HOME/bin/jar" cf target/ApexBuildModes.jar -C target/classes .
echo 'Built target/ApexBuildModes.jar'
