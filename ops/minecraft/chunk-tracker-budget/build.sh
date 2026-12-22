#!/usr/bin/env bash
set -euo pipefail
src=$(cd -- "$(dirname -- "$0")" && pwd)
core=$(realpath -- "${1:?Core JAR}")
bw=$(realpath -- "${2:?BedWars JAR}")
out=$(realpath -m -- "${3:?Output directory}")
test "$(sha256sum "$core" | cut -d' ' -f1)" = 4bcbc6a74069188cc5f056c62fd50e847ba3aa954a7189e4c4dce9f34e186a41
test "$(sha256sum "$bw" | cut -d' ' -f1)" = 86ed652d203e2cb0593dc3ef445bc7bce5df475a6597c33dd26abdbe8c083f9b
mkdir -p "$out/classes" "$out/original"
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
jdk=${JAVA_HOME:+$JAVA_HOME/bin/}
exports=java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED
"${jdk}javac" --add-exports "$exports" -d "$work" "$src/PatchBudget.java"
"${jdk}java" --add-exports "$exports" -cp "$work" PatchBudget "$core" "$bw" "$out/classes"
python3 - "$core" "$bw" "$out" <<'PY'
from pathlib import Path
from sys import argv
from zipfile import ZipFile
out=Path(argv[3])
targets=['com/windpvp/windspigot/async/entitytracker/MultithreadedEntityTracker.class','com/andrei1058/bedwars/maprestore/internal/InternalAdapter.class']
for source,name,changed in zip(argv[1:3],['core.jar','bedwars.jar'],targets):
    with ZipFile(source) as src, ZipFile(out/name,'w') as dst:
        dst.comment=src.comment
        p=out/'original'/changed;p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(src.read(changed))
        for entry in src.infolist():
            dst.writestr(entry,(out/'classes'/changed).read_bytes() if entry.filename==changed else src.read(entry))
PY
mkdir -p "$out/helper"
"${jdk}javac" --release 17 -cp "$out/core.jar:$out/bedwars.jar" -d "$out/helper" "$src/ChunkBudget.java" "$src/BudgetEngine.java"
"${jdk}jar" cf "$out/ApexBwChunkBudget.jar" -C "$out/helper" . -C "$src" plugin.yml
"${jdk}javac" --release 17 -cp "$core" -d "$out" "$src/ActivateBudget.java"
printf 'Manifest-Version: 1.0\nAgent-Class: ActivateBudget\nCan-Redefine-Classes: true\n\n' > "$out/agent.mf"
"${jdk}jar" cfm "$out/activate.jar" "$out/agent.mf" -C "$out" ActivateBudget.class
"${jdk}javac" --release 17 -d "$out" "$src/AttachBudget.java"
