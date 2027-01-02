# BUG-148 Implementation Plan

## Approach

1. A frame is copied small, 128 by 72, and its means are taken down to 32 by 18. Copied at that size in one go it would be a
   few of its pixels, and the light would flicker with them.
2. Half of the newest look and half of the ones before it, every 400 ms.
3. Each bar is painted small: the picture mirrored at its edge, nine copies of it lying further apart the further out they
   are, and dimmer with the distance. The screen stretches it, and a linear fade goes from one to the next.
4. Android works the pixels out in Kotlin, on a background thread, and draws two bitmaps of 96 by 16. The web does the same
   with `drawImage` and never reads a pixel, because it may not read a film that comes straight from a provider.

## Files Touched

- `feature/designsystem/.../PictureLight.kt` (new), `Ambient.kt`
- `feature/player/.../PlayerScreen.kt`, `app-tv/.../ui/player/TvPlayerScreen.kt`, `ui/common/TvAmbient.kt`
- `web/src/ui/picture-light.tsx` (new), `player.tsx`, `artwork.tsx`, `styles.css`

## Risks & Rollback

- The frame is copied two and a half times a second instead of once. Only while there are bars and the setting is on. To be
  watched on the slowest television: `agile/testing/BUG-148-sweep.md`.
- Rollback: revert the commit. Nothing is stored.
