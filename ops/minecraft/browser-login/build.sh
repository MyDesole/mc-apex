#!/usr/bin/env bash
set -euo pipefail
ROOT=$(cd "$(dirname "$0")" && pwd)
BASE="$ROOT/../../.."
JDK=/home/nikita/dev/tools/jdk/17
mkdir -p "$ROOT/target/source" "$ROOT/target/classes"
python3 - "$ROOT" "$BASE" <<'PY'
import pathlib,sys
r,b=map(pathlib.Path,sys.argv[1:]);s=(b/'minecraft-plugin/src/main/java/ru/mcapex/auth/ApiClient.java').read_text().replace('import com.google.gson.','import ru.mcapex.auth.libs.gson.')
(r/'target/source/ApiClient.java').write_text(s)
PY
"$JDK/bin/javac" --release 17 -encoding UTF-8 -sourcepath '' -cp "$BASE/minecraft-tab-plugin/.deps/Spigot.jar:$ROOT/.deps/ApexAuth-before.jar" -d "$ROOT/target/classes" "$ROOT/target/source/ApiClient.java" "$BASE/minecraft-plugin/src/main/java/ru/mcapex/auth/AuthManager.java" "$BASE/minecraft-plugin/src/main/java/ru/mcapex/auth/AuthSession.java" "$BASE/minecraft-plugin/src/main/java/ru/mcapex/auth/SessionStore.java" "$BASE/minecraft-plugin/src/main/java/ru/mcapex/auth/PluginConfig.java"
python3 - "$ROOT" <<'PY'
import pathlib,zipfile,sys
r=pathlib.Path(sys.argv[1]);updates={str(p.relative_to(r/'target/classes')):p.read_bytes() for p in (r/'target/classes').rglob('*.class')}
with zipfile.ZipFile(r/'.deps/ApexAuth-before.jar') as old,zipfile.ZipFile(r/'target/ApexAuth.jar','w',zipfile.ZIP_DEFLATED) as out:
 for entry in old.infolist():
  if entry.filename not in updates:out.writestr(entry,old.read(entry.filename))
 for name,data in updates.items():out.writestr(name,data)
print('AUTH_BROWSER_BUILD',len(updates),'classes; all unrelated installed classes preserved')
PY
