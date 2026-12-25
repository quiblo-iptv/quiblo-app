# BUG-119 Implementation Plan

## Approach

1. `Recommender.suggest` removes every candidate of the chosen kind and title.
2. `RecommendationRepository.lastWatchedByTitle` groups by `titleIdentity().searchTitle`, as the seeds are named.

## Files Touched

- `core/data/.../Recommender.kt`, `RecommendationRepository.kt`
- `RecommenderTest`, `RecommendationRepositoryTest`
- `agile/items|plans|testing/BUG-119-*`, `CHANGELOG.md`

## Risks & Rollback

- A remembered row that holds copies keeps them until their cause is watched again or a row is built anew.
- Rollback: revert the commit.
