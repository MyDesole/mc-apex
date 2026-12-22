#!/usr/bin/env bash
set -euo pipefail

release=$(dirname "$(realpath "$0")")
cd /opt/minecraft/server
exec 9>/opt/minecraft/ci/lock
flock -n 9
exec 8>/opt/minecraft/ci/dec-game.lock
flock -n 8

plugin=plugins/BedWarsLobbyMenu.jar
bedwars=plugins/BedWars1058
config=$bedwars/config.yml
map=bw_archway_4x8
test "$(sha256sum "$plugin" | cut -d' ' -f1)" = 1d0d2a18b9764f006d47985e62e5acbf90723e92c34009332b00841fbb2f63ae
test ! -e "$map"
test ! -e "$bedwars/Arenas/$map.yml"
test ! -e "$bedwars/Cache/$map.zip"
test -s "$release/BedWarsLobbyMenu.jar"
backup=$(mktemp -d /opt/minecraft/backups/bedwars-lobby-XXXXXXXX)
cp -a "$plugin" "$config" "$backup/"
python3 - "$bedwars" "$map" <<'PY'
from pathlib import Path
import re
import sys
from shutil import copyfileobj
import zipfile

directory, name = Path(sys.argv[1]), sys.argv[2]
source = directory / 'Arenas/bw_archway.yml'
template = directory / 'Cache/bw_archway.zip'
with zipfile.ZipFile(template) as world:
    names = [entry for entry in world.namelist()
             if entry == 'level.dat' or re.fullmatch(r'region/r\.-?\d+\.-?\d+\.mca', entry)]
    if 'level.dat' not in names or not any(p.endswith('.mca') for p in names):
        raise SystemExit('Archway template is incomplete')
arena = source.read_text()
teams = re.search(r'^Team:\n((?: +[^\n]*\n)+)', arena, flags=re.M)
if not teams or len(re.findall(r'^  \S[^\n]*:\s*$', teams[1], re.M)) != 4:
    raise SystemExit('Expected four teams in the Archway template')
for key, value in {'display-name': 'Archway 4×8', 'minPlayers': '8', 'maxInTeam': '8'}.items():
    arena, replaced = re.subn(rf'^{key}:.*$', f'{key}: {value}', arena, flags=re.M)
    if replaced != 1:
        raise SystemExit(f'Expected exactly one {key} in {source}')

config_file = directory / 'config.yml'
config = config_file.read_text()
lobby = re.search(r'^lobby-items:\n((?: +[^\n]*\n)+)', config, flags=re.M)
if not lobby:
    raise SystemExit('BedWars lobby items missing')
items = lobby[1]
items, replaced = re.subn(r'^(    command: )bw gui$', r'\1bwmenu', items, flags=re.M)
if replaced != 1:
    raise SystemExit('Expected original arena selector command')
items = re.sub(r'^  teams[248]:\n(?:    [^\n]*\n)+', '', items, flags=re.M)
config = config[:lobby.start(1)] + items + config[lobby.end(1):]

(directory / f'Arenas/{name}.yml.pending').write_text(arena)
config_file.with_suffix('.yml.pending').write_text(config)

world_path = Path(name + '.pending')
world_path.mkdir()
with zipfile.ZipFile(template) as original, zipfile.ZipFile(
        directory / f'Cache/{name}.zip.pending', 'w', compression=zipfile.ZIP_DEFLATED) as cache:
    for entry in names:
        local = world_path / entry
        local.parent.mkdir(exist_ok=True)
        with original.open(entry) as src, local.open('xb') as dst:
            copyfileobj(src, dst)
        cache.write(local, entry)
PY

install -m 644 "$release/BedWarsLobbyMenu.jar" "$plugin.pending"
mv "$map.pending" "$map"
mv "$bedwars/Cache/$map.zip.pending" "$bedwars/Cache/$map.zip"
mv "$bedwars/Arenas/$map.yml.pending" "$bedwars/Arenas/$map.yml"
mv "$config.pending" "$config"
mv "$plugin.pending" "$plugin"
printf 'Backup %s\n' "$backup"
sha256sum "$plugin" "$bedwars/Arenas/$map.yml" "$bedwars/Cache/$map.zip"
