# BUG-070 Automated Tests

`PlayerLeftWhileOpeningTest`. Each holds the opening's wait open, does what a viewer did, and only
then lets it finish.

| Test | Asserts |
| --- | --- |
| `a film left while it was still opening never starts` | no `prepare` after `onLeft` |
| `and opens normally the next time it is chosen` | one `prepare` for the film on the next `load` |
| `a film sent to the background while opening starts when the viewer is back` | no `prepare` after `onStopped`; one after `onStarted` |
| `left from the background, it does not start at all` | no `prepare` |
| `the title chosen last is the one that plays, however late the first answers` | one `prepare`, for the second title |
| `a subtitle that finishes loading after the film was left does not restart it` | no second `prepare` |

## Run result

2026-12-12, CI run 48997287456 on `80fb5a4` (JDK 17, SDK 37): **PASSED** — `./gradlew test`
across every module, `:feature:player` and so `PlayerLeftWhileOpeningTest` with it, plus
`detektAll` and Android Lint.

Not run where it was written, where Maven Central refused the module's test dependencies, and not
run against the code as it was before the change.
