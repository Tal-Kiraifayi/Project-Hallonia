# 16. The decision log keeps every file by default

- **Status:** Confirmed: the owner, on a button, typed, 2027-01-01: "I'd like to do number 2, but I worry that there
  might be a buffer overflow bug if we make the books too large. Is there a limit where the game has issues with books
  beyond a certain length?" Number 2 was "Everything for good": "Places and your words stay too. Less private." The
  question is answered in the [Book of Life's design](../book-of-life-design.md), section 6. Built for Paper, not run
  yet: the default is 0, and the log is on in every start.
- **Standard:** storage limitation, GDPR article 5(1)(e): personal data is kept no longer than its purpose needs.
- **Disposition:** Deviate.

## Context

The [loop contract](../epic-0-loop-contract.md), section 5, deleted day files older than `ai-loop.log-days`, 30 by
default (Proposed then). The Book of Life is drawn from this log and is to hold a companion's whole life. The log holds
player IDs, the times of visits, positions, and what owners asked the AI.

## Decision (Confirmed)

The default of `ai-loop.log-days` becomes 0: every file is kept. Whoever runs the server can still set a number of days.

## Consequences

- **Why the standard doesn't fit as it is:** the diary's purpose has no end date, and a limit would cut a companion's
  history.
- **Size (estimate):** about 6 MB a year for one busy player without the AI, about 50 MB with it.
- **Risk:** the log says for good when each player played and where they stood. It stays on that server, and version 1
  is for the owner's own server first (`H-04`).
- **Built with it:** the [install page](../install.md#what-the-log-keeps-about-your-players) tells whoever runs a
  server what is kept, how to set a limit, how to remove one person's lines, and to tell their players.
- **Look again** before a version for shared servers.

## Alternatives

- **Delete after a number of days,** as before. Not chosen by the owner.
