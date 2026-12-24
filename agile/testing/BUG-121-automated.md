# BUG-121 Automated Tests

| Test | Asserts |
| --- | --- |
| `TvProfileFocusTest` | focus on *Add profile* with nobody there, on the first person when they arrive, and the tiles on one line |

## Run result

2026-12-25: the first and the last fail without the fix. `:app-tv` in full and detekt **PASSED**. Seen on the
Android TV 16 emulator before and after.
