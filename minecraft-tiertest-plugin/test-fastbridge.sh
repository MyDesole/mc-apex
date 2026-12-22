#!/usr/bin/env bash
set -euo pipefail
export PATH="$HOME/.local/temurin-jdk/bin:$PATH"
cd "$(dirname "$0")"
bash build-fastbridge-patch.sh
LIBS=${LIBS:-$HOME/work/alley}
BASE_JAR=${BASE_JAR:-$LIBS/ApexTierTests-base.jar}
BW=${BW:-$HOME/work/bw1058/bw.jar}
LUCKPERMS_JAR=${LUCKPERMS_JAR:-$LIBS/LuckPerms.jar}
CP="target/fastbridge-classes:$BASE_JAR:$LIBS/Spigot.jar:$LIBS/Alley.jar:$BW:$CITIZENS_JAR:$LUCKPERMS_JAR"
export LIBS BW CITIZENS_JAR LUCKPERMS_JAR
export BASE_JAR
mkdir -p target/tests
javac --release 8 -proc:none -nowarn -encoding UTF-8 -cp "$CP" -d target/tests src/test/java/ru/mcapex/tiertests/*.java
java -ea -cp "target/tests:$CP" ru.mcapex.tiertests.FbPerksTest
if [[ "${SERVER_TEST:-0}" != 1 ]]; then
  echo 'Storage tests passed. For real server/client integration: SERVER_TEST=1 SERVER_JAR=/path/WindSpigot.jar bash test-fastbridge.sh'
  exit 0
fi
TEST_ROOT=$(mktemp -d "$PWD/target/server-test-XXXXXX")
export TEST_ROOT
cp "${SERVER_JAR:?Set SERVER_JAR to the exact server core}" "$TEST_ROOT/server.jar"
python3 - <<'PY'
from pathlib import Path
import os,zipfile
root=Path(os.environ['TEST_ROOT'])
(root/'plugins').mkdir()
import shutil
shutil.copy2(os.environ['CITIZENS_JAR'], root/'plugins/Citizens.jar')
shutil.copy2(os.environ['LUCKPERMS_JAR'], root/'plugins/LuckPerms.jar')
(root/'eula.txt').write_text('eula=true\n')
(root/'server.properties').write_text('server-ip=127.0.0.1\nserver-port=25595\nonline-mode=false\nlevel-name=test-world\nlevel-type=FLAT\ngenerator-settings=2;0;1;\nspawn-protection=0\nview-distance=2\nnetwork-compression-threshold=-1\nmax-players=4\nallow-nether=false\n')
with zipfile.ZipFile(root/'plugins/FbServerTest.jar','w') as z:
 z.writestr('plugin.yml','name: ApexTierTests\nversion: test\nmain: ru.mcapex.tiertests.FbServerTest\nsoftdepend: [Citizens, LuckPerms]\ncommands:\n  fastbridge:\n    aliases: [fb]\n  style:\n    usage: /style\n')
 for p in Path('target/fastbridge-classes').rglob('*.class'):
  if any(p.name.startswith(n) for n in ('FastBridge','FbPerks','FbShop','FbYamlSave','FbStats','FbHud','FbMap','Replay','Ghost','BattleStyle','FbIslands','FbCamera','FbSelectorNpcs','FbLeaderboards','FbGrimWorld')):z.write(p,p.relative_to('target/fastbridge-classes'))
 with zipfile.ZipFile('target/ApexTierTests.jar') as patched:
  for entry in patched.infolist():
   if entry.filename.startswith('fastbridge/') and entry.filename.endswith('.blocks'):
    z.writestr(entry,patched.read(entry.filename))
   elif entry.filename.endswith('.class') and entry.filename.split('/')[-1].startswith(('FbPerks','FbShop','FbYamlSave','FbStats','FbHud','Ghost','BattleStyle','UiStyle','PracticeMenu')) and entry.filename not in z.namelist():
    z.writestr(entry,patched.read(entry.filename))
 for pattern in ('FbServerTest*.class','BattleStyleServerChecks*.class','FbMapCameraServerChecks*.class','LanixServerChecks*.class'):
  for p in Path('target/tests').rglob(pattern):z.write(p,p.relative_to('target/tests'))
 for archive in (Path(os.environ['LIBS'])/'Alley.jar',Path(os.environ['BW'])):
  with zipfile.ZipFile(archive) as api:
   for entry in api.infolist():
    if entry.filename.endswith('.class') and entry.filename not in z.namelist():z.writestr(entry,api.read(entry.filename))
PY
python3 src/test/run_server_test.py "$TEST_ROOT"
