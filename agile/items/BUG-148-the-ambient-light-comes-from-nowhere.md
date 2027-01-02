# BUG-148: the ambient light in the player comes from nowhere

## Problem & Motivation

The light on the bars around a film has nothing to do with the film. On YouTube a colour at the edge of the picture goes on
into the bar beside it. Here the bars are a faint tint in two corners, and a red lamp on the right can light the left.

## Environment

- The player on Android phones, Android TV, computers and LG, every version that has had the light.

## Root cause

- The player used the light of the catalogue: the most and the least saturated colour of the frame, one in the top left
  corner and one in the bottom right, whatever part of the frame they were from.
- It looked once a second and took two and a half more to change, so it was often the light of another scene.
- On the web the frame was read back to find the colours. A browser lets nobody read a film that comes straight from a
  provider, so those films had no light at all.

## Scope

- **Each bar mirrors the edge of the picture it touches.** The colour goes on from where the picture ends, spreads and dims
  with the distance.
- The light follows the film in less than a second and eases from one look to the next. A flash arrives by halves.
- The same numbers in `PictureLight.kt` and `picture-light.tsx`. The phone and the television share one composable.
- The web only draws the frame and never reads it.

## Explicit Non-Scope

- Bars that are part of the stream itself. The picture fills the screen then, as far as the player knows.
- Samsung, whose picture is drawn behind the page by the television and cannot be looked at.
- The light behind the catalogue, which has no edge to come from.

## Acceptance Criteria

AC-PLAY-14 in `docs/ACCEPTANCE.md`.
