# BUG-115 Automated Tests

| Test | Asserts |
| --- | --- |
| `HomeNetworkTest` | which addresses count as home, by number, by name and in IPv6; an older Android or a yes asks nothing; a refusal is not repeated; without a screen, or without an answer, nothing waits for ever; the source is not loaded before the answer |

## Run result

2026-12-25, Windows 11, JDK 21, SDK 37: **PASSED** — `:core:data`, `:feature:sources`, `:app` and `:app-tv` in full,
with detekt.

**Not run:** Android 17 itself. The question, and that Android refuses without it, come from its documentation.
