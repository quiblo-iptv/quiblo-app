# BUG-075 Automated Tests

| Test | Asserts |
| --- | --- |
| `CatalogueMergeTest` `every quality of a channel gets its new address` | three listings of one key, all renewed, on the rows they had |
| `CatalogueMergeTest` `a key the provider lists twice is two rows, and then stays put` | the new listing is added, the first keeps its row, a second merge writes nothing. Replaces the test of the folding |
| `CatalogueMergeTest` `a quality the provider stops listing goes, and the others stay` | one row removed |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:core:database` except the 14 cases of
`MigrationTest`, which cannot run on Windows. The first two rows were first written against the code as
it was before the change, and failed there.
