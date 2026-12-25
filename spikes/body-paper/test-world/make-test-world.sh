#!/usr/bin/env bash
# Builds the standard Hallonia test world in a Paper server folder, then checks that the town in it has a
# building and a villager for every profession.
#
#   bash make-test-world.sh <server folder> [world name] [port]
#
# The server must be stopped. A world of that name already in the folder is moved aside, never deleted.
# server.properties is put back as it was afterwards: the seed and the flat ground are kept by the world.
# It writes in the folder it is given, so it first asks ../check_server.py (known issue TD-24, TD-25): only a folder
# marked as a check server is let through, never one that holds the copy of a played world. One line says why not.
set -euo pipefail

HERE=$(cd "$(dirname "$0")" && pwd)
SERVER=${1:?usage: make-test-world.sh <server folder> [world name] [port]}
WORLD=${2:-demo}
PORT=${3:-}

# The town's layout follows from the seed and from where it is placed, so the seed is part of the standard.
SEED=20261204
PACK=hallonia_test_town
LOG=test-world-build.log
REPORT=test-world-report.txt
READY_TIMEOUT=180

python "$HERE/../check_server.py" "$SERVER" || exit 1

cd "$SERVER"
JAR=$(ls paper-*.jar | head -1)

if [ -e "$WORLD" ]; then
    ASIDE="$WORLD-before-$(date +%Y%m%d-%H%M%S)"
    mv "$WORLD" "$ASIDE"
    echo "moved the old world aside: $ASIDE"
fi

python "$HERE/town_datapack.py" "$WORLD/datapacks/$PACK"

cp server.properties server.properties.before-test-world
restore_properties() { mv -f server.properties.before-test-world server.properties; }
trap restore_properties EXIT
sed -i -e "s/^level-seed=.*/level-seed=$SEED/" \
       -e "s/^generate-structures=.*/generate-structures=false/" \
       -e 's/^level-type=.*/level-type=minecraft\\:flat/' server.properties

wait_until_ready() {
    local waited=0
    until grep -q 'Done (' "$LOG" 2>/dev/null; do
        sleep 1
        waited=$((waited + 1))
        if [ "$waited" -ge "$READY_TIMEOUT" ]; then
            echo "the server did not start in $READY_TIMEOUT seconds; see $SERVER/$LOG" >&2
            echo stop
            return
        fi
    done
}

# The lines of a function, typed at the console one by one so that each answer lands in the log.
console_lines() {
    grep -v '^#' "$WORLD/datapacks/$PACK/data/hallonia/function/town/$1.mcfunction"
}

check_commands() {
    python "$HERE/town_datapack.py" --trades | while read -r trade x z; do
        echo "execute positioned $x -60 $z run locate poi minecraft:$trade"
        echo "execute as @e[type=minecraft:villager,tag=hallonia_town,nbt={VillagerData:{profession:\"minecraft:$trade\"}},limit=1] run say TRADE $trade"
    done
    echo "execute positioned 0 -60 150 run locate poi minecraft:meeting"
    echo "execute positioned 0 -60 150 run locate poi minecraft:home"
    # The console's "Test passed" carries no name, so each test's result is stored under a name of its own
    # and read back: "yard_3 has 1 [hallonia_ask]". town_report.py reads those lines. The scores are removed
    # again, so the world keeps no trace of them.
    echo "scoreboard objectives add hallonia_ask dummy"
    echo "execute store result score villagers hallonia_ask if entity @e[type=minecraft:villager]"
    echo "scoreboard players get villagers hallonia_ask"
    # The golem has to be the town's: counted within 128 blocks of the town centre.
    echo "execute store result score iron_golems hallonia_ask positioned 0 -60 150 if entity @e[type=minecraft:iron_golem,distance=..128]"
    echo "scoreboard players get iron_golems hallonia_ask"
    python "$HERE/town_datapack.py" --yard | while IFS='|' read -r yard_test label name; do
        echo "execute store success score $name hallonia_ask ${yard_test#execute }"
        echo "scoreboard players get $name hallonia_ask"
    done
    # The world is new, so the objective is this script's own: nothing else can have made one of this name.
    echo "scoreboard objectives remove hallonia_ask"
}

: > "$LOG"
{
    wait_until_ready
    console_lines prepare
    sleep 15
    console_lines build
    check_commands
    console_lines release
    echo "save-all flush"
    sleep 5
    echo stop
} | java -Xmx2G -Dhallonia.spike.mode=demo -jar "$JAR" --nogui --world "$WORLD" ${PORT:+--port "$PORT"} > "$LOG" 2>&1

python "$HERE/town_report.py" "$LOG" | tee "$REPORT"
