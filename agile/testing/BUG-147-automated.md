# BUG-147 Automated Tests

- `core/database`: `PagedBrowseMatchesUnpagedTest`, that the query without hearts lists the same titles, that a heart leaves its
  pages as they are, and that favourites are counted by kind and viewer.
- `feature/browse`: `BrowseViewModelTest`, the favourites beside the categories, what is asked for, and none of it for films.
- `feature/player`: `PlayerKeepsTheChannelTest`, that the heart is about the channel on the screen and never the one before.
- `app-tv`: `TvGuidePanelTest`, reaching the heart, holding OK, and a listing that arrives late.
  `TvLongListReturnTest`, where the remote is after a favourite has been taken out. `TvPlayerControlsReachableTest`, the
  heart in the player.
- All of them on 2027-01-02: **PASSED**. Without the guard for a held key the test for it fails.
