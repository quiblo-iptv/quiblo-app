# BUG-077 Automated Tests

All in `XtreamTitleDetailsTest`, which also asserts in every case that no season is listed twice.

| Test | Asserts |
| --- | --- |
| `a season with episodes is shown whether or not it is listed` | seasons 1 and 2, from a list that names only 1 |
| `a listed season with no number is not a second season 1` | one season |
| `an episode with an empty info block is an episode` | both episodes of two |
| `episodes sent as one list to a season are read` | by their own season, and by place where they name none |
| `a film whose info block is an empty list keeps its name` | the rest of the answer survives |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:source:xtream` in full. The first was first
written against the code as it was before the change, and failed there.
