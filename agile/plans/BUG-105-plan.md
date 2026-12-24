# BUG-105 Implementation Plan

## Approach

1. `HistoryEntry.isFinished` is the one place that decides, from the fraction already used for the bar on the
   tile. A film of unknown length is never finished: forgetting somebody's place is worse than a stale tile.
2. `WatchHistoryRepository.observeContinueWatching` is the row. It is separate from `observeHistory`, which
   suggestions still read whole. Finished films are taken out before the row is cut to twenty.
3. `resumePosition` and `observeResumePosition` answer 0 for something finished. The two queries behind them
   return the row and not only its position, because the length is needed to say so. No schema change.

## Files Touched

- `core/model/.../HistoryEntry.kt`, `core/data/.../WatchHistoryRepository.kt`, `core/database/.../Daos.kt`
- `feature/browse/.../BrowseViewModel.kt`
- `WatchHistoryRepositoryTest`, `BrowseViewModelTest`, `CatalogueMergeTest`
- `agile/items|plans|testing/BUG-105-*`, `CHANGELOG.md`

## Risks & Rollback

- A film with a long scene after 95% is started over if it is left there. *95%* is one constant.
- Rollback: revert the commit. Nothing stored changes.
