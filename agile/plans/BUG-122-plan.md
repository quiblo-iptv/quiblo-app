# BUG-122 Implementation Plan

## Approach

`TvHomeHeader` is the slider, or an empty space as high as the bar. It is a function of its own so that it can be
tested beside the bar it has to stay clear of.

## Files Touched

- `app-tv/.../ui/browse/TvForYouScreen.kt`, `TvHomeClearOfTheBarTest` (new)
- `agile/items|plans|testing/BUG-122-*`, `CHANGELOG.md`

## Risks & Rollback

- When the first slides arrive, the rows move down by the slider's height less the bar's. They moved by all of it.
- Rollback: revert the commit.
