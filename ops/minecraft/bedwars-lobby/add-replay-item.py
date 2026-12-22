#!/usr/bin/env python3
"""Install the replay shortcut alongside the current BedWars lobby items."""
from pathlib import Path
import sys


def insert(path, anchor, key, content):
    original = path.read_text(encoding='utf-8')
    if key in original:
        return
    if original.count(anchor) != 1:
        raise ValueError(f'Cannot locate insertion point in {path}')
    updated = original.replace(anchor, content + anchor, 1)
    temporary = path.with_suffix('.next')
    temporary.write_text(updated, encoding='utf-8')
    temporary.chmod(path.stat().st_mode & 0o777)
    temporary.replace(path)


root = Path(sys.argv[1])
insert(root / 'config.yml', '\npre-game-items:\n', '\n  replays:\n', '''
  replays:
    command: bwreplay
    material: ENCHANTED_BOOK
    data: 0
    enchanted: false
    slot: 6''')
for locale, title, action in (
    ('ru', 'Реплеи BedWars', 'ПКМ · открыть записи матчей'),
    ('en', 'BedWars Replays', 'Right-click to browse recordings'),
):
    key = 'lobby-items-replays-name:'
    insert(root / 'Languages' / f'messages_{locale}.yml', '\nlobby-items-leave-name:', '\n' + key,
           f"\n{key} '&d{title}'\nlobby-items-replays-lore:\n- '&7{action}'")
