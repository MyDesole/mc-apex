#!/usr/bin/env bash
# Preserve every non-FastBridge class/resource from the exact installed baseline.
set -euo pipefail
export PATH="$HOME/.local/temurin-jdk/bin:$PATH"
cd "$(dirname "$0")"
LIBS=${LIBS:-$HOME/work/alley}
BASE_JAR=${BASE_JAR:-$LIBS/ApexTierTests-base.jar}
test -f "$BASE_JAR" || { echo 'Set BASE_JAR to the installed ApexTierTests JAR' >&2; exit 1; }
mkdir -p target/fastbridge-classes
find target/fastbridge-classes -type f -name "*.class" -delete
javac --release 8 -proc:none -nowarn -encoding UTF-8 -sourcepath /nonexistent \
  -cp "$BASE_JAR:$LIBS/Spigot.jar:$LIBS/Alley.jar:${CITIZENS_JAR:?Set CITIZENS_JAR to the Citizens 1.8 server plugin}:${BW:-$HOME/work/bw1058/bw.jar}:${LUCKPERMS_JAR:-$LIBS/LuckPerms.jar}" -d target/fastbridge-classes \
  src/main/java/ru/mcapex/tiertests/{Hub,LobbyMenu,FastBridge,Replay,FbIslands,FbCamera,FbMap,FbSelectorNpcs,FbLeaderboards,FbStats,FbPerks,FbShop,FbYamlSave,FbGrimWorld}.java
export BASE_JAR
python3 - <<'PY'
from pathlib import Path
import hashlib,json,os,zipfile,re
baseline=Path(os.environ['BASE_JAR'])
classes=Path('target/fastbridge-classes')
overlay={str(p.relative_to(classes)):p.read_bytes() for p in classes.rglob('*.class')}
for resource in Path('src/main/resources/fastbridge').glob('lanix-*.blocks'):
 overlay['fastbridge/'+resource.name]=resource.read_bytes()
manifest={'baseline_sha256':hashlib.sha256(baseline.read_bytes()).hexdigest(),'scope':'Hub, LobbyMenu, FastBridge, Replay, FbIslands, FbCamera, FbMap, Akina resource'}
overlay['META-INF/apex-fastbridge-release.json']=json.dumps(manifest).encode()
with zipfile.ZipFile(baseline) as source, zipfile.ZipFile('target/ApexTierTests.jar','w',zipfile.ZIP_DEFLATED) as output:
 plugin_yaml = source.read('plugin.yml').decode()
 lines = plugin_yaml.splitlines()
 for i, line in enumerate(lines):
  if line.startswith('softdepend:'):
   missing = [plugin for plugin in ('Citizens', 'LuckPerms') if plugin not in line]
   if missing: lines[i] = line.replace(']', ', ' + ', '.join(missing) + ']')
 overlay['plugin.yml'] = ('\n'.join(lines)+'\n').encode()
 for entry in source.infolist():
  if entry.filename not in overlay:output.writestr(entry,source.read(entry.filename))
 for name,data in overlay.items():output.writestr(name,data)
print('OK target/ApexTierTests.jar; baseline SHA256='+manifest['baseline_sha256'])
PY
