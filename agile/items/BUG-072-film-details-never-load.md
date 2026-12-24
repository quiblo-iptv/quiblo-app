# BUG-072: the provider's own details for a film never load

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

A film's screen is written to show the provider's plot, genre, cast and running time, and the player
to offer the subtitles the provider lists. On a device neither has ever happened. A viewer with no
Movie Database key sees a poster and a title, and one with a key sees only what that service knows.
Nothing says so: "this provider describes nothing" is a normal case and looks the same.

## Environment

- Platform: both
- Source kind: Xtream
- Symptom: a film's screen with no description; no provider subtitles in the player's menu

## Root cause

`XtreamSource.mapVod` never set `providerStreamId`, which is what the details are asked for by. Live
and series both set theirs. `ChannelRepository.fetchVodDetails` read the null as "this source cannot
describe films" and answered *not found* without asking anybody.

Every test of the details passes the id in by hand, or replaces the repository that needs it, so the
one place it was missing was the one place nothing looked.

## Scope

- A film carries its id, so its details, and the subtitles that come with them, are asked for.
- **The film no longer waits for them.** `PlayerViewModel.load` asked for the subtitle list before
  preparing the film. That was free while the answer was an immediate no; with a real request behind
  it, a slow panel would have held every film at a black screen for up to thirty seconds.
- For the same reason the film's screen asks the provider and the film database side by side.

## Explicit Non-Scope

- Films already stored. They gain their id at the next refresh, which every launch makes.

## Acceptance Criteria

- A film's screen shows what the provider says about it, with no Movie Database key.
- Subtitles the provider lists are offered in the player's menu.
- With the panel slow to answer, a film still starts at once and the menu fills in afterwards.
