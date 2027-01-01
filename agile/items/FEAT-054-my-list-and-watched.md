# FEAT-054: My List, and what has been seen

Asked for by the owner: one tab with the favourites and, beside them, what was watched. Whatever was watched to its end
leaves the history and goes there, and every title's page gets a second button next to the heart, for "I have seen this".

## Problem & Motivation

The app knew what somebody was halfway through and nothing about what they had finished. A finished film was only hidden
from *Continue watching*. Something seen in a cinema or on another app could not be said at all, so it was suggested, for
ever. And there was no answer to "what was that film we saw last month?".

## Scope

- **Favourites becomes My List**, on the phone, the television, and the web family. It holds two lists, *Favourites* and
  *Watched*, each narrowed to films, series or, for favourites, channels. The name is the one people know from other apps.
- **Two ways onto Watched.** A film that reaches its credits, or a series its last episode, goes there by itself and leaves
  *Continue watching*. The eye beside the heart does the same by hand, and takes it off again.
- **Seen, kept and half-watched are three separate things.** Marking one never changes another, so something seen can be a
  favourite and can be played again. Each list shows the other's mark on its covers.
- Something played again after it was seen is carried on with again. So is a series that has a new episode since.
- What was seen is never suggested, and counts as something the viewer liked enough to watch (`BUG-145`).
- Each profile has its own. A guest's goes when the guest does.
- The list does not start empty: films that were watched to the end before this version are on it from the first day.

## Explicit Non-Scope

- The backup file. It carries the sources and the favourites, and *Watched* is not in it yet.
- Marking one episode, or one season, as seen.
- A search inside My List on the television. Search finds the same titles.

## What else it changed

- A film in the phone's favourites opens its page and no longer starts at once. That page is where the eye is.
  `BUG-099` had left it as it was.
- On the television the buttons of a title's page are pictures, and two of them now keep it in a list. A line under them
  names the one the remote is on.

## Acceptance Criteria

AC-LIST-01 to 06 in `docs/ACCEPTANCE.md`.
