# BUG-091 Automated Tests

All in `TvHeroSliderFocusTest`, with the real slider and a clock the test moves.

| Test | Asserts |
| --- | --- |
| `the title stays while the remote is on its buttons` | twenty-four seconds on *Play* |
| `it goes on changing while the remote is somewhere else` | the slider still moves |
| `the heart fills under the remote, on the title it was pressed on` | the second title, and *Play* beside it plays it |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:app-tv` in full. The first and the third failed
before the change.
