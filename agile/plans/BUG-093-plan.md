# BUG-093 Implementation Plan

## Approach

1. `Key.alongTheRow(direction)` turns Left and Right over in a mirrored layout, for the three places that
   read them as previous and next.
2. `LeftToRight`, beside `AutoDirection` in the design system, keeps the players' controls unmirrored. The
   transport stands for the direction of time, and Material and Android's own player leave it as it is.
3. The highlight on the tab bar is placed with `absoluteOffset`.

Turning mirroring off for the whole app would have been one line. It would also have put the start of
every Arabic title and plot on the wrong side, which `AutoDirection` was written to get right.

## Files Touched

- `feature/designsystem/.../AutoDirection.kt`
- `app-tv/.../common/TvReadingDirection.kt` (new), `…/TvTextField.kt`, `…/TvBackdrop.kt`
- `app-tv/.../TvApp.kt`, `…/TvBarTabs.kt`, `…/browse/TvHeroSlider.kt`, `…/player/TvPlayerControls.kt`
- `feature/player/.../PlayerScreen.kt`, `feature/player/build.gradle.kts`
- `app-tv/.../common/TvRightToLeftTest.kt` (new)
- `agile/items|plans|testing/BUG-093-*`, `CHANGELOG.md`

`:feature:player` now depends on `:feature:designsystem`, as the other features do.

## Risks & Rollback

- Nothing changes in a language written from the left: both helpers return what they are given.
- Rollback: revert the commit.
