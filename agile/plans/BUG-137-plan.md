# BUG-137 Implementation Plan

## Approach

`observeCategoriesByKind` takes `hiddenMask` and `unknownMask` as the other queries do, also for the copy that stands for a
merged title. `CategoryRepository` gives it the hidden scripts for browsing and none for editing.

## Files Touched

- `core/database/src/main/kotlin/dev/quiblo/core/database/dao/Daos.kt`
- `core/data/src/main/kotlin/dev/quiblo/core/data/CategoryRepository.kt`, `di/DataModule.kt`
- `MergedTitlesQueryTest.kt`, `CategoryOrderTest.kt`, `MergeLeavesChannelsAloneTest.kt`
- `agile/items|plans|testing/BUG-137-*`, `CHANGELOG.md`

## Risks & Rollback

- No change of the schema. Rollback: revert the commit.
