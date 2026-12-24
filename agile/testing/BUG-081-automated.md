# BUG-081 Automated Tests

| Test | Asserts |
| --- | --- |
| `TitleIdentityTest` `a title in another script is not known by its number` | six Arabic and Russian titles have no key |
| … `a number that is the title is kept, whatever is written after it` | *300* and *1917*, with an Arabic note |
| … `keeps apart the titles providers shout` | five pairs that were one, and *THE MATRIX* is *The Matrix* |
| … `a language in front of a title is still not part of it` | seven ways of writing one |
| `ChannelNameMatchingTest` `a channel in another script is not known by its number` | and an Arabic name now matches itself |
| `TitleOpinionRepositoryTest` `liking one Arabic series is not liking them all` | opinions |
| `MergeLeavesChannelsAloneTest` | lists, counts and search merge films and series and leave channels |

The cleaning tests that were there before are unchanged and pass.

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:source:tmdb`, `:source:iptvorg`, `:core:data` and
`:feature:browse` in full.
