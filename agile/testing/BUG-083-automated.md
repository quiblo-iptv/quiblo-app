# BUG-083 Automated Tests

| Test | Asserts |
| --- | --- |
| `XtreamUrlTest` `a password with a symbol in it stays one part of the path` | live, film, episode, and both locators |
| `XtreamUrlTest` `a password a path can hold is left as it was typed` | every symbol that is allowed |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:source:xtream` in full. No panel with such a
password was available to play from.
