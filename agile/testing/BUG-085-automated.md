# BUG-085 Automated Tests

All in `LocalFileContentFetcherTest`.

| Test | Asserts |
| --- | --- |
| `reading a picked file asks to go on reading it` | the call, with read access and nothing more |
| `a file whose app grants nothing lasting is still read` | the refusal does not fail the read |
| `a file that is no longer readable is reported as that` | as before |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:core:data` in full. The first failed before the
change. The system's side of it needs a device: steps 2 and 3 of the sweep.
