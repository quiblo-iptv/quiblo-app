# BUG-102: quick skips are lost, and dragging the timeline asks for everything on the way

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

Press skip three times in a row and the film moves by one skip. Wait a moment between presses and it moves
by three. On the phone, drag the timeline from the start of a film to the middle: the picture stops until
well after the finger is up, because the player was sent to dozens of places in between.

## Environment

- Platform: phone and TV for the skip, phone for the drag
- Screen: player, a film or an episode
- Symptom: presses that do nothing; a long wait after a drag

## Root cause

- A skip is worked out from the position the player reports, and that was only looked at every half second.
  Presses inside the same half second all started from the same place.
- The timeline told the player about every step of a drag. Each one is a new request to the provider.

## Scope

- A seek is reported as the position the moment it is asked for.
- A drag is one seek, when the finger lifts. The clock and the bar follow the finger until then, and the
  controls stay while it is down.

## Explicit Non-Scope

- The television's timeline, which already waits for the presses to stop.

## Acceptance Criteria

- Three presses, however quick, move the film by three skips.
- One drag is one request.
