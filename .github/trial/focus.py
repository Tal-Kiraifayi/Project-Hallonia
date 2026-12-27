# Trial only, for the first rehearsal of #439: makes the tested tree run the six real_player_ checks alone, and lets them
# tell more when one fails. Never part of a counted pass: "git checkout -- ." takes it off again.
# Usage: python3 focus.py <spikes/body-paper>   (--check: only that every edit fits)
import sys
from pathlib import Path

from faults import edited

SOURCES = "src/headless/java/dev/hallonia/spike/paper/"
ONLY_THE_SIX = (SOURCES + "Checks.java",
                "        List<Check> checks = new ArrayList<>();\n        checks.addAll(TargetingChecks.all());\n",
                "        if (true) {\n            return RealPlayerChecks.all();\n        }\n"
                "        List<Check> checks = new ArrayList<>();\n        checks.addAll(TargetingChecks.all());\n")
# The demo's two starts add two rows and a minute, and show nothing of a real player.
NO_DEMO_STARTS = ("build.gradle.kts", "    onlyIf { !reloadCheckAlone }\n", "    onlyIf { false }\n")
# Before the clean-up: the whole trace with its causes, and what the server then knows of the player.
TELL_OF_A_THROW = (SOURCES + "RealPlayerChecks.java",
                   "            Outcome outcome = ending.guarded(step);\n",
                   "            Outcome outcome = ending.guarded(() -> {\n"
                   "                try {\n"
                   "                    Outcome found = step.get();\n"
                   "                    if (found != null && !found.pass()) {\n"
                   "                        plugin().getLogger().warning(\"REHEARSAL|\" + id() + \"|\" + found.detail()"
                   " + \"|\" + RealPlayer.stateOf(login));\n"
                   "                    }\n"
                   "                    return found;\n"
                   "                } catch (RuntimeException | Error thrown) {\n"
                   "                    plugin().getLogger().log(java.util.logging.Level.SEVERE, \"REHEARSAL|\" + id()"
                   " + \"|threw|\"\n"
                   "                            + RealPlayer.stateOf(login), thrown);\n"
                   "                    throw thrown;\n"
                   "                }\n"
                   "            });\n")
STATE = (SOURCES + "RealPlayer.java",
         "    private static void takeOffTheServer(Login login, Object handle) {\n",
         "    static String stateOf(Login login) {\n"
         "        try {\n"
         "            Player online = Bukkit.getPlayer(login.id());\n"
         "            if (online == null) {\n"
         "                return \"not on the server; \" + leftOf(login);\n"
         "            }\n"
         "            Object connection = Inside.read(Inside.read(Inside.call(online, \"getHandle\"), \"connection\"),"
         " \"connection\");\n"
         "            return \"on the server at \" + online.getLocation() + \", dead \" + online.isDead()"
         " + \", valid \" + online.isValid()\n"
         "                    + \", connected \" + Inside.call(connection, \"isConnected\") + \", channel \"\n"
         "                    + Inside.read(connection, \"channel\") + \", disconnect \"\n"
         "                    + Inside.read(connection, \"disconnectionDetails\") + \", handled \"\n"
         "                    + Inside.read(connection, \"disconnectionHandled\") + \"; \" + leftOf(login);\n"
         "        } catch (RuntimeException untold) {\n"
         "            return \"state not readable: \" + untold;\n"
         "        }\n"
         "    }\n\n"
         "    private static void takeOffTheServer(Login login, Object handle) {\n")
EDITS = [ONLY_THE_SIX, NO_DEMO_STARTS, TELL_OF_A_THROW, STATE]


def main():
    root = Path(sys.argv[1]).resolve()
    new = edited(root, EDITS)
    if "--check" in sys.argv:
        print("every edit of the focus fits once")
        return
    for file, text in new.items():
        (root / file).write_text(text, encoding="utf-8", newline="\n")
    (root / "expected-results.tsv").write_text("total\t6\n", encoding="utf-8", newline="\n")


if __name__ == "__main__":
    main()
