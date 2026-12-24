# BUG-109 Automated Tests

In `GestureStartsFromHereTest`.

| Test | Asserts |
| --- | --- |
| `a swipe after the volume keys starts from what the keys left` | a small swipe from silence stays quiet |
| `the first touch on the brightness starts from the screen as it is` | a fifth of the way up is read as a fifth |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:feature:player` in full. Both failed on the old code.
