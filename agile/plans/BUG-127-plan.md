# BUG-127 Implementation Plan

## Approach

Two patterns at the end of `cleanedForDisplay`, one for each end of the title, before the rule that never leaves it
blank.

## Files Touched

- `core/common/.../TitleScript.kt`, `TitleScriptTest`
- `agile/items|plans|testing/BUG-127-*`, `CHANGELOG.md`

## Risks & Rollback

- A title that really ends in ` -` is shown without it. Rollback: revert the commit.
