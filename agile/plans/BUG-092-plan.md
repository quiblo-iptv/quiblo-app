# BUG-092 Implementation Plan

## Approach

`TvPlaybackRequest.Live.chosenFrom` builds the request from the list and the position in it, keeping the
channels and counting the position among them. `overlayFor` uses it for every screen.

## Files Touched

- `app-tv/.../player/TvPlaybackRequest.kt`, `app-tv/.../TvApp.kt`
- `app-tv/.../player/TvChannelQueueTest.kt` (new)
- `agile/items|plans|testing/BUG-092-*`, `CHANGELOG.md`

## Risks & Rollback

- None known. Live hands over channels only and gets the same request as before.
- Rollback: revert the commit.
