# BUG-094 Automated Tests

Both in `TvSeasonsAfterReturningTest`, on the real screen with a series of three seasons, coming back from
the first episode of the third.

| Test | Asserts |
| --- | --- |
| `merging the seasons shows every episode` | episodes of the first and the last season are in the list |
| `newest first stays on the season that was open` | the episode just watched is still in the list |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:app-tv` in full. Both failed with the old lines
put back.
