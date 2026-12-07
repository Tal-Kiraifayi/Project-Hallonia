---
name: start-companion-loop
description: Starts the AI loop that drives your Hallonia companion in Minecraft. Use when the owner asks to let the AI drive their companion, or to start Hallonia. It starts the companion-minion sub-agent in the background and leaves it running.
---

Start the `companion-minion` sub-agent of this plugin **in the background**, with this task: "Drive the companion: wait for events and answer each with one order, until the session ends."

Then tell the owner, in one line, that the loop is running and that they can talk to their companion in the game with `/companion ask <words>`.

Do not call the Hallonia tools yourself, and do not start a second loop while one is running. When the sub-agent ends, tell the owner in one line why: the game ended the session, or another loop took its place.
