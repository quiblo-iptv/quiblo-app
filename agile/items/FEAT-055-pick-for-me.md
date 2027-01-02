# FEAT-055: Pick for me

Asked for by the owner: pick a random film or a random series from Home, either out of a category or with Quiblo proposing
one title after another, to swipe right or left, and from the television as well.

## Problem & Motivation

Rows of covers are good for somebody who knows what they want. Somebody who does not goes along them for twenty minutes
and then watches nothing. One title at a time is a question that can be answered.

## Scope

- **Two tiles on Home**, *Random movie* and *Random series*, for each kind that the playlist has any of.
  The tile decides which of the two it is, and nothing inside changes it.
- **One card at a time**, with why it is there, what it is and what it is about. Right is *I'd watch it*, left is *Not now*,
  and the one before can be taken back. On the phone by dragging or with the buttons. On the television, LG, Samsung and
  computers with the arrows, and the line at the foot says what each key does.
- **Three yeses are a short list.** Open one, or let Quiblo choose. Any card can also be watched at once.
- **Four decks**: *Quiblo suggests*, *Anything*, the viewer's own first two categories, and all the others in a list.
- *Quiblo suggests* is mostly what the viewer may like. In every six cards there is also one of what is popular and one that
  has nothing to do with either and says so. Somebody the app knows nothing about yet gets what is popular, or chance.
- Nothing that was watched, marked as seen or turned down for good is dealt. Nor is anything out of a hidden category or a
  hidden writing system.

## Explicit Non-Scope

- **"Not now" teaches the suggestions nothing.** It is about tonight. The thumb on a title's page is what says never.
- The answers are not kept. They are in memory, for twelve hours at most, so a film somebody was too tired for on Monday is
  back in the deck on Friday.
- Channels. Nobody is stuck for one in the same way, and a live programme is half over by the third card.
- Asking the provider about a card. Its server is asked for a title's page and not for a deck of them, so the plot and the
  score come from The Movie Database, if there is a key.

## Acceptance Criteria

AC-PICK-01 to 06 in `docs/ACCEPTANCE.md`. What the app may propose, and out of what, is `docs/FREEZE.md` Amendment 21.
