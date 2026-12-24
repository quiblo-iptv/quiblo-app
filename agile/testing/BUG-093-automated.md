# BUG-093 Automated Tests

All in `TvRightToLeftTest`, on the real bar and the real player controls in a mirrored layout.

| Test | Asserts |
| --- | --- |
| `left on the bar goes to the tab on the left` | the bar is mirrored, and both arrows |
| `every button of the player can be reached and left` | the transport and the options, in both directions |
| `left on the timeline is back` | one press is ten seconds earlier |
| `a row's keys are turned and the rest are not` | the helper by itself |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:app-tv` and `:feature:player` in full. With the two
helpers switched off, all but the timeline one failed: there Left went back before too, along a bar that
ran the other way, and it is the picture that was wrong.

The highlight's place, the gradients, and the phone's player are not covered by a test. The sweep has
them.
