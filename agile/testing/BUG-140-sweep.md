# BUG-140 Manual Sweep

1. On an Android 17 phone refuse a browser *Nearby devices*, and scan the code with it.
   **Expect:** the browser cannot connect, and the screen with the code names the permission.
2. Allow it and load the page again.
   **Expect:** the page.

Step 1 as far as the browser goes was **SEEN** on 2026-12-25 on the owner's phone, and that the same phone gets the page
outside the browser. Step 2 is **NOT RUN**.
