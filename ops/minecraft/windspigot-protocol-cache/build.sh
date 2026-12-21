#!/usr/bin/env bash
set -euo pipefail
src=$(cd -- "$(dirname -- "$0")" && pwd)
core=$(realpath -- "${1:?Input JAR}")
out=$(realpath -m -- "${2:?Output JAR}")
test "$core" != "$out"
test "$(sha256sum "$core" | cut -d' ' -f1)" = 70788e1065d376b66e9c5980952d8e988eb3de7f153457c86d6ebf00f5f66ffd
jdk=${JAVA_HOME:+$JAVA_HOME/bin/}
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
exports=java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED
mkdir -p "$work/classes" "$work/tools"
"${jdk}javac" --release 11 -cp "$core" -d "$work/classes" "$src/CompatHacks.java"
"${jdk}javac" --add-exports "$exports" -d "$work/tools" "$src/PatchLifecycle.java"
"${jdk}java" --add-exports "$exports" -cp "$work/tools" PatchLifecycle "$core" "$work/classes"
python3 - "$core" "$out" "$work/classes" <<'PY'
from pathlib import Path
from sys import argv
from zipfile import ZipFile
changed={'org/bukkit/plugin/SimplePluginManager.class','net/techcable/tacospigot/CompatHacks.class'}
with ZipFile(argv[1]) as src, ZipFile(argv[2],'w') as dst:
    dst.comment=src.comment
    for entry in src.infolist():
        data=(Path(argv[3])/entry.filename).read_bytes() if entry.filename in changed else src.read(entry)
        dst.writestr(entry,data)
PY
