# BUG-135 Implementation Plan

## Approach

`CatalogueIndex.find` and `carried` in `feeds.ts` ask once more, with `titleIdentity` of the service's title, and take only
an entry with that very year.

## Files Touched

- `core/data/src/main/kotlin/dev/quiblo/core/data/CatalogueIndex.kt`
- `core/data/src/test/kotlin/dev/quiblo/core/data/CatalogueIndexTest.kt` (new)
- `web/src/core/feeds.ts`, `web/test/core/home.test.ts`
- `agile/items|plans|testing/BUG-135-*`, `CHANGELOG.md`

## Risks & Rollback

- None known. Rollback: revert the commit.
