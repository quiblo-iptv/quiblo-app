# BUG-082 Automated Tests

| Test | Asserts |
| --- | --- |
| `TitleScriptTest` `cleanedForDisplay never takes the title with the decoration` | nine titles that were blank or cut |
| `TmdbTest` `tells the year a film came out from the one in its name` | eleven titles, dated and not |
| `TmdbTest` `an accent does not break a word in two` | *Amélie*, *Léon*, *Søren*, and the superscript HD |
| `TitleIdentityTest` `keeps a numbered sequel apart from its original` | *Blade Runner 2049 (2017)* under its own year |

The tests that were there before pass. One comment and one display name in `TitleIdentityTest` described
the old reading of *2049* and are corrected.

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:core:common`, `:source:tmdb` and `:core:data` in full.

Timed on this machine, cleaning 60,000 titles: 173 ms before and 240 ms after. It runs off the main thread,
while a source is refreshed. No television was timed.
