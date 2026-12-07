"""Prints the values of named keys from a server.properties file, for keys on a fixed list only.

    python scripts/read_server_property.py <path to a server.properties> <key> [<key> ...]

The file also holds a generated secret, so this script is the one way an agent reads it: the shell
hook allows a command that names the file only when the command is a single call of this script.
It prints `key=value`, one line per key asked, in the order asked, and never any other line.

Exit codes: 0 printed; 2 a key asked for is not on the list (nothing is read from the file);
1 an allowed key is absent from the file, or the file cannot be read (nothing is printed).

Adding a key to PRINTABLE_KEYS changes what agents may read: it needs the project's review first.
"""

import argparse
import sys

PRINTABLE_KEYS = ("server-port", "server-ip", "level-name")

ABSENT = 1
REFUSED = 2


def main(argv):
    arguments = parse_arguments(argv)
    refused = [key for key in arguments.keys if key not in PRINTABLE_KEYS]
    if refused:
        print(f"Refused, not on the list of keys this script may print ({', '.join(PRINTABLE_KEYS)}): "
              f"{', '.join(refused)}. Nothing was read from the file.", file=sys.stderr)
        return REFUSED
    try:
        properties = read_properties(arguments.file)
    except OSError:
        print(f"Could not read {arguments.file}. Nothing was printed.", file=sys.stderr)
        return ABSENT
    absent = [key for key in arguments.keys if key not in properties]
    if absent:
        print(f"Nothing was printed; absent from the file: {', '.join(absent)}.", file=sys.stderr)
        return ABSENT
    for key in arguments.keys:
        print(f"{key}={properties[key]}")
    return 0


def parse_arguments(argv):
    parser = argparse.ArgumentParser(description="Print allowed keys from a server.properties file.")
    parser.add_argument("file", help="path to a server.properties file")
    parser.add_argument("keys", nargs="+", metavar="key", help=f"one of: {', '.join(PRINTABLE_KEYS)}")
    return parser.parse_args(argv)


def read_properties(path):
    """Keys and values of a `key=value` properties file. Comment lines (# or !) are skipped; a later key wins."""
    properties = {}
    with open(path, encoding="utf-8", errors="replace") as lines:
        for line in lines:
            stripped = line.strip()
            if not stripped or stripped.startswith(("#", "!")) or "=" not in stripped:
                continue
            key, value = stripped.split("=", 1)
            properties[key.strip()] = value.strip()
    return properties


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
