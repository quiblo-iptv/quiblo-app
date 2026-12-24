# BUG-076 Manual Sweep

On a device or emulator running **Android 11**, with an Xtream source that has a series of more than a
thousand episodes.

1. On 0.37.0, open the series. The app closes. This confirms the series is long enough.
2. On this build, open it. **Expect:** the episodes.
3. Play one near the end for a minute and go back. **Expect:** Resume, on that episode.
4. **Fail if** the app closes at any step.
