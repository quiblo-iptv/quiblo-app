# BUG-141 Implementation Plan

## Approach

A conic gradient would be the light, and Chromium 68 on LG's 2020 sets has none. So the light is 24 wedges over one
another, each narrower than the last, which together fade as the gradient does. They turn, and the three strokes of the
edge are the mask they are seen through.

## Files Touched

- `web/src/ui/pages.tsx`, `details.tsx`, `sources.tsx`, `screens.css`, `styles.css`
- `web/test/ui/glow.test.tsx`
- `agile/items|plans|testing/BUG-141-*`, `CHANGELOG.md`

## Risks & Rollback

- An old television has more to draw. The light is one small strip, and it stops being drawn when it is not seen.
  Rollback: revert the commit.
