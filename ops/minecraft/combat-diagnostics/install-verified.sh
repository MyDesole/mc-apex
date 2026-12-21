set -Eeuo pipefail
stage=/opt/minecraft/updates/combat-diagnostics-20261221
server=/opt/minecraft/server
backup=/opt/minecraft/backups/combat-diagnostics-$(date +%Y%m%d-%H%M%S)
installed=0
rollback() {
    code=$?
    trap - ERR
    if [ "$installed" = 1 ]; then
        /opt/minecraft/server/apex-panel.sh stop || true
        install -o apex-minecraft -g apex-minecraft -m 644 "$backup/WindSpigot-2.1.4.jar" "$server/WindSpigot-2.1.4.jar.rollback"
        mv "$server/WindSpigot-2.1.4.jar.rollback" "$server/WindSpigot-2.1.4.jar"
        if [ -f "$server/plugins/ApexCombatDiagnostics.jar" ]; then mv "$server/plugins/ApexCombatDiagnostics.jar" "$stage/ApexCombatDiagnostics.failed.jar"; fi
        /opt/minecraft/server/apex-panel.sh start || true
    fi
    printf '{"ok":false,"backup":"%s"}\n' "$backup" > "$stage/result.json"
    exit "$code"
}
trap rollback ERR
echo '60f05bf99b69eda034bb69c48c40567bbe4b7f5b6b557d3f53a712c40226d766  /opt/minecraft/server/WindSpigot-2.1.4.jar' | sha256sum -c -
test ! -e "$server/plugins/ApexCombatDiagnostics.jar"
mkdir -p "$backup"
cp "$server/WindSpigot-2.1.4.jar" "$backup/"
java -cp "$server/WindSpigot-2.1.4.jar:$stage" ConfigFingerprint "$server/windspigot.yml" "$server/spigot.yml" "$server/bukkit.yml" "$server/server.properties" > "$stage/semantic-before.json"

/opt/minecraft/server/apex-panel.sh cmd "say Короткий перезапуск: диагностика хитов и зависаний."
/opt/minecraft/server/apex-panel.sh stop
python3 - "$server" "$stage" <<'PY'
import os,shutil,sys
from pathlib import Path
root,stage=map(Path,sys.argv[1:])
for src,target in [(stage/'server-diagnostics.jar',root/'WindSpigot-2.1.4.jar'),(stage/'ApexCombatDiagnostics.jar',root/'plugins/ApexCombatDiagnostics.jar')]:
 tmp=target.with_suffix('.diagnostics.tmp')
 shutil.copyfile(src,tmp);os.chmod(tmp,0o644);shutil.chown(tmp,'apex-minecraft','apex-minecraft');os.replace(tmp,target)
PY
installed=1
/opt/minecraft/server/apex-panel.sh start
python3 - "$server" "$stage" "$backup" <<'PY'
import sys,time,json,hashlib
from pathlib import Path
root,stage,backup=map(Path,sys.argv[1:])
for _ in range(90):
 p=root/'logs/latest.log'
 text=p.read_text(errors='replace') if p.exists() else ''
 if 'Done (' in text and 'Always-on combat and slow-tick recorder enabled' in text:break
 time.sleep(2)
else:raise RuntimeError('Diagnostic startup not confirmed')
import subprocess
actual=json.loads(subprocess.check_output(["java","-cp",str(root/"WindSpigot-2.1.4.jar")+":"+str(stage),"ConfigFingerprint",str(root/"windspigot.yml"),str(root/"spigot.yml"),str(root/"bukkit.yml"),str(root/"server.properties")],text=True))
expected=json.loads((stage/"semantic-before.json").read_text())
assert actual==expected,"Gameplay setting values changed"
report={'ok':True,'backup':str(backup),'time':time.strftime('%Y-%m-%dT%H:%M:%S%z'),'configs_unchanged':True}
(stage/'result.json').write_text(json.dumps(report,indent=2)+'\n')
print(json.dumps(report))
PY
/opt/minecraft/server/apex-panel.sh cmd "combatdiag status"
