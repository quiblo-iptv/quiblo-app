# BUG-136 Automated Tests

`BackupRepositoryTest`:

- two accounts on one panel are two sources, each with its own favourites and format
- a file from an older version is still read

The first fails without the change. `:core:data:testDebugUnitTest` and `:core:data:detekt`: **PASSED** on 2026-12-25.
