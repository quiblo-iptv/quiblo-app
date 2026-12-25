# BUG-140 Manual Sweep

1. On an Android 17 phone refuse a browser *Nearby devices*, and scan the code with it.
   **Expect:** the browser cannot connect, and the screen with the code names the permission.
2. Allow it and load the page again.
   **Expect:** the page.

3. On a first launch at 960 × 540 choose *Use your phone*.
   **Expect:** the code, the steps, the line and the button are all on the screen. **PASSED** on 2026-12-25 for the web
   app. The line had pushed the button under the edge, so the page's introduction now leaves while the code is up. On
   the television a test measures it.

Step 1 as far as the browser goes was **SEEN** on 2026-12-25 on the owner's phone, and that the same phone gets the page
outside the browser. Step 2 is **NOT RUN**.
