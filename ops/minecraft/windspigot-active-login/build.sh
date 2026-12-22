#!/usr/bin/env bash
set -euo pipefail

src=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
core=$(realpath -- "${1:?Original WindSpigot JAR}")
out=$(realpath -m -- "${2:?Output WindSpigot JAR}")
test "$core" != "$out"
test "$(sha256sum "$core" | cut -d' ' -f1)" = e1a1a022cb42129b3921ea52c738be490909b2ad37cc820bd924e7de60aa3aa1 || {
    echo 'Unexpected WindSpigot baseline. Review PlayerList.attemptLogin before rebuilding.' >&2
    exit 1
}

jdk=${JAVA_HOME:+$JAVA_HOME/bin/}
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
exports=java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED
"${jdk}javac" --add-exports "$exports" -d "$work" "$src/PatchActiveLogin.java"
"${jdk}java" --add-exports "$exports" -cp "$work" PatchActiveLogin "$core" "$work/PlayerList.class"

python3 - "$core" "$out" "$work/PlayerList.class" <<'PY'
from pathlib import Path
from sys import argv
from zipfile import ZipFile

base, out, patched = map(Path, argv[1:])
changed = "net/minecraft/server/v1_8_R3/PlayerList.class"
with ZipFile(base) as original, ZipFile(out, "w") as candidate:
    candidate.comment = original.comment
    for entry in original.infolist():
        data = patched.read_bytes() if entry.filename == changed else original.read(entry)
        candidate.writestr(entry, data)
PY
