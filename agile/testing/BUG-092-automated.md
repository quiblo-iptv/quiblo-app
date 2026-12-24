# BUG-092 Automated Tests

All in `TvChannelQueueTest`.

| Test | Asserts |
| --- | --- |
| `the channel keys pass over films and series` | up, down, and round the end |
| `a list of channels is walked as it is` | Live's own request is unchanged |
| `the only channel in a list has nowhere to go` | it stays on itself |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:app-tv` in full.
