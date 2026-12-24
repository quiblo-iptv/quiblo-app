# BUG-103 Automated Tests

| Test | Asserts |
| --- | --- |
| `BrowseViewModelTest`: `removing a playlist takes its titles off the hero slider` | the new playlist's title is there, the old one's is not |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:feature:browse` in full. The new test failed on the old
code.
