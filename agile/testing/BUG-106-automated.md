# BUG-106 Automated Tests

| Test | Asserts |
| --- | --- |
| `PlayerOffersPanelSubtitlesTest`: `choosing one while the film is still opening keeps the place it is opening at` | the film is prepared again at the same moment |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:feature:player` in full. The new test failed on the
old code. Attaching and removing a file use the same function and have no test of their own.
