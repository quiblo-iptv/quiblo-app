# BUG-143 Automated Tests

- `web/test/ui/sting.test.tsx`: the first clip plays with the mark and the second with the dive, however long the
  hold between them is. A refusal is silent, a clip that ended is let go of, and so is one that something else is about
  to play over. Both files are the Android app's.
- `npm run check`: **PASSED** on 2026-12-25.
