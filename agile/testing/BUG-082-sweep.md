# BUG-082 Manual Sweep

With a source that has films, a Movie Database key, and one refresh done first.

1. Look for films named by a year or a marker: *1917*, *2012*, *300*, *Cam*. **Expect:** the name on the
   tile and on the film's screen.
2. Open *Blade Runner 2049*. **Expect:** its full name, poster and description.
3. Open a film with an accent in its name. **Expect:** poster and description.
4. Go through a few rows of tiles. **Fail if** any has no title.
