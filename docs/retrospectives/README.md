# Retrospectives

One file per day on which the team was reviewed, named by date: `YYYY-MM-DD.md` (ISO 8601, so the files sort by date and the newest is last). Entries inside a file are appended in time order and never rewritten; a correction is a new entry that names the one it corrects.

## Entry format

```
## E<n> · <type> · <title>

- **Author:** who wrote it
- **Sprint:** the Sprint it belongs to, or "none"
- **Covers / Asked by:** what was reviewed, or the owner's request in their words
- **Led to:** Kaizen lessons, decisions or pull requests it caused

### Findings        | ID | Finding | Label |
### Recommendations | ID | Recommendation | Why | Deferred path and its risk |
### Actions         | ID | Action | Owner | Status |
```

- **Types:** `review` (the review session's assessment), `retro` (the Sprint Retrospective), `design` (a change to how the team works), `incident` (something went wrong and what was learned).
- **IDs:** `E<n>.F<n>` for findings, `E<n>.R<n>` for recommendations, `E<n>.A<n>` for actions. Across files, prefix the date: `2026-12-05.E1.A1`.
- **Labels:** Fact, Estimate (with the method), Hypothesis.
- **Statuses for actions:** Open, Done (with the commit or pull request), Dropped (with the reason).
- **Carrying forward:** each new file's first entry lists every action still Open from earlier files, by full ID, with its current status. That makes the newest file the whole open list.
- **Public repository:** no personal data, local paths, private world or people's names, transcripts or secrets. Counts taken from transcripts are fine; their text is not.

## Paging through the history

```powershell
# Newest file
Get-ChildItem docs/retrospectives/2*.md | Select-Object -Last 1
# Every entry heading, across all days
Select-String -Path docs/retrospectives/2*.md -Pattern '^## E'
# Every action still open
Select-String -Path docs/retrospectives/2*.md -Pattern '^\| \S+\.A\d+ .*\| Open'
```

The same patterns work with `grep -n` in Git Bash.
