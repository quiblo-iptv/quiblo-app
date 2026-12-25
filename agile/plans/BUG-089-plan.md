# BUG-089 Implementation Plan

## Approach

`SourceRepository.editSource` restores in a `finally`, inside `NonCancellable`, unless the refresh
succeeded. A database write that throws part-way is covered by the same line.

## Files Touched

- `core/data/.../SourceRepository.kt`, `core/data/.../SourceEditTest.kt`
- `core/network/.../HttpContentFetcher.kt`, `core/network/.../HttpContentFetcherTest.kt`
- `agile/items|plans|testing/BUG-089-*`, `CHANGELOG.md`

## Risks & Rollback

- Leaving in the instant between the panel's answer and the end of the refresh puts a good change back.
  The source keeps working on what it had, and the edit has to be made again.
- Rollback: revert the commit.
