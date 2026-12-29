# Which JAR holds what, read from the JARs themselves; no server.
# Usage: python3 jars.py pair <spikes/body-paper>               the JARs in build/libs (built before with the tasks jar and checksJar)
#        python3 jars.py installed <spikes/body-paper> checks   the one JAR in server/plugins can run the checks
#        python3 jars.py installed <spikes/body-paper> owners   it is the one a server owner installs
# A commit whose build makes no JAR for the checks alone has one JAR, which holds them: the old way, and accepted.
import re, sys, zipfile
from pathlib import Path

OWNERS_JAR = "hallonia-body-spike.jar"
CHECKS_JAR = "hallonia-body-spike-checks.jar"
OWNERS_START = "dev.hallonia.spike.paper.CompanionPlugin"
CHECKS_START = "dev.hallonia.spike.paper.SpikePlugin"
# The class that runs the checks: without it a server started with mode "checks" would run nothing and never stop.
CHECKS_RUN = "dev/hallonia/spike/paper/SpikeRun"


def stop(why):
    sys.exit(f"::error::{why}")


def makes_two(root):
    return CHECKS_JAR in (root / "build.gradle.kts").read_text(encoding="utf-8")


def built(root, name):
    jar = root / "build/libs" / name
    if not jar.is_file():
        stop(f"build/libs/{name} is missing" + (": there is no JAR to run the checks with" if name == CHECKS_JAR else ""))
    return jar


def opened(jar):
    """The JAR's start class and its classes, each by the name of its source file's class."""
    with zipfile.ZipFile(jar) as entries:
        names = entries.namelist()
        if "plugin.yml" not in names:
            stop(f"{jar.name} holds no plugin.yml")
        start = re.search(r"^main: *(\S+)", entries.read("plugin.yml").decode("utf-8"), re.M)
    classes = {name[:-len(".class")].split("$")[0] for name in names if name.endswith(".class")}
    return start and start.group(1), classes


def sources(folder):
    """The classes of a source folder, from its file names: this project has one top-level class a file."""
    found = {path.relative_to(folder).with_suffix("").as_posix() for path in folder.rglob("*.java")}
    if not found:
        stop(f"no source files in {folder.name}, so nothing to compare a JAR with")
    return found


def require_checks(jar):
    start, classes = opened(jar)
    if start != CHECKS_START or not {CHECKS_RUN, CHECKS_START.replace(".", "/")} <= classes:
        stop(f"{jar.name} can't run the checks (it starts {start}): a server with it would start nothing and never stop")


def require_owners(jar):
    start, classes = opened(jar)
    if start != OWNERS_START or OWNERS_START.replace(".", "/") not in classes or CHECKS_RUN in classes:
        stop(f"{jar.name} is not the JAR a server owner installs (it starts {start})")


def pair(root):
    if not makes_two(root):
        require_checks(built(root, OWNERS_JAR))
        print("this commit builds one JAR, which holds the checks: the old way")
        return
    owners, checks = built(root, OWNERS_JAR), built(root, CHECKS_JAR)
    require_owners(owners)
    require_checks(checks)
    _, held = opened(owners)
    allowed = sources(root / "src/main/java") | sources(root / "../../core/src/main/java")
    of_tests = sources(root / "src/headless/java") | sources(root / "src/test/java") | sources(root / "../../core/src/test/java")
    if held & of_tests or held - allowed:
        stop(f"{OWNERS_JAR} holds classes that are not the plugin's: {sorted((held & of_tests) | (held - allowed))[:10]}")
    _, held_by_checks = opened(checks)
    missing = (held | sources(root / "src/headless/java")) - held_by_checks
    # A source file can have no class of its own only if it is package-info.
    missing = {name for name in missing if not name.endswith("package-info")}
    if missing:
        stop(f"{CHECKS_JAR} lacks classes: {sorted(missing)[:10]}")
    print(f"{OWNERS_JAR}: starts {OWNERS_START}, {len(held)} classes, none of the {len(of_tests)} of the checks and tests")
    print(f"{CHECKS_JAR}: starts {CHECKS_START}, {len(held_by_checks)} classes, the owner's and the checks'")


def installed(root, whose):
    found = sorted((root / "server/plugins").glob("*.jar"))
    if [jar.name for jar in found] != [OWNERS_JAR]:
        stop(f"server/plugins must hold {OWNERS_JAR} and no other JAR, but holds {[jar.name for jar in found]}")
    two = makes_two(root)
    if two:
        source = built(root, CHECKS_JAR if whose == "checks" else OWNERS_JAR)
        if source.read_bytes() != found[0].read_bytes():
            stop(f"the JAR in server/plugins is not build/libs/{source.name}")
    (require_checks if whose == "checks" else require_owners)(found[0])
    print(f"server/plugins holds the {whose}' JAR, from {'a build of two JARs' if two else 'a build of one JAR: the old way'}")


def main(args):
    if len(args) == 2 and args[0] == "pair":
        pair(Path(args[1]).resolve())
    elif len(args) == 3 and args[0] == "installed" and args[2] in ("checks", "owners"):
        installed(Path(args[1]).resolve(), args[2])
    else:
        sys.exit("usage: jars.py pair <spikes/body-paper> | jars.py installed <spikes/body-paper> checks|owners")


if __name__ == "__main__":
    main(sys.argv[1:])
