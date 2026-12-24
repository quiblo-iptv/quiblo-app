# BUG-099: a favourite series does not open on the phone

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

Mark a series as a favourite on the phone and press it in Favourites. The player opens and says the stream
cannot be played. The same series opens properly from Series and from Home.

## Environment

- Platform: phone
- Screen: Favourites
- Symptom: a playback error in place of the list of episodes

## Root cause

Favourites sent whatever was pressed to the player. A series is not a stream: it is stored with no address
of its own, because its episodes are what have one, and the player was asked to play nothing.

## Scope

- A series opens its own screen, and the episode played from it is still recorded as coming from Favourites.

## Explicit Non-Scope

- Films. From Favourites they start at once and from Movies they open a screen first. That was decided
  before this and is left as it is.

## Acceptance Criteria

- Every favourite opens: a channel and a film play, a series shows its episodes.
