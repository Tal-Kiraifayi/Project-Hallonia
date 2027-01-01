"""Tests for town_datapack: the tables, what the command line prints for other scripts, and the pack it writes.
Packs are written into a temporary folder. No server is needed.

    python test_town_datapack.py
"""

import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
import town_datapack  # noqa: E402  (the path line above has to come first)

# The widest building reaches 13.4 blocks from its entrance, so two lots closer than this can overlap.
MINIMUM_LOT_DISTANCE = 27


def run(*args):
    done = subprocess.run([sys.executable, str(Path(town_datapack.__file__)), *args],
                          capture_output=True, text=True, encoding="utf-8")
    return done.returncode, done.stdout.splitlines()


class TradesTableTest(unittest.TestCase):
    def test_the_table_has_thirteen_professions(self):
        self.assertEqual(len(town_datapack.TRADES), 13)

    def test_each_profession_appears_once(self):
        names = [trade[0] for trade in town_datapack.TRADES]
        self.assertEqual(len(names), len(set(names)))

    def test_each_row_names_a_building_and_a_job_block(self):
        for profession, template, job_block, _, _ in town_datapack.TRADES:
            self.assertTrue(template.startswith("plains_"), profession)
            self.assertTrue(job_block, profession)

    def test_lots_are_far_enough_apart_not_to_overlap(self):
        lots = [(trade[3], trade[4], trade[0]) for trade in town_datapack.TRADES]
        for index, (x1, z1, first) in enumerate(lots):
            for x2, z2, second in lots[index + 1:]:
                distance = max(abs(x1 - x2), abs(z1 - z2))
                self.assertGreaterEqual(distance, MINIMUM_LOT_DISTANCE, f"{first} and {second}")

    def test_loaded_areas_cover_every_lot_and_stay_within_the_forceload_limit(self):
        for profession, _, _, x, z in town_datapack.TRADES:
            self.assertTrue(any(x1 <= x <= x2 and z1 <= z <= z2 for x1, z1, x2, z2 in town_datapack.LOADED_AREAS),
                            profession)
        for x1, z1, x2, z2 in town_datapack.LOADED_AREAS:
            chunks = ((x2 >> 4) - (x1 >> 4) + 1) * ((z2 >> 4) - (z1 >> 4) + 1)
            self.assertLessEqual(chunks, 256)


class BuildFunctionTest(unittest.TestCase):
    def setUp(self):
        self.lines = town_datapack.build_lines()

    def test_every_profession_has_a_lot(self):
        for profession, _, _, x, z in town_datapack.TRADES:
            wanted = f"place jigsaw hallonia:town/{profession} minecraft:building_entrance 1 {x} {town_datapack.GROUND} {z}"
            self.assertIn(wanted, self.lines)

    def test_every_profession_has_a_villager_of_that_profession(self):
        summons = [line for line in self.lines if line.startswith("summon minecraft:villager")]
        for profession, _, _, x, z in town_datapack.TRADES:
            matching = [line for line in summons if f'profession:"minecraft:{profession}"' in line
                        and f" {x} {town_datapack.FEET} {z} " in line]
            self.assertEqual(len(matching), 1, profession)

    def test_there_is_one_nitwit_and_no_other_villager(self):
        summons = [line for line in self.lines if line.startswith("summon minecraft:villager")]
        self.assertEqual(len(summons), len(town_datapack.TRADES) + 1)
        self.assertEqual(sum('profession:"minecraft:nitwit"' in line for line in summons), 1)

    def test_a_villager_is_above_novice_so_it_keeps_its_trade(self):
        self.assertIn("level:2", town_datapack.villager("farmer", 0, 0))

    def test_the_structure_is_placed_before_the_lots(self):
        town = next(i for i, line in enumerate(self.lines) if line.startswith("place structure"))
        first_lot = next(i for i, line in enumerate(self.lines) if line.startswith("place jigsaw"))
        self.assertLess(town, first_lot)

    def test_prepare_loads_and_release_unloads_the_ground(self):
        self.assertEqual(sum(line.startswith("forceload add") for line in town_datapack.prepare_lines()),
                         len(town_datapack.LOADED_AREAS))
        self.assertIn("forceload remove all", town_datapack.release_lines())


class CommandLineTest(unittest.TestCase):
    def test_trades_prints_one_line_of_name_x_z_for_each_profession(self):
        status, lines = run("--trades")
        self.assertEqual(status, 0)
        self.assertEqual(len(lines), len(town_datapack.TRADES))
        for line, (profession, _, _, x, z) in zip(lines, town_datapack.TRADES):
            self.assertEqual(line.split(" "), [profession, str(x), str(z)])

    def test_yard_prints_one_test_and_label_line_for_the_spawn_and_each_station(self):
        status, lines = run("--yard")
        self.assertEqual(status, 0)
        self.assertEqual(len(lines), len(town_datapack.STATIONS) + 1)
        for line in lines:
            command, label, name = line.split("|")
            self.assertTrue(command.startswith("execute if block "), line)
            self.assertTrue(label, line)
            self.assertRegex(name, r"^yard_\S+$", line)

    def test_yard_labels_hold_no_pipe_so_they_split_cleanly(self):
        for line in run("--yard")[1]:
            self.assertEqual(line.count("|"), 2, line)

    def test_each_yard_test_has_a_name_of_its_own_with_no_space_in_it(self):
        names = [line.split("|")[2] for line in run("--yard")[1]]
        self.assertEqual(len(set(names)), len(names))
        self.assertTrue(all(len(name) <= 40 and " " not in name for name in names), names)

    def test_a_missing_folder_argument_exits_with_the_usage_text(self):
        status, _ = run()
        self.assertNotEqual(status, 0)

    def test_lines_end_with_a_newline_only_whatever_the_platform(self):
        done = subprocess.run([sys.executable, str(Path(town_datapack.__file__)), "--trades"], capture_output=True)
        self.assertNotIn(b"\r", done.stdout)


class WrittenPackTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.folder = tempfile.TemporaryDirectory()
        cls.root = Path(cls.folder.name)
        town_datapack.write_pack(cls.root)
        cls.data = cls.root / "data" / "hallonia"

    @classmethod
    def tearDownClass(cls):
        cls.folder.cleanup()

    def test_it_writes_the_pack_metadata_with_the_data_pack_format(self):
        # 26.4's data pack format: version.json in the 26.4 and the 26.4.1 game jar, data_major 129, data_minor 0.
        meta = json.loads((self.root / "pack.mcmeta").read_text(encoding="utf-8"))
        self.assertEqual(meta["pack"]["min_format"], [129, 0])
        self.assertEqual(meta["pack"]["max_format"], [129, 0])

    def test_it_writes_one_structure_named_test_town(self):
        structure = json.loads((self.data / "worldgen" / "structure" / "test_town.json").read_text(encoding="utf-8"))
        self.assertEqual(structure["type"], "minecraft:jigsaw")
        self.assertEqual(structure["max_distance_from_center"], town_datapack.TOWN_REACH)

    def test_it_writes_one_pool_per_profession_holding_only_that_building(self):
        for profession, template, _, _, _ in town_datapack.TRADES:
            pool = json.loads((self.data / "worldgen" / "template_pool" / "town" / f"{profession}.json")
                              .read_text(encoding="utf-8"))
            locations = [element["element"]["location"] for element in pool["elements"]]
            self.assertEqual(locations, [f"minecraft:village/plains/houses/{template}"], profession)

    def test_it_writes_the_three_functions(self):
        for name in ("prepare", "build", "release"):
            text = (self.data / "function" / "town" / f"{name}.mcfunction").read_text(encoding="utf-8")
            self.assertTrue(text.startswith("# "), name)
            self.assertTrue(text.endswith("\n"), name)

    def test_the_build_function_on_disk_matches_the_build_lines(self):
        text = (self.data / "function" / "town" / "build.mcfunction").read_text(encoding="utf-8")
        self.assertEqual(text.splitlines(), town_datapack.build_lines())

    def test_it_writes_nothing_else(self):
        files = sorted(path.relative_to(self.root).as_posix() for path in self.root.rglob("*") if path.is_file())
        self.assertEqual(len(files), 1 + 1 + len(town_datapack.TRADES) + 3)

    def test_the_command_line_writes_the_same_pack_into_the_folder_it_is_given(self):
        with tempfile.TemporaryDirectory() as other:
            status, _ = run(other)
            self.assertEqual(status, 0)
            self.assertTrue((Path(other) / "pack.mcmeta").is_file())


if __name__ == "__main__":
    unittest.main()
