#!/usr/bin/env bash
set -euo pipefail
ROOT=$(cd "$(dirname "$0")" && pwd)
JAVA_HOME=${JAVA_HOME:-/home/nikita/dev/tools/jdk/17}
mkdir -p "$ROOT/target/tabguard-classes"
"$JAVA_HOME/bin/javac" --release 8 -encoding UTF-8 \
 -cp "$ROOT/../../../minecraft-tab-plugin/.deps/Spigot.jar:$ROOT/.deps/Alley.jar:$ROOT/.deps/ApexTierTests-before-tabguard.jar" \
 -d "$ROOT/target/tabguard-classes" "$ROOT/../../../minecraft-tiertest-plugin/src/main/java/ru/mcapex/tiertests/TabGuard.java"
python3 - "$ROOT" <<'PY'
import pathlib,zipfile,sys
r=pathlib.Path(sys.argv[1]);updates={str(p.relative_to(r/'target/tabguard-classes')):p.read_bytes() for p in (r/'target/tabguard-classes').rglob('*.class')}
assert all(name.startswith('ru/mcapex/tiertests/TabGuard') for name in updates)
with zipfile.ZipFile(r/'.deps/ApexTierTests-before-tabguard.jar') as source,zipfile.ZipFile(r/'target/ApexTierTests-tabguard.jar','w',zipfile.ZIP_DEFLATED) as dest:
 for entry in source.infolist():
  if entry.filename not in updates:dest.writestr(entry,source.read(entry.filename))
 for name,data in updates.items():dest.writestr(name,data)
print('Built class-only TabGuard patch over installed ApexTierTests')
PY
