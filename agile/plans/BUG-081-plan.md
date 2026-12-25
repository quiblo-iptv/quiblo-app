# BUG-081 Implementation Plan

## Approach

1. `cleanedForSearch` strips a listed tag instead of any capitals, and answers nothing when what remains
   of a title in another script is not a name. `titleIdentity` is built on it and follows.
2. `TitleOpinionRepository` and `suggestionKey` fall back to the title itself.
3. `iptvOrgMatchKey` keeps lower-case letters, letters of scripts without case, and digits.
4. `MediaKind.isMergeable` is asked wherever the merge setting is applied to a kind.

## Files Touched

- `source/tmdb/.../TitleCleanup.kt`, `source/iptvorg/.../ChannelNameMatching.kt`
- `core/data`: `ChannelRepository`, `CategoryRepository`, `SearchRepository`, `TitleOpinionRepository`,
  `TitleVersionsRepository`
- `TitleIdentityTest`, `IptvOrgTest`, `TitleOpinionRepositoryTest`, `MergeLeavesChannelsAloneTest` (new)
- `agile/items|plans|testing/BUG-081-*`, `CHANGELOG.md`

## Risks & Rollback

- The cleaned form is stored beside each title. A refresh of the source rewrites the ones that changed, so
  the old answer stands until the first refresh after the update. No migration.
- An opinion on a title whose key changed (one in capitals that began with a short word) is forgotten, and
  so is the one opinion that all Arabic titles shared.
- A language missing from the list now stays in the title. That costs a poster, where the opposite costs a
  wrong one.
- Rollback: revert the commit, and refresh.
