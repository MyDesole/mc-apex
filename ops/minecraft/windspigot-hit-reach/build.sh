#!/usr/bin/env bash
set -euo pipefail

directory=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
if [[ $# != 2 ]]; then
    echo "Usage: $0 original-windspigot.jar output-windspigot.jar" >&2
    exit 2
fi
input=$(realpath -- "$1")
output=$(realpath -m -- "$2")
test "$input" != "$output"
expected=55382046829fd2f0db7280f3e8fab56e68cf67225b9659913cc7295e60ec7ae4
actual=$(sha256sum "$input" | cut -d' ' -f1)
if [[ "$actual" != "$expected" ]]; then
    echo 'Unexpected WindSpigot 2.1.4 baseline. Review the bytecode before updating this patch.' >&2
    exit 1
fi

jdk=${JAVA_HOME:+$JAVA_HOME/bin/}
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
classes="$work/classes"
tools="$work/tools"
mkdir -p "$classes" "$tools"
"${jdk}javac" --release 11 -cp "$input" -d "$classes" "$directory/ApexAttackReach.java"
exports=java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED
"${jdk}javac" --add-exports "$exports" -d "$tools" "$directory/PatchAttackReach.java"
"${jdk}java" --add-exports "$exports" -cp "$tools" PatchAttackReach "$input" "$classes"
python3 - "$input" "$output" "$classes" <<'PYZIP'
from pathlib import Path
from sys import argv
from zipfile import ZIP_DEFLATED, ZipFile

baseline, candidate, classes = map(Path, argv[1:])
package = "net/minecraft/server/v1_8_R3/"
changed = package + "PlayerConnection.class"
added = package + "ApexAttackReach.class"
with ZipFile(baseline) as original, ZipFile(candidate, "w") as output:
    output.comment = original.comment
    for entry in original.infolist():
        data = (classes / changed).read_bytes() if entry.filename == changed else original.read(entry)
        output.writestr(entry, data)
    output.write(classes / added, added, compress_type=ZIP_DEFLATED)
PYZIP
