#!/usr/bin/env bash
# Compiles the spike plugin against the API libraries only (not the server jar), so any use of
# server internals fails the build. Run from Git Bash after the Paper jar has extracted its libraries.
set -euo pipefail
cd "$(dirname "$0")"
CP=$(find server/libraries -name '*.jar' | paste -sd ';')
rm -rf build && mkdir -p build/classes
javac --release 25 -Xlint:-options -d build/classes -cp "$CP" $(find src -name '*.java')
jar --create --file server/plugins/hallonia-body-spike.jar -C build/classes . -C resources plugin.yml
echo "built server/plugins/hallonia-body-spike.jar"
