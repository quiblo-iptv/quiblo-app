# BUG-142 Implementation Plan

## Approach

The platform says that it has no key for Back (`hasNoBackKey`), and a screen draws the button where that is so. A click
sends the same Back as Escape, from where the focus is, so an open menu closes before its screen does. Two exceptions:

- In a field that is being filled in, Back would only end the typing. A click means the screen, so it begins at the
  button.
- In the player Back puts the controls away first, and the mouse brings them out again by moving. So there it leaves.

## Files Touched

- `web/src/ui/back.tsx`, `remote.ts`, `styles.css`, and the screens that have it
- `web/src/platform/platform.ts`, `desktop.ts`, `browser.ts`
- `web/test/ui/back.test.tsx`
- `agile/items|plans|testing/BUG-142-*`, `CHANGELOG.md`

## Risks & Rollback

- It could lie over something. It stands in the margin that every screen keeps free. Rollback: revert the commit.
