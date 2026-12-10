# BUG-068 Implementation Plan

## Approach

1. `MetadataSettingsCard`: both button `Row`s → `FlowRow`, 8dp across and 4dp down.
2. `PlayerScreen`: the top bar becomes `TopBar` — a `BoxWithConstraints` that lays Back, the title
   and the buttons out in one row from 448dp and in two below; `maxLines` 1 or 2 with an ellipsis.
   Its start and end padding follow `isLockTopLeft`. The playback info overlay starts below the bar
   by the same test: 64dp under one line, 112dp under two.
3. The same `Row` → `FlowRow` in `ProfileCard`, `BackupCard`, `CategorySettingsCard`'s kind chips and
   `SeriesArrangement`.

## Files Touched

- `feature/settings/.../MetadataSettingsCard.kt`, `ProfileCard.kt`, `SettingsScreen.kt`,
  `CategorySettingsCard.kt`; `feature/series/.../SeriesDetailScreen.kt`;
  `feature/player/.../PlayerScreen.kt`
- `feature/player/build.gradle.kts`: Robolectric and Compose UI test, as `:feature:settings` has.
- Tests: `NarrowSettingsButtonsTest`, `PlayerTopBarTest`.
- `agile/items|plans|testing/BUG-068-*`, `CHANGELOG.md`

## Risks & Rollback

- Risk: a landscape phone narrower than 448dp of bar, after the lock's margin, gets two lines in the
  player. Only phones under about 520dp wide in landscape, which no current phone is.
- Rollback: revert the branch commit.
