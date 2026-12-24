# BUG-079 Automated Tests

All in `SubtitleFailureTest`.

| Test | Asserts |
| --- | --- |
| `a subtitle that will not load does, once, while it is showing` | `BUG-045` still holds |
| `the stream's own failures do not` | network, HTTP, container and decoder failures leave subtitles on |
| `a fault that names no stream is given the benefit of the doubt` | an internal engine fault still drops them |
| `a failure is a subtitle's when it carries that subtitle's error` | found anywhere in the chain, and by identity |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:core:media` and `:feature:player` in full.

No engine runs in these tests, so the hand-over of the error between the policy and the player was read
in the engine's own code (Media3 1.10.1) and not executed. The sweep is what runs it.
