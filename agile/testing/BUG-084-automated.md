# BUG-084 Automated Tests

| Test | Asserts |
| --- | --- |
| `GuideTextTest` `a plain title is left alone though it could be decoded` | twenty titles, *News* and *Kids* among them |
| `GuideTextTest` `an encoded title is decoded, in any language` | fifteen, with symbols, accents, Arabic and Cyrillic |
| `GuideTextTest` `padding a panel left off is not missed` | an encoding with no `=` |

The guide tests in `XtreamSourceTest` are unchanged and pass.

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:source:xtream` in full.
