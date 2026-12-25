# BUG-113 Automated Tests

| Test | Asserts |
| --- | --- |
| `RecentlyAddedQueryTest`: `titles in a hidden script do not take the places of the ones that can be read` | with three newer hidden films and a limit of two, two that can be read; the same for the undated list |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:core:data` in full and every query test of
`:core:database`. The old queries do not take the filter, so the test cannot be run against them.
