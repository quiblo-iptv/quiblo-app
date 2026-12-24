# BUG-104 Automated Tests

In `StreamThatEndsTest`, on the real controller with an engine the test drives.

| Test | Asserts |
| --- | --- |
| `a channel the server closes is opened again` | *Reconnecting*, then prepared again at the live edge |
| `a channel that keeps ending at once is given up on` | three more attempts, then an error |
| `a channel closed every few minutes is always opened again` | nine times, and each is a first attempt |
| `a film that finishes stays finished, and Play starts it over` | no reconnection; Play goes to 0:00; the screen may go off |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:core:media`, `:feature:player` and `:app-tv` in full.
All four failed on the old code.

That the screen does go off is not tested. It is a window flag, and the sweep covers it.
