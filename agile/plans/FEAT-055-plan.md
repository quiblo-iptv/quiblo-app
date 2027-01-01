# FEAT-055 Implementation Plan

## Approach

**`PickRepository` deals and remembers, `PickViewModel` plays.** The repository gives thirty cards at a time out of one of
the decks and keeps the answers of the evening. The view model holds the cards on the table and deals again before they run
out, so nobody waits between two cards.

**The suggestions are `RecommendationRepository`'s**, the same ones that *You may like* has, asked for more per title. What the
two have in common moved out of `BrowseViewModel`, so neither can offer what the other holds back.

**A swipe is a gesture on the phone and a key on the television.** Both move the same card the same way: away to its side, with
the next one already where it was. A held arrow is one answer. `PickWords` has the sentences for both.

**Right is yes in every language**, because the places the yeses go to are on the right. The screen is laid out from left to
right for that, and the texts in it follow their own direction.

**Choosing between three** is settled before the light moves. The light is there to show that somebody chose.

## Files Touched

- `core/data` (`PickRepository`, `PickCard`, `RecommendationRepository`)
- `feature/browse` (`Pick*`), `app` (navigation), `app-tv` (`ui/pick`, `ui/browse/TvPickTiles`)
- `web/src/core/pick.ts`, `web/src/ui/pick.tsx`, `deck.ts`, `home.tsx`

## Risks & Rollback

- On a large catalogue the first hand takes a moment. The screen says that it is dealing, and Back leaves it.
- Rollback: take the two tiles off Home. Nothing else opens the screen.
