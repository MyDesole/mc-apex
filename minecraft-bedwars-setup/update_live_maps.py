"""Apply the December BedWars generator and display-name settings to a config copy."""

import argparse
import re
from pathlib import Path


MAP_NAMES = {
    "airwarface": "Air Warface",
    "archway_4x8": "Archway 4×8",
    "cudeworld": "Cude World",
    "cw": "Клановая война",
    "gardenc": "Garden C",
    "lightstone": "Lightstone",
    "lionstemple": "Lion’s Temple",
    "snowkeep": "Snowkeep",
    "stonekeep": "Stonekeep",
    "cryptic": "Cryptic",
    "cryptic.yml": "Cryptic (классика)",
}


def replace_one(source, pattern, replacement):
    result, count = re.subn(pattern, replacement, source, flags=re.MULTILINE)
    if count != 1:
        raise ValueError(f"{pattern}: expected one match, got {count}")
    return result


def update(root):
    for arena in sorted((root / "Arenas").glob("*.yml")):
        key = arena.stem.removeprefix("bw_")
        name = MAP_NAMES.get(arena.name, MAP_NAMES.get(key, key.replace("_", " ").title()))
        source = arena.read_text(encoding="utf-8")
        source = replace_one(source, r"^display-name:.*$", f'display-name: "{name}"')
        source = re.sub(r"^use-bed-hologram:.*$", "use-bed-hologram: false", source, flags=re.MULTILINE)
        if key == "picnic":
            # Keep the canonical point, also used by the emerald forge upgrade.
            source = re.sub(
                r"^(    (?:Iron|Gold):\n)"
                r"    - 0\.5, 63, (?:-)?77\.5, (?:0|-180), 90\n",
                r"\1", source, flags=re.MULTILINE,
            )
        arena.write_text(source, encoding="utf-8")

    generators = root / "generators.yml"
    source = generators.read_text(encoding="utf-8")
    source = re.sub(r"^( +amount:) 1$", r"\1 2", source, flags=re.MULTILINE)
    generators.write_text(source, encoding="utf-8")

    upgrades = root / "upgrades2.yml"
    source = upgrades.read_text(encoding="utf-8")
    for ore, delay, amount, limit in (
        ("iron", 1, 4, 64), ("gold", 6, 3, 16),
        ("iron", 1, 5, 80), ("gold", 5, 3, 24),
        ("iron", 1, 6, 96), ("gold", 4, 3, 32),
        ("emerald", 10, 1, 10), ("iron", 1, 8, 128),
        ("gold", 3, 3, 96), ("emerald", 10, 2, 20),
    ):
        source = source.replace(
            f"generator-edit: {ore},{delay},{amount},{limit}'",
            f"generator-edit: {ore},{delay},{amount * 2},{limit}'",
        )
    upgrades.write_text(source, encoding="utf-8")

    config = root / "config.yml"
    config.write_text(
        config.read_text(encoding="utf-8")
        .replace("format-playing-list: true", "format-playing-list: false")
        .replace("format-restarting-list: true", "format-restarting-list: false"),
        encoding="utf-8",
    )


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("bedwars_config", type=Path)
    update(parser.parse_args().bedwars_config)
