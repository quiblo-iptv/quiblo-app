# BUG-073 Automated Tests

| Test | Asserts |
| --- | --- |
| `PerSourceHistoryMigrationTest` `a resume point stays with the account it was made on` | the row keeps its source, position and title |
| `PerSourceHistoryMigrationTest` `one that names no account is kept for all of them` | a row from before version 8 is found from either account |
| `PerSourceHistoryMigrationTest` `a picked subtitle goes where its title was watched` | placed by the resume point, and on every account where there is none |
| `PerSourceHistoryMigrationTest` `how a series is laid out is what it was, on every account` | the arrangement is copied to each |
| `PerSourceHistoryMigrationTest` `the tables come out as a new installation's` | columns, keys and indices equal to schema 27's |
| `CatalogueMergeTest` `a favourite and a resume point survive it` | also that another account does not see the position |
| `SubtitleRepositoryTest` `nor does the same number on another account` | no subtitle offered there, and removing one leaves the other |
| `SubtitleRepositoryTest` `a copy under an older name is replaced rather than left behind` | the old file is deleted |
| `ChannelRepositoryTest` `series 12 of one account is not series 12 of the next` | the second account's own details |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:core:data`, `:feature:player`, `:feature:vod`,
`:feature:series` and `:feature:browse` in full, and `:core:database` except the 14 cases of
`MigrationTest`, which cannot run on Windows. **Room's own validation of 26 to 27 is therefore still
to be seen on CI.** The comparison with a new installation's tables did run, and passed.

`series 12 of one account is not series 12 of the next` was first written against the code as it was
before the change, and failed there.
