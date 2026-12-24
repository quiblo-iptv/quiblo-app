# BUG-118 Automated Tests

| Test | Asserts |
| --- | --- |
| `CatalogueMergeTest` | what was there on the first day stays without a date and what arrives gets one; the same for films whose list failed to load on the first day |
| `RecentlyAddedQueryTest` | with merging on, copies are one place at the end of the list, and with it off they are as before |
| `ChannelRepositoryTest` | as before, with the new argument |

## Run result

2026-12-25: `:core:database` and `:core:data` **PASSED**, but for the 14 `MigrationTest` cases that fail on Windows
with and without this change and pass on CI.
