# BUG-109 Implementation Plan

## Approach

1. The volume remembers which whole step it set. If the system is at another, something else moved it and that is
   where it starts from. The function nobody called is gone, since there is nothing left to call it for.
2. The brightness reads the system's setting, which needs no permission. Phones that count past 255 start
   from full.

## Files Touched

- `feature/player/.../PlayerGestures.kt`, `.../GestureStartsFromHereTest.kt` (new)
- `agile/items|plans|testing/BUG-109-*`, `CHANGELOG.md`

## Risks & Rollback

- None known. Rollback: revert the commit.
