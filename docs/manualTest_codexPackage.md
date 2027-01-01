# Manual test plan: the Codex package

What a person checks for story S0.3.1 of the [Epic 0 design](epic-0-proof-of-direction.md): the companion's AI runs in Codex with the package [`ai/codex`](../ai/codex/README.md). **None of these cases has been played, and Codex has not been started with the package.** The expected results come from the package's README, the [loop contract](epic-0-loop-contract.md) (section 4) and OpenAI's documentation, so where they describe Codex itself they are Hypothesis.

- **Covers:** which tool servers Codex finds; the question before each call; the loop in the background beside a chat; a request typed in the game; stopping; the game's limit of calls for a loop that does not end by itself; starting again.
- **Test rig:** the Paper body spike in demo mode on the test server, on a copy of a played world ([how to run it](../spikes/body-paper/README.md#visual-demo)), with an unmodded client. The companion is called "Ranger". The `ai-loop` settings are at their defaults unless a case says otherwise.
- **Caller:** the Codex command line on the server's machine, with a copy of the package and an empty home of its own, as the README's "Install" says. Whoever drives the client and Codex is "a tester". Codex uses the tester's own plan: it is started only with the owner's word, and closed at the end.
- **Does not cover:** the editor extension and the desktop app; removing the package; which order the AI should choose (the evaluation, S0.2.6).
- **Naming:** `docs/manualTest_<testname>.md`; this one is `codexPackage`.

## Where it stands

| Result | Cases |
|---|---|
| Not run | 7 |
| **Total** | **7** |

## Cases

Every case after CX-01 starts with the player in the world, Ranger beside them on `follow`, and Codex open in the copy, as CX-01 leaves it. Where Codex asks before a call of a `hallonia` tool, the tester allows that one call, unless the case says otherwise. Record for each: the commit, the version Codex gives, the times, and every question Codex asked.

| ID | Set-up | Steps | Expected | Result |
|---|---|---|---|---|
| CX-01 | The server running with its AI endpoint on. A fresh copy of the package and an empty folder for the home, both outside any Git repository. | 1. Start Codex in the copy with the empty folder as `CODEX_HOME`, as the README says. 2. Sign in if asked, and trust the folder. 3. Type `/mcp`. | Step 3: `hallonia` is listed with its four tools, `wait_for_event`, `give_order`, `get_status` and `stop`, and no other server is listed. If one is, stop here: the other cases are not played. | Not run |
| CX-02 | The copy as it came: `default_tools_approval_mode = "prompt"`. No AI attached. | 1. Type `$companion`. 2. Allow the first three calls one by one. 3. Leave the next question unanswered, type nothing in the game, and watch the chat and Ranger for 4 minutes. 4. Type `/companion come`. | Step 2: Codex asks before each call and names the tool; no call goes through without an answer. Step 3: about two minutes after the last call the game's chat shows once "Ranger's AI has gone. They keep their last order."; about 200 seconds after it Ranger leaves, with one line that says so. Step 4: Ranger is back beside you with their pack. | Not run |
| CX-03 | No AI attached. | 1. Type `$companion`, and read Codex's answer. 2. While the loop runs, ask Codex in the same chat "What is 12 times 12?". 3. Type `$companion` again. | Step 1: one line says that the companion's AI is running and that you talk to your companion with `/companion ask <words>`, and the message box takes text again while the loop goes on. Step 2: Codex answers 144 and the loop is not ended by it: no gone line comes in the next 3 minutes. Step 3: no second loop is started. | Not run |
| CX-04 | The loop running, as CX-03 leaves it. | 1. In the game, type `/companion ask stay here while I look around`. 2. Walk 15 blocks away. 3. Type `/companion ask come with me`. 4. Walk on. | Step 2: within 2 minutes of the request Ranger stays where they are. Step 4: within 2 minutes of the second request Ranger comes after you. "No AI is attached to Ranger." is not shown. Codex's chat stays free of the sub-agent's own talk. | Not run |
| CX-05 | The loop running. | 1. In Codex, type `$companion stop`. 2. Watch the game's chat for 2 minutes and 10 seconds. 3. Type `/companion ask come here`. 4. Type `/companion follow` and walk a few blocks. | Step 1: one line says that the AI has stopped, and Codex asks for no further call. Step 2: the gone line comes once, no later than about 121 seconds after the stop. Step 3: "No AI is attached to Ranger." Step 4: Ranger follows at once. | Not run |
| CX-06 | **Needs the game's limit of calls (loop contract, N16; branch `feat/loop-limit`): not playable on a build without it.** In the server's settings `ai-loop.calls-per-loop: 50` and `ai-loop.wait-seconds: 5`, and the server restarted; in the copy `default_tools_approval_mode = "approve"`, and Codex restarted. This stands in for a stuck loop: nothing ends it but the game. | 1. Type `$companion`, note the time, and type `/companion hold` in the game. 2. Type nothing more, in the game or in Codex, for 15 minutes. 3. Look at Codex, and at Ranger. 4. Put the three settings back. | Step 2: the gone line comes once, no sooner than 4 minutes after the start. Step 3: Codex has said in one line that the game ended the session, and makes no more calls. Ranger is still there on `hold`, also more than 200 seconds after the gone line. | Not run |
| CX-07 | The loop ended by CX-05 or CX-06, the server not restarted since (after CX-06: before its step 4). | 1. Type `$companion` within a minute of the end. 2. In the game, type `/companion ask come with me`, and walk 15 blocks. 3. Play on for 3 minutes. | Step 1: the one line of CX-03. Step 2: within 2 minutes Ranger comes after you. Step 3: the new loop is not ended in that time. No restart of the server or of Codex was needed; if one was, write down which. | Not run |
