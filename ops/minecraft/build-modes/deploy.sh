#!/usr/bin/env bash
# Run on the Minecraft host with the release directory as the sole argument.
set -euo pipefail
release=$(realpath "${1:?release directory required}")
server=/opt/minecraft/server
cd "$server"
exec 9>/opt/minecraft/ci/lock
flock -n 9
exec 8>/opt/minecraft/ci/dec-game.lock
flock -n 8
sha256sum --status -c "$release/baseline-sha256.txt"
python3 -m zipfile -t "$release/ApexBuildModes.jar" >/dev/null
screen -ls | grep -Eq '\.minecraft[[:space:]]'
console() { screen -S minecraft -p 0 -X stuff "$(printf '%s\r' "$1")"; }
console 'say APEX: через 30 секунд короткий перезапуск для обновления Boxing и добавления Soup.'
sleep 30
sha256sum --status -c "$release/baseline-sha256.txt"
old_server=$(pgrep -f '^java .* -jar WindSpigot-2\.1\.4\.jar nogui$')
console stop
for ((i=0;i<60;i++)); do
    if ! kill -0 "$old_server" 2>/dev/null; then break; fi
    sleep 1
done
if kill -0 "$old_server" 2>/dev/null; then echo 'Graceful stop timed out; no replacement performed'; exit 1; fi
backup="/opt/minecraft/backups/build-modes-$(date +%Y%m%d-%H%M%S)"
mkdir -p "$backup"
boot() { screen -dmS minecraft /opt/minecraft/server/start.sh 9>&- 8>&-; }
recover() {
    set +e
    echo "Restoring previous plugin configuration; full backup: $backup"
    if screen -ls | grep -Eq '\.minecraft[[:space:]]'; then
        console stop
        for ((i=0;i<60;i++)); do
            screen -ls | grep -Eq '\.minecraft[[:space:]]' || break
            sleep 1
        done
    fi
    if screen -ls | grep -Eq '\.minecraft[[:space:]]'; then
        echo 'Could not stop updated server; manual recovery required'; return
    fi
    if test -f "$backup/ApexBuildModes.jar"; then cp -a "$backup/ApexBuildModes.jar" plugins/ApexBuildModes.jar;
    else rm -f -- plugins/ApexBuildModes.jar; fi
    if test -f "$backup/kits.yml"; then cp -a "$backup/kits.yml" plugins/Alley/storage/kits.yml; fi
    if test -f "$backup/arenas.yml"; then cp -a "$backup/arenas.yml" plugins/Alley/storage/arenas.yml; fi
    boot
}
trap recover ERR
cp -a plugins/Alley/storage/kits.yml "$backup/kits.yml"
cp -a plugins/Alley/storage/arenas.yml "$backup/arenas.yml"
if test -f plugins/ApexBuildModes.jar; then cp -a plugins/ApexBuildModes.jar "$backup/ApexBuildModes.jar"; fi
tar -czf "$backup/server.tar.gz" -C /opt/minecraft server
cp "$release/ApexBuildModes.jar" plugins/ApexBuildModes.jar.pending
mv plugins/ApexBuildModes.jar.pending plugins/ApexBuildModes.jar
if test -f logs/latest.log; then mv logs/latest.log "$backup/previous-latest.log"; fi
boot
for ((i=0;i<180;i++)); do
    if test -f logs/latest.log && grep -Fq 'Done (' logs/latest.log && grep -Fq '[ApexBuildModes] Готовы StickFight, FireballFight, TheBridge, Soup' logs/latest.log; then
        if grep -E 'Error occurred while enabling (ApexBuildModes|ApexBuildWorlds|Alley)|LinkageError|VerifyError|Режимы не готовы' logs/latest.log; then false; fi
        console buildmodes
        echo "Started; backup: $backup"
        trap - ERR
        exit 0
    fi
    sleep 1
done
false
