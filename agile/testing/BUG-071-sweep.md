# BUG-071 Manual Sweep

On the television, with an Xtream source that carries films and series, and a router whose internet
can be slowed or cut.

1. Open the app and note how many categories Movies has. Close it.
2. Slow the connection to about 1 Mbit/s and open the app. Wait a minute.
   **Expect:** Movies and Series exactly as they were.
3. With the connection still slow, press refresh in Sources. **Expect:** the same.
4. Restore the connection and open the app. **Expect:** the catalogue, with anything new in it.
5. With a large M3U playlist by URL: press refresh and pull the network cable while it is loading.
   **Expect:** an error, and every channel still in the list.
6. **Fail if** Movies, Series or part of Live is empty after any step.
