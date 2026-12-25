# FEAT-045 Implementation Plan

[`docs/PLAN-WEB.md`](../../docs/PLAN-WEB.md) is the plan. In the order it was built:

1. `src/core`: each rule ported from the Kotlin file its comment names, with that file's tests.
2. `src/platform`: one interface to the machine, and one implementation for each of the four.
3. `src/player`: `<video>` with hls.js and mpegts.js, and Samsung's AVPlay.
4. `src/ui`: the screens, measured against the television app at the same size, one at a time.

Risks: two codebases drift apart. A ported file names its original, and `strings.android.ts` is generated, with a
test that fails when it is old.

Rollback: revert. No Kotlin depends on it.
