"""Refuses a shell command that names a secret file.

A Claude Code PreToolUse hook for the Bash and PowerShell tools, started by secret-file-guard.sh.
It reads the hook input (JSON) on standard input. When the command names a secret file it exits 2
with one line on standard error, which Claude Code shows as the reason for the block; otherwise it
exits 0 with no output. It never prints the command or anything read from a file.

Only file names are judged: each word of the command, split at whitespace and shell punctuation,
is cut to the part after its last slash or backslash and looked up in RULE_TABLE.

A name split by quotes or an escape (`.en''v`, `.e\\nv`, a PowerShell backtick) is also checked
with the quotes and escapes taken out.

Out of scope: commands that print the environment or a credential (`env`, `printenv`,
`Get-ChildItem Env:`, `gh auth token`). Credentials are kept out of the agent's environment instead
(secrets standard, section 6); this guard judges file names only.

Known limits: a wildcard (`.env*`) or a program that opens a file the command does not name is not
caught; this guard supplements keeping secrets out of reach and does not replace it. An ending
alone, with nothing before its dot (a field called `.key` in a query), names no file and is
allowed when it stands bare; with a folder in front it is a path and is refused. A longer word that
ends in a listed ending is refused even when it is not a file (a property of an object in a
one-line script, a path inside a filter): such text goes in a file, and the command passes the file.
"""

import json
import os
import re
import sys
from dataclasses import dataclass
from pathlib import Path

ALLOWED = 0
REFUSED = 2  # Claude Code blocks a PreToolUse tool call on exit code 2 (hooks reference, "Exit code 2").


@dataclass(frozen=True)
class Row:
    """One row of the rule table. Names are lower case; a file name is lowered before it is compared.

    `names` and `prefixes` are kept apart because the file-tool deny rules give them different reach:
    an exact name is denied anywhere on the machine, a prefix in the project tree only.
    """
    number: int
    description: str
    names: tuple = ()
    names_after_folder: tuple = ()  # as `names`, but only with a folder part in front (the bare word may be prose)
    prefixes: tuple = ()
    suffixes: tuple = ()
    except_suffixes: tuple = ()

    def matches(self, name, has_folder):
        if name.endswith(self.except_suffixes):
            return False
        return (name in self.names
                or (has_folder and name in self.names_after_folder)
                or name.startswith(self.prefixes)
                or self.ends_in_a_suffix(name, has_folder))

    def ends_in_a_suffix(self, name, has_folder):
        """True when `name` ends in a suffix with a name or a folder part before it: a suffix standing bare names no file."""
        return any(name.endswith(suffix) and (len(name) > len(suffix) or has_folder) for suffix in self.suffixes)


RULE_TABLE = (
    Row(1, "an environment file: .env, or a name starting .env.",
        names=(".env",), prefixes=(".env.",), except_suffixes=(".example", ".sample", ".template")),
    Row(2, "a private key: a name ending .pem or .key, or starting id_rsa, id_ed25519 or id_ecdsa",
        names=("id_rsa", "id_ed25519", "id_ecdsa"), prefixes=("id_rsa", "id_ed25519", "id_ecdsa"),
        suffixes=(".pem", ".key"), except_suffixes=(".pub",)),
    Row(3, "a key store: a name ending .p12, .pfx, .jks or .keystore",
        suffixes=(".p12", ".pfx", ".jks", ".keystore")),
    Row(4, "a game server's properties file: server.properties, or a name starting server.properties.",
        names=("server.properties",), prefixes=("server.properties.",)),
    Row(5, "a credential store: credentials, credentials.json, .netrc, .npmrc or .git-credentials",
        names=("credentials.json", ".netrc", ".npmrc", ".git-credentials"), names_after_folder=("credentials",)),
)

# The one way to read this row's non-secret keys: a single call of the tracked reader script.
READER_ROW = 4
READER = Path(__file__).resolve().parents[2] / "scripts" / "read_server_property.py"
INTERPRETERS = ("python", "python3", "py", "python.exe", "python3.exe", "py.exe")
JOINERS = (";", "|", "&", "`", "$(", "<", ">", "\n", "\r")  # "|" and "&" also catch "||" and "&&"

WORD_BREAKS = re.compile(r"""[\s"'`;|&<>(){}=,:]+""")
FOLDER_BREAK = re.compile(r"[/\\]")

UNREADABLE = "Refused: the shell command could not be read from the hook input, so it is not allowed."


class UnreadableInput(Exception):
    pass


def refusal_for(command, cwd):
    """The one-line reason to refuse `command`, or None when it names no secret file."""
    reader_call = is_one_reader_call(command, cwd)
    for word in words_of(command):
        row = row_for(word)
        if row is None or (reader_call and row.number == READER_ROW):
            continue
        return (f"Refused: this command names a secret file (row {row.number}, {row.description}). "
                "A message that must name such a file is passed by file, not on the command line.")
    return None


# A backslash is taken out only inside a word (a letter, digit, `_` or `-` before it), as in the bash
# escape `.e\nv`. After a dot, a slash or at the start of a word it is a Windows path separator
# (`.\env.json`, `C:\repo`), which is how PowerShell reads it on this platform; those are judged by
# the as-written view, which cuts at separators. So a bash escape right after a dot (`\.\e\nv`) is
# a known limit.
QUOTES_AND_ESCAPES = re.compile(r"""["'`]|(?<=[A-Za-z0-9_-])\\(?=[A-Za-z0-9._-])""")


def words_of(command):
    """The words of the command as written, and again with quotes and escapes taken out.

    A shell joins `.en''v`, `".e"nv`, `.e\\nv` and the PowerShell form `.e`nv` into one name; the
    second view sees that name, so splitting a name with empty quotes or an escape does not hide it.
    """
    as_written = [word for word in WORD_BREAKS.split(command) if word]
    unquoted = [word for word in WORD_BREAKS.split(QUOTES_AND_ESCAPES.sub("", command)) if word]
    return as_written + unquoted


def row_for(word):
    word = word.rstrip("/\\")  # a trailing separator (`.env/`, a sed expression's `name/`) must not hide the name
    name = FOLDER_BREAK.split(word)[-1].lower()
    if not name:
        return None
    has_folder = len(name) < len(word)
    return next((row for row in RULE_TABLE if row.matches(name, has_folder)), None)


def is_one_reader_call(command, cwd):
    """True when the whole command is `<python> <the tracked reader> <arguments>` and nothing else."""
    text = command.strip()
    if any(joiner in text for joiner in JOINERS):
        return False
    words = text.split()
    if len(words) < 2 or words[0] not in INTERPRETERS:
        return False
    return same_file(Path(cwd, words[1]), READER)


def same_file(one, other):
    return os.path.normcase(os.path.realpath(one)) == os.path.normcase(os.path.realpath(other))


def read_hook_input(raw):
    """The command and working folder from the hook input; UnreadableInput if there is no command."""
    try:
        hook = json.loads(raw)
    except ValueError as error:
        raise UnreadableInput from error
    tool_input = hook.get("tool_input") if isinstance(hook, dict) else None
    command = tool_input.get("command") if isinstance(tool_input, dict) else None
    if not isinstance(command, str):
        raise UnreadableInput
    cwd = hook.get("cwd")
    return command, cwd if isinstance(cwd, str) else os.getcwd()


def main():
    try:
        command, cwd = read_hook_input(sys.stdin.buffer.read())
    except UnreadableInput:
        print(UNREADABLE, file=sys.stderr)
        return REFUSED
    reason = refusal_for(command, cwd)
    if reason is None:
        return ALLOWED
    print(reason, file=sys.stderr)
    return REFUSED


if __name__ == "__main__":
    try:
        sys.exit(main())
    except Exception:  # a guard that fails must not let the command through, even on a client without onFailure
        print("Refused: the secret file guard failed while checking this command.", file=sys.stderr)
        sys.exit(REFUSED)
