# FEAT-049 Implementation Plan

1. `web/src/platform/tizen.ts`: the keys, which have to be asked for one by one, and leaving the app.
2. `web/src/player/avplay-engine.ts`: Samsung's player behind the interface the other engine has.
3. `web/tizen`: the manifest and the icon.
4. `web/scripts/package-tizen.mjs` and `zip.mjs`: a `.wgt` is a zip, so nothing of Samsung's is needed to make one.

Risks: nobody on this project has the set. *Fill* and *Zoom* show the whole picture, because AVPlay has no way to cut
it. It is published as a preview and says so.

Rollback: revert.
