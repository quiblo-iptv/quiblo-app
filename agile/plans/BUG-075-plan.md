# BUG-075 Implementation Plan

## Approach

1. Number the listings of a key, on both sides, in list order: the first is the key itself, and each
   one after it gets a suffix no key can contain. Everything else in the merge works on that.
2. Rows are removed by id rather than by key, since a key can now lose one row and keep another.
3. Stored rows are read in list order, which is what makes the two numberings meet.

## Files Touched

- `core/database/.../dao/Daos.kt`, `core/database/.../CatalogueMergeTest.kt`
- `agile/items|plans|testing/BUG-075-*`, `CHANGELOG.md`

## Risks & Rollback

- When a provider inserts a quality above the others, rows change which quality they are. The identity
  they share does not, so favourites and resume points do not move.
- Cost: one sort of the stored identities on each launch sync, off the main thread.
- Rollback: revert the commit. Nothing stored changes shape.
