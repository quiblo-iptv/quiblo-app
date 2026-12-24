# BUG-110 Automated Tests

In `FavouritesListTest`, which draws the real screen from the real view model.

| Test | Asserts |
| --- | --- |
| `with nothing kept yet it says how to keep something` | the sentence is on the screen |
| `with something kept it shows that instead` | the film is, and the sentence is not |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:feature:browse` and `:app-tv` in full. The first failed on
the old code.
