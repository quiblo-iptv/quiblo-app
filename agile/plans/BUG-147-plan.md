# BUG-147 Implementation Plan

## Approach

1. `BrowseViewModel` knows which shelf is on the screen: everything, a category, or the favourites. Live alone counts them.
2. `ChannelDao.pagedCatalogue` is `pagedBrowse` without the favourites. The hearts are put on the cached pages from the
   set of favourite keys, so that pressing one reads nothing again. The favourites shelf still asks `pagedBrowse`.
3. `TvGuidePanel` gets a button, and ignores what is left of the press that opened it.
4. `PlayerViewModel` keeps the channel that is on the screen for its heart, and nothing while the next one is looked up.

## Files Touched

- `core/database/.../dao/Daos.kt`, `core/data/.../ChannelRepository.kt`
- `feature/browse/.../BrowseViewModel.kt`, `BrowseScreen.kt`, `CategoryPickerSheet.kt`
- `feature/player/.../PlayerViewModel.kt`
- `app-tv/.../ui/live/*`, `app-tv/.../ui/player/TvPlayerControls.kt`, `TvPlayerScreen.kt`

## Risks & Rollback

- No change to the database's schema. Rollback: revert the commit.
