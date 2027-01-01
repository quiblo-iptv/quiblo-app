# FEAT-054 Implementation Plan

## Approach

**One table, `watched_titles`**, by profile, source and the title's stable key (database 28). It is filled once from the
resume points: a film at 95 per cent or more is one the app already treated as finished. The resume points stay.

**One identity for a title, `TitleKey`**: the kind, the cleaned name and the year. Marks, opinions, suggestions and cards all
compare with it, so a second listing or a second provider's copy is the same title everywhere.

**Seen does not delete anything.** `WatchHistoryRepository` leaves out what a mark settles: one newer than the last time it
was played, and for a series also newer than its last change at the provider. Taking the mark off brings the row back where it
was, which makes the eye safe to press by mistake.

**A series is finished with its last episode.** The player knows whether another comes after this one, and writes the mark when
none does.

**My List is `:feature:favorites`.** One `MyListViewModel` in `:feature:browse` serves both applications. The web family has its
own in `web/src/ui/my-list.tsx`, from the same rules.

## Files Touched

- `core/database` (migration 27 to 28, `WatchedTitleDao`), `core/data` (`WatchedRepository`, `TitleKey`,
  `WatchHistoryRepository`)
- `feature/browse` (`MyListViewModel`, `WatchedMarks`, `WatchedDates`), `feature/favorites`, `feature/vod`, `feature/series`,
  `feature/player`
- `app`, `app-tv` (`ui/mylist`, `ui/detail`)
- `web/src/core/watched.ts`, `web/src/ui/my-list.tsx`, `details.tsx`, `dates.ts`

## Risks & Rollback

- The migration only adds a table. An older build refuses a newer database, as with every one before.
- The destination of the tab keeps its old id, so a viewer who hid *Favourites* still has it hidden.
