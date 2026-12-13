# FEAT-043 Automated Tests

## `HomeRowsTest`

JUnit 5. It covers `homeRows()`, the pure step that builds the shelves from `BrowseUiState`.

| Test | Asserts |
| --- | --- |
| `nothing to show is no shelves at all` | no recent titles and no feed rows give an empty list |
| `the shelves are in the television's order` | the order is popular movies, popular series, recently added, you may like |
| `an empty shelf is not drawn` | an empty *Popular Series* row is missing, and the others keep their order |
| `recently added alone is a home screen` | recent titles alone give one shelf, unranked, with no caption line |
| `a title the provider does not carry keeps its place in the ranking` | rank 2 is not playable and still sits between 1 and 3, with its own poster |
| `a ranked row always keeps the one line a tapped unavailable tile answers in` | `captionLines` is 1 |
| `a suggestion names the title that caused it, with room to read it` | `becauseOf` is *Heat* and `captionLines` is 2 |
| `the provider's own artwork is what a tile starts from` | a logo URL is used, and a blank one becomes null so the poster cache can fill it |
| `every key on the screen is unique, whatever the feed repeats` | no two tiles on the screen share a key |

## `HomeContentTest`

Robolectric at `w360dp-h740dp` in native graphics mode. It draws `HomeContent` without a ViewModel.

| Test | Asserts |
| --- | --- |
| `the shelves are the television's, in its order` | the four headings come one under another, in the television's order |
| `tapping a title opens it` | `onOpen` receives that film |
| `a film and a series on the same shelf each say which they are` | the *Movie* and *Series* badges appear on *Recently Added* |
| `a ranked title the provider does not carry says so when tapped, and opens nothing` | *Unavailable* shows; a tap shows *Not available yet* and `onOpen` is not called |
| `a suggestion says what it is there because of` | *Because you watched Heat* shows |
| `a playlist that dates nothing calls its newest entries what they are` | the heading reads *Latest in your playlist* |
| `the featured title opens from Play, and its heart favourites it` | *Play* opens it, the heart toggles it, and shuffle calls `onShuffle` |
| `with no playlist it says where to add one` | the no-source message shows |
| `with nothing new this month it says so` | the *nothing added in the last thirty days* message shows |
| `with no films or series at all it does not blame the month` | the *no films or series* message shows |

## `TopLevelDestinationTest`

JUnit 5. It covers the phone's tab bar.

| Test | Asserts |
| --- | --- |
| `the bar reads home, live, movies, series, favourites, sources` | the entry order |
| `home is first, and it is where the app opens` | `HOME` is first, and its route is `HomeRoute` |
| `home cannot be switched off, any more than sources can` | `HOME.tab` and `SOURCES.tab` are both null |
| `hiding every tab that can be hidden leaves home first and sources last` | the result is `[HOME, SOURCES]` |
| `hiding one tab removes that tab and nothing else` | hiding *Live* removes that tab and leaves the rest in order |

## Run result

2026-12-13: all 24 **PASSED**. Alongside them:

- `:feature:browse` passed 55 of 55 tests.
- `:app` passed 12 of 12 tests.
- The television passed 142 of 142 unit tests.

These also passed:

- `detektAll`
- `:feature:browse:lintDebug`, with no issues
- `:app:lintDebug`, with no new warning in any file this change touches
- `:app:assembleDebug` and `:app-tv:assembleDebug`

Robolectric renders at 392dp in dark and light themes, and of the tab bar at 360dp, were checked by eye and not kept.
