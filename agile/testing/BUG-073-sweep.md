# BUG-073 Manual Sweep

On the television, updating from 0.37.0 with an Xtream source that has something half watched.

1. Before updating, note three things in Continue Watching and where each stopped. Pick a subtitle
   file for one film, and turn on *merge seasons* for one series.
2. Update and open the app. **Expect:** it opens, with the same three titles.
3. Open each. **Expect:** Resume, from the same minute. Play the film with the subtitle: it is there.
   Open the series: its seasons are still merged.
4. Remove the source and add one from a different provider. Open several films.
   **Expect:** Play on every one. **Fail if** any film nobody has opened offers Resume.
5. Watch one for two minutes and go back. **Expect:** Resume on that film.
