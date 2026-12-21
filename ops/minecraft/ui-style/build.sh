#!/usr/bin/env bash
set -euo pipefail
ROOT=$(cd "$(dirname "$0")" && pwd)
JAVA_HOME=${JAVA_HOME:-/home/nikita/dev/tools/jdk/17}
SRC="$ROOT/../../../minecraft-tiertest-plugin/src/main/java/ru/mcapex/tiertests"
mkdir -p "$ROOT/target/classes"
"$JAVA_HOME/bin/javac" --release 8 -encoding UTF-8 -sourcepath '' \
 -cp "$ROOT/../../../minecraft-tab-plugin/.deps/Spigot.jar:$ROOT/../pvp-audit/.deps/Alley.jar:$ROOT/.deps/BedWars.jar:$ROOT/.deps/ApexTierTests-before.jar" \
 -d "$ROOT/target/classes" "$SRC/UiStyle.java" "$SRC/Hub.java" "$SRC/FastBridge.java" "$SRC/FbHud.java"
python3 - "$ROOT" <<'PY'
import pathlib,zipfile,sys
r=pathlib.Path(sys.argv[1]);updates={str(p.relative_to(r/'target/classes')):p.read_bytes() for p in (r/'target/classes').rglob('*.class')}
assert all(any(n.startswith('ru/mcapex/tiertests/'+c) for c in ['UiStyle','Hub','FastBridge','FbHud']) for n in updates)
with zipfile.ZipFile(r/'.deps/ApexTierTests-before.jar') as source,zipfile.ZipFile(r/'target/release/ApexTierTests-ui.jar','w',zipfile.ZIP_DEFLATED) as dest:
 for entry in source.infolist():
  if entry.filename not in updates:dest.writestr(entry,source.read(entry.filename))
 for name,data in updates.items():dest.writestr(name,data)
print('Built UI class patch:',len(updates),'classes; all other installed classes preserved')
PY
