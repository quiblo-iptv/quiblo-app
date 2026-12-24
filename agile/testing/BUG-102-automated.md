# BUG-102 Automated Tests

| Test | Asserts |
| --- | --- |
| `SeekIsShownAtOnceTest`: `three quick skips are three skips` | 10, 20 and 30 seconds, with no time between |
| `SeekIsShownAtOnceTest`: `a skip past the end is shown at the end` | the position stays inside the film |
| `SeekBarTest`: `dragging asks for one place, where the finger lifted` | no seek during a drag, one after it |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:core:media`, `:feature:player` and `:app-tv` in full.
The first two failed on the old code. The third is about a part that did not exist.
