---
# Written by ai/render_codex_package.py from ai/claude-code/skills/companion/SKILL.md. Change that file, then run the script.
name: companion
description: Starts or stops the AI that drives your Hallonia companion in Minecraft. Use it to start the loop (the companion-minion sub-agent, in the background) or, when the owner says stop, to stop it.
---

**To start** (the owner runs `$companion`, or asks to start their companion's AI): if one runs already, start no second one. Otherwise call the Hallonia tool `stop` once, so that the game counts the new loop's calls from the start, and then start the `companion-minion` sub-agent **in the background**, without waiting for it to finish, with this task: "Drive the companion: wait for events and answer each with one order, until the session ends." Then tell the owner, in one line, that the companion's AI is running and that they talk to their companion in the game with `/companion ask <words>`.

**To stop** (the owner says stop, or runs `$companion stop`): stop the running `companion-minion` sub-agent, and tell the owner in one line that it has stopped. Closing the app stops it too.

Do not call the Hallonia tools yourself, but for that one `stop` before a start. When the sub-agent ends by itself, tell the owner in one line why: the game ended the session, another loop took its place, or it ended for another reason. If the game ended the session or it ended for another reason, say also that `$companion` starts it again, and that if the new one ends at once too, they should wait two minutes and start it once more. Do not continue a sub-agent that ended by sending it a message: the owner starts it again.
