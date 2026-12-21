#!/usr/bin/env bash
set -euo pipefail
src=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
base=$(realpath -- "${1:?Original Alley JAR}")
out=$(realpath -m -- "${2:?Output Alley JAR}")
server=$(realpath -- "${3:?WindSpigot JAR}")
fawe=$(realpath -- "${4:?FAWE JAR}")
worldedit=$(realpath -- "${5:?WorldEdit JAR}")
test "$base" != "$out"
test "$(sha256sum "$base" | cut -d' ' -f1)" = 703bc076a774ab0288be79b44bc7ccdb11d9aa86469350ab93b96e8f37bf31f4
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
jdk=${JAVA_HOME:+$JAVA_HOME/bin/}
asm=java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED
"${jdk}javac" --add-exports "$asm" -d "$work" "$src/PatchArenaWorld.java"
"${jdk}java" --add-exports "$asm" -cp "$work" PatchArenaWorld "$base" "$work"
"${jdk}javac" -proc:none --release 8 -cp "$base:$server:$fawe:$worldedit" -d "$work" "$src/TemporaryArenaCleanup.java"
python3 - "$base" "$out" "$work" <<'ZIP'
from pathlib import Path
from sys import argv
from zipfile import ZipFile

base, output, classes = map(Path, argv[1:])
arena_package = Path('dev/revere/alley/feature/arena')
replacements = {
    str(arena_package / 'internal/ArenaServiceImpl.class'),
    str(arena_package / 'schematic/internal/ArenaSchematicServiceImpl.class'),
}
helper = arena_package / 'schematic/internal/TemporaryArenaCleanup.class'
with ZipFile(base) as original, ZipFile(output, 'w') as patched:
    patched.comment = original.comment
    for entry in original.infolist():
        data = (classes / entry.filename).read_bytes() if entry.filename in replacements else original.read(entry)
        patched.writestr(entry, data)
    patched.write(classes / helper, str(helper))
ZIP
