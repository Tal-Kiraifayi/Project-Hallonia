"""A refused server folder keeps its earlier jar where it is, also when the run goes on after the failure (--continue).

Runs Gradle (no server is started) against a folder that is not a check server's: the guard (check_server.py) refuses
it, and the removal of the earlier jars (earlier_jars.py) must then not happen. Hallonia's own rule (TD-24).
"""
import subprocess
import tempfile
import unittest
from pathlib import Path

HERE = Path(__file__).parent
OLD_JAR = "hallonia-body-spike.jar"


class RefusedFolderKeepsItsJarsTest(unittest.TestCase):
    def run_install(self, task):
        with tempfile.TemporaryDirectory() as folder:
            server = Path(folder) / "server"
            (server / "plugins").mkdir(parents=True)
            (server / "plugins" / OLD_JAR).write_text("earlier", encoding="utf-8")
            done = subprocess.run([str(HERE / "gradlew.bat"), "--no-daemon", "--continue", task,
                                   f"-PserverDir={server}"], cwd=HERE, capture_output=True, text=True)
            self.assertNotEqual(done.returncode, 0, done.stdout[-1500:])
            self.assertTrue((server / "plugins" / OLD_JAR).exists(), "the earlier jar was moved from a refused folder")
            self.assertFalse((server / "earlier-plugins").exists())

    def test_the_checks_install(self):
        self.run_install("installPluginForChecks")

    def test_the_normal_start_install(self):
        self.run_install("installPluginForNormalStart")


if __name__ == "__main__":
    unittest.main()
