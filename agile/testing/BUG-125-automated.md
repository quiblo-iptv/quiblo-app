# BUG-125 Automated Tests

| Test | Asserts |
| --- | --- |
| `TvBarShowsItsFocusTest` | the bar that has just been put on the screen looks different with the remote and without it |

The test asks for the focus while the old bar is being taken away, which is what Android was seen to do.

## Run result

2026-12-25: `:app-tv` in full and detekt **PASSED**; the new test fails without the change. Seen on the Android TV 16
emulator before and after.
