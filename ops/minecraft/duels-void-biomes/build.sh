#!/usr/bin/env bash
set -euo pipefail
src=$(cd -- "$(dirname -- "$0")" && pwd)
core=$(realpath -- "${1:?Input ApexDuels JAR}")
out=$(realpath -m -- "${2:?Output JAR}")
test "$core" != "$out"
test "$(sha256sum "$core" | cut -d' ' -f1)" = 402fe5f8637f977915556d8a569acd0b6513469bb59d5a5a612f7c4a59a61dc6
jdk=${JAVA_HOME:+$JAVA_HOME/bin/}
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
exports=java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED
"${jdk}javac" --add-exports "$exports" -d "$work" "$src/PatchVoidBiomes.java"
"${jdk}java" --add-exports "$exports" -cp "$work" PatchVoidBiomes "$core" "$work"
python3 - "$core" "$out" "$work" <<'PY'
from pathlib import Path
from sys import argv
from zipfile import ZipFile
target='dev/revere/alley/feature/arena/internal/ArenaServiceImpl.class'
with ZipFile(argv[1]) as src, ZipFile(argv[2],'w') as dst:
    dst.comment=src.comment
    for entry in src.infolist():
        data=(Path(argv[3])/entry.filename).read_bytes() if entry.filename==target else src.read(entry)
        dst.writestr(entry,data)
PY
