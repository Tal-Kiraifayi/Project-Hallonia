"""Tests for the conversion's proof: the colour strip, the allowed lines, the judgement of each value, the refusals and
a whole run against stand-in servers on a made-up world. No Minecraft server, no Gradle.

    python test_prove_paper_world_conversion.py
"""
import json
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import prove_paper_world_conversion as proof  # noqa: E402  (the path line above has to come first)
from test_paper_world_to_vanilla import make_world  # noqa: E402

COLOURED_FAIL = ("[12:00:00] [Server thread/INFO] [minecraft/MinecraftServer]: \x1b[31mSystem chat: Test failed"
                 "\x1b[0m\r\n")
SEED = "Seed: [281442907623428699]"
NEO = "[12:00:00] [main/{}] [minecraft/MinecraftServer]: {}"
PAPER = "[12:00:00 {}]: {}"


def answers(steps, **changed):
    """Each step's expected answer, with the named ones changed (by step name)."""
    found = []
    for step in steps:
        expected = SEED if step.expected is proof.SEED else "noted" if step.expected is proof.NOTED else step.expected
        found.append(changed.get(step.name, expected))
    return found


def good_run(steps, lines=(), **changed):
    return {"up": True, "idle": True, "answers": answers(steps, **changed), "stopped": True, "lines": list(lines)}


def good(**neoforge_changed):
    paper = good_run(proof.PAPER_STEPS)
    converted = {"unchanged": True, "said": "source unchanged: 80 entries, ..."}
    neoforge = good_run(proof.NEOFORGE_STEPS, [NEO.format("WARN", proof.MISSING_PACK)], **neoforge_changed)
    return paper, converted, neoforge


def failed(rows):
    return [what for verdict, what, *_ in rows if verdict == "FAIL"]


class PlainTest(unittest.TestCase):
    def test_colour_codes_and_the_line_end_are_removed_before_any_match(self):
        self.assertEqual(proof.plain(COLOURED_FAIL),
                         "[12:00:00] [Server thread/INFO] [minecraft/MinecraftServer]: System chat: Test failed")
        self.assertEqual(proof.plain("Seed: [\x1b[38;5;10m42\x1b[0m]"), "Seed: [42]")


class AllowedLinesTest(unittest.TestCase):
    def test_each_allowed_text_passes_in_its_servers_form(self):
        for allowed, form in ((proof.NEOFORGE_ALLOWED, NEO), (proof.PAPER_ALLOWED, PAPER)):
            for text, reason in allowed:
                with self.subTest(text=text):
                    self.assertTrue(reason)
                    self.assertEqual(proof.flagged([form.format("ERROR", text + " and the rest")], allowed), [])

    def test_paper_names_its_logger_or_plugin_in_brackets_before_the_text(self):
        line = "[19:25:59 ERROR]: [HalloniaBodySpike] SPIKE|not started: -Dhallonia.spike.mode must be ..."
        self.assertEqual(proof.flagged([line], proof.PAPER_ALLOWED), [])

    def test_the_log_setups_own_warning_is_at_a_level_too(self):
        line = ("2026-12-15T03:13:00.367928300Z main WARN Advanced terminal features are not available in this"
                " environment")
        self.assertEqual(proof.flagged([line], proof.NEOFORGE_ALLOWED), [])
        self.assertEqual(len(proof.flagged([line.replace("Advanced", "Other")], proof.NEOFORGE_ALLOWED)), 1)

    def test_any_other_line_at_warn_error_or_fatal_is_flagged_even_coloured(self):
        for level in ("WARN", "ERROR", "FATAL"):
            with self.subTest(level=level):
                line = NEO.format(level, "Unable to read or access the world gen settings file!")
                self.assertEqual(proof.flagged(["\x1b[33m" + line + "\x1b[0m"], proof.NEOFORGE_ALLOWED), [line])
        self.assertEqual(len(proof.flagged([PAPER.format("WARN", "Something about the world")],
                                           proof.PAPER_ALLOWED)), 1)

    def test_information_and_stack_lines_are_not_judged(self):
        lines = [NEO.format("INFO", "Anything"), "\tat net.minecraft.Something(Something.java:1)",
                 "java.lang.NullPointerException: made up"]
        self.assertEqual(proof.flagged(lines, proof.NEOFORGE_ALLOWED), [])

    def test_an_allowed_text_must_begin_the_message(self):
        self.assertEqual(len(proof.flagged([NEO.format("WARN", "A line ending " + proof.MISSING_PACK)],
                                           proof.NEOFORGE_ALLOWED)), 1)

    def test_the_lists_hold_paper_and_neoforge_lines_apart(self):
        self.assertNotIn(proof.MISSING_PACK, [text for text, _ in proof.PAPER_ALLOWED])
        self.assertNotIn("No key layers in MapLike[{}]", [text for text, _ in proof.NEOFORGE_ALLOWED])


class JudgeTest(unittest.TestCase):
    def test_a_good_run_passes_and_records_the_spawn_and_difficulty_unjudged(self):
        rows = proof.judge(*good())
        self.assertEqual(failed(rows), [])
        self.assertEqual(sum(verdict == "noted" for verdict, *_ in rows), 3)

    def test_the_rules_left_off_fail_the_two_rules_alone(self):
        rows = proof.judge(*good(keep_inventory="Game rule keep_inventory is currently set to false",
                                 players_sleeping_percentage="Game rule players_sleeping_percentage is currently set"
                                                             " to 100"))
        self.assertEqual(failed(rows), ["keep_inventory", "players_sleeping_percentage"])

    def test_the_weather_left_off_fails_both_weather_answers(self):
        rows = proof.judge(*good(thundering="Test failed", **{"not without thunder": "Test passed"}))
        self.assertEqual(failed(rows), ["thundering", "not without thunder"])

    def test_a_moving_clock_fails_the_three_clock_answers(self):
        rows = proof.judge(*good(clock="Clock minecraft:overworld is at 40 tick(s)",
                                 **{"clock five seconds later": "Clock minecraft:overworld is at 140 tick(s)",
                                    "clock still paused": "Paused clock minecraft:overworld"}))
        self.assertEqual(failed(rows), ["clock", "clock five seconds later", "clock still paused"])

    def test_another_seed_on_neoforge_fails_the_seed(self):
        rows = proof.judge(*good(**{"seed on NeoForge, equal to Paper's": "Seed: [-5]"}))
        self.assertEqual(failed(rows), ["seed on NeoForge, equal to Paper's"])

    def test_the_default_border_fails_the_border(self):
        rows = proof.judge(*good(border="The world border is currently 59999968 block(s) wide"))
        self.assertEqual(failed(rows), ["border"])

    def test_no_answer_fails_and_a_noted_value_never_does(self):
        rows = proof.judge(*good(border=None, **{"difficulty (the server's own setting; noted)": None}))
        self.assertEqual(failed(rows), ["border"])

    def test_a_tool_that_did_not_say_source_unchanged_fails(self):
        paper, converted, neoforge = good()
        rows = proof.judge(paper, {"unchanged": False, "said": "not said"}, neoforge)
        self.assertEqual(failed(rows), ["the tool: source unchanged"])

    def test_the_missing_pack_line_is_asked_exactly_once(self):
        for count in (0, 2):
            with self.subTest(count=count):
                paper, converted, neoforge = good()
                neoforge["lines"] = [NEO.format("WARN", proof.MISSING_PACK)] * count
                self.assertEqual(failed(proof.judge(paper, converted, neoforge)), [f'"{proof.MISSING_PACK}" once'])

    def test_an_unlisted_line_on_either_side_fails_that_side(self):
        paper, converted, neoforge = good()
        paper["lines"].append(PAPER.format("ERROR", "made up"))
        neoforge["lines"].append(NEO.format("WARN", "made up"))
        self.assertEqual(failed(proof.judge(paper, converted, neoforge)),
                         ["Paper lines at WARN or above not on its list",
                          "NeoForge lines at WARN or above not on its list"])

    def test_a_server_that_did_not_say_it_does_nothing_is_not_read(self):
        paper, converted, neoforge = good()
        neoforge.update(idle=False, answers=[None] * len(proof.NEOFORGE_STEPS))
        rows = proof.judge(paper, converted, neoforge)
        self.assertIn("NeoForge did nothing of its own", failed(rows))
        self.assertIn("keep_inventory", failed(rows))

    def test_a_held_lock_or_a_server_not_ended_by_stop_fails(self):
        paper, converted, neoforge = good()
        neoforge["stopped"] = False
        self.assertEqual(failed(proof.judge(paper, converted, neoforge, locks_free=False)),
                         ["NeoForge ended by its stop command", "both worlds' locks free after the stops"])


class CommandTest(unittest.TestCase):
    def test_neither_start_is_in_checks_mode_and_such_a_line_is_refused(self):
        for command in (proof.paper_command("java", Path("paper-26.3.jar"), "w"), proof.neoforge_command("w")):
            proof.refuse_checks_mode(command)
            self.assertFalse(any("hallonia.spike.mode" in part for part in command))
        with self.assertRaises(proof.Refused):
            proof.refuse_checks_mode(["bash", "gradlew", "runServer", "-Dhallonia.spike.mode=checks"])

    def test_neoforge_starts_by_the_run_with_no_mode_in_the_world_named(self):
        command = proof.neoforge_command("convert-proof-1")
        self.assertIn("runServerModOff", command)
        self.assertEqual(command[-1], "-PmodOffWorld=convert-proof-1")
        self.assertIn("modOffWorld", (HERE / "build.gradle.kts").read_text(encoding="utf-8"))


# Plays a server: copies a world in if told to, prints its start lines, answers each command as its plan says.
STAND_IN = '''
import json, shutil, sys
from pathlib import Path
plan = json.loads(Path(sys.argv[1]).read_text(encoding="utf-8"))
if plan["copy_from"]:
    shutil.copytree(plan["copy_from"], sys.argv[2])
for line in plan["start"]:
    print(line, flush=True)
for line in sys.stdin:
    if line.strip() == "stop":
        break
    for reply in plan["answers"].get(line.strip(), []):
        print(reply, flush=True)
'''


def chat(form, text):
    return form.format("INFO", "System chat: " + text)


class WholeRunTest(unittest.TestCase):
    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self._tmp.cleanup)
        self.tmp = Path(self._tmp.name)
        self.paper_folder, self.run_folder = self.tmp / "server", self.tmp / "run"
        for folder in (self.paper_folder, self.run_folder):
            folder.mkdir()
            (folder / proof.check_server.MARKER).touch()  # Created directly, as the copy scripts write it.
            (folder / "kept.txt").write_text("someone else's\n", encoding="utf-8")
        self.jar = self.paper_folder / "paper-26.3.jar"
        self.jar.write_bytes(b"made up")
        make_world(self.tmp / "template")
        (self.tmp / "stand_in.py").write_text(STAND_IN, encoding="utf-8")

    def plan(self, name, copy_from, start, steps, form, **changed):
        replies = {step.command: [chat(form, text)] for step, text in zip(steps, answers(steps, **changed))}
        replies["save-all flush"] = [chat(form, "Saving the game (this may take a moment!)"),
                                     chat(form, "Saved the game")]
        path = self.tmp / f"{name}.json"
        path.write_text(json.dumps({"copy_from": copy_from, "start": start, "answers": replies}), encoding="utf-8")
        return lambda *args: [sys.executable, "-B", str(self.tmp / "stand_in.py"), str(path), args[-1]]

    def prove(self, output="out", neoforge_says_idle=True, **neoforge_changed):
        paper = self.plan("paper", str(self.tmp / "template"),
                          [PAPER.format("ERROR", "[HalloniaBodySpike] " + proof.NOT_STARTED + ": made up"),
                           PAPER.format("INFO", 'Done (1.0s)! For help, type "help"')], proof.PAPER_STEPS, PAPER)
        neoforge = self.plan("neoforge", None,
                             [NEO.format("ERROR", (proof.NOT_STARTED if neoforge_says_idle else "SPIKE|demo") + ": x"),
                              NEO.format("WARN", proof.MISSING_PACK),
                              NEO.format("INFO", 'Done (0.2s)! For help, type "help"')], proof.NEOFORGE_STEPS, NEO,
                             **neoforge_changed)
        return proof.prove("java", self.jar, self.tmp / output, self.run_folder, paper, neoforge)

    def worlds(self):
        return sorted(p.name for folder in (self.paper_folder, self.run_folder) for p in folder.iterdir()
                      if p.name.startswith("convert-proof-"))

    def test_a_good_run_passes_and_removes_its_two_worlds_alone(self):
        passed, lines = self.prove()
        self.assertTrue(passed, "\n".join(lines))
        self.assertEqual(lines[-1], "proof: PASS")
        self.assertEqual(self.worlds(), [])
        for folder in (self.paper_folder, self.run_folder):
            self.assertTrue((folder / "kept.txt").is_file())
        self.assertEqual(sorted(p.name for p in (self.tmp / "out").iterdir()),
                         ["neoforge-console.txt", "paper-console.txt", "result.txt", "tool-output.txt"])

    def test_a_failing_run_leaves_both_worlds_and_prints_their_name_not_a_path(self):
        passed, lines = self.prove(keep_inventory="Game rule keep_inventory is currently set to false")
        self.assertFalse(passed)
        self.assertEqual(lines[-1], "proof: FAIL")
        names = self.worlds()
        self.assertEqual(len(names), 2)
        self.assertEqual(names[0], names[1])
        self.assertIn(f"left for reading: the world {names[0]},", lines[-2])
        self.assertNotIn(str(self.tmp), "\n".join(lines))
        self.assertIn("FAIL  keep_inventory: expected Game rule keep_inventory is currently set to true",
                      "\n".join(lines))

    def test_a_neoforge_start_that_does_not_say_it_does_nothing_is_asked_nothing(self):
        passed, lines = self.prove(neoforge_says_idle=False)
        self.assertFalse(passed)
        text = "\n".join(lines)
        self.assertIn("FAIL  NeoForge did nothing of its own: expected SPIKE|not started; seen not said", text)
        self.assertIn("FAIL  keep_inventory: expected Game rule keep_inventory is currently set to true; seen None",
                      text)
        self.assertIn("FAIL  NeoForge lines at WARN or above not on its list", text)

    def test_a_folder_that_is_not_a_check_servers_is_refused_before_anything(self):
        (self.run_folder / proof.check_server.MARKER).unlink()
        with self.assertRaisesRegex(proof.Refused, "not marked as a check server"):
            self.prove()
        self.assertFalse((self.tmp / "out").exists())

    def test_an_output_folder_that_exists_is_refused(self):
        (self.tmp / "out").mkdir()
        with self.assertRaisesRegex(proof.Refused, "exists"):
            self.prove()

    def test_a_world_name_already_taken_is_refused_and_that_world_left(self):
        (self.run_folder / "convert-proof-000000000000").mkdir()
        with mock.patch.object(proof.uuid, "uuid4", return_value=mock.Mock(hex="0" * 32)), \
                self.assertRaisesRegex(proof.Refused, "already there"):
            self.prove()
        self.assertTrue((self.run_folder / "convert-proof-000000000000").is_dir())
        self.assertFalse((self.tmp / "out").exists())

    def test_a_harness_that_breaks_fails_and_leaves_the_worlds(self):
        with mock.patch.object(proof, "judge", side_effect=ValueError("made up")):
            passed, lines = self.prove()
        self.assertFalse(passed)
        self.assertEqual(lines[0], "FAIL  the harness itself broke: ValueError")
        self.assertEqual(len(self.worlds()), 2)


if __name__ == "__main__":
    unittest.main()
