# BUG-105 Automated Tests

In `WatchHistoryRepositoryTest`.

| Test | Asserts |
| --- | --- |
| `a film watched to its credits is not one to carry on with` | it leaves the row and stays in the history; half-watched films, films of unknown length and series stay |
| `finished films do not take the places of what is unfinished` | thirty finished films do not push out the one left halfway |
| `playing a finished film again starts it over` | both ways of asking for the place answer 0, and answer the place for one left halfway |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:core:model`, `:core:data`, `:feature:browse`,
`:feature:vod`, `:feature:player`, `:feature:series`, and `:core:database` except the `MigrationTest` cases that
cannot run on Windows and fail without this change too. The first two tests are about a question the old code
did not have.
