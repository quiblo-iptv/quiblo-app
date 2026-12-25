# BUG-074 Automated Tests

| Test | Asserts |
| --- | --- |
| `ChannelRepositoryTest` `an episode that aired since the series was last opened is there when it is opened again` | one request within five minutes, a second one a day later |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:core:data` in full. The same assertion was
first written against the code as it was before the change, and failed there.
