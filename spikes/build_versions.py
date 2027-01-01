"""Fails when the builds would run on different Gradle or Java versions.

Usage: python spikes/build_versions.py .

The argument is the repository's root. Six places are read and compared:
- the Gradle version in the distributionUrl of the two wrappers, spikes/body-paper and spikes/body-neoforge
  (gradle/wrapper/gradle-wrapper.properties);
- the Java toolchain, JavaLanguageVersion.of(<n>), in the three builds: the Paper spike, the NeoForge spike and the
  core (core/ has no wrapper: it is built by the build that includes it, with that build's Gradle);
- every java-version of the CI workflow, .github/workflows/checks.yml, which is the Java the builds start with.
The shared core story (docs/shared-core-story.md, section 3 and criterion 11) asks that the two wrappers name one
Gradle version and the builds one Java version. This compares the builds with each other; verified_versions.py
compares them with the declaration of Minecraft, Paper and NeoForge versions, a different question.

Not compared: the wrappers' distributionSha256Sum, and any Java version file (none is used here).

Comment lines are not read, so an old value quoted or commented out does not count.

Exit status: 0 all agree; 1 a difference, each kind printed as one line naming every file and its value; 2 a file is
missing, or a value is not found or found more than once on live lines of a build file or wrapper, so nothing was
compared.
"""
import pathlib
import re
import sys

WRAPPERS = ('spikes/body-paper/gradle/wrapper/gradle-wrapper.properties',
            'spikes/body-neoforge/gradle/wrapper/gradle-wrapper.properties')
BUILDS = ('spikes/body-paper/build.gradle.kts', 'spikes/body-neoforge/build.gradle.kts', 'core/build.gradle.kts')
WORKFLOW = '.github/workflows/checks.yml'

GRADLE = re.compile(r'^[ \t\f]*distributionUrl[ \t\f]*=.*/gradle-([0-9][^/]*?)-(?:bin|all)\.zip[ \t\f]*$', re.MULTILINE)
JAVA = re.compile(r'JavaLanguageVersion\.of\((\d+)\)')
WORKFLOW_JAVA = re.compile(r'''^\s*java-version:\s*(['"]?)([^'"\s#]+)\1''', re.MULTILINE)
# What starts a comment line, its first non-blank characters: "//" in Kotlin, "#" or "!" in a properties file,
# "#" in YAML.
COMMENT = {'.kts': ('//',), '.properties': ('#', '!'), '.yml': ('#',)}


class Unreadable(Exception):
    pass


def live_lines(path):
    """The file's text without its comment lines."""
    leads = COMMENT[path.suffix]
    return '\n'.join(line for line in path.read_text(encoding='utf-8').splitlines()
                     if not line.lstrip().startswith(leads))


def one_value(root, name, pattern, group=1):
    path = root / name
    if not path.is_file():
        raise Unreadable(f'{name}: no such file')
    found = [match.group(group) for match in pattern.finditer(live_lines(path))]
    if len(found) != 1:
        raise Unreadable(f'{name}: expected one value, found {len(found)}')
    return found[0]


def workflow_values(root):
    path = root / WORKFLOW
    if not path.is_file():
        raise Unreadable(f'{WORKFLOW}: no such file')
    found = [match.group(2) for match in WORKFLOW_JAVA.finditer(live_lines(path))]
    if not found:
        raise Unreadable(f'{WORKFLOW}: no java-version found')
    return found


def difference(kind, values):
    """One line naming every place and its value, or None if they all agree."""
    if len({value for _, value in values}) == 1:
        return None
    return f'{kind} differs: ' + ', '.join(f'{name} {value}' for name, value in values)


def main(argv):
    if len(argv) != 2:
        print(__doc__.strip().splitlines()[2], file=sys.stderr)
        return 2
    root = pathlib.Path(argv[1])
    try:
        gradle = [(name, one_value(root, name, GRADLE)) for name in WRAPPERS]
        java = [(name, one_value(root, name, JAVA)) for name in BUILDS]
        # Each different java-version of the workflow once, in the order they come.
        java += [(WORKFLOW, value) for value in dict.fromkeys(workflow_values(root))]
    except Unreadable as problem:
        print(f'not compared: {problem}', file=sys.stderr)
        return 2
    lines = [line for line in (difference('Gradle', gradle), difference('Java', java)) if line]
    if lines:
        print('\n'.join(lines))
        return 1
    print(f'Gradle {gradle[0][1]} in both wrappers; Java {java[0][1]} in the three builds and the workflow')
    return 0


if __name__ == '__main__':
    sys.exit(main(sys.argv))
