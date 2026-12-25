# BUG-074 Implementation Plan

## Approach

1. Each held entry carries when it was fetched, by the repository's own injected clock.
2. An entry older than `DETAILS_LIFETIME_MILLIS` is not used. One dated in the future, after a clock
   was corrected, is not used either.
3. Films are held the same way, since they share the rule and the comment.

## Files Touched

- `core/data/.../ChannelRepository.kt`, `core/data/.../ChannelRepositoryTest.kt`
- `agile/items|plans|testing/BUG-074-*`, `CHANGELOG.md`

## Risks & Rollback

- Cost: at most one more request per series per half hour, and only when it is opened.
- If the provider cannot be reached after that half hour, the screen says so where it used to show
  the old list. The episodes would not have played either.
- Rollback: revert the commit.
