# BUG-080 Implementation Plan

## Approach

The inner query of the merge condition repeats the outer query's conditions that can be true of one
listing and not of another. `observeCategoriesByKind` takes the profile, whose hidden categories decide
where a title is counted.

## Files Touched

- `core/database/.../dao/Daos.kt` (seven queries), `core/data/.../CategoryRepository.kt`
- `MergedTitlesQueryTest.kt`, `PagedBrowseMatchesUnpagedTest.kt`, `CategoryOrderTest.kt`
- `agile/items|plans|testing/BUG-080-*`, `CHANGELOG.md`

## Risks & Rollback

- The inner query now reads the row and not only its index. Measured, and small: see the test record.
- Rollback: revert the commit. No schema change.
