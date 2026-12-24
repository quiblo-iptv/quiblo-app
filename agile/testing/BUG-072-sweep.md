# BUG-072 Manual Sweep

On the television and on the phone, with an Xtream source and no Movie Database key.

1. Open the app and let it finish its launch sync. Open a film. **Expect:** a plot and a running
   time, for a film whose provider describes it.
2. Press Play, then open the subtitle menu. **Expect:** the provider's subtitles, where it lists any.
3. Slow the connection to about 1 Mbit/s and play a film whose screen has not been opened before.
   **Expect:** it starts as fast as it did in 0.37.0. **Fail if** it waits on a black screen first.
4. Add a Movie Database key and open a film not opened before. **Expect:** its details appear without
   waiting for the provider's.
