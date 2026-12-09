"""Fails when the versions main builds against differ from the declaration in verified-versions.json.

Usage: python spikes/verified_versions.py .

The argument is the repository's root. The declaration, verified-versions.json there, is compared with:
- the Paper API in spikes/body-paper/build.gradle.kts, io.papermc.paper:paper-api:<version>.build.<build>-<channel>:
  its version, its build and its channel;
- the server jar, paper-<version>-<build>.jar, named in a comment of that build file and in the Paper spike's README
  step "Put `paper-<version>-<build>.jar` in `server/`";
- api-version in spikes/body-paper/src/main/resources/plugin.yml;
- neoforge.version in spikes/body-neoforge/gradle.properties;
- the version that the "minecraft" dependency's versionRange starts at, in the NeoForge mod file;
- the table under "## Verified versions" in README.md: the Minecraft, Paper and NeoForge versions, and each
  platform's status.
It also fails when a field the declaration needs is missing or empty, or a platform's status is not one of the two
words in REQUIRED below, which also lists what each status needs, or when the declaration's Paper version is not its
Minecraft version.

Comment lines in the build file, the properties file, plugin.yml and the mod file are not read, so an old value
quoted or commented out there does not count; the build file's server jar is the one thing read from a comment.

Each difference is printed as one line.
Exit status: 0 all match; 1 at least one difference or missing field; 2 a file is missing, the declaration is not
valid JSON, or a version could not be found in a build file, so nothing was compared.
"""
import json
import pathlib
import re
import sys
import tomllib

DECLARATION = 'verified-versions.json'
PAPER_BUILD = 'spikes/body-paper/build.gradle.kts'
PAPER_README = 'spikes/body-paper/README.md'
PLUGIN_FILE = 'spikes/body-paper/src/main/resources/plugin.yml'
NEOFORGE_PROPERTIES = 'spikes/body-neoforge/gradle.properties'
MOD_FILE = 'spikes/body-neoforge/src/main/resources/META-INF/neoforge.mods.toml'
README = 'README.md'
README_SECTION = '## Verified versions'

# What a platform's declaration needs, by its status. Hallonia's own rule: "verified" rests on five runs of the full
# checks, a played case and the owner's go, so it names the runs and the cases; "built, not verified" says plainly
# what there is instead.
REQUIRED = {
    'verified': ('version', 'checks.commit', 'checks.full_runs', 'checks.as_expected',
                 'checks.summary_line', 'checks.total', 'checks.passed', 'checks.known_gaps', 'played_cases'),
    'built, not verified': ('version', 'built_by', 'checks.total', 'checks.last_recorded_run', 'checks.summary_line',
                            'checks.last_recorded_result.passed', 'checks.last_recorded_result.of',
                            'checks.last_recorded_result.known_gaps_failed',
                            'checks.last_recorded_result.either_way_failed',
                            'checks.last_recorded_result.either_way_passed', 'five_run_record', 'played_cases',
                            'since_last_run'),
}
# A platform declared verified lists its played cases, each with these fields.
PLAYED_CASE = ('id', 'document', 'result', 'commit', 'played_on')
PAPER_ONLY = ('build', 'channel', 'api_version')
PLATFORMS = ('paper', 'neoforge')
# Fields of the declaration as a whole: the Minecraft version both platforms build against, and the day this
# declaration was written.
TOP_LEVEL = ('minecraft', 'declared_on')

PAPER_API = re.compile(r'"io\.papermc\.paper:paper-api:(?P<version>[^"]+?)\.build\.(?P<build>\d+)-(?P<channel>[^"]+)"')
# White space before the key and around "=" is skipped, as java.util.Properties.load does (its Javadoc: "Any white
# space after the key is skipped; if the first non-white space character after the key is '=' or ':', then it is
# ignored and any white space characters after it are also skipped"; white space there is space, \t and \f). Gradle
# reads gradle.properties with it. A ":" or a bare space as the separator is not read: such a file stops the script.
NEOFORGE_VERSION = re.compile(r'^[ \t\f]*neoforge\.version[ \t\f]*=[ \t\f]*(.*)$', re.MULTILINE)
# What starts a comment line in each file, its first non-blank characters. Kotlin: "//" (the Kotlin grammar's line
# comment). Properties: "#" or "!" (java.util.Properties.load). YAML: "#" (YAML 1.2, comments). The TOML mod file
# needs none: tomllib leaves comments out, as the TOML 1.0.0 spec says.
KOTLIN_COMMENT = ('//',)
PROPERTIES_COMMENT = ('#', '!')
YAML_COMMENT = ('#',)
# A top-level key, so at the start of its line; its value bare or in single or double quotes.
PLUGIN_API_VERSION = re.compile(r'''^api-version:\s*(['"]?)([^'"\s]+)\1\s*$''', re.MULTILINE)
RANGE_START = re.compile(r'^[\[(]([^,\])]+)')
# The server jar as Paper's downloads name it, paper-<version>-<build>.jar (the Paper spike's README, "How to run",
# step 1: paper-26.3-273.jar from papermc.io). The build file names it in a comment only.
SERVER_JAR_IN_A_COMMENT = re.compile(r'^\s*//.*?\bserver/(paper-[^\s/]+?\.jar)', re.MULTILINE)
SERVER_JAR_STEP = re.compile(r'Put `(paper-[^`\s]+\.jar)` in `server/`')
SERVER_JAR_STEP_SHOWN = 'Put `paper-....jar` in `server/`'
DIFFERENCE = 1
NOTHING_TO_COMPARE = 2


class NothingToCompare(Exception):
    """A file is missing or a value cannot be found in it, so no comparison can be made."""


def field(data, path):
    """The value at a dotted path such as 'paper.checks.commit', or None when any part of it is not there."""
    for key in path.split('.'):
        if not isinstance(data, dict) or key not in data:
            return None
        data = data[key]
    return data


def is_missing(value):
    """None, an empty text or an empty list. A number, 0 included, is not missing."""
    return value is None or value == '' or value == []


def read_text(root, name):
    path = root / name
    if not path.is_file():
        raise NothingToCompare(f'{name}: no such file, so nothing was compared')
    return path.read_text(encoding='utf-8')


def read_declaration(root):
    try:
        return json.loads(read_text(root, DECLARATION))
    except json.JSONDecodeError as error:
        raise NothingToCompare(f'{DECLARATION}: not valid JSON ({error}), so nothing was compared') from error


def found_once(found, where, what):
    """The one thing found; when there are none or several, nothing can be compared."""
    if len(found) != 1:
        raise NothingToCompare(f'{where}: {what} found {len(found)} times, not once')
    return found[0]


def live_lines(text, comment_starts):
    """The text without its comment lines, so an old value quoted or commented out in one is not read."""
    return '\n'.join(line for line in text.splitlines() if not line.lstrip().startswith(comment_starts))


def paper_api(root):
    """{'version': ..., 'build': ..., 'channel': ...} from the Paper build file's one paper-api coordinate."""
    text = live_lines(read_text(root, PAPER_BUILD), KOTLIN_COMMENT)
    found = [match.groupdict() for match in PAPER_API.finditer(text)]
    return found_once(found, PAPER_BUILD, 'the paper-api coordinate')


def server_jar_in_build_file(root):
    """paper-26.3-273.jar from the build file's comment "The version is the server's own: server/paper-26.3-273.jar."""
    found = SERVER_JAR_IN_A_COMMENT.findall(read_text(root, PAPER_BUILD))
    return found_once(found, PAPER_BUILD, 'the server jar in a comment')


def server_jar_in_paper_readme(root):
    """paper-26.3-273.jar from the Paper spike README's step "Put `paper-26.3-273.jar` in `server/`"."""
    found = SERVER_JAR_STEP.findall(read_text(root, PAPER_README))
    return found_once(found, PAPER_README, f'the server jar in "{SERVER_JAR_STEP_SHOWN}"')


def plugin_api_version(root):
    """The api-version the Paper plugin file declares: 26.3 for api-version: '26.3'."""
    found = PLUGIN_API_VERSION.findall(live_lines(read_text(root, PLUGIN_FILE), YAML_COMMENT))
    return found_once(found, PLUGIN_FILE, 'api-version')[1]


def neoforge_version(root):
    found = NEOFORGE_VERSION.findall(live_lines(read_text(root, NEOFORGE_PROPERTIES), PROPERTIES_COMMENT))
    return found_once(found, NEOFORGE_PROPERTIES, 'neoforge.version').strip()


def minecraft_range_start(root):
    """The version the mod file's "minecraft" dependency range starts at: 26.3 for "[26.3,26.4)"."""
    try:
        mod_file = tomllib.loads(read_text(root, MOD_FILE))
    except tomllib.TOMLDecodeError as error:
        raise NothingToCompare(f'{MOD_FILE}: not valid TOML ({error})') from error
    ranges = [dependency.get('versionRange', '')
              for dependencies in mod_file.get('dependencies', {}).values()
              for dependency in dependencies if dependency.get('modId') == 'minecraft']
    starts = [RANGE_START.match(text) for text in ranges]
    if len(starts) != 1 or starts[0] is None:
        raise NothingToCompare(f'{MOD_FILE}: no single "minecraft" dependency with a versionRange')
    return starts[0].group(1).strip()


def missing_fields(declared):
    """'verified-versions.json: <path> is missing' for each field the declaration needs and has not got."""
    found = []
    # The declaration as a whole: what it is about, and the day it was written.
    for key in TOP_LEVEL:
        if is_missing(field(declared, key)):
            found.append(f'{DECLARATION}: {key} is missing')
    for platform in PLATFORMS:
        status = field(declared, f'{platform}.status')
        if not isinstance(status, str) or status not in REQUIRED:
            found.append(f'{DECLARATION}: {platform}.status is {json.dumps(status)}, not one of '
                         + ', '.join(json.dumps(word) for word in REQUIRED))
            continue
        needed = REQUIRED[status] + (PAPER_ONLY if platform == 'paper' else ())
        found.extend(f'{DECLARATION}: {platform}.{path} is missing'
                     for path in needed if is_missing(field(declared, f'{platform}.{path}')))
        if status == 'verified':
            found.extend(played_case_gaps(platform, field(declared, f'{platform}.played_cases')))
    return found


def played_case_gaps(platform, cases):
    """What a verified platform's list of played cases lacks. Missing altogether is reported with the other fields."""
    if is_missing(cases):
        return []
    if not isinstance(cases, list):
        return [f'{DECLARATION}: {platform}.played_cases is not a list of cases']
    return [f'{DECLARATION}: {platform}.played_cases[{index}].{key} is missing'
            for index, case in enumerate(cases) for key in PLAYED_CASE if is_missing(field(case, key))]


def compared(where, what, found, declared):
    """One difference line, or none when the declaration is missing the value (already reported) or agrees."""
    if is_missing(declared) or str(found) == str(declared):
        return []
    return [f'{where}: {what} {found}, the declaration says {declared}']


def declared_server_jar(declared):
    """paper-<version>-<build>.jar from the declaration, or None when it lacks either (reported as missing)."""
    version, build = field(declared, 'paper.version'), field(declared, 'paper.build')
    return None if is_missing(version) or is_missing(build) else f'paper-{version}-{build}.jar'


def paper_named_for_minecraft(declared):
    """A Paper version is the Minecraft version it runs (Paper 26.3 downloads Mojang's 26.3 server jar: the Paper
    spike's README, "How to run", step 2), so the declaration's two must be the same."""
    paper, minecraft = field(declared, 'paper.version'), field(declared, 'minecraft')
    if is_missing(paper) or is_missing(minecraft) or str(paper) == str(minecraft):
        return []
    return [f'{DECLARATION}: paper.version {paper}, the declaration says minecraft {minecraft}']


def build_file_differences(root, declared):
    paper = paper_api(root)
    server_jar = declared_server_jar(declared)
    return (compared(PAPER_BUILD, 'Paper API version', paper['version'], field(declared, 'paper.version'))
            + compared(PAPER_BUILD, 'Paper API build', paper['build'], field(declared, 'paper.build'))
            + compared(PAPER_BUILD, 'Paper API channel', paper['channel'], field(declared, 'paper.channel'))
            + compared(PAPER_BUILD, 'server jar', server_jar_in_build_file(root), server_jar)
            + compared(PAPER_README, 'server jar', server_jar_in_paper_readme(root), server_jar)
            + compared(PLUGIN_FILE, 'api-version', plugin_api_version(root), field(declared, 'paper.api_version'))
            + compared(NEOFORGE_PROPERTIES, 'neoforge.version', neoforge_version(root),
                       field(declared, 'neoforge.version'))
            + compared(MOD_FILE, 'minecraft range starts at', minecraft_range_start(root),
                       field(declared, 'minecraft')))


def readme_rows(text):
    """{first cell: [cells]} for the table rows under the README's section, or None when there is no section."""
    lines = text.splitlines()
    if README_SECTION not in lines:
        return None
    rows = {}
    for line in lines[lines.index(README_SECTION) + 1:]:
        if line.startswith('## '):
            break
        if line.startswith('|'):
            cells = [cell.strip() for cell in line.strip().strip('|').split('|')]
            rows[cells[0]] = cells
    return rows


def shown_in_readme(declared):
    """(row, column, what the README must show there) for every value the README's table shows. What the declaration
    is missing is None, and is not compared: it is reported as missing already."""
    parts = [field(declared, f'paper.{key}') for key in ('version', 'build', 'channel')]
    paper = None if any(is_missing(part) for part in parts) else '{}, build {}, {}'.format(*parts)
    return (('Minecraft: Java Edition', 1, field(declared, 'minecraft')),
            ('Paper', 1, paper),
            ('Paper', 2, field(declared, 'paper.status')),
            ('NeoForge', 1, field(declared, 'neoforge.version')),
            ('NeoForge', 2, field(declared, 'neoforge.status')))


def readme_differences(root, declared):
    rows = readme_rows(read_text(root, README))
    if rows is None:
        return [f'{README}: no section "{README_SECTION}"']
    found = []
    for row, column, expected in shown_in_readme(declared):
        cells = rows.get(row)
        if is_missing(expected):
            continue
        if cells is None:
            found.append(f'{README}: no {row} row under "{README_SECTION}"')
        elif len(cells) <= column or cells[column] != str(expected):
            shown = cells[column] if len(cells) > column else 'nothing'
            found.append(f'{README}: {row} shows {shown}, the declaration says {expected}')
    return list(dict.fromkeys(found))


def main(argv):
    if len(argv) != 2:
        print(__doc__.splitlines()[2], file=sys.stderr)
        return NOTHING_TO_COMPARE
    root = pathlib.Path(argv[1])
    try:
        declared = read_declaration(root)
        found = (missing_fields(declared) + paper_named_for_minecraft(declared) + build_file_differences(root, declared)
                 + readme_differences(root, declared))
    except NothingToCompare as error:
        print(error, file=sys.stderr)
        return NOTHING_TO_COMPARE
    for line in found:
        print(line)
    print(f'{len(found)} difference(s) from {DECLARATION}', file=sys.stderr)
    return DIFFERENCE if found else 0


if __name__ == '__main__':
    sys.exit(main(sys.argv))
