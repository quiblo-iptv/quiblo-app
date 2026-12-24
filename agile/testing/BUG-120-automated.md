# BUG-120 Automated Tests

| Test | Asserts |
| --- | --- |
| `NameFromAddressTest` | the file's name, without its ending; nothing from after the `?`; *Playlist* where there is no file |
| `M3uParserTest` | `#extgrp:` names the same category as `#EXTGRP:` |

## Run result

2026-12-25: `:feature:sources`, `:source:m3u` and detekt **PASSED**.
