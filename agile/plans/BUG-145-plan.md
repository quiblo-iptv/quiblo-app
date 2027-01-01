# BUG-145 Implementation Plan

## Approach

`RecommendationRepository` gathers everything one viewer has said: what was played, all of it, what was marked as seen, what
was starred and what a thumb was put on. Each title once, by `TitleKey`, told by whichever of them knows the most.

`Recommender` stays plain arithmetic on a list. A candidate has to have enough of a subject in common before any other signal
counts. Genres go through one vocabulary, and are divided by both counts. Titles that nobody describes meet by category.

`FeedRowCacheRepository` lets a suggestion stand for a fortnight, and then only until there is something to put in its place.

The same three in `web/src/core`: `suggestions.ts`, `recommender.ts`, `feeds.ts`.

## Files Touched

- `core/data` and its tests, `feature/browse/BrowseViewModel`
- `web/src/core` and its tests

## Risks & Rollback

- Somebody with a narrow taste may see a shorter row than before. It is shorter by what should not have been in it.
- Rollback: revert the commit. What is cached is thrown away and made again.
