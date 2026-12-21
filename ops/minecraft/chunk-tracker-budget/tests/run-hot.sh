#!/usr/bin/env bash
set -euo pipefail
src=$(cd -- "$(dirname -- "$0")" && pwd)
repo=$(cd -- "$src/../../../.." && pwd)
core=$(realpath -- "${1:?Original core JAR}")
bw=$(realpath -- "${2:?Original BW JAR}")
template=$(realpath -- "${3:?Isolated Picnic template world}")
config=$(realpath -- "${4:?Picnic arena YAML}")
cache=$(realpath -- "${5:?Picnic cache ZIP}")
work=$(mktemp -d)
server=
cleanup() {
 if [[ -n "$server" ]] && kill -0 "$server" 2>/dev/null; then kill "$server"; wait "$server" || true; fi
 rm -rf -- "$work"
}
trap cleanup EXIT
jdk=${JAVA_HOME:+$JAVA_HOME/bin/}
bash "$src/../build.sh" "$core" "$bw" "$work/build"
stand="$work/server"
mkdir -p "$stand/plugins/BedWars1058/Arenas" "$stand/plugins/BedWars1058/Cache" "$stand/classes"
cp "$core" "$stand/server.jar"
cp "$bw" "$stand/plugins/BedWars.jar"
cp -a "$template" "$stand/bw_picnic"
cp "$config" "$stand/plugins/BedWars1058/Arenas/bw_picnic.yml"
cp "$cache" "$stand/plugins/BedWars1058/Cache/bw_picnic.zip"
python3 - "$repo" "$work" <<'PY'
from pathlib import Path
from sys import argv
s=(Path(argv[1])/'minecraft-tiertest-plugin/src/main/java/ru/mcapex/tiertests/WorldTickFix.java').read_text()
s=s.replace('package ru.mcapex.tiertests;','package ru.mcapex.chunkbudget;').replace('WorldTickFix','TestWorldTickFix')
(Path(argv[2])/'TestWorldTickFix.java').write_text(s)
PY
"${jdk}javac" --release 17 -cp "$core:$bw:$work/build/helper" -d "$stand/classes" "$src/BudgetProbe.java" "$work/TestWorldTickFix.java"
printf 'name: BudgetProbe\nversion: test\nmain: ru.mcapex.chunkbudget.BudgetProbe\ndepend: [BedWars1058]\n' > "$stand/plugin.yml"
(cd "$stand"; "${jdk}jar" cf plugins/Probe.jar plugin.yml -C classes .)
printf 'eula=true\n' > "$stand/eula.txt"
printf 'server-ip=127.0.0.1\nserver-port=25594\nonline-mode=false\nlevel-type=FLAT\nview-distance=2\n' > "$stand/server.properties"
printf 'world-settings:\n  default:\n    keep-spawn-loaded: false\n' > "$stand/paper.yml"
echo apply > "$work/build/mode"
cd "$stand"
mkfifo console
exec 3<> console
"${jdk}java" -Xms256m -Xmx1G -Dapex.budget.stage="$work/build" -Dapex.budget.lifecycle=true -jar server.jar nogui < console > test.log 2>&1 &
server=$!
for n in $(seq 1 50); do
 if grep -q 'Done (' test.log; then break; fi
 if ! kill -0 "$server" 2>/dev/null; then tail -50 test.log; exit 1; fi
 sleep 1
done
"${jdk}java" --add-modules jdk.attach -cp "$work/build" AttachBudget "$server" "$work/build"
for n in $(seq 1 75); do if ! kill -0 "$server" 2>/dev/null; then break; fi; sleep 1; done
if kill -0 "$server" 2>/dev/null; then printf 'stop\n' >&3; fi
wait "$server" || true
server=
cat "$work/build/result.txt"
grep -E 'PROBE_' test.log
if grep -q 'PROBE_FAIL' test.log; then tail -65 test.log; exit 1; fi
grep -q BW_RESTORE_PROBE_PASS test.log
