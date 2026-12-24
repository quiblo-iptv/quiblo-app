# BUG-128 Automated Tests

| Test | Asserts |
| --- | --- |
| `TvResultsRowEndsTest` | Right and Left stop at the ends of two results; Up still leaves them |

## Run result

2026-12-25: `:app-tv` in full and detekt **PASSED**; the first test fails without the change. Seen on the Android TV
16 emulator before and after.
