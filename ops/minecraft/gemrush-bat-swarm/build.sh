#!/usr/bin/env bash
set -euo pipefail
ROOT=$(cd "$(dirname "$0")" && pwd)
BASE="$ROOT/../../.."
bash "$BASE/minecraft-rift-plugin/build.sh"
python3 - "$ROOT" "$BASE" <<'PYBUILD'
import pathlib,zipfile,sys
root=pathlib.Path(sys.argv[1]);base=pathlib.Path(sys.argv[2])
with zipfile.ZipFile(root/'.deps/ApexRift-before.jar') as old,zipfile.ZipFile(base/'minecraft-rift-plugin/target/ApexRift.jar') as built,zipfile.ZipFile(root/'target/ApexRift.jar','w',zipfile.ZIP_DEFLATED) as out:
 changes={n:built.read(n) for n in built.namelist() if not n.endswith('/') and (n not in old.namelist() or old.read(n)!=built.read(n))}
 assert all(n=='ru/mcapex/rift/ApexRift.class' or n=='ru/mcapex/rift/Hero.class' or n.startswith(('ru/mcapex/rift/RiftBat','ru/mcapex/rift/RiftTactics')) for n in changes),list(changes)
 assert not any('Harness' in n or 'Test.class' in n for n in built.namelist())
 for entry in old.infolist():
  if entry.filename not in changes:out.writestr(entry,old.read(entry.filename))
 for name,data in changes.items():out.writestr(name,data)
 print('GEMRUSH_BAT_SWARM_BUILD',len(changes),'changed classes; all other installed entries preserved')
PYBUILD
