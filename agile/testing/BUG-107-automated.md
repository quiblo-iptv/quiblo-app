# BUG-107 Automated Tests

In `BrowseViewModelTest`.

| Test | Asserts |
| --- | --- |
| `a chosen category that goes away stops filtering` | when it is hidden, and when categories are merged |
| `the next profile does not open on the last one's choices` | category and search text are cleared |
| `the next profile's Home is worked out for them` | the slider holds their titles, and suggestions are asked for again |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:feature:browse` and `:app` in full, and `:app-tv` compiles.
All three failed with the change taken out.
