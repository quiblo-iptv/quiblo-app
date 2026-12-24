# BUG-078 Manual Sweep

Two Xtream sources from different providers, one of which is refusing. If neither is, a test server that
answers every request with status 462 will do for the first.

1. Refresh the one that refuses. **Expect:** *Your provider is temporarily refusing requests*.
2. Refresh the other. **Expect:** it loads. **Fail if** it reports a refusal.
3. Remove the first, so the second is the one browsed. **Expect:** films, series and the guide load.
4. Refresh the refusing one, force-stop the app, open it, and refresh it again within fifteen minutes.
   **Expect:** the same message at once, with no request reaching the server.
