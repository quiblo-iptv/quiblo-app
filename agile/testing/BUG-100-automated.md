# BUG-100 Automated Tests

In `PlayerResumeWriteTest`.

| Test | Asserts |
| --- | --- |
| `a player put back carries on from where the viewer was` | the saved place beats the one it was opened with |
| `a player put back with nothing saved starts where it was asked to` | no saved place, no change |
| `a new press of play starts where it was asked to` | **Start from beginning** still does |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:feature:player` in full, and `:app-tv` compiles.
That the screen saves its flag through a closed process is for the sweep.
