# BUG-076 Implementation Plan

## Approach

`WatchHistoryRepository` splits the keys into batches of `KEYS_PER_QUERY`, asks the existing query once
for each, and keeps the row watched last. The observed form combines the batches' flows.

## Files Touched

- `core/data/.../WatchHistoryRepository.kt`, `core/data/.../WatchHistoryRepositoryTest.kt`
- `agile/items|plans|testing/BUG-076-*`, `CHANGELOG.md`

## Risks & Rollback

- A series under 900 episodes makes the one query it made before.
- Rollback: revert the commit.
