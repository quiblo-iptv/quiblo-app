# FEAT-044 Manual Sweep

A television and a phone on the same Wi-Fi.

1. Fresh installation. Go to *Your playlist*. **Expect:** *Use your phone*, *Type it here*, *Skip for later*, with
   the first selected.
2. Choose the phone and scan the code with its camera. **Expect:** *Set up your television* in the browser.
3. Fill an account in and press Save. **Expect:** *Saved* on the phone; the television loads by itself and says
   how many channels.
4. Reload the page on the phone. **Expect:** it does not open. **Fail if** anything answers.
5. Settings, *Playlists and accounts*, *Add one from your phone*. Leave with Back, then use the old link.
   **Expect:** it does not open.
6. Save with a wrong password. **Expect:** the television says the source could not be loaded, and *Try again*
   shows a new code.
7. Save a Movie Database key only. **Expect:** posters appear.
8. Switch the television's Wi-Fi off and ask for a code. **Expect:** it says there is no home network.
9. On Android 17: refuse the permission. **Expect:** it says so, and *Type it here instead* works.
10. An iPhone and an Android phone each. **Expect:** the same.
