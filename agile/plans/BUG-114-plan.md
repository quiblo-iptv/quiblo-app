# BUG-114 Implementation Plan

## Approach

1. `PopularTitleDao.fetchedAt(kind)` takes the place of `oldestFetchedAt()`.
2. `refreshIfStale()` answers false when something was refused, and the worker turns that into a retry. No key
   and nothing stale are both *complete*: neither is a reason to wake up again.

## Files Touched

- `core/database/.../Daos.kt`, `core/data/.../PopularTitlesRepository.kt`, `feature/sync/.../PopularTitlesWorker.kt`
- `PopularTitlesRepositoryTest`, `SyncWorkersTest`
- `agile/items|plans|testing/BUG-114-*`, `CHANGELOG.md`

## Risks & Rollback

- While the service refuses, one more request each time Home is built. Rollback: revert the commit.
