# BUG-098 Automated Tests

In `TvTextFieldCursorTest`, on the real field, opened with the remote.

| Test | Asserts |
| --- | --- |
| `typing carries on after what is there` | new text is at the end |
| `the cursor can still be walked back into the text` | one press of Left, then two letters in order |
| `a field emptied from outside starts again` | clearing during an edit still works |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:app-tv` in full. The first two failed on the old
code.
