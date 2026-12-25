# BUG-143 Manual Sweep

1. Open the desktop program and click nothing.
   **Expect:** both clips. **PASSED** on 2026-12-25 on Windows by the engine's own log, with the loudspeaker off: the
   first at 0.03 s, the second at 1.59 s with the dive, and both played to their end.
2. Listen to it.
   **Expect:** the hit with the light, the landing with the app. **NOT RUN.**
3. Open it in a browser that keeps pages silent.
   **Expect:** the splash as it was, and no error of ours. **PASSED** on 2026-12-25 in Chrome.
4. Open it on an LG and on a Samsung, and play something at once.
   **Expect:** the sound, and then the film with its own. **NOT RUN.**
