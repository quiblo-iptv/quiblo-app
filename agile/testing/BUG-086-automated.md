# BUG-086 Automated Tests

All in `SyncWorkersTest`.

| Test | Asserts |
| --- | --- |
| `an answer that will not change is not asked for again` | nine failures, beside a source that succeeds |
| `a provider in trouble is asked again, and not for ever` | the sixth attempt retries and the seventh does not |
| `one source that may yet answer is enough to try again` | a closed account beside one that timed out |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:feature:sync` in full. That WorkManager waits for
the next interval after a failure is its documented behaviour and is not tested here.
