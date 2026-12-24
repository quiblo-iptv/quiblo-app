# BUG-088 Implementation Plan

## Approach

`ChannelLogoRepository` remembers when a download failed, in memory, and answers from what it holds until
fifteen minutes after. `IptvOrgClient` rethrows a cancellation instead of answering null.

## Files Touched

- `core/data/.../ChannelLogoRepository.kt`, `…/ChannelLogoRepositoryTest.kt` (new)
- `source/iptvorg/.../IptvOrgClient.kt`, `…/IptvOrgTest.kt`
- `agile/items|plans|testing/BUG-088-*`, `CHANGELOG.md`

## Risks & Rollback

- A connection that comes back within the quarter of an hour is not used for logos until it is over.
- Rollback: revert the commit.
