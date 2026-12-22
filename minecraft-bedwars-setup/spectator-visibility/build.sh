#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")" && pwd)
: "${SPIGOT:?WindSpigot 1.8.8 jar path required}"
: "${BEDWARS:?BedWars1058 jar path required}"
: "${VIAVERSION:?ViaVersion jar path required}"
java_home=${JAVA_HOME:-/home/nikita/dev/tools/jdk/17}
mkdir -p "$root/target/classes"
"$java_home/bin/javac" --release 8 -encoding UTF-8 -cp "$SPIGOT:$BEDWARS:$VIAVERSION" -d "$root/target/classes" "$root"/src/*.java
"$java_home/bin/jar" cf "$root/target/SpectatorVisibilityFix-2.4.1.jar" -C "$root/target/classes" . -C "$root" plugin.yml -C "$root" src
