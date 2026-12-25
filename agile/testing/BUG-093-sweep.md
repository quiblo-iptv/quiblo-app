# BUG-093 Manual Sweep

On a television and on a phone, with the system language set to Arabic.

1. Television: walk along the tab bar to both ends. **Expect:** the highlight under the selected word at
   every step, moving the way the arrow points.
2. Home: the slider's text is on the right. **Expect:** that side dark and the picture clear on the left.
   Do the same for the picture behind Movies.
3. Slider dots: Left and Right. **Expect:** the bright dot moves the way the arrow points.
4. Play a film and bring up the controls. **Expect:** back on the left of play and forward on the right,
   every button reachable, and a timeline that fills from the left.
5. Phone: the same for its player.
6. Set the language back to English and repeat 1 and 4. **Fail if** anything there changed.
