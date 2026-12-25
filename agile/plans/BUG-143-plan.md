# BUG-143 Implementation Plan

## Approach

`sting.ts` holds the two clips. The splash starts the first when it is drawn and the second when it dives, and the app
comes up while the second fades. A television may have one player for all sound, so a clip is let go of when it ends,
when it is refused, and when something is about to be played.

The clips are copies, as the fonts are, and a test compares them with Android's.

## Files Touched

- `web/src/ui/sting.ts`, `sounds/`, `brand.tsx`, `app.tsx`, `styles.css`
- `web/test/ui/sting.test.tsx`
- `agile/items|plans|testing/BUG-143-*`, `CHANGELOG.md`

## Risks & Rollback

- 128 KB more in every package, and a quarter of a second more of splash. Rollback: revert the commit.
