# BUG-100 Manual Sweep

On a phone with developer options, with **Don't keep activities** off.

1. Resume a film at about ten minutes and skip to fifty. Press Home.
2. Close the process as the system would: `adb shell am kill dev.quiblo.player`.
3. Open Quiblo from the recent apps and pick the same profile. **Expect:** the film from about fifty
   minutes. **Fail if** it starts at ten.
4. Press Back and look at the film's screen. **Expect:** Resume offers about fifty minutes.
5. Press **Start from beginning**. **Expect:** the beginning.
