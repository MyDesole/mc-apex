#!/usr/bin/env bash
set -euo pipefail

src=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
core=$(realpath -- "${1:?WindSpigot JAR}")
bw=$(realpath -- "${2:?BedWars1058 JAR}")
base=$(realpath -- "${3:?Original ApexTierTests JAR}")
out=$(realpath -m -- "${4:?Output ApexTierTests JAR}")
test "$base" != "$out"
baseline=$(sha256sum "$base" | cut -d' ' -f1)
case "$baseline" in
    0f853c24c3618736cbe97155c9ae18cc6b947c7158ff8d595c7467f7929d29ab) initial=1 ;;
    29aa9af8cca2d49d7c1ca9ffde3b625ebe2d83ab751b2ff02f48be565c2f34bb) initial=0 ;;
    3060508d0d1f586fe969275bdff246f794d023553f5197da2a70a3d5b69d3a52) initial=0 ;;
    *) echo "Unsupported ApexTierTests baseline: $baseline" >&2; exit 1 ;;
esac

jdk=${JAVA_HOME:+$JAVA_HOME/bin/}
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
classes="$work/classes"
tools="$work/tools"
mkdir -p "$classes" "$tools"
"${jdk}javac" --release 8 -proc:none -encoding UTF-8 -cp "$base:$core:$bw" -d "$classes" \
    "$src/src/main/java/ru/mcapex/tiertests/"{Ghost,BwReplayFile,BwReplayView,BwReplaySkins,BwReplayTimeline,BwReplayEffects,BwReplays}.java
if [[ "$initial" == 1 ]]; then
    "${jdk}javac" --release 8 -proc:none -encoding UTF-8 -cp "$base:$core:$bw" -d "$classes" \
        "$src/src/main/java/ru/mcapex/tiertests/FbHud.java"
    exports=java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED
    "${jdk}javac" --add-exports "$exports" -d "$tools" "$src/tools/PatchBedWarsReplay.java"
    "${jdk}java" --add-exports "$exports" -cp "$tools" PatchBedWarsReplay "$base" "$classes"
fi

python3 - "$base" "$out" "$classes" "$initial" <<'PY'
from pathlib import Path
from sys import argv
from zipfile import ZIP_DEFLATED, ZipFile

base, out, classes = map(Path, argv[1:4])
overlay = {p.relative_to(classes).as_posix():p.read_bytes() for p in classes.rglob("*.class")}
with ZipFile(base) as original, ZipFile(out,"w") as candidate:
    contents = original.read("plugin.yml").decode()
    if argv[4] == '1':
        assert contents.count("\ncommands:\n")==1 and "\n  bwreplay:" not in contents
        contents=contents.replace("\ncommands:\n",
            "\ncommands:\n  bwreplay:\n    description: Watch BedWars replays\n    usage: /bwreplay [all|cw]\n")
    if "\napex.bwreplay.admin:" not in contents and "\n  apex.bwreplay.admin:" not in contents:
        if "\npermissions:\n" not in contents:
            contents=contents.rstrip()+"\npermissions:\n"
        contents=contents.replace("\npermissions:\n", "\npermissions:\n  apex.bwreplay.admin:\n    default: op\n",1)
    overlay["plugin.yml"]=contents.encode()
    candidate.comment = original.comment
    for entry in original.infolist():
        data=overlay.pop(entry.filename,None)
        candidate.writestr(entry,original.read(entry) if data is None else data)
    for name,data in overlay.items():
        candidate.writestr(name,data,compress_type=ZIP_DEFLATED)
PY
