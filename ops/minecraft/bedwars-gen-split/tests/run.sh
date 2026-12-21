#!/usr/bin/env bash
set -euo pipefail

src=$(cd -- "$(dirname -- "$0")" && pwd)
core=$(realpath -- "$1")
bedwars=$(realpath -- "$2")
jdk=$JAVA_HOME/bin
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
cd "$work"
mkdir -p plugins classes
cp -- "$bedwars" plugins/BedWars1058.jar
"$jdk/javac" --release 8 -cp "$core:$bedwars" -d classes "$src/SplitProbe.java"
printf 'name: SplitProbe\nversion: test\nmain: ru.mcapex.splitprobe.SplitProbe\ndepend: [BedWars1058]\n' > plugin.yml
"$jdk/jar" cf plugins/SplitProbe.jar plugin.yml -C classes .
printf 'eula=true\n' > eula.txt
printf 'server-ip=127.0.0.1\nserver-port=25589\nonline-mode=false\nlevel-type=FLAT\ngenerate-structures=false\nspawn-monsters=false\nspawn-animals=false\nview-distance=2\n' > server.properties
mkfifo console
exec 3<> console
"$jdk/java" -Xms128m -Xmx512m -jar "$core" nogui < console > test.log 2>&1 &
server=$!
for ((attempt=0;attempt<70;attempt++)); do
    if grep -Eq 'SPLIT_PROBE_(PASS|FAIL)' test.log || ! kill -0 "$server" 2>/dev/null; then
        break
    fi
    sleep 1
done
if kill -0 "$server" 2>/dev/null; then
    printf 'stop\n' >&3
fi
wait "$server" || true
if grep 'SPLIT_PROBE_PASS' test.log; then
    exit 0
fi
tail -n 100 test.log >&2
exit 1
