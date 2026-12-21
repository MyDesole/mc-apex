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
helper_only=false
case "$(sha256sum "$input" | cut -d' ' -f1)" in
    55382046829fd2f0db7280f3e8fab56e68cf67225b9659913cc7295e60ec7ae4) reach_already_patched=false ;;
    f4da324a7bcf0a762e7c970a657ca6e0149ac1a8619c53cf1a98d9153ce246b8) reach_already_patched=true ;;
    0a8ccb46acdbb7f8a081fefb21b98ee0a5ac0d1fdd7daa727369e6dbc83a2c94) reach_already_patched=true; helper_only=true ;;
    *) echo 'Unexpected WindSpigot 2.1.4 baseline. Review the bytecode before updating this patch.' >&2; exit 1 ;;
esac

jdk=${JAVA_HOME:+$JAVA_HOME/bin/}
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
classes="$work/classes"
tools="$work/tools"
mkdir -p "$classes" "$tools"
"${jdk}javac" --release 11 -cp "$input" -d "$classes" "$directory/ApexAttackReach.java"
exports=java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED
"${jdk}javac" --add-exports "$exports" -d "$tools" "$directory/PatchAttackReach.java"
if [[ "$helper_only" == false ]]; then
    "${jdk}java" --add-exports "$exports" -cp "$tools" PatchAttackReach "$input" "$classes" "$reach_already_patched"
fi
python3 - "$input" "$output" "$classes" "$helper_only" <<'PYZIP'
from pathlib import Path
from sys import argv
from zipfile import ZIP_DEFLATED, ZipFile

baseline, candidate, classes = map(Path, argv[1:4])
helper_only = argv[4] == "true"
package = "net/minecraft/server/v1_8_R3/"
changed = package + "PlayerConnection.class"
added = package + "ApexAttackReach.class"
with ZipFile(baseline) as original, ZipFile(candidate, "w") as output:
    output.comment = original.comment
    for entry in original.infolist():
        filename = entry.filename
        data = (classes / filename).read_bytes() if filename == added or (filename == changed and not helper_only) else original.read(entry)
        output.writestr(entry, data)
    if added not in original.namelist():
        output.write(classes / added, added, compress_type=ZIP_DEFLATED)
PYZIP
