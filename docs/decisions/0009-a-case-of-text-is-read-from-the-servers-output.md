# 9. A played case whose expected result is wholly text is read from the server's output

- **Status:** Confirmed. The owner, 2026-12-13: "We want to make as little manual verification as possible unless it has a material outcome that requires it." and "Yes, no screen for text (Recommended)". Everything below that goes beyond those words is this record's own wording.
- **Standard:** this project's own Proof rule ([CLAUDE.md](../../CLAUDE.md), "Proof"; the same text in [AGENTS.md](../../AGENTS.md)): "Behaviour a player sees has manual cases in `docs/manualTest_<name>.md`, run on a test server in a copy of a played world."
- **Disposition:** **Deviate**, for one class of manual case: a played case whose expected result is wholly text, lines in chat or lines in the server's log. Every other case keeps the rule.

## Context

Some manual cases judge nothing but words: the line a command answers with, or the line the server writes to its log. The first is SES-13 in the [body test plan](../manualTest_companionBody.md), the grammar of four chat lines (known issue HAL-DEF-6). Playing such a case means a tester in a game client, a copy of a played world and a sitting, to read a line that the server built and sent as it is.

## Why the rule does not fit here

The rule asks for a person in a client because a client shows what a check cannot see: movement, looks, how a screen behaves. A line of text is not one of those. The server builds it and sends it unchanged, and the headless checks read the same text in their results file, word for word: a check types the command as a player would and reads the line the server sent that player. A tester reading it again on a screen adds a sitting and nothing the case judges.

## Decision

A case of this class is not played in a client. Its result is read from the server's own output: a check's detail in the results file of a full run, or the server's log. A unit test's output does not count, because it is not the server's. The evidence must show what the case judges: for a line, the line as it was sent to the player; for the absence or the order of lines, a check over every line that player was sent; a line the game itself writes is read from the server's log. The result names the run, its commit, and which output line showed which expected line, and says that it was read from the server's output, never that it was seen in a client. An expected line that no check's detail shows yet is first given one in a check, and a check whose assertion changes for it is seen failing first.

## What it does not cover

Anything judged by eyes: how a companion moves, how they or a screen look, and how play feels. A case that mixes text with any of those is played as before, the text included.

## The risk accepted

A line could read right in the output and wrong on a client's screen: by its colour, by how it wraps, or by a character the client draws differently. A result read from the output would not show that.

## Revisit when

Such a difference between the output and a client's screen is ever seen. Then the cases of this class are played again, and this record is reviewed.

## Consequences

- A case of this class says in its note that its result was read from the server's output, and points here.
- The counts of the test plan count such a result as any other.
- The rules for keeping the test plan carry this exception.
