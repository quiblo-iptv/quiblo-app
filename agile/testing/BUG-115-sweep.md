# BUG-115 Manual Sweep

A phone and a television on Android 17, and a playlist on a computer in the same home.

1. Add the playlist by the computer's address. **Expect:** Android asks about devices on the local network.
2. Say yes. **Expect:** the playlist loads without anything else being pressed.
3. Clear the app's data, add it again and refuse. **Expect:** the source says it cannot be reached, and the app
   does not ask again until it is next started.
4. With only a source on the internet, start the app. **Fail if** it asks.
5. Android 11 to 16. **Fail if** it asks.
