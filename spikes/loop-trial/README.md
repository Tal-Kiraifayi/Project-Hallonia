# Loop trial: does Claude Code take a plain http tool server on a loopback address?

A throwaway trial for the [loop contract](../../docs/epic-0-loop-contract.md), criterion 7. It is not the product's endpoint, it touches neither the body spike nor the test server, and it holds no secret, token or key.

`trial_server.py` is the smallest MCP tool server that answers the question: one POST endpoint on the Streamable HTTP transport, JSON answers, no event stream, two tools (`trial_ping` answers at once; `trial_wait` answers after the seconds it is given, at most 120). It writes one line per POST, GET or DELETE it answers: the method and path, the RPC method names, the status, selected headers and the names of the others, but not the tool arguments, so a trial shows which requests the app sent, not the arguments it gave the tools. Python 3 standard library only.

## Steps, as run on 2026-12-07

Everything runs in folders made for the trial, outside any project. The user-level settings file is not changed; the one entry the trial adds to the app's own state (the "user" way) is removed again at the end. Run the app with nothing of an outer session in its environment.

1. Start the server, once on the IPv4 loopback and once on the IPv6 one:

   ```
   python trial_server.py --host 127.0.0.1 --port 25610 --log requests-v4.log
   python trial_server.py --host ::1 --port 25611 --log requests-v6.log
   ```

2. **Added by the user.** In an empty folder: `claude mcp add --transport http loop-trial http://127.0.0.1:25610/mcp` (the default "local" scope: this user, this folder), and the same for `http://localhost:25610/mcp` and `http://[::1]:25611/mcp` under other names. Check each with `claude mcp get <name>`, call each tool once in a headless run (`claude -p ... --allowedTools mcp__<name>__trial_ping`), then `claude mcp remove <name> -s local`.

3. **Added by a project file.** In another empty folder, a `.mcp.json` naming the server, and `.claude/settings.json` with `"enabledMcpjsonServers": ["loop-trial"]` and an allow rule for the tool. Call the tool in a headless run, first with only the project's allow rule, then with `--allowedTools`.

4. **Added by a plugin.** A plugin folder with `.claude-plugin/plugin.json` and a `.mcp.json` naming the server; a second plugin whose URL takes the port from `${user_config.port}` with a default. Load each for one run with `claude -p ... --plugin-dir <folder>`, so nothing is installed. Check each first with `claude plugin validate <folder>`.

5. **Both client runtimes.** Repeat one call with the environment variable `MCP_SDK_GENERATION` set to `v1`, then `v2`.

6. **A server that is not running.** A project file naming a port nothing listens on; read the server's status in a headless run.

7. **Time limits.** A project file naming the same server twice, once with no `timeout` and once with `"timeout": 90000`. Call `trial_wait` for 45 seconds and for 70 seconds through the first, and for 70 seconds through the second. Then a third plugin whose server entry carries `"timeout": 90000`, loaded for one run, and `trial_wait` for 70 seconds through it.

The request logs the server writes stay local: `.gitignore` here keeps them out of the repository.

The results are in the contract, section 7.
