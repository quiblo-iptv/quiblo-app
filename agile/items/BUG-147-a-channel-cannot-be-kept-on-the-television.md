# BUG-147: a channel cannot be kept on the television

[Issue 128](https://github.com/quiblo-iptv/quiblo-app/issues/128).

## Problem & Motivation

On Android TV there is no way to make a live channel a favourite. OK opens it, holding OK opens its listing, and neither
there nor in the player is there a heart.

The phone has hearts on its channels. Since 0.40.1 *My List* has films and series only, so a channel that was kept there
was listed nowhere either.

## Environment

- Android TV, every version. The phone since 0.40.1.

## Root cause

- The television's Live list was built with one spare press, holding OK, and the listing took it.
- Channels were taken out of My List without another place for them (`AC-FAV-01`).

## Scope

- **A heart in the panel that holding OK opens**, over the programmes. Up reaches it from what is on now, and it is where the
  remote is when a channel has no listing.
- **A heart in the player**, for the channel that is on.
- **Favourites is the second shelf on Live**, after *All channels*, on the television and on the phone. It is there before
  anything is in it on the television, and says how to fill it. A source without categories has it once there is a favourite.
- A favourite carries a heart in the television's list.
- Favourites are listed whether or not their category or writing is hidden.

## Explicit Non-Scope

- LG, Samsung and computers. They have no heart on a channel yet.
- Putting channels back in My List.
- An order of the viewer's own. They are in the playlist's.

## What else it changed

- The paged lists no longer ask the database about hearts. Each one pressed had the list read again from the middle: the
  numbers beside the channels began again, and a second heart took the viewer to another part of the list.
- The rest of the press that opens the panel is ignored in it.

## Acceptance Criteria

AC-FAV-01 and AC-TV-20 in `docs/ACCEPTANCE.md`.
