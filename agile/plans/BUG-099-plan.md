# BUG-099 Implementation Plan

## Approach

Decide by kind in one plain function, `favouriteDestination`, that a test can ask. `SeriesDetailRoute` carries
where the viewer came from, as `PlayerRoute` already does, so suggestions still learn from the choice.

## Files Touched

- `app/.../navigation/QuibloDestinations.kt`, `.../QuibloNavHost.kt`
- `app/.../navigation/FavouriteDestinationTest.kt` (new)
- `agile/items|plans|testing/BUG-099-*`, `CHANGELOG.md`

## Risks & Rollback

- None known. Rollback: revert the commit.
