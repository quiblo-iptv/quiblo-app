# BUG-114 Automated Tests

| Test | Asserts |
| --- | --- |
| `PopularTitlesRepositoryTest`: `a list that was refused is asked for again, and the one that was answered is not` | two requests for series, none for films |
| `SyncWorkersTest`: `a refused fetch is a retry rather than a silence` | for a refusal, and for a lost connection |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:core:data` and `:feature:sync` in full. The first test is
about a query the old code did not have, so it was not run against it.
