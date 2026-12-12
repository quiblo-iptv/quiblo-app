# BUG-069 Manual Sweep

On the television and on the phone, with an Xtream source whose panel you can publish to.

1. Open the app and note the top of Recently Added. Close it.
2. On the panel, add an episode to an existing series and publish a new film.
3. Open the app. **Expect:** the splash, then the new film and the series in Recently Added without
   pressing anything. On a large account they may arrive a few seconds after the first screen.
4. Open the series. **Expect:** the new episode in its season.
5. Close and open again with nothing changed on the panel. **Expect:** the same screen, no list
   jumping or redrawing after it appears.
6. Remove a film on the panel, then open the app. **Expect:** it is gone from the catalogue.
7. Turn the network off and open the app. **Expect:** the app opens within about five seconds with
   the catalogue it had, favourites and Continue Watching intact.
8. Rotate the phone inside the app. **Expect:** no splash and no pause.
9. Press Home, publish something on the panel, wait twenty minutes, and return to the app.
   **Expect:** no splash, and the new title in Recently Added within a few seconds.
10. Start a film, press Home, wait twenty minutes, return. **Expect:** the film resumes as before.
11. **Fail if** a favourite, a resume point or the order of Recently Added is lost by opening the app.
