# BUG-108 Automated Tests

In `StalledIsStillPlayingTest`, on the real controller with an engine the test drives.

| Test | Asserts |
| --- | --- |
| `the button offers pause from the first press to a stall and after it` | while opening, playing and stalled |
| `paused in the middle of a stall it offers play, and stays paused` | pausing a stall works |
| `a dropped stream says it is reconnecting for as long as it waits` | the engine's *stopped* does not replace it |
| `a channel let go of in the background is not waiting for anything` | `stop()` still ends in *stopped* |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:core:media`, `:feature:player` and `:app-tv` in full.
The old code has no word for the first three, so they were not run against it.

The drawing itself is not tested. The playlist in the issue was not available, so that its stream stalls is
read from the code and not seen.
