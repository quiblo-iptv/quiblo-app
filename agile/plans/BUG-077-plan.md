# BUG-077 Implementation Plan

## Approach

1. `XtreamSource.toSeriesDetails` joins the listed seasons with the ones the episodes name.
2. `FlexibleObjectSerializer` joins the lenient serializers in `Flexible.kt`, for `info` on an episode
   and on a film, and for `movie_data`.
3. `SeriesInfoResponseSerializer.decodeEpisodes` accepts a list inside the list.

## Files Touched

- `source/xtream/.../XtreamSource.kt`, `source/xtream/.../dto/Flexible.kt`, `…/dto/XtreamDto.kt`
- `source/xtream/.../XtreamTitleDetailsTest.kt`
- `agile/items|plans|testing/BUG-077-*`, `CHANGELOG.md`

## Risks & Rollback

- An episode in a list of lists that names no season goes by the list's place, counted from one. A
  panel that counts from zero there would be one off. Panels that send this name the season on each.
- Rollback: revert the commit. Nothing is stored.
