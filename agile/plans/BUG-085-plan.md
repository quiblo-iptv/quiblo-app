# BUG-085 Implementation Plan

## Approach

`LocalFileContentFetcher.fetch` takes the persistable permission once the document is open. An app that
offers files without it makes the call throw, and the file is read anyway.

## Files Touched

- `core/data/.../LocalFileContentFetcher.kt`, `core/data/.../LocalFileContentFetcherTest.kt` (new)
- `agile/items|plans|testing/BUG-085-*`, `CHANGELOG.md`

## Risks & Rollback

- No new permission in the manifest: this is access to one document the user chose.
- Rollback: revert the commit.
