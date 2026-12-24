# BUG-124 Implementation Plan

## Approach

An index in the place of a programme, `onExit` on the panel's focus group, and `TvReturnCursor`, which Live already
has for the player.

## Files Touched

- `app-tv/.../ui/live/TvGuidePanel.kt`, `TvLiveScreen.kt`, `app-tv/.../ui/common/TvReturnCursor.kt`
- `TvGuidePanelTest` (new), `TvLongListReturnTest`
- `agile/items|plans|testing/BUG-124-*`, `CHANGELOG.md`

## Risks & Rollback

- The dimming is drawn outside the panel's bounds, which works because nothing between it and the screen clips.
- Rollback: revert the commit.
