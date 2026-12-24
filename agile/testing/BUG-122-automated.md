# BUG-122 Automated Tests

| Test | Asserts |
| --- | --- |
| `TvHomeClearOfTheBarTest` | without a slider the first heading starts below the end of the bar, whatever the bar's height becomes |

## Run result

2026-12-25: `:app-tv` in full and detekt **PASSED**. Seen on the Android TV 16 emulator before and after, also
after going down to the row and up to the bar again.
