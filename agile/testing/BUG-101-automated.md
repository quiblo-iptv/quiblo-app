# BUG-101 Automated Tests

In `PausedStaysPausedTest`, on the real controller with an engine the test drives.

| Test | Asserts |
| --- | --- |
| `mending a dropped connection does not start a paused film` | prepared again, still paused |
| `a film that takes too long to open does not start once the viewer has gone` | the same before the first frame |
| `a film that was playing carries on after its connection is mended` | prepared again, still playing |
| `Try again plays` | a press of the button does start it |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:core:media` in full. The first two failed on the old
code.
