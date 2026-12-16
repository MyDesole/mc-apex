#!/usr/bin/env bash
set -euo pipefail

src=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
core=$(realpath -- "${1:?WindSpigot JAR}")
bw=$(realpath -- "${2:?BedWars1058 JAR}")
base=$(realpath -- "${3:?Original ApexTierTests JAR}")
out=$(realpath -m -- "${4:?Output ApexTierTests JAR}")
test "$base" != "$out"
test "$(sha256sum "$base" | cut -d' ' -f1)" = 0f853c24c3618736cbe97155c9ae18cc6b947c7158ff8d595c7467f7929d29ab

jdk=${JAVA_HOME:+$JAVA_HOME/bin/}
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
classes="$work/classes"
tools="$work/tools"
mkdir -p "$classes" "$tools"
"${jdk}javac" --release 8 -encoding UTF-8 -cp "$base:$core:$bw" -d "$classes" \
    "$src/src/main/java/ru/mcapex/tiertests/"{FbHud,Ghost,BwReplayFile,BwReplayView,BwReplays}.java
exports=java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED
"${jdk}javac" --add-exports "$exports" -d "$tools" "$src/tools/PatchBedWarsReplay.java"
"${jdk}java" --add-exports "$exports" -cp "$tools" PatchBedWarsReplay "$base" "$classes"

python3 - "$base" "$out" "$classes" <<'PY'
from pathlib import Path
from sys import argv
from zipfile import ZIP_DEFLATED, ZipFile

base, out, classes = map(Path, argv[1:])
overlay = {p.relative_to(classes).as_posix():p.read_bytes() for p in classes.rglob("*.class")}
with ZipFile(base) as original, ZipFile(out,"w") as candidate:
    contents = original.read("plugin.yml").decode()
    assert contents.count("\ncommands:\n")==1 and "\n  bwreplay:" not in contents
    overlay["plugin.yml"]=contents.replace("\ncommands:\n",
        "\ncommands:\n  bwreplay:\n    description: Watch your BedWars replays\n    usage: /bwreplay\n").encode()
    candidate.comment = original.comment
    for entry in original.infolist():
        data=overlay.pop(entry.filename,None)
        candidate.writestr(entry,original.read(entry) if data is None else data)
    for name,data in overlay.items():
        candidate.writestr(name,data,compress_type=ZIP_DEFLATED)
PY
