# BUG-077 Manual Sweep

With an Xtream source, and a series whose number of seasons and episodes is known.

1. Open it. **Expect:** every season, each once.
2. Go through one season. **Expect:** no gap in the numbers that the provider does not have itself.
3. Turn on *merge seasons*. **Expect:** all of them in one list, in order.
4. Repeat with a series that is still airing. **Fail if** its newest season is missing.
