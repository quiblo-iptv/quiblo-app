# BUG-084 Implementation Plan

## Approach

The decoding moves out of `XtreamSource` into `GuideText.kt`, where it can be tested by itself, and
decodes strictly.

## Files Touched

- `source/xtream/.../GuideText.kt` (new), `…/GuideTextTest.kt` (new), `…/XtreamSource.kt`
- `agile/items|plans|testing/BUG-084-*`, `CHANGELOG.md`

## Risks & Rollback

- An encoded title of three symbols, such as `???`, has no padding and does not read as text, so it stays
  encoded.
- Rollback: revert the commit. Stored programmes are replaced at the next refresh of the guide.
