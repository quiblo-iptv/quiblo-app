# BUG-133 Automated Tests

`TvMovedCategoryKeepsTheRemoteTest`, on the real `CategoryBox`:

- moved to the top, the remote is on *Move down*
- moved to the bottom of two, it is on *Move up*, and pressing that puts the category back
- the first of thirty, moved down twenty-eight places, is still in sight

All three fail without the change. `:app-tv:testDebugUnitTest` and `:app-tv:detekt`: **PASSED** on 2026-12-25.
