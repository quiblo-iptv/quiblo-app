# BUG-089 Automated Tests

| Test | Asserts |
| --- | --- |
| `SourceEditTest` `leaving before the panel has answered puts everything back as it was` | name, address and password |
| `HttpContentFetcherTest` `a cancelled load answers nothing` | no failure is made of it |

The mock of `SourceDao.update` in `SourceEditTest` now suspends, as Room's does. Without that it ran in a
cancelled coroutine, which the real one cannot.

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:core:data` and `:core:network` in full. Both tests
failed before the change.
