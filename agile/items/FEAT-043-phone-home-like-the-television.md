# FEAT-043: the phone has a Home, as the television does

Asked for by the owner on 2026-12-13: "why mobile doesn't have an equivalent screen to home on tv can
you please add it".

## Problem & Motivation

The television opens on Home: featured titles, continue watching, *Popular Movies*, *Popular
Series*, *Recently Added* and *You May Like*. The phone opened on Live and had none of it.

The reason was a decision, not an oversight. `020` built For You as shared code — the popular lists,
the suggestions, the feed-row cache and `BrowseScope.FOR_YOU` all live in `:core:data` and
`:feature:browse` — and scoped the phone out on purpose: "Whether the phone gets these rows. Scoped
out for this round, deliberately… a phone screen would be UI work only." This is that work.

## Scope

- **A Home tab, first in the bar, where the app opens.** It cannot be switched off, as Home cannot on
  the television; `AppTab` has no entry for it, so hiding it is unrepresentable. Back from any other
  tab comes to rest on it.
- **The featured titles**: the same five `BrowseViewModel` picks for the television, as a swipeable
  card with picture, score, genres and plot, *Play* and the heart. It moves on by itself every eight
  seconds and stops while a finger is on it; shuffle gives five more. It lights the room from the
  title on show.
- **Continue watching**, films and series together, as the television's Home has it.
- **The television's four shelves in the television's order**, each absent when empty. Popular
  shelves draw their number beside each poster; a title the provider does not carry keeps its place,
  is dimmed and marked *Unavailable*, and answers a tap with *Not available yet* under its name. The
  shelves that mix films and series mark each poster *Movie* or *Series*. Each suggestion says
  *Because you watched …* on two lines, so the title it names is not cut off.
- **A tap opens what it lands on the way its own tab would**: a film's screen, a series' screen, the
  player for a channel. *Play* on a featured title opens it too, as on the television: resuming is a
  choice, and the film's own screen is where it is offered.
- **Six tabs on a narrow phone.** The tab labels step down from 11sp to at most 9sp before they
  would ellipsize, so *Favourites* is a word at 360dp.

## Explicit Non-Scope

- Anything below the screen. No repository, query, cache or request changes: the phone reads the
  same `BrowseViewModel` with the same `forYouParams()` the television does, under its own key.
- The television: unchanged.
- Moving Sources out of the bar, as the television did. On the phone it is still the only way into
  the screen that adds a playlist, and Settings has no way there.

## Acceptance Criteria

- The phone opens on Home, the first tab, which cannot be hidden.
- Home shows, where each has something in it: the featured titles, continue watching, *Popular
  Movies*, *Popular Series*, *Recently Added* (or *Latest in your playlist*), *You May Like* — in that
  order, and nothing for an empty shelf.
- Tapping a film opens its screen; a series, its screen.
- Tapping an unavailable popular title opens nothing and says *Not available yet*.
- Each suggestion names the title it is because of, readable on a 360dp phone.
- With no playlist, Home says to add one in Sources; with nothing to show, it says why.
- All six tab names are whole words at 360dp.
