"""Writes the data pack that builds the standard Hallonia test town.

    python town_datapack.py <folder to write the pack into>

The pack holds no game files. It names the game's own plains village buildings and asks the game to place
them with its own commands (`/place structure`, `/place jigsaw`), so the buildings are the ones a player
meets in any plains village.

Everything about the town is in the tables below: change a table, run make-test-world.sh, and the pack,
the build and the check all follow.
"""

import json
import sys
from pathlib import Path

# 26.4 data pack format (Read in version.json of the 26.4 and the 26.4.1 game jar: data_major 129, data_minor 0;
# 26.3 was 121, 0). No 26.4 server has loaded this pack yet.
PACK_FORMAT = [129, 0]

# The flat world's surface: grass at GROUND, a player's feet one block above it.
GROUND = -61
FEET = GROUND + 1

# One lot for each villager profession: the game's own building for it, and the block a villager of that
# profession works at. Lots stand 30 blocks apart: the widest building reaches 13.4 blocks from its
# entrance, and the game turns each building to a side of its own choosing.
TRADES = [
    # profession, building template, job block, lot x, lot z
    ("armorer", "plains_armorer_house_1", "blast_furnace", -90, -30),
    ("butcher", "plains_butcher_shop_1", "smoker", -60, -30),
    ("cartographer", "plains_cartographer_1", "cartography_table", -30, -30),
    ("cleric", "plains_temple_3", "brewing_stand", 0, -30),
    ("farmer", "plains_large_farm_1", "composter", 30, -30),
    ("fisherman", "plains_fisher_cottage_1", "barrel", 60, -30),
    ("fletcher", "plains_fletcher_house_1", "fletching_table", 90, -30),
    ("leatherworker", "plains_tannery_1", "water_cauldron", -75, -60),
    ("librarian", "plains_library_1", "lectern", -45, -60),
    ("mason", "plains_masons_house_1", "stonecutter", -15, -60),
    ("shepherd", "plains_shepherds_house_1", "loom", 15, -60),
    ("toolsmith", "plains_tool_smith_1", "smithing_table", 45, -60),
    ("weaponsmith", "plains_weaponsmith_1", "grindstone", 75, -60),
]

# Where the game grows the town itself, a plains village allowed to grow larger than a wild one.
TOWN_CENTRE = (0, 150)
TOWN_REACH = 116

# The areas kept loaded while the town is built, as block corners. One /forceload takes 256 chunks at most.
LOADED_AREAS = [
    (-136, -96, 136, 8),
    (-136, 9, 136, 136),
    (-136, 137, 136, 290),
]

# The yard between the world spawn and the trades row: what the companion test cases keep asking the tester
# to place by hand. Each entry is x, z, block, block state.
STATIONS = [
    (3, -4, "crafting_table", ""),
    (5, -4, "furnace", "[facing=south]"),
    (7, -4, "chest", "[facing=south]"),
    (-3, -4, "red_bed", "[part=foot,facing=north]"),
    (-3, -5, "red_bed", "[part=head,facing=north]"),
    (-6, -4, "red_bed", "[part=foot,facing=north]"),
    (-6, -5, "red_bed", "[part=head,facing=north]"),
]

# Trees to fell, as tree kind, x, z. The game shapes each tree as it likes, so these differ between builds.
TREES = [
    ("oak", -12, -8),
    ("oak", -18, -5),
    ("oak", -18, -11),
    ("oak", -24, -8),
    ("birch", 12, -8),
    ("spruce", 18, -5),
]

# Paths, laid before the buildings so that a building replaces the path where it stands.
PATHS = [
    (-92, -31, 92, -29),
    (-77, -61, 77, -59),
    (-1, -61, 1, 40),
]


def pool(template):
    """A pool with one building in it, so that /place jigsaw can only pick that building."""
    return {
        "fallback": "minecraft:empty",
        "elements": [{
            "weight": 1,
            "element": {
                "element_type": "minecraft:legacy_single_pool_element",
                "location": f"minecraft:village/plains/houses/{template}",
                "processors": {"processors": []},
                "projection": "rigid",
            },
        }],
    }


def town_structure():
    """The game's plains village, with more street depth and reach than a wild one gets."""
    return {
        "type": "minecraft:jigsaw",
        "biomes": "#minecraft:has_structure/village_plains",
        "max_distance_from_center": TOWN_REACH,
        "project_start_to_heightmap": "WORLD_SURFACE_WG",
        "size": 10,
        "spawn_overrides": {},
        "start_height": {"absolute": 0},
        "start_pool": "minecraft:village/plains/town_centers",
        "step": "surface_structures",
        "terrain_adaptation": "beard_thin",
        "use_expansion_hack": True,
    }


def villager(profession, x, z):
    """A villager that keeps its trade: one above novice, so it does not drop the trade without a job block."""
    data = (f'{{VillagerData:{{profession:"minecraft:{profession}",level:2,type:"minecraft:plains"}},'
            f'Xp:10,Tags:["hallonia_town"]}}')
    return f"summon minecraft:villager {x} {FEET} {z} {data}"


def prepare_lines():
    lines = ["# Loads the ground the town stands on. Run build a few seconds later."]
    lines += [f"forceload add {x1} {z1} {x2} {z2}" for x1, z1, x2, z2 in LOADED_AREAS]
    return lines


def build_lines():
    lines = ["# Builds the standard test town. Run prepare first and release afterwards.",
             f"setworldspawn 0 {FEET} 0"]
    lines += [f"fill {x1} {GROUND} {z1} {x2} {GROUND} {z2} minecraft:dirt_path replace minecraft:grass_block"
              for x1, z1, x2, z2 in PATHS]
    lines.append(f"place structure hallonia:test_town {TOWN_CENTRE[0]} {FEET} {TOWN_CENTRE[1]}")
    for profession, _, _, x, z in TRADES:
        lines.append(f"place jigsaw hallonia:town/{profession} minecraft:building_entrance 1 {x} {GROUND} {z}")
    for profession, _, _, x, z in TRADES:
        lines.append(villager(profession, x, z))
    lines.append(villager("nitwit", 0, -10))
    lines += [f"setblock {x} {FEET} {z} minecraft:{block}{state}" for x, z, block, state in STATIONS]
    lines += [f"place feature minecraft:{kind} {x} {FEET} {z}" for kind, x, z in TREES]
    return lines


def release_lines():
    return ["# Lets the town's ground unload again once it is built.", "forceload remove all"]


def write(path, text):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8", newline="\n")


def write_pack(folder):
    data = folder / "data" / "hallonia"
    mcmeta = {"pack": {"description": "Hallonia standard test town",
                       "min_format": PACK_FORMAT, "max_format": PACK_FORMAT}}
    write(folder / "pack.mcmeta", json.dumps(mcmeta, indent=2) + "\n")
    write(data / "worldgen" / "structure" / "test_town.json", json.dumps(town_structure(), indent=2) + "\n")
    for profession, template, _, _, _ in TRADES:
        write(data / "worldgen" / "template_pool" / "town" / f"{profession}.json",
              json.dumps(pool(template), indent=2) + "\n")
    for name, lines in (("prepare", prepare_lines()), ("build", build_lines()), ("release", release_lines())):
        write(data / "function" / "town" / f"{name}.mcfunction", "\n".join(lines) + "\n")


def main():
    # One line ending for the shell script that reads this, whatever the platform.
    sys.stdout.reconfigure(newline="\n")
    if len(sys.argv) == 2 and sys.argv[1] == "--trades":
        # For make-test-world.sh and town_report.py: each profession and where its lot is.
        for profession, _, _, x, z in TRADES:
            print(profession, x, z)
        return
    if len(sys.argv) == 2 and sys.argv[1] == "--yard":
        # For the same two: a console test for each thing the yard must hold, what it tests, and the name its
        # result is stored and read back under. The name holds the block and the place, so that a result is
        # never read for a table that has changed since.
        print(f"execute if block 0 {FEET} 0 minecraft:air|the world spawn is clear|yard_spawn_clear")
        for x, z, block, _ in STATIONS:
            print(f"execute if block {x} {FEET} {z} minecraft:{block}|{block} at x {x}, z {z}|yard_{block}_{x}_{z}")
        return
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    write_pack(Path(sys.argv[1]))


if __name__ == "__main__":
    main()
