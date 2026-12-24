# BUG-117 Automated Tests

| Test | Asserts |
| --- | --- |
| `TvFormButtonsTest` | Down lands on *Save* in the form that adds, the form that changes and the film database's key; Right from *Save* is the button beside it |

The two profile forms use the same function and have no test of their own.

## Run result

2026-12-25: three of the four fail without the fix and all pass with it. `:app-tv` tests and detekt **PASSED**. On
the Android TV 16 emulator the form was filled with the remote's keys, and Down and OK loaded the account.
