#!/usr/bin/env bash
set -euo pipefail
ROOT=$(cd "$(dirname "$0")" && pwd)
BASE="$ROOT/../../.."
JDK=/home/nikita/dev/tools/jdk/17
SRC="$BASE/minecraft-tiertest-plugin/src/main/java/ru/mcapex/tiertests"
mkdir -p "$ROOT/target/classes"
"$JDK/bin/javac" --release 8 -encoding UTF-8 -sourcepath '' -cp "$BASE/minecraft-tab-plugin/.deps/Spigot.jar:$ROOT/../pvp-audit/.deps/Alley.jar:$ROOT/../ui-style/.deps/BedWars.jar:$ROOT/.deps/ApexTierTests-before.jar" -d "$ROOT/target/classes" "$SRC/BotSocial.java" "$SRC/BotDuel.java" "$SRC/BotReplay.java"
python3 - "$ROOT" <<'PY'
import pathlib,zipfile,sys
r=pathlib.Path(sys.argv[1]);updates={str(p.relative_to(r/'target/classes')):p.read_bytes() for p in (r/'target/classes').rglob('*.class')}
with zipfile.ZipFile(r/'.deps/ApexTierTests-before.jar') as source,zipfile.ZipFile(r/'target/ApexTierTests.jar','w',zipfile.ZIP_DEFLATED) as dest:
 for entry in source.infolist():
  if entry.filename not in updates:dest.writestr(entry,source.read(entry.filename))
 for name,data in updates.items():dest.writestr(name,data)
print('Built bot social patch:',len(updates),'classes; other installed classes preserved')
PY
