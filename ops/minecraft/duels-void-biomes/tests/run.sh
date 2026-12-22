#!/usr/bin/env bash
set -euo pipefail
src=$(cd -- "$(dirname -- "$0")" && pwd)
core=$(realpath -- "${1:?WindSpigot JAR}")
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
cd "$work"
jdk=${JAVA_HOME:+$JAVA_HOME/bin/}
mkdir -p plugins classes
cp "$core" server.jar
"${jdk}javac" -cp server.jar -d classes "$src/VoidProbe.java"
printf 'name: VoidProbe\nmain: VoidProbe\nversion: test\n' > plugin.yml
"${jdk}jar" cf plugins/Probe.jar plugin.yml -C classes .
printf 'eula=true\n' > eula.txt
printf 'server-ip=127.0.0.1\nserver-port=25592\nonline-mode=false\nlevel-type=FLAT\nview-distance=2\n' > server.properties
printf 'world-settings:\n  default:\n    keep-spawn-loaded: false\n' > paper.yml
timeout 90 "${jdk}java" -Xms256m -Xmx1G -jar server.jar nogui > test.log 2>&1 || { tail -60 test.log; exit 1; }
grep 'VOID_' test.log
grep -q VOID_PASS test.log
if grep -q VOID_FAIL test.log; then exit 1; fi
