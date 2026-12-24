# BUG-072 Implementation Plan

## Approach

1. `XtreamSource.mapVod` sets `providerStreamId`.
2. `PlayerViewModel.load` asks for the offered subtitles in a child of the opening's own job, beside
   `prepare`. Leaving or choosing something else cancels it with the rest (`BUG-070`).
3. `MovieDetailViewModel.load` launches the provider's details and joins them after the film
   database's, so neither delays the other and *enriching* ends when both have.

The guide is not affected: both of its gates check for a live channel before they look at the id.

## Files Touched

- `source/xtream/.../XtreamSource.kt`
- `feature/player/.../PlayerViewModel.kt`, `feature/vod/.../MovieDetailViewModel.kt`
- the test files named in `agile/testing/BUG-072-automated.md`
- `agile/items|plans|testing/BUG-072-*`, `CHANGELOG.md`

## Risks & Rollback

- Cost: one more request each time a film's screen is opened, once per film per session, through the
  same rate limiter as everything else. The first sync after the update rewrites every film's row.
- Rollback: revert the commit.
