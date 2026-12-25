# BUG-131 Automated Tests

`TvBackIsOneStepTest`, in the whole player with the app's own graph and in a field on a page:

- the controls go first and the player at the next press, as Android 16 sends it and as those before it do
- a field that is being typed in is put down and its page stays, in both ways too

Robolectric has no Android 16, so the test sends what Android 16 sends: the key going down to the view, then the call to
the dispatcher. With the key acted on as it goes down, the two tests of Android 16 fail.

`:app-tv:testDebugUnitTest` and `:app-tv:detekt`: **PASSED** on 2026-12-25.
