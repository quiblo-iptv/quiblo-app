# BUG-075 Manual Sweep

On the television, with an M3U playlist by URL that lists a channel in several qualities under one
`tvg-id`, and whose addresses change on each download.

1. Add the playlist and play each quality of that channel. **Expect:** all play.
2. Close the app. After the addresses have expired, open it and wait for the launch sync.
3. Play each quality again. **Expect:** all play, and as many as before.
   **Fail if** any needs the refresh button in Sources first.
