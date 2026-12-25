# BUG-113 Implementation Plan

## Approach

`observeRecentlyAdded` and `observeLastInListOrder` take the same two masks the browse queries take. A row whose
script has not been worked out yet is still let through and decided afterwards, as it is there. The copy that
stands for a merged film is chosen from those that can be shown.

## Files Touched

- `core/database/.../Daos.kt`, `core/data/.../ChannelRepository.kt`
- `RecentlyAddedQueryTest`, `MergedTitlesQueryTest`, `ChannelRepositoryTest`
- `agile/items|plans|testing/BUG-113-*`, `CHANGELOG.md`

## Risks & Rollback

- No schema change. Rollback: revert the commit.
