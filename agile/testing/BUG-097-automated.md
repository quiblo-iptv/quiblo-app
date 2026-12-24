# BUG-097 Automated Tests

In `TvLongListReturnTest`, on the real screens with sixty rows and the shell taken away in between.

| Test | Asserts |
| --- | --- |
| `Live comes back to the channel that was opened` | the thirty-first channel has the remote, the message is spent |
| `a merged catalogue comes back to the poster that was opened` | the third poster has it, the message is spent |
| `arriving at Live leaves the remote alone` | no message, no focus |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:app-tv` in full. With the cursor switched off, the
first two failed. That choosing a tab throws the message away is one line in `TvApp`, for the sweep.
