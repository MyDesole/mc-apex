#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
JAVA_HOME=${JAVA_HOME:-$HOME/.local/temurin-jdk}
ALLEY_JAR=${ALLEY_JAR:-$HOME/work/build-modes/Alley.jar}
SERVER_JAR=${SERVER_JAR:-$HOME/work/alley/Spigot.jar}
TEST_ROOT=${TEST_ROOT:?Set TEST_ROOT to the prepared isolated server directory}
bash build.sh
mkdir -p target/test-classes
"$JAVA_HOME/bin/javac" --release 8 -encoding UTF-8 -proc:none -cp "target/classes:$ALLEY_JAR:$SERVER_JAR" -d target/test-classes src/test/java/ru/mcapex/buildmodes/*.java
export TEST_ROOT
python3 - <<'PY'
import os,pathlib,zipfile,shutil
root=pathlib.Path(os.environ['TEST_ROOT'])
assert 'server-ip=127.0.0.1' in (root/'server.properties').read_text()
assert 'ApexBuildModesValidation_' in (root/'plugins/Alley/database/database.yml').read_text()
with zipfile.ZipFile(root/'plugins/ModesServerTest.jar','w') as z:
 main={'leave':'LeaveServerTest','boxing-soup':'BoxingSoupServerTest'}.get(os.environ.get('TEST_SUITE'),'ModesServerTest')
 z.writestr('plugin.yml','name: ModesServerTest\nversion: test\nmain: ru.mcapex.buildmodes.'+main+'\ndepend: [ApexBuildModes]\n')
 for p in pathlib.Path('target/test-classes').rglob('*.class'):z.write(p,p.relative_to('target/test-classes'))
shutil.copy2('target/ApexBuildModes.jar',root/'plugins/ApexBuildModes.jar')
PY
python3 src/test/run_server_test.py "$TEST_ROOT"
