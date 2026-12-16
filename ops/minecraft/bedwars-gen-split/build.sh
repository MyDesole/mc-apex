#!/usr/bin/env bash
set -euo pipefail

src=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
core=$(realpath -- "${1:?WindSpigot JAR}")
input=$(realpath -- "${2:?Original BedWars1058 JAR}")
output=$(realpath -m -- "${3:?Output BedWars1058 JAR}")
test "$input" != "$output"
if [[ $(sha256sum "$input" | cut -d' ' -f1) != d712ab5e40c3ff3c788d0b801123dc6fd2c38d3ceb424f006f4ad6a18b4c00a4 ]]; then
    echo "Unexpected BedWars baseline" >&2
    exit 1
fi

jdk=${JAVA_HOME:+$JAVA_HOME/bin/}
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
classes="$work/classes"
tools="$work/tools"
mkdir -p "$classes" "$tools"
"${jdk}javac" --release 8 -cp "$input:$core" -d "$classes" "$src/GeneratorSplit.java"
exports=java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED
"${jdk}javac" --add-exports "$exports" -d "$tools" "$src/PatchGenerator.java"
"${jdk}java" --add-exports "$exports" -cp "$tools" PatchGenerator "$input" "$classes"

python3 - "$input" "$output" "$classes" <<'PY'
from pathlib import Path
from sys import argv
from zipfile import ZIP_DEFLATED, ZipFile

input_jar, output_jar, classes = map(Path, argv[1:])
changed = "com/andrei1058/bedwars/arena/OreGenerator.class"
added = "com/andrei1058/bedwars/arena/GeneratorSplit.class"
with ZipFile(input_jar) as original, ZipFile(output_jar, "w") as candidate:
    if added in original.namelist():
        raise ValueError("GeneratorSplit already exists")
    candidate.comment = original.comment
    for entry in original.infolist():
        data = (classes / changed).read_bytes() if entry.filename == changed else original.read(entry)
        candidate.writestr(entry, data)
    candidate.write(classes / added, added, compress_type=ZIP_DEFLATED)
PY
