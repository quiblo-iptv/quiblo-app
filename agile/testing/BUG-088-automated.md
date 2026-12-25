# BUG-088 Automated Tests

| Test | Asserts |
| --- | --- |
| `ChannelLogoRepositoryTest` `a screen of channels asks for a list that fails once` | twelve channels, one request |
| `ChannelLogoRepositoryTest` `it is asked for again after a while, and then used` | not at fourteen minutes, and at fifteen |
| `ChannelLogoRepositoryTest` `turning it on asks at once` | the setting starts it over |
| `IptvOrgClientTest` `a download somebody walked away from is not a failure` | a cancelled call answers nothing |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:core:data` and `:source:iptvorg` in full.
