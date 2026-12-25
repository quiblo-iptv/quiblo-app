# BUG-072 Automated Tests

| Test | Asserts |
| --- | --- |
| `XtreamTitleDetailsTest` `a film can be asked about` | a film out of `load` carries its id, and that id brings its plot |
| `PlayerOffersPanelSubtitlesTest` `the film does not wait to hear which subtitles there are` | the film is prepared while the panel is still thinking; the offers follow |
| `PlayerOffersPanelSubtitlesTest` `a list that arrives after the film was left is offered to nobody` | no offers after `onLeft` |
| `MovieDetailResumeTest` `the film database answers while the panel is still thinking` | metadata shown first, the provider's details after, *enriching* only then over |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:source:xtream`, `:core:data`,
`:feature:player` and `:feature:vod` in full.

The first assertion of `a film can be asked about` was also run against the code as it was before the
change, and failed.
