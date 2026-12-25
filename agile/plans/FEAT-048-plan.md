# FEAT-048 Implementation Plan

1. `web/src/platform/webos.ts`: the keys, leaving the app, and the set's own player.
2. `web/webos`: the manifest and the pictures.
3. `web/scripts/package-webos.mjs`: the built app and those, through LG's own packager.

Risks: nobody on this project has the set. What is known comes from LG's documentation, so it is published as a preview
and says so.

Rollback: revert.
