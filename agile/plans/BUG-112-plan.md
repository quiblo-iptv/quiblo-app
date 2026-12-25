# BUG-112 Implementation Plan

## Approach

`nowAndNext` decides, as a plain function, and the sheet draws what it says. With nothing on there is one
programme and not two: the second would need a word that is neither *Now* nor *Next*, and it is on the
timeline underneath.

## Files Touched

- `feature/browse/.../GuideSheet.kt`, `.../GuideTimelineTest.kt`
- `agile/items|plans|testing/BUG-112-*`, `CHANGELOG.md`

## Risks & Rollback

- None known. Rollback: revert the commit.
