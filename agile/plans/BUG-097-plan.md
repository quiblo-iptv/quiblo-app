# BUG-097 Implementation Plan

## Approach

1. `rememberReturnCursor` keeps the id of the opened row in saved state, and asks for focus on it once the
   list has rows and `TvReturnSignal` says this is a return. By id, as the shelves do it by key.
2. Live's `LazyListState` is `rememberSaveable`, still made new for each category. The list is not drawn
   while it has no rows, because a lazy list measured with nothing in it goes back to 0.
3. `TvReturnSignal.disarm()`, called when a tab is chosen, covers the screens with nothing to restore.

## Files Touched

- `app-tv/.../common/TvReturnCursor.kt` (new), `.../common/TvReturnSignal.kt`
- `app-tv/.../live/TvLiveScreen.kt`, `.../browse/TvPosterRows.kt`, `.../TvApp.kt`
- `app-tv/.../common/TvLongListReturnTest.kt` (new)
- `agile/items|plans|testing/BUG-097-*`, `CHANGELOG.md`

## Risks & Rollback

- A refresh while a channel plays can move the opened row out of what is drawn. The remote is then on the
  bar, as it always was.
- Rollback: revert the commit.
