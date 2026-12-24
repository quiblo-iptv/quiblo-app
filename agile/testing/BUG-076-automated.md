# BUG-076 Automated Tests

| Test | Asserts |
| --- | --- |
| `WatchHistoryRepositoryTest` `a series of two thousand episodes resumes where it was left` | every episode asked about, no query over the limit, the episode watched last wins from whichever batch |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:core:data` in full.

The crash itself was not reproduced: the tests' SQLite is newer than Android 11's. The limit is from
SQLite's documentation, and an Android 11 device is needed for step 2 of the sweep.
