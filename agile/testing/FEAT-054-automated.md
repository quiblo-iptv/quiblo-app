# FEAT-054 Automated Tests

- `core/database`: `WatchedTitlesTest`, with the migration from 27 and what it fills the list from.
- `core/data`: `WatchedRepositoryTest`, `WatchHistoryRepositoryTest`, `core/model`: `SeriesDetailsTest` for the last episode.
- `feature/browse`: `MyListViewModelTest`, `WatchedDatesTest`. `feature/favorites`: `MyListScreenTest`.
- `feature/vod`: `MovieDetailResumeTest`. `feature/series`: `SeriesDetailViewModelTest`. `feature/player`:
  `PlayerResumeWriteTest`.
- `app`: `MyListDestinationTest`. `app-tv`: `TvMyListScreenTest`, `TvDetailActionsTest`, `TvTabOrderTest`.
- `web`: `test/core/watched.test.ts`, `test/ui/my-list.test.tsx`, `test/ui/logic.test.ts` for the dates.
- `./gradlew test detektAll coverageAll licenceCheck lint` and `npm run check` on 2027-01-01: **PASSED**.
