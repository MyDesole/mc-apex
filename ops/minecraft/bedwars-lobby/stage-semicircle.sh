#!/usr/bin/env bash
set -euo pipefail

release=$(dirname "$(realpath "$0")")
cd /opt/minecraft/server
exec 9>/opt/minecraft/ci/lock
flock -n 9
exec 8>/opt/minecraft/ci/dec-game.lock
flock -n 8

plugin=plugins/BedWarsLobbyMenu.jar
test "$(sha256sum "$plugin" | cut -d' ' -f1)" = a2018bd49db053905a8ddb58cbd206b4b00f9f1effab9247cc84ddd1cca41587
test -s "$release/BedWarsLobbyMenu.jar"
backup=$(mktemp -d /opt/minecraft/backups/bedwars-semicircle-XXXXXXXX)
cp -a --parents "$plugin" plugins/BedWarsLobbyMenu/config.yml bw_lobby/region/r.51.0.mca "$backup/"
python3 - "$backup" <<'PY'
from pathlib import Path
import re
import shutil
import sys

bedwars = Path('plugins/BedWars1058')
holograms = Path('plugins/DecentHolograms/holograms')
backup = Path(sys.argv[1])
changes = {}

config = bedwars / 'config.yml'
original = config.read_text(encoding='utf-8')
section = re.search(r'^lobby-items:\n((?: +[^\n]*\n)+)', original, flags=re.M)
if not section:
    raise SystemExit('BedWars lobby items missing')
lobby = section[1]
for entry, material, data in [('stats', 'BOOK', 0), ('arena-selector', 'NETHER_STAR', 0), ('leave', 'INK_SACK', 1)]:
    pattern = rf'(^  {entry}:\n(?:    [^\n]*\n)*?    material: )\w+\n    data: \d+'
    command_block = re.search(rf'^  {entry}:\n((?:    [^\n]*\n)+)', lobby, flags=re.M)
    if not command_block or (entry == 'arena-selector' and 'command: bwmenu\n' not in command_block[1]):
        raise SystemExit(f'Unexpected current BedWars item for {entry}')
    lobby, count = re.subn(pattern, rf'\g<1>{material}\n    data: {data}', lobby, flags=re.M)
    if count != 1:
        raise SystemExit(f'Could not update {entry}')
changes[config] = original[:section.start(1)] + lobby + original[section.end(1):]

copy = {
    'ru': [
        ('stats', '&dСтатистика', '&7Победы, финальные убийства и кровати'),
        ('arena-selector', '&d&lАрены BedWars', '&7Выбери карту, режим и очередь'),
        ('leave', '&fВернуться в хаб', '&7Выход из лобби BedWars'),
    ],
    'en': [
        ('stats', '&dStats', '&7Wins, final kills and beds broken'),
        ('arena-selector', '&d&lBedWars Arenas', '&7Browse maps, formats and queues'),
        ('leave', '&fReturn to Hub', '&7Leave the BedWars lobby'),
    ],
}
for language, items in copy.items():
    path = bedwars / 'Languages' / f'messages_{language}.yml'
    text = path.read_text(encoding='utf-8')
    for key, name, lore in items:
        prefix = f'lobby-items-{key}'
        pattern = rf'^{prefix}-name:[^\n]*\n{prefix}-lore:\n(?:- [^\n]*\n)+'
        text, count = re.subn(pattern, f"{prefix}-name: '{name}'\n{prefix}-lore:\n- '{lore}'\n", text, flags=re.M)
        if count != 1:
            raise SystemExit(f'Could not update {prefix} in {path}')
    changes[path] = text

for name in ['bw_doubles', 'bw_quadro', 'bw_eightTeams']:
    path = holograms / (name + '.yml')
    text = path.read_text(encoding='utf-8')
    if not text.startswith('location: bw_lobby:'):
        raise SystemExit(f'Unexpected hologram location in {path}')
    text, count = re.subn(r'^enabled: true$', 'enabled: false', text, flags=re.M)
    if count != 1:
        raise SystemExit(f'Could not disable {path}')
    changes[path] = text

for path, text in changes.items():
    target = backup / path
    target.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(path, target)
    pending = path.with_suffix(path.suffix + '.pending')
    pending.write_text(text, encoding='utf-8')
    shutil.copymode(path, pending)

for path in changes:
    path.with_suffix(path.suffix + '.pending').replace(path)
PY
install -m 644 "$release/BedWarsLobbyMenu.jar" "$plugin.pending"
mv "$plugin.pending" "$plugin"
printf 'Backup %s\n' "$backup"
sha256sum "$plugin"
