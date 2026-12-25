# BUG-134 Automated Tests

`PlayerResumeWriteTest`:

- the title before is written down when another is opened over it
- a place is never written down under the name of the title that is still opening

Both fail without the change. `:feature:player:testDebugUnitTest` and `:feature:player:detekt`: **PASSED** on 2026-12-25.
