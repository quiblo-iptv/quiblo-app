# FEAT-043 Implementation Plan

## Approach

1. `HomeRows.kt` in `:feature:browse`: `HomeRowId`, `HomeTile`, `HomeRow` and `homeRows()`, the pure
   step from the For You feed's `items` and `extraRows` to four shelves in the television's order.
   Empty shelves are dropped and lazy keys are made unique (a duplicate key crashes a `LazyRow`).
2. `HomeHero.kt`: a `HorizontalPager` of `HeroItem` cards, keyed on the five titles' identity so a
   heart keeps the page and a shuffle starts again; auto-advance on the settled page, paused while
   dragged; the settled title's artwork to `LocalAmbientArtwork`.
3. `HomeScreen.kt`: `HomeScreen` (the ViewModel, under the Koin key `home`) over a stateless
   `HomeContent`; shelves of 112dp posters with the rank figure, badges and reserved caption lines.
   `ContinueWatchingRow`, `CentredMessage`, `RatingBadge` and `LightTheRoomWhileReachedFor` reused.
4. `:app`: `HomeRoute`, `TopLevelDestination.HOME` first with no `AppTab`, start destination Home,
   and one `open` that routes by kind. Tab labels auto-size between 9sp and 11sp.

## Files Touched

- `feature/browse/.../HomeRows.kt`, `HomeHero.kt`, `HomeScreen.kt` (new); `BrowseScreen.kt`,
  `ChannelArtCard.kt` (two helpers made `internal`); its `strings.xml`; `build.gradle.kts`
  (Robolectric and Compose UI test, as `:app` has)
- `app/.../navigation/QuibloDestinations.kt`, `QuibloNavHost.kt`; `app/.../ui/QuibloApp.kt`
  (comment), `QuibloBars.kt`; `app/src/main/res/values/strings.xml`
- Tests: `HomeRowsTest`, `HomeContentTest`, `TopLevelDestinationTest`
- `agile/items|plans|testing/FEAT-043-*`, `CHANGELOG.md`, `README.md`

## Risks & Rollback

- Risk: six tabs where Material 3 recommends five. Mitigated by the label sizing and by `029` #5 —
  four of the six can be switched off.
- Risk: a viewer used to opening on Live now opens on Home. One tap away, and it is what the
  television does.
- Rollback: revert the branch commit. Nothing stored changes shape.
