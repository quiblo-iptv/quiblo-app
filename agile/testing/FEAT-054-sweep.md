# FEAT-054 Manual Sweep

The web family in Chromium on 2027-01-01, against the made-up provider of `npm run mock`, with the keyboard alone. The phone and
the television were looked at as pictures of the real screens, drawn without a device.

1. Open My List with nothing on it.
   **Expect:** it says how something gets there. **PASSED**
2. Press the heart and the eye on two films and a series. Open My List.
   **Expect:** Favourites by kind, with an eye on the covers that were seen. **PASSED**
3. Choose *Watched*.
   **Expect:** the month, the day under each cover, and a heart on those that are favourites. **PASSED**
4. On a title's page, go over the buttons.
   **Expect:** the line under them names each. Pressing the eye says *Moved to Watched*, and Play becomes *Watch again*.
   **PASSED**
5. Watch a film and a series to the end, with a real provider.
   **Expect:** both leave *Continue watching* for Watched. **NOT RUN**: `docs/TESTING-REQUIRED.md` A24.2.
6. Update over an installed version that has finished films.
   **Expect:** they are in Watched. **NOT RUN** on a device. The migration has a test of its own.
