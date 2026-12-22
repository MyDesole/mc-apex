#!/usr/bin/env bash
set -euo pipefail

directory=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
if [[ $# != 2 ]]; then
    echo "Usage: $0 installed-bedwars.jar patched-bedwars.jar" >&2
    exit 2
fi
input=$(realpath -- "$1")
output=$(realpath -m -- "$2")
test "$input" != "$output"
expected=49cbfdf7837b724e9835b59987035b1bb215f928d08372463d4a0b68bf09236d
test "$(sha256sum "$input" | cut -d' ' -f1)" = "$expected" || {
    echo 'Unexpected BedWars baseline. Review the TAB formatters before rebuilding.' >&2
    exit 1
}
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
jdk=${JAVA_HOME:+$JAVA_HOME/bin/}
exports=java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED
"${jdk}javac" --add-exports "$exports" -d "$work" "$directory/PatchRejoinTab.java"
"${jdk}java" --add-exports "$exports" -cp "$work" PatchRejoinTab "$input" "$work/BwTabList.class"
python3 - "$input" "$output" "$work/BwTabList.class" <<'PY'
from pathlib import Path
from sys import argv
from zipfile import ZipFile

baseline, candidate, patched = map(Path, argv[1:])
changed = 'com/andrei1058/bedwars/sidebar/BwTabList.class'
with ZipFile(baseline) as original, ZipFile(candidate, 'w') as output:
    output.comment = original.comment
    for entry in original.infolist():
        output.writestr(entry, patched.read_bytes() if entry.filename == changed else original.read(entry))
PY
