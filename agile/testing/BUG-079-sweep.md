# BUG-079 Manual Sweep

On a device, with a film that has subtitles.

1. Play it with subtitles showing. Turn the network off until the picture stops, then on again.
   **Expect:** the film resumes, subtitles showing.
2. **Fail if** a notice says the subtitle could not be loaded.
3. Repeat with a live channel that carries subtitles, if there is one.
4. Play an HLS stream whose subtitle track is a dead link, and choose that track. **Expect:** the film
   carries on without it, with the notice.
