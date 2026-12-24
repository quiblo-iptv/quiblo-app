# BUG-095 Automated Tests

In `SearchViewModelTest`.

| Test | Asserts |
| --- | --- |
| `the next profile does not open on the last one's search` | the term, the filters and **Include hidden** are gone |
| `editing the profile leaves the search alone` | a new name for the same id keeps the term |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:feature:browse` in full, and `:app-tv` compiles.
The old code was not run against these: it has no way to be told of a profile.
