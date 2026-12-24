# BUG-071 Implementation Plan

## Approach

1. `SourceResult.Success` gains `unread`, the kinds a provider was asked for and did not answer about.
2. `XtreamSource.optionalBatch`: 404 stays an empty batch, a block stays a refusal, anything else is
   an empty batch that carries its error. `assemble` turns those into `unread`, and into the load's
   own failure when there is nothing else.
3. `ChannelDao.mergeForSource` and `replaceForSource` take the unread kinds and delete none of them.
   `SourceRepository.store` passes them through.
4. `HttpContentFetcher` asks the response channel why it closed once the reader is done, and throws
   that if it was an error. The existing catch blocks give it its type.

Failing the whole load was the smaller change and was not taken: a live-only account whose panel
answers its film list with an error page would stop loading at all, and it works today.

## Files Touched

- `source/api/.../MediaSource.kt`, `source/xtream/.../XtreamSource.kt`
- `core/network/.../HttpContentFetcher.kt`
- `core/database/.../dao/Daos.kt`, `core/data/.../SourceRepository.kt`
- the four test files named in `agile/testing/BUG-071-automated.md`
- `agile/items|plans|testing/BUG-071-*`, `CHANGELOG.md`

## Risks & Rollback

- Risk: a panel that stopped carrying films and answers with an error instead of an empty list keeps
  the old films on screen. That is the lesser fault, and one good answer clears it.
- Rollback: revert the commit. Nothing stored changes shape.
