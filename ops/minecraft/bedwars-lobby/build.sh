#!/usr/bin/env bash
set -euo pipefail
module=$(cd "$(dirname "$0")" && pwd)
spigot=${1:?WindSpigot JAR}
bedwars=${2:?BedWars1058 JAR}
citizens=${3:?Citizens JAR}
holograms=${4:?DecentHolograms JAR}
jdk=${JAVA_HOME:-/home/nikita/dev/tools/jdk/17}
mkdir -p "$module/target"
classes=$(mktemp -d "$module/target/classes.XXXXXX")
trap 'rm -rf -- "$classes"' EXIT
mapfile -t sources < <(find "$module/src/main/java" -name '*.java' -print)
"$jdk/bin/javac" --release 8 -encoding UTF-8 -cp "$spigot:$bedwars:$citizens:$holograms" -d "$classes" "${sources[@]}"
cp "$module/src/main/resources/"*.yml "$classes/"
"$jdk/bin/jar" cf "$module/target/BedWarsLobbyMenu.jar" -C "$classes" .
