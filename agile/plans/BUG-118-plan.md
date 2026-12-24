# BUG-118 Implementation Plan

## Approach

1. `ChannelDao.mergeForSource` dates a title when it is new and its kind was here already.
2. `observeLastInListOrder` takes `mergeDuplicates` and answers it as `observeRecentlyAdded` does.

No migration: the columns are the same and the wrong dates cannot be told from the right ones.

## Files Touched

- `core/database/.../dao/Daos.kt`, `core/data/.../ChannelRepository.kt`
- `CatalogueMergeTest`, `RecentlyAddedQueryTest`, `ChannelRepositoryTest`
- `agile/items|plans|testing/BUG-118-*`, `CHANGELOG.md`

## Risks & Rollback

- After the first real arrival the row holds that title alone, where it held fifteen from the end of the list.
  That is what the row says it is.
- Rollback: revert the commit.
