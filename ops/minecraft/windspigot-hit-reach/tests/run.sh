#!/usr/bin/env bash
set -euo pipefail

src=$(cd -- "$(dirname -- "$0")" && pwd)
core=$(realpath -- "$1")
reach=$(realpath -- "$2")
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
cd "$work"
jdk=$JAVA_HOME/bin
mkdir -p plugins classes
"$jdk/javac" --release 11 -cp "$core" -d classes "$reach"
python3 - "$core" <<'PY'
from pathlib import Path
from sys import argv
from zipfile import ZipFile, ZIP_DEFLATED
target='net/minecraft/server/v1_8_R3/ApexAttackReach.class'
with ZipFile(argv[1]) as src, ZipFile('server.jar','w') as dst:
    dst.comment=src.comment
    for entry in src.infolist():
        if entry.filename!=target: dst.writestr(entry,src.read(entry))
    dst.write(Path('classes')/target,target,compress_type=ZIP_DEFLATED)
PY
"$jdk/javac" -cp server.jar -d classes "$src/ReachProbe.java"
printf 'name: ReachProbe\nversion: test\nmain: ReachProbe\n' > plugin.yml
"$jdk/jar" cf plugins/ReachProbe.jar plugin.yml -C classes ReachProbe.class
printf 'eula=true\n' > eula.txt
printf 'server-ip=127.0.0.1\nserver-port=25587\nonline-mode=false\nlevel-type=FLAT\ngenerate-structures=false\nspawn-monsters=false\nspawn-animals=false\nview-distance=2\n' > server.properties
mkfifo console
exec 3<> console
"$jdk/java" -Xms128m -Xmx512m -jar server.jar nogui < console > test.log 2>&1 &
server=$!
for ((attempt=0;attempt<40;attempt++)); do
    if grep -Eq 'REACH_PROBE_(PASS|FAIL)' test.log || ! kill -0 "$server" 2>/dev/null; then break; fi
    sleep 1
done
if kill -0 "$server" 2>/dev/null; then printf 'stop\n' >&3; fi
wait "$server" || true
if ! grep 'REACH_PROBE_PASS' test.log; then tail -85 test.log >&2; exit 1; fi
