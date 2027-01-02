# BUG-148 Manual Sweep

The web in Chromium on 2027-01-02, with cut-down clips of 2.39:1, 4:3 and 9:16. Android's light was drawn from the same frames
without a device, and looked the same.

1. Play a card of red, blue, yellow and black stripes.
   **Expect:** each stripe goes on into the bars above and below it in its own colour, and the black one throws nothing. **PASSED**
2. Play a film, a 4:3 clip and an upright one.
   **Expect:** the light is above and below the first and beside the others. **PASSED**
3. Play a clip that cuts from red to a green hill in the real player screen.
   **Expect:** the bar is on its way within half a second and never jumps. **PASSED**
4. Play a film from a host that does not let the page read it.
   **Expect:** the same light. **PASSED**
5. Play a 2.35:1 film on a phone and on the slowest Android TV there is, and look at the dropped frames in the information panel.
   **Expect:** no more of them than with *Ambient light* off. **NOT RUN** on a device.
6. The same on a real LG, whose video may not be drawn by the page at all.
   **Expect:** the light, or plain black bars. **NOT RUN** on a device.
