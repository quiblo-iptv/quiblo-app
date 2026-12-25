# BUG-137 Automated Tests

- `MergedTitlesQueryTest`: titles in a hidden writing system are not counted, merged and not merged.
- `CategoryOrderTest`: hidden writing systems are left out of the counts, and not of the screen that edits.

`:core:database:testDebugUnitTest`, `:core:data:testDebugUnitTest` and detekt in both: **PASSED** on 2026-12-25.
