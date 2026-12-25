# BUG-085 Manual Sweep

On a phone, with a playlist file in Downloads.

1. Sources → add → pick the file. **Expect:** its channels.
2. Force-stop the app, open it, and refresh the source. **Expect:** it refreshes.
3. Restart the phone and refresh again. **Expect:** the same.
4. **Fail if** either says the file could not be read.
