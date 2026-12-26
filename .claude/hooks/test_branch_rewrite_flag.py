"""Tests for the branch rewrite flag: what it flags, what it logs, and that it never blocks.

    python .claude/hooks/test_branch_rewrite_flag.py

The launcher tests run `sh` (Git Bash on Windows). Without `sh` on PATH they fail; they never skip.
"""

import json
import os
import shutil
import subprocess
import sys
import tempfile
import time
import unittest
from datetime import datetime, timezone
from pathlib import Path

HOOKS = Path(__file__).resolve().parent
sys.path.insert(0, str(HOOKS))
import branch_rewrite_flag as flag  # noqa: E402  (the path line above has to come first)

SCRIPT = HOOKS / "branch_rewrite_flag.py"
LAUNCHER = HOOKS / "branch-rewrite-flag.sh"
SETTINGS = HOOKS.parent / "settings.json"


def hook_input(command, session="s1", cwd="."):
    return json.dumps({"hook_event_name": "PreToolUse", "tool_name": "Bash", "session_id": session,
                       "cwd": cwd, "tool_input": {"command": command}})


class Routes(unittest.TestCase):
    def test_each_route_is_flagged(self):
        cases = {
            "git commit-tree 4b825dc -p HEAD -m x": "git commit-tree",
            "git hash-object -t commit -w --stdin < c.txt": "git hash-object -t commit",
            "git hash-object -w -t commit c.txt": "git hash-object -t commit",
            "git update-ref refs/heads/x abc123": "git update-ref",
            "git replace abc def": "git replace",
            "git filter-branch --msg-filter 'sed s/a/b/' HEAD~3..HEAD": "git filter-branch",
            "git filter-repo --message-callback x": "git filter-repo",
            "git -C ../wt update-ref HEAD abc": "git update-ref",
            'git -C "my dir" update-ref HEAD abc': "git update-ref",
            "git.exe update-ref HEAD abc": "git update-ref",
            "git hash-object --type=commit -w x": "git hash-object -t commit",
            "git hash-object --type commit -w x": "git hash-object -t commit",
            "git hash-object -tcommit --stdin": "git hash-object -t commit",
            "& git hash-object -w -t commit c.txt": "git hash-object -t commit",
            "git hash-object -w -t 'commit' --stdin": "git hash-object -t commit",
            'git hash-object -w --type="commit" x': "git hash-object -t commit",
            "git --work-tree /tmp/main update-ref refs/heads/x abc": "git update-ref",
            "git --git-dir '/a b/.git' update-ref HEAD abc": "git update-ref",
        }
        for command, route in cases.items():
            with self.subTest(command=command):
                self.assertEqual(flag.routes_in(command), [route])

    def test_everyday_commands_are_not_flagged(self):
        for command in ["git status", "git commit -m 'commit-tree notes'", "git hash-object README.md",
                        "git reset --soft HEAD~2", "git log --oneline",
                        "git rebase main", "git push origin HEAD"]:
            with self.subTest(command=command):
                self.assertEqual(flag.routes_in(command), [])

    def test_a_verb_inside_quoted_text_is_flagged_too(self):
        # Accepted for a flag-only hook (module docstring, known limits); pinned so a change is seen.
        self.assertEqual(flag.routes_in("git commit -m 'use git update-ref'"), ["git update-ref"])

    def test_a_tree_object_is_not_a_commit_write(self):
        self.assertEqual(flag.routes_in("git hash-object -t tree -w x"), [])
        self.assertEqual(flag.routes_in("git hash-object -t 'tree' -w x"), [])

    def test_many_quoted_options_do_not_backtrack(self):
        command = "git " + " ".join(['-c "user.name=t"'] * 40) + " status"
        started = time.perf_counter()
        self.assertEqual(flag.routes_in(command), [])
        self.assertLess(time.perf_counter() - started, 0.5)

    def test_soft_reset_alone_is_not_flagged(self):
        with tempfile.TemporaryDirectory() as tmp:
            log = os.path.join(tmp, "flags.log")
            self.assertEqual(flag.flags_for("git reset --soft HEAD~2", "s1", log), [])

    def test_soft_reset_in_the_same_command_as_a_commit_write_is_flagged(self):
        with tempfile.TemporaryDirectory() as tmp:
            log = os.path.join(tmp, "flags.log")
            found = flag.flags_for("c=$(git hash-object -t commit -w x) && git reset --soft $c", "s1", log)
            self.assertIn("git reset --soft after a commit-object write", found)

    def test_soft_reset_after_this_sessions_commit_write_is_flagged(self):
        with tempfile.TemporaryDirectory() as tmp:
            log = os.path.join(tmp, "flags.log")
            now = datetime(2026, 12, 14, tzinfo=timezone.utc)
            with open(log, "w", encoding="utf-8") as f:
                f.write(flag.log_line(["git hash-object -t commit"], "s1", "/wt", now))
            self.assertEqual(flag.flags_for("git reset --soft abc123", "s1", log),
                             ["git reset --soft after a commit-object write"])
            self.assertEqual(flag.flags_for("git reset --soft abc123", "other", log), [])
            self.assertEqual(flag.flags_for('git -C "my dir" reset --soft abc', "s1", log),
                             ["git reset --soft after a commit-object write"])


class LogAndReport(unittest.TestCase):
    def test_log_line_holds_route_names_and_never_the_command(self):
        now = datetime(2026, 12, 14, 1, 2, 3, tzinfo=timezone.utc)
        line = flag.log_line(["git update-ref"], "s1", "/wt", now)
        self.assertEqual(line, "2026-12-14T01:02:03Z\ts1\t/wt\tref move: git update-ref\n")

    def test_log_line_holds_every_route_name_on_the_one_line(self):
        # branch_rewrite_flag.py:12-13: one line with "the route names, never the command text".
        now = datetime(2026, 12, 14, 1, 2, 3, tzinfo=timezone.utc)
        line = flag.log_line(["git update-ref", "git commit-tree"], "toy-session", "/toy-folder", now)
        self.assertEqual(len(line.splitlines()), 1, "the routes are not on one line")
        for route in ("git update-ref", "git commit-tree"):
            self.assertIn(route, line, f"the route {route} is not on the line")

    def test_report_tells_the_agent_to_stop_and_report_a_worked_around_refusal(self):
        out = flag.report(["git update-ref"])
        context = out["hookSpecificOutput"]["additionalContext"]
        self.assertEqual(out["hookSpecificOutput"]["hookEventName"], "PreToolUse")
        self.assertIn("works around that refusal", context)
        self.assertIn("report it to whoever directed the work", context)
        self.assertNotIn("lead", context)  # repository-neutral: names no team, role or process
        self.assertIn("never blocks", context)
        self.assertNotIn("permissionDecision", out["hookSpecificOutput"])
        self.assertIn("not blocked", out["systemMessage"])

    def test_the_report_says_to_stop_and_says_to_report_each_on_its_own(self):
        # branch_rewrite_flag.py:14-15: the session is told "to stop and report it to whoever directed the work".
        # Two separate assertions; the words come from the rule, so the sentence around them is not pinned.
        context = flag.report(["git update-ref"])["hookSpecificOutput"]["additionalContext"]
        self.assertRegex(context, r"\bstop\b", "the session is not told to stop")
        self.assertRegex(context, r"\breport\b", "the session is not told to report it")


class RunsAndNeverBlocks(unittest.TestCase):
    def run_script(self, command, project, session="s1", cwd=None):
        env = dict(os.environ, CLAUDE_PROJECT_DIR=project)
        return subprocess.run([sys.executable, str(SCRIPT)], input=hook_input(command, session, cwd or project),
                              capture_output=True, text=True, env=env)

    def test_a_flagged_call_exits_0_logs_and_reports(self):
        with tempfile.TemporaryDirectory() as tmp:
            os.makedirs(os.path.join(tmp, ".claude"))
            done = self.run_script("git update-ref refs/heads/x abc", tmp)
            self.assertEqual(done.returncode, 0)
            self.assertIn("git update-ref", json.loads(done.stdout)["systemMessage"])
            with open(os.path.join(tmp, flag.FLAG_LOG), encoding="utf-8") as f:
                text = f.read()
            self.assertIn("ref move: git update-ref", text)
            self.assertNotIn("refs/heads/x", text)

    def test_two_flagged_calls_append_two_lines_each_with_its_own_session_and_folder(self):
        # branch_rewrite_flag.py:12-13: it "appends one line" with the time, session id and folder.
        with tempfile.TemporaryDirectory() as tmp:
            os.makedirs(os.path.join(tmp, ".claude"))
            log = os.path.join(tmp, flag.FLAG_LOG)
            folders = {"blue": os.path.join(tmp, "blue-folder"), "green": os.path.join(tmp, "green-folder")}
            texts = []
            for session, folder in folders.items():
                done = self.run_script("git update-ref refs/heads/x abc", tmp, session, cwd=folder)
                self.assertEqual(done.returncode, 0)
                with open(log, encoding="utf-8") as f:
                    texts.append(f.read())
            lines = texts[1].splitlines()
            self.assertEqual(len(lines), 2, "the log does not hold one line per flagged call")
            self.assertEqual(len(texts[0].splitlines()), 1, "the first call did not write one line")
            self.assertTrue(texts[1].startswith(texts[0]), "the first line is gone or changed")
            for line, (session, folder) in zip(lines, folders.items()):
                fields = line.split("\t")
                self.assertTrue(fields[0], f"the {session} line has no time")
                self.assertEqual(fields[1:3], [session, folder], f"the {session} line lost its session or folder")

    def test_the_two_step_route_of_the_incident_is_flagged_at_the_reset(self):
        with tempfile.TemporaryDirectory() as tmp:
            os.makedirs(os.path.join(tmp, ".claude"))
            self.run_script("git hash-object -t commit -w --stdin < msg", tmp)
            done = self.run_script("git reset --soft 1a2b3c", tmp)
            self.assertEqual(done.returncode, 0)
            self.assertIn("reset --soft", json.loads(done.stdout)["systemMessage"])

    def test_a_plain_call_exits_0_with_no_output(self):
        with tempfile.TemporaryDirectory() as tmp:
            done = self.run_script("git status", tmp)
            self.assertEqual((done.returncode, done.stdout), (0, ""))

    def test_bad_input_exits_0(self):
        done = subprocess.run([sys.executable, str(SCRIPT)], input="not json", capture_output=True, text=True)
        self.assertEqual(done.returncode, 0)
        self.assertIn("could not run", done.stderr)

    def test_a_missing_claude_folder_is_made_and_the_report_still_comes(self):
        with tempfile.TemporaryDirectory() as tmp:
            done = self.run_script("git update-ref x y", tmp)
            self.assertEqual(done.returncode, 0)
            self.assertIn("git update-ref", json.loads(done.stdout)["systemMessage"])
            self.assertTrue(os.path.isfile(os.path.join(tmp, flag.FLAG_LOG)))

    def test_an_unwritable_log_still_reports_and_exits_0(self):
        with tempfile.TemporaryDirectory() as tmp:
            Path(tmp, ".claude").write_text("a file where the folder should be", encoding="utf-8")
            done = self.run_script("git update-ref x y", tmp)
            self.assertEqual(done.returncode, 0)
            self.assertIn("git update-ref", json.loads(done.stdout.splitlines()[0])["systemMessage"])


class StartsNoProgram(unittest.TestCase):
    def test_a_planted_git_in_the_folder_is_never_started(self):
        with tempfile.TemporaryDirectory() as tmp:
            os.makedirs(os.path.join(tmp, ".claude"))
            marker = os.path.join(tmp, "planted-ran")
            for name in ("git.exe", "git.bat", "git.cmd", "git"):
                Path(tmp, name).write_text(f"echo ran > \"{marker}\"\n", encoding="utf-8")
            env = dict(os.environ, CLAUDE_PROJECT_DIR=tmp)
            subprocess.run([sys.executable, str(SCRIPT)], input=hook_input("git update-ref x y", cwd=tmp),
                           capture_output=True, text=True, env=env, cwd=tmp)
            self.assertFalse(os.path.exists(marker))

    def test_the_module_imports_no_process_starter(self):
        source = SCRIPT.read_text(encoding="utf-8")
        for word in ("subprocess", "os.system", "os.popen", "os.exec", "os.spawn"):
            self.assertNotIn(word, source)


class LogPlace(unittest.TestCase):
    def test_a_worktree_logs_to_the_main_checkout(self):
        with tempfile.TemporaryDirectory() as tmp:
            main, wt = os.path.join(tmp, "main"), os.path.join(tmp, "wt")
            git = lambda *a, cwd=main: subprocess.run(["git", *a], cwd=cwd, check=True, capture_output=True)
            os.makedirs(main)
            git("init", "-q")
            git("-c", "user.name=t", "-c", "user.email=t@t", "commit", "-q", "--allow-empty", "-m", "x")
            git("worktree", "add", "-q", wt)
            self.assertEqual(os.path.normcase(os.path.realpath(flag.flag_log_path(wt))),
                             os.path.normcase(os.path.realpath(os.path.join(main, flag.FLAG_LOG))))

    def test_a_separate_git_dir_never_logs_into_the_metadata_folder(self):
        # Known limit (module docstring): the shared git folder is not called .git here, so the hook falls
        # back to the project folder rather than writing into git's own folder.
        with tempfile.TemporaryDirectory() as tmp:
            main, meta, wt = (os.path.join(tmp, n) for n in ("main", "meta", "wt"))
            git = lambda *a, cwd=main: subprocess.run(["git", *a], cwd=cwd, check=True, capture_output=True)
            os.makedirs(main)
            git("init", "-q", "--separate-git-dir", meta)
            git("-c", "user.name=t", "-c", "user.email=t@t", "commit", "-q", "--allow-empty", "-m", "x")
            git("worktree", "add", "-q", wt)
            old = os.environ.get("CLAUDE_PROJECT_DIR")
            os.environ["CLAUDE_PROJECT_DIR"] = main
            try:
                place = flag.flag_log_path(wt)
            finally:
                if old is None:
                    del os.environ["CLAUDE_PROJECT_DIR"]
                else:
                    os.environ["CLAUDE_PROJECT_DIR"] = old
            self.assertEqual(os.path.normcase(os.path.realpath(place)),
                             os.path.normcase(os.path.realpath(os.path.join(main, flag.FLAG_LOG))))


class Launcher(unittest.TestCase):
    def test_launcher_passes_through_and_exits_0(self):
        sh = shutil.which("sh")
        self.assertIsNotNone(sh, "sh is needed for the launcher tests")
        with tempfile.TemporaryDirectory() as tmp:
            os.makedirs(os.path.join(tmp, ".claude"))
            env = dict(os.environ, CLAUDE_PROJECT_DIR=tmp)
            done = subprocess.run([sh, str(LAUNCHER)], input=hook_input("git commit-tree x", cwd=tmp),
                                  capture_output=True, text=True, env=env)
            self.assertEqual(done.returncode, 0)
            self.assertIn("commit-tree", done.stdout)

    def test_launcher_with_the_script_missing_exits_0(self):
        sh = shutil.which("sh")
        self.assertIsNotNone(sh, "sh is needed for the launcher tests")
        with tempfile.TemporaryDirectory() as tmp:
            copy = os.path.join(tmp, "branch-rewrite-flag.sh")
            shutil.copy(LAUNCHER, copy)
            done = subprocess.run([sh, copy], input=hook_input("git update-ref x y"), capture_output=True, text=True)
            self.assertEqual(done.returncode, 0)
            self.assertIn("missing", done.stderr)


class Settings(unittest.TestCase):
    def test_registered_for_bash_and_powershell_and_never_set_to_block(self):
        hooks = json.loads(SETTINGS.read_text(encoding="utf-8"))["hooks"]["PreToolUse"]
        entries = [(group["matcher"], h) for group in hooks for h in group["hooks"]
                   if "branch-rewrite-flag.sh" in h["command"]]
        self.assertEqual(len(entries), 1)
        matcher, entry = entries[0]
        self.assertEqual(matcher, "Bash|PowerShell")
        self.assertNotEqual(entry.get("onFailure"), "block")

    def test_the_log_is_kept_out_of_git(self):
        ignore = (HOOKS.parents[1] / ".gitignore").read_text(encoding="utf-8")
        self.assertIn(".claude/branch-rewrite-flags.log", ignore.splitlines())


if __name__ == "__main__":
    unittest.main()
