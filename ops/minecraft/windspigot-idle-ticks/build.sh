#!/usr/bin/env bash
set -euo pipefail

src=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
core=$(realpath -- "${1:?Original WindSpigot JAR}")
out=$(realpath -m -- "${2:?Output WindSpigot JAR}")
test "$core" != "$out"
test "$(sha256sum "$core" | cut -d' ' -f1)" = 465353f7dcf778f7c4cc4e83cb4bd1448e186e35649c94c802737e872f5e35f4

jdk=${JAVA_HOME:+$JAVA_HOME/bin/}
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
exports=java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED
"${jdk}javac" --add-exports "$exports" -d "$work" "$src/PatchIdleTicks.java"
"${jdk}java" --add-exports "$exports" -cp "$work" PatchIdleTicks "$core" "$work"

python3 - "$core" "$out" "$work" <<'PY'
from pathlib import Path
from sys import argv
from zipfile import ZipFile

base, out, work = map(Path, argv[1:])
changed = {
    f"net/minecraft/server/v1_8_R3/{name}.class"
    for name in ("EntityArmorStand", "WorldServer")
}
with ZipFile(base) as original, ZipFile(out,"w") as candidate:
    candidate.comment = original.comment
    for entry in original.infolist():
        data = (work / entry.filename).read_bytes() if entry.filename in changed else original.read(entry)
        candidate.writestr(entry, data)
PY
