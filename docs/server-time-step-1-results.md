# Server time, step 1: companions at rest, on Paper (results)

- **Status:** Tested. One measurement of twelve jobs, GitHub Actions run 52054883069 on 2026-12-27, of the commit
  `aaf8d8de` (pull request [#431](https://github.com/Tal-Kiraifayi/Project-Hallonia/pull/431)); the trial commit that
  ran it, `d491c794`, adds only the workflow. Design:
  [server-time-measurement-design.md](server-time-measurement-design.md), section 5. Part of issue
  [#24](https://github.com/Tal-Kiraifayi/Project-Hallonia/issues/24); nothing in
  [decision record 11](decisions/0011-tier-0-stays-own-code.md) is changed by it.

## Verdict

**Within** (question 4 of the design's section 4): at 25 companions the typical tick is **0.0838 to 0.1240 ms** longer
with our companions than without, against the mark of 2.5 ms (5% of a tick). The interval is the third lowest to the
third highest of twelve jobs: at least 96% sure for the median job, if the jobs are independent and alike. All four
counts were valid in 12 of 12 jobs; no block was invalid, no tick missing, no fault written.

## The four counts

Each figure is an interval over the twelve jobs, in ms. "Typical" is the whole tick with our tick less without;
"slow" is the 99th percentile of the time in our own ticks; "per companion" is the typical tick over the count. The
last two
columns are only shown, with no mark.

| Companions | Typical tick | Slow tick | Per companion | Mean own time | p99 whole tick, with less without |
|---|---|---|---|---|---|
| 1 | 0.0098 to 0.0417 | 0.0396 to 0.0490 | 0.0098 to 0.0417 | 0.0199 to 0.0350 | 0.0124 to 0.0380 |
| 25 | 0.0838 to 0.1240 | 0.1691 to 0.2225 | 0.0034 to 0.0050 | 0.1066 to 0.1587 | 0.1267 to 0.1711 |
| 50 | 0.1931 to 0.2606 | 0.2932 to 0.3998 | 0.0039 to 0.0052 | 0.1928 to 0.2835 | 0.2412 to 0.2955 |
| 100 | 0.3286 to 0.4061 | 0.5152 to 0.7239 | 0.0033 to 0.0041 | 0.3138 to 0.4992 | 0.3656 to 0.6950 |

Beside the table: the cost grows about in step with the count (3 to 5 microseconds for each companion at 25 to 100).
The server's whole tick without us had a median of 0.13 ms (1), 0.23 (25), 0.31 (50) and 0.50 ms (100) in these
jobs: the world is empty but for the arenas, so these are not a played server's figures. One tick in all the
"without" blocks
passed 50 ms (none with our tick); all ticks stay in.

## What the method showed

- **The clock test passed in every job:** the whole tick was longer by 4.99 to 5.03 ms for a wait of 5 ms.
- **Drift** (the first "without" block less the second), at 25: 0.0023 to 0.0507 ms, unsigned
  0.0127 to 0.0507 ms, against the limit of 0.5 ms.
- **Order and position of 25** (shown beside the verdict, nothing left out): by order, median 0.1025 ms for
  with-without-without-with and 0.1208 ms for the reverse; by position among the four counts, 0.1176, 0.0838, 0.1026 and
  0.1046 ms. The medians differ by 0.0183 ms by order and 0.0338 ms by position: no split (own limit 0.5 ms).
- **Both raw differences of each job** (with less without, in each half) are in the report; at 25 they run from 0.036 to
  0.156 ms.

## Conditions

- GitHub's `ubuntu-latest` machines, one new machine for each job; Paper 26.3 build 273, Java 25, 2 GB of heap, the AI
  loop not started, a new world of its own (`server-time`) with four arenas 96 blocks apart.
- At rest, noon with the time stopped, no mobs: each companion stands in one of the 5 by 5 cells round its owner, at
  most 2.83 blocks away, up to 25 for each owner (1, 1, 2 and 4 owners for 1, 25, 50 and 100 companions).
- 16 blocks of 600 ticks for each job, after 6,000 ticks of warm-up and then the clock test. Each job started with one
  of the four counts, the four starting counts going round three times in the twelve jobs (job 1: 1, 25, 50, 100; job
  2: 25, 50, 100, 1; and so on). The blocks ran with, without, without, with in odd jobs and the reverse in even jobs,
  but the other way round in jobs 5 to 8.

## What this does not say

- Nothing about companions that **move, search, fight or work**: only standing still. Steps 2 and 3 of the design.
- Nothing about **other machines**, a played server (players, a real world, other plugins, what clients are sent), the
  worst case or memory.
- Nothing about **NeoForge**, and nothing about the game's brain against our own code (step 4). So issue #24's "measured
  on both platforms" is not met, and record 11 stays as it was.

## How the report was made, and a fault in the workflow

The report is `spikes/server_time.py` of `aaf8d8de` run on the twelve files of the artifacts, after they were
downloaded. **The workflow's own verdict step did not do that:** it looked for `files/*/server-time.tsv`, and the
artifacts hold `files/*/server/server-time.tsv`, so it found nothing, printed the script's usage text and ended with
status 0: the job showed green without a verdict. The workflow template is mended (the path, and a step that fails when
it finds fewer files than jobs); the verdict above is not affected, since the script ran on all twelve files.

## The raw files

Twelve files of about 470 kB each, 5.7 MB together and 1.06 MB zipped. They are not kept in the repository, as the
other results are not: they are the run's artifacts, which GitHub keeps for **14 days from 2026-12-27**, so until about
2027-01-10, and the PO keeps a copy. The report from them is the table above.
