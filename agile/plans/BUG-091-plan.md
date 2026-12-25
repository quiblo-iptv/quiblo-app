# BUG-091 Implementation Plan

## Approach

The timer waits while either button has focus. That is how the slider in Google's own library for
televisions behaves, and it also means the title cannot change in the moment of pressing *Play*. The fade
is told which title it is showing, and the position is kept until the set of titles changes.

The other way was to move the buttons out of the part that fades. They sit under a text whose height
differs for each title, so they would have jumped at every change.

## Files Touched

- `app-tv/.../browse/TvHeroSlider.kt`, `app-tv/.../browse/TvHeroSliderFocusTest.kt` (new)
- `agile/items|plans|testing/BUG-091-*`, `CHANGELOG.md`

## Risks & Rollback

- `Crossfade` with a key is marked experimental in Compose's animation library.
- Rollback: revert the commit.
