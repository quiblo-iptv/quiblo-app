# BUG-078 Automated Tests

| Test | Asserts |
| --- | --- |
| `XtreamAccountHealthTest` `one panel's refusal says nothing about another` | the second panel is asked and answers; a second account on the first, typed differently, is still held back |
| `GuideRepositoryTest` `another source keeps its guide while one is refusing` | one stored, the other still blocked |
| `XtreamSourceTest` `a stored block survives a restart` | unchanged, and still passes for that panel |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:source:xtream` and `:core:data` in full. The
same fault was first shown on the code as it was before the change, by refreshing two panels in turn.

`DataStorePanelBlockStore` itself has no automated test, here or before. Step 4 of the sweep covers it.
